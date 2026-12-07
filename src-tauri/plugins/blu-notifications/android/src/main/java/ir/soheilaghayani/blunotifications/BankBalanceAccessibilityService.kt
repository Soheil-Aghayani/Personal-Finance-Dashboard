package ir.soheilaghayani.blunotifications

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject
import java.util.ArrayDeque

class BankBalanceAccessibilityService : AccessibilityService() {
    private val lastVisibleDetailsScan = mutableMapOf<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        refreshPackageFilter()
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType !in OBSERVED_EVENT_TYPES) return
        val packageName = event.packageName?.toString() ?: return
        if (BankAppMappingStore.activeRequest(this) != null) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                BankAppMappingStore.capturePackage(this, packageName)
            ) refreshPackageFilter()
            return
        }
        val source = sourceForPackage(packageName, BankAppMappingStore.forPackageMappings(this, packageName))
            ?: return
        val root = rootInActiveWindow ?: return
        try {
            if (root.packageName?.toString() != packageName) return

            findBalance(root, source)?.let { snapshot ->
                runCatching { ScreenBalanceStore.put(this, snapshot) }
                    .onFailure { Log.e(TAG, "Could not securely store a screen balance", it) }
            }
        } finally {
            root.recycle()
        }

        if (event.eventType !in VISIBLE_DETAILS_EVENT_TYPES ||
            !source.supportsBankDetails ||
            !SecureBankVault.isVisibleDetailsCaptureEnabled(this)
        ) return
        val now = System.currentTimeMillis()
        if (now - (lastVisibleDetailsScan[source.id] ?: 0L) < VISIBLE_DETAILS_SCAN_INTERVAL_MS) return
        lastVisibleDetailsScan[source.id] = now

        val detailRoot = rootInActiveWindow ?: return
        try {
            if (detailRoot.packageName?.toString() != packageName) return
            val fields = BankDetailsScreenCapture.extract(detailRoot) ?: return
            runCatching {
                SecureBankVault.storeVisibleDetailsImport(this, source.id, source.name, now, fields)
            }
        } finally {
            detailRoot.recycle()
        }
    }

    override fun onInterrupt() = Unit

    private fun refreshPackageFilter() {
        val info = serviceInfo ?: return
        val packages = if (BankAppMappingStore.activeRequest(this) != null) {
            null
        } else {
            (SOURCES.keys + BankAppMappingStore.mappedPackages(this)).distinct().toTypedArray()
        }
        info.packageNames = packages
        serviceInfo = info
    }

    private fun sourceForPackage(packageName: String, mappings: List<BankAppMapping>): Source? {
        val builtIn = SOURCES[packageName]
        if (mappings.isEmpty()) return builtIn

        val creditKinds = mappings.map(BankAppMapping::isCredit).distinct()
        if (creditKinds.size != 1) return null
        val isCredit = creditKinds.single()
        if (builtIn != null && builtIn.isCredit != isCredit) return null

        val targets = mutableListOf<BalanceTarget>()
        if (builtIn != null) targets.add(BalanceTarget(builtIn.id, builtIn.name))
        mappings.forEach { mapping ->
            if (targets.none { target: BalanceTarget -> target.profileId == mapping.profileId }) {
                targets.add(BalanceTarget(mapping.profileId, mapping.profileName))
            }
        }

        if (targets.size == 1) {
            val mapping = mappings.singleOrNull() ?: return null
            return Source(
                id = mapping.profileId,
                name = mapping.profileName,
                isCredit = isCredit,
                supportsBankDetails = mapping.supportsBankDetails
            )
        }

        return Source(
            id = "mapped-app:$packageName",
            name = builtIn?.name ?: mappings.first().appName,
            isCredit = isCredit,
            supportsBankDetails = false,
            targetProfiles = targets
        )
    }

    private fun findBalance(root: AccessibilityNodeInfo, source: Source): JSONObject? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        var inspected = 0
        try {
            balanceFromNode(root, source)?.let { return it }
            for (index in 0 until root.childCount) {
                root.getChild(index)?.let(queue::addLast)
            }
            while (queue.isNotEmpty() && inspected < MAX_NODES) {
                val node = queue.removeFirst()
                inspected += 1
                try {
                    if (node.isPassword) continue
                    balanceFromNode(node, source)?.let { return it }
                    for (index in 0 until node.childCount) {
                        node.getChild(index)?.let(queue::addLast)
                    }
                } finally {
                    node.recycle()
                }
            }
            return null
        } finally {
            while (queue.isNotEmpty()) {
                queue.removeFirst().recycle()
            }
        }
    }

    private fun balanceFromNode(node: AccessibilityNodeInfo, source: Source): JSONObject? {
        if (node.isPassword) return null
        val label = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
            .joinToString(" ")
        if (!BalanceLabelClassifier.matches(source.isCredit, label) || BalanceLabelClassifier.isSensitive(label)) {
            return null
        }
        val balance = ScreenBalanceValueParser.parse(label, source.isCredit)
            ?: amountFromAdjacentValue(node, label, source)
            ?: return null
        return snapshot(source, balance.amount, balance.unit)
    }

    private fun amountFromAdjacentValue(
        labelNode: AccessibilityNodeInfo,
        label: String,
        source: Source
    ): ScreenBalanceValue? {
        val parent = labelNode.parent ?: return null
        try {
            val labelText = labelNode.text?.toString()
            val labelDescription = labelNode.contentDescription?.toString()
            var index = -1
            for (childIndex in 0 until parent.childCount) {
                val child = parent.getChild(childIndex) ?: continue
                try {
                    if (childTextMatches(child, labelText, labelDescription)) {
                        index = childIndex
                        break
                    }
                } finally {
                    child.recycle()
                }
            }
            if (index < 0) return null

            val siblingIndexes = listOf(index + 1, index - 1, index + 2, index - 2)
            for (siblingIndex in siblingIndexes) {
                if (siblingIndex !in 0 until parent.childCount) continue
                val sibling = parent.getChild(siblingIndex) ?: continue
                try {
                    if (sibling.isPassword) continue
                    val valueText = listOfNotNull(sibling.text?.toString(), sibling.contentDescription?.toString())
                        .joinToString(" ")
                    if (valueText.isBlank() || BalanceLabelClassifier.isSensitive(valueText)) continue
                    ScreenBalanceValueParser.parse(label, valueText, source.isCredit)?.let { return it }
                } finally {
                    sibling.recycle()
                }
            }
            return null
        } finally {
            parent.recycle()
        }
    }

    private fun childTextMatches(node: AccessibilityNodeInfo, text: String?, description: String?): Boolean {
        return (text != null && node.text?.toString() == text) ||
            (description != null && node.contentDescription?.toString() == description)
    }

    private fun snapshot(sourceId: String, sourceName: String, amount: String, unit: String) = JSONObject().apply {
        put("id", "$sourceId:$amount:$unit")
        put("sourceId", sourceId)
        put("sourceName", sourceName)
        put("amount", amount)
        put("unit", unit)
        put("detectedAt", System.currentTimeMillis())
    }

    private fun snapshot(source: Source, amount: String, unit: String) = snapshot(source.id, source.name, amount, unit).apply {
        if (source.targetProfiles.isNotEmpty()) {
            put("targetProfiles", org.json.JSONArray().also { targets ->
                source.targetProfiles.forEach { target ->
                    targets.put(JSONObject().put("profileId", target.profileId).put("profileName", target.profileName))
                }
            })
        }
    }

    private data class Source(
        val id: String,
        val name: String,
        val isCredit: Boolean = false,
        val supportsBankDetails: Boolean = !isCredit,
        val targetProfiles: List<BalanceTarget> = emptyList()
    )

    private data class BalanceTarget(val profileId: String, val profileName: String)

    companion object {
        @Volatile
        private var activeInstance: BankBalanceAccessibilityService? = null

        internal fun refreshConfiguration() {
            activeInstance?.refreshPackageFilter()
        }

        private const val MAX_NODES = 800
        private const val VISIBLE_DETAILS_SCAN_INTERVAL_MS = 1500L
        private const val TAG = "BankBalanceAccessibility"
        private val VISIBLE_DETAILS_EVENT_TYPES = setOf(
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        )
        private val OBSERVED_EVENT_TYPES = setOf(
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED
        )
        private val SOURCES = mapOf(
            "com.samanpr.blu" to Source("blu", "بلو بانک"),
            "com.parsmobapp" to Source("parsian", "پارسیان"),
            "com.farazpardazan.enbank" to Source("eghtesad", "اقتصادنوین"),
            "ir.bmi.bam.nativeweb" to Source("melli", "بانک ملی"),
            "mob.banking.android.resalat" to Source("resalat", "بانک رسالت"),
            "ir.torob" to Source("torobpay", "ترب‌پی", isCredit = true),
            "com.digikala" to Source("digikala", "اعتبار دیجی‌کالا", isCredit = true),
            "cab.snapp.passenger" to Source("snappay", "اسنپ‌پی", isCredit = true)
        )
    }
}
