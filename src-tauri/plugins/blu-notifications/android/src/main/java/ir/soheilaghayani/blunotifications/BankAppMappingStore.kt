package ir.soheilaghayani.blunotifications

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject

internal data class BankAppMapping(
    val profileId: String,
    val profileName: String,
    val packageName: String,
    val appName: String,
    val isCredit: Boolean = false,
    val supportsBankDetails: Boolean = true
)

/** Stores explicit, on-device associations between a user's profile and an app they chose. */
internal object BankAppMappingStore {
    private const val PREFERENCES_NAME = "bank_app_mappings"
    private const val KEY_MAPPINGS = "mappings"
    private const val KEY_REQUEST = "mapping_request"
    private const val KEY_CANDIDATE = "mapping_candidate"
    private const val MAPPING_WINDOW_MS = 2 * 60 * 1000L
    private val profileIdPattern = Regex("^custom-bank-[a-zA-Z0-9-]{8,80}$")
    private val packageNamePattern = Regex("^[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+$")

    fun begin(context: Context, profileId: String, profileName: String, isCredit: Boolean, supportsBankDetails: Boolean): Boolean {
        val safeName = profileName.trim().take(80)
        if (!profileIdPattern.matches(profileId) || safeName.isEmpty()) return false
        val request = JSONObject()
            .put("profileId", profileId)
            .put("profileName", safeName)
            .put("isCredit", isCredit)
            .put("supportsBankDetails", supportsBankDetails && !isCredit)
            .put("expiresAt", System.currentTimeMillis() + MAPPING_WINDOW_MS)
        preferences(context).edit()
            .putString(KEY_REQUEST, request.toString())
            .remove(KEY_CANDIDATE)
            .apply()
        BankBalanceAccessibilityService.refreshConfiguration()
        return true
    }

    fun activeRequest(context: Context): JSONObject? {
        val request = readObject(context, KEY_REQUEST) ?: return null
        if (request.optLong("expiresAt") > System.currentTimeMillis()) return request
        preferences(context).edit().remove(KEY_REQUEST).apply()
        BankBalanceAccessibilityService.refreshConfiguration()
        return null
    }

    /** Captures only the package identity during pairing; no accessibility text is read. */
    fun capturePackage(context: Context, packageName: String): Boolean {
        val request = activeRequest(context) ?: return false
        if (!packageNamePattern.matches(packageName) || packageName == context.packageName || isHomeOrSystemPackage(context, packageName)) {
            return false
        }
        val appName = applicationName(context, packageName)
        val candidate = JSONObject()
            .put("profileId", request.optString("profileId"))
            .put("profileName", request.optString("profileName"))
            .put("isCredit", request.optBoolean("isCredit", false))
            .put("supportsBankDetails", request.optBoolean("supportsBankDetails", !request.optBoolean("isCredit", false)))
            .put("packageName", packageName)
            .put("appName", appName)
            .put("capturedAt", System.currentTimeMillis())
        preferences(context).edit()
            .putString(KEY_CANDIDATE, candidate.toString())
            .remove(KEY_REQUEST)
            .apply()
        BankBalanceAccessibilityService.refreshConfiguration()
        return true
    }

    fun confirm(context: Context, profileId: String): Boolean {
        val candidate = readObject(context, KEY_CANDIDATE) ?: return false
        if (candidate.optString("profileId") != profileId) return false
        val packageName = candidate.optString("packageName")
        if (!packageNamePattern.matches(packageName)) return false

        val mappings = readMappingObjects(context)
        if (mappings.any { it.optString("packageName") == packageName && it.optString("profileId") != profileId }) {
            return false
        }
        val updated = JSONArray()
        mappings.filterNot { it.optString("profileId") == profileId }.forEach { updated.put(it) }
        updated.put(
            JSONObject()
                .put("profileId", profileId)
                .put("profileName", candidate.optString("profileName").take(80))
                .put("packageName", packageName)
                .put("appName", candidate.optString("appName").take(100))
                .put("isCredit", candidate.optBoolean("isCredit", false))
                .put("supportsBankDetails", candidate.optBoolean("supportsBankDetails", !candidate.optBoolean("isCredit", false)))
        )
        preferences(context).edit()
            .putString(KEY_MAPPINGS, updated.toString())
            .remove(KEY_CANDIDATE)
            .apply()
        BankBalanceAccessibilityService.refreshConfiguration()
        return true
    }

