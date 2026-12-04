package ir.soheilaghayani.blunotifications

import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject
import java.util.ArrayDeque

internal object BankDetailsScreenCapture {
    private const val MAX_NODES = 800
    fun extract(root: AccessibilityNodeInfo): JSONObject? {
        val result = JSONObject()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        try {
            captureFields(root, result)
            for (index in 0 until root.childCount) {
                root.getChild(index)?.let(queue::addLast)
            }
            var inspected = 0
            while (queue.isNotEmpty() && inspected < MAX_NODES) {
                val node = queue.removeFirst()
                inspected += 1
                try {
                    if (!node.isPassword) captureFields(node, result)
                    for (index in 0 until node.childCount) {
                        node.getChild(index)?.let(queue::addLast)
                    }
                } finally {
                    node.recycle()
                }
            }
            while (queue.isNotEmpty()) queue.removeFirst().recycle()
            return result.takeIf { it.length() > 0 }
        } finally {
            while (queue.isNotEmpty()) queue.removeFirst().recycle()
        }
    }

    private fun captureFields(node: AccessibilityNodeInfo, result: JSONObject) {
        if (node.isPassword) return
        val text = node.text?.toString()?.trim().orEmpty()
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        if (text.isEmpty() && description.isEmpty()) return
        val combined = listOf(text, description).filter(String::isNotEmpty).distinct().joinToString(" ")
        val normalized = normalizeText(combined)

        BankDetailValueParser.labels.forEach { field ->
            if (result.has(field.key) || !field.pattern.containsMatchIn(normalized)) return@forEach
            val rawValue = inlineValue(text, field.pattern)
                ?: inlineValue(description, field.pattern)
                ?: separateNodeValue(text, description, field.pattern)
                ?: adjacentValue(node, text, description, field.pattern)
                ?: return@forEach
            normalizeValue(field.key, rawValue)?.let { result.put(field.key, it) }
        }
    }

    private fun inlineValue(value: String, pattern: Regex): String? {
        if (value.isEmpty()) return null
        val match = pattern.find(normalizeText(value)) ?: return null
        val before = value.substring(0, match.range.first).trim(*INLINE_TRIM_CHARS)
        val after = value.substring(match.range.last + 1).trim(*INLINE_TRIM_CHARS)
        return after.ifEmpty { before }.ifEmpty { null }
    }

    private fun separateNodeValue(text: String, description: String, pattern: Regex): String? {
        val textHasLabel = pattern.containsMatchIn(normalizeText(text))
        val descriptionHasLabel = pattern.containsMatchIn(normalizeText(description))
        return when {
            textHasLabel && !descriptionHasLabel -> description.ifEmpty { null }
            descriptionHasLabel && !textHasLabel -> text.ifEmpty { null }
            else -> null
        }
    }

    private fun adjacentValue(
        labelNode: AccessibilityNodeInfo,
        text: String,
        description: String,
        pattern: Regex
    ): String? {
        val parent = labelNode.parent ?: return null
        try {
            var labelIndex = -1
            for (index in 0 until parent.childCount) {
                val child = parent.getChild(index) ?: continue
                try {
                    if ((text.isNotEmpty() && child.text?.toString()?.trim() == text) ||
                        (description.isNotEmpty() && child.contentDescription?.toString()?.trim() == description)
                    ) {
                        labelIndex = index
                        break
                    }
                } finally {
                    child.recycle()
                }
            }
            if (labelIndex < 0) return null

            for (index in listOf(labelIndex + 1, labelIndex - 1, labelIndex + 2, labelIndex - 2)) {
                if (index !in 0 until parent.childCount) continue
                val sibling = parent.getChild(index) ?: continue
                try {
                    if (sibling.isPassword) continue
                    val siblingText = sibling.text?.toString()?.trim().orEmpty()
                    val siblingDescription = sibling.contentDescription?.toString()?.trim().orEmpty()
                    val value = listOf(siblingText, siblingDescription).filter(String::isNotEmpty).distinct().joinToString(" ")
                    if (value.isEmpty()) continue
                    inlineValue(siblingText, pattern)?.let { return it }
                    inlineValue(siblingDescription, pattern)?.let { return it }
                    if (BankDetailValueParser.labels.any { it.pattern.containsMatchIn(normalizeText(value)) }) continue
                    return value
                } finally {
                    sibling.recycle()
                }
            }
            return null
        } finally {
            parent.recycle()
        }
    }

    private fun normalizeValue(key: String, raw: String): String? {
        return BankDetailValueParser.normalize(key, raw)
    }

    private fun normalizeText(value: String): String = value
        .replace('\u200c', ' ')
        .replace('\u200f', ' ')
        .replace('ك', 'ک')
        .replace('ي', 'ی')
        .lowercase()

    private val INLINE_TRIM_CHARS = charArrayOf(' ', '\t', '\n', '\r', ':', '：', '-', '–', '—', '·')
}