    fun cancel(context: Context, profileId: String): Boolean {
        if (!profileIdPattern.matches(profileId)) return false
        val request = readObject(context, KEY_REQUEST)
        val candidate = readObject(context, KEY_CANDIDATE)
        val editor = preferences(context).edit()
        if (request?.optString("profileId") == profileId) editor.remove(KEY_REQUEST)
        if (candidate?.optString("profileId") == profileId) editor.remove(KEY_CANDIDATE)
        editor.apply()
        BankBalanceAccessibilityService.refreshConfiguration()
        return true
    }

    fun remove(context: Context, profileId: String): Boolean {
        if (!profileIdPattern.matches(profileId)) return false
        val updated = JSONArray()
        readMappingObjects(context).filterNot { it.optString("profileId") == profileId }.forEach { updated.put(it) }
        val editor = preferences(context).edit().putString(KEY_MAPPINGS, updated.toString())
        if (readObject(context, KEY_REQUEST)?.optString("profileId") == profileId) editor.remove(KEY_REQUEST)
        if (readObject(context, KEY_CANDIDATE)?.optString("profileId") == profileId) editor.remove(KEY_CANDIDATE)
        editor.apply()
        BankBalanceAccessibilityService.refreshConfiguration()
        return true
    }

    fun rename(context: Context, profileId: String, profileName: String): Boolean {
        val safeName = profileName.trim().take(80)
        if (!profileIdPattern.matches(profileId) || safeName.isEmpty()) return false
        val updated = JSONArray()
        readMappingObjects(context).forEach { mapping ->
            if (mapping.optString("profileId") == profileId) mapping.put("profileName", safeName)
            updated.put(mapping)
        }
        val editor = preferences(context).edit().putString(KEY_MAPPINGS, updated.toString())
        readObject(context, KEY_REQUEST)?.let { request ->
            if (request.optString("profileId") == profileId) {
                request.put("profileName", safeName)
                editor.putString(KEY_REQUEST, request.toString())
            }
        }
        readObject(context, KEY_CANDIDATE)?.let { candidate ->
            if (candidate.optString("profileId") == profileId) {
                candidate.put("profileName", safeName)
                editor.putString(KEY_CANDIDATE, candidate.toString())
            }
        }
        editor.apply()
        return true
    }

    fun forPackage(context: Context, packageName: String): BankAppMapping? {
        return readMappingObjects(context).firstOrNull { it.optString("packageName") == packageName }
            ?.let(::toMapping)
    }

    fun mappedPackages(context: Context): List<String> =
        readMappingObjects(context).map { it.optString("packageName") }.filter(packageNamePattern::matches)

    fun state(context: Context): JSONObject {
        val response = JSONObject().put("mappings", JSONArray().also { list ->
            readMappingObjects(context).forEach(list::put)
        })
        response.put("pendingCandidate", readObject(context, KEY_CANDIDATE) ?: JSONObject.NULL)
        response.put("mappingRequest", activeRequest(context) ?: JSONObject.NULL)
        return response
    }

    private fun toMapping(value: JSONObject) = BankAppMapping(
        profileId = value.optString("profileId"),
        profileName = value.optString("profileName").take(80),
        packageName = value.optString("packageName"),
        appName = value.optString("appName").take(100),
        isCredit = value.optBoolean("isCredit", false),
        supportsBankDetails = value.optBoolean("supportsBankDetails", !value.optBoolean("isCredit", false))
    )

    private fun readMappingObjects(context: Context): List<JSONObject> {
        val array = runCatching { JSONArray(preferences(context).getString(KEY_MAPPINGS, "[]") ?: "[]") }
            .getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.takeIf {
                profileIdPattern.matches(it.optString("profileId")) && packageNamePattern.matches(it.optString("packageName"))
            }
        }
    }

    private fun readObject(context: Context, key: String): JSONObject? =
        preferences(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private fun applicationName(context: Context, packageName: String): String = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString().trim().take(100)
    }.getOrDefault(packageName)

    private fun isHomeOrSystemPackage(context: Context, packageName: String): Boolean {
        if (packageName == "android" || packageName == "com.android.systemui" || packageName.startsWith("com.android.")) return true
        val homePackage = runCatching {
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo?.packageName
        }.getOrNull()
        return packageName == homePackage
    }
}
