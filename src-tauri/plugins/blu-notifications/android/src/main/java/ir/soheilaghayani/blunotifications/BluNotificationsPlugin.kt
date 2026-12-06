package ir.soheilaghayani.blunotifications

import android.app.Activity
import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin

@InvokeArg
class DismissNotificationArgs {
    var id: String? = null
}

@InvokeArg
class DismissBalanceSnapshotArgs {
    var sourceId: String? = null
}

@InvokeArg
class SaveSecureBankVaultArgs {
    var value: String? = null
}

@InvokeArg
class BankAppMappingArgs {
    var profileId: String? = null
    var profileName: String? = null
    var isCredit: Boolean = false
    var supportsBankDetails: Boolean = false
}

@InvokeArg
class BankAppMappingProfileArgs {
    var profileId: String? = null
}

@InvokeArg
class SetBankSmsNotificationsArgs {
    var enabled: Boolean = false
}

@TauriPlugin
class BluNotificationsPlugin(private val activity: Activity) : Plugin(activity) {
    @Command
    fun getStatus(invoke: Invoke) {
        val enabledListeners = Settings.Secure.getString(
            activity.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val service = ComponentName(activity, BluNotificationListenerService::class.java).flattenToString()
        val response = JSObject().apply {
            put("supported", true)
            put("enabled", enabledListeners.split(':').contains(service))
            put("expenseAlertsEnabled", hasExpenseNotificationPermission())
            put("screenReaderEnabled", isScreenReaderEnabled())
            put("bankSmsNotificationsEnabled", BankSmsNotificationPreferences.isEnabled(activity))
        }
        invoke.resolve(response)
    }

    @Command
    fun setBankSmsNotificationsEnabled(invoke: Invoke) {
        val args = invoke.parseArgs(SetBankSmsNotificationsArgs::class.java)
        BankSmsNotificationPreferences.setEnabled(activity, args.enabled)
        invoke.resolve(JSObject().put("ok", true).put("enabled", args.enabled))
    }

    private fun isScreenReaderEnabled(): Boolean {
        val service = ComponentName(activity, BankBalanceAccessibilityService::class.java).flattenToString()
        val enabledServices = Settings.Secure.getString(
            activity.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return Settings.Secure.getInt(
            activity.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        ) == 1 && enabledServices.split(':').any { it.equals(service, ignoreCase = true) }
    }

    private fun hasExpenseNotificationPermission(): Boolean {
        val runtimePermissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return runtimePermissionGranted && NotificationManagerCompat.from(activity).areNotificationsEnabled()
    }

    @Command
    fun openSettings(invoke: Invoke) {
        activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        invoke.resolve(JSObject().put("ok", true))
    }

    @Command
    fun openScreenReaderSettings(invoke: Invoke) {
        activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        invoke.resolve(JSObject().put("ok", true))
    }

    @Command
    fun manageExpenseNotifications(invoke: Invoke) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            activity.requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                EXPENSE_NOTIFICATION_PERMISSION_REQUEST
            )
        } else {
            val settingsIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", activity.packageName, null))
            }
            activity.startActivity(settingsIntent)
        }
        invoke.resolve(JSObject().put("ok", true))
    }

    @Command
    fun getPending(invoke: Invoke) {
        val intent = activity.intent
        val notificationId = intent.getStringExtra(ExpenseFollowUpActions.EXTRA_NOTIFICATION_ID).orEmpty()
        val choice = intent.getStringExtra(ExpenseFollowUpActions.EXTRA_CHOICE).orEmpty()
        if (notificationId.isNotBlank() && choice.isNotBlank()) {
            BluNotificationStore.setExpenseFollowUpChoice(activity, notificationId, choice)
            intent.removeExtra(ExpenseFollowUpActions.EXTRA_NOTIFICATION_ID)
            intent.removeExtra(ExpenseFollowUpActions.EXTRA_CHOICE)
        }
        invoke.resolve(JSObject().put("items", BluNotificationStore.read(activity)))
    }

    @Command
    fun getBalanceSnapshots(invoke: Invoke) {
        invoke.resolve(JSObject().put("items", ScreenBalanceStore.read(activity)))
    }

    @Command
    fun dismissBalanceSnapshot(invoke: Invoke) {
        val args = invoke.parseArgs(DismissBalanceSnapshotArgs::class.java)
        val sourceId = args.sourceId
        if (sourceId.isNullOrBlank()) {
            invoke.resolve(JSObject().put("ok", false))
            return
        }
        ScreenBalanceStore.dismiss(activity, sourceId)
        invoke.resolve(JSObject().put("ok", true))
    }

    @Command
    fun getBankAppMappings(invoke: Invoke) {
        runCatching { BankAppMappingStore.state(activity) }
            .onSuccess { invoke.resolve(JSObject().apply {
                put("mappings", it.optJSONArray("mappings") ?: org.json.JSONArray())
                put("pendingCandidate", it.opt("pendingCandidate") ?: org.json.JSONObject.NULL)
                put("mappingRequest", it.opt("mappingRequest") ?: org.json.JSONObject.NULL)
            }) }
            .onFailure { invoke.reject(it.message ?: "Could not read the bank app mappings") }
    }

    @Command
    fun beginBankAppMapping(invoke: Invoke) {
        val args = invoke.parseArgs(BankAppMappingArgs::class.java)
        if (!isScreenReaderEnabled()) {
            invoke.resolve(JSObject().put("ok", false).put("permissionRequired", true))
            return
        }
        val ok = runCatching {
            BankAppMappingStore.begin(
                activity,
                args.profileId.orEmpty(),
                args.profileName.orEmpty(),
                args.isCredit,
                args.supportsBankDetails
            )
        }.getOrDefault(false)
        invoke.resolve(JSObject().put("ok", ok).put("permissionRequired", false))
    }

    @Command
    fun confirmBankAppMapping(invoke: Invoke) {
        val args = invoke.parseArgs(BankAppMappingProfileArgs::class.java)
        val ok = runCatching { BankAppMappingStore.confirm(activity, args.profileId.orEmpty()) }.getOrDefault(false)
        invoke.resolve(JSObject().put("ok", ok))
    }

    @Command
    fun cancelBankAppMapping(invoke: Invoke) {
        val args = invoke.parseArgs(BankAppMappingProfileArgs::class.java)
        val ok = runCatching { BankAppMappingStore.cancel(activity, args.profileId.orEmpty()) }.getOrDefault(false)
        invoke.resolve(JSObject().put("ok", ok))
    }

    @Command
    fun removeBankAppMapping(invoke: Invoke) {
        val args = invoke.parseArgs(BankAppMappingProfileArgs::class.java)
        val ok = runCatching { BankAppMappingStore.remove(activity, args.profileId.orEmpty()) }.getOrDefault(false)
        invoke.resolve(JSObject().put("ok", ok))
    }

    @Command
    fun renameBankAppMapping(invoke: Invoke) {
        val args = invoke.parseArgs(BankAppMappingArgs::class.java)
        val ok = runCatching {
            BankAppMappingStore.rename(activity, args.profileId.orEmpty(), args.profileName.orEmpty())
        }.getOrDefault(false)
        invoke.resolve(JSObject().put("ok", ok))
    }

    @Command
    fun getSecureBankVault(invoke: Invoke) {
        runCatching { SecureBankVault.read(activity) }
            .onSuccess { invoke.resolve(JSObject().put("value", it)) }
            .onFailure { invoke.reject(it.message ?: "Could not open the encrypted bank vault") }
    }

    @Command
    fun saveSecureBankVault(invoke: Invoke) {
        val args = invoke.parseArgs(SaveSecureBankVaultArgs::class.java)
        val value = args.value
        if (value.isNullOrBlank()) {
            invoke.resolve(JSObject().put("ok", false))
            return
        }
        runCatching { SecureBankVault.write(activity, value) }
            .onSuccess { invoke.resolve(JSObject().put("ok", true)) }
            .onFailure { invoke.reject(it.message ?: "Could not save the encrypted bank vault") }
    }

    @Command
    fun readClipboardText(invoke: Invoke) {
        val text = runCatching {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.text
                ?.toString()
                ?.take(MAX_CLIPBOARD_TEXT_CHARS)
                .orEmpty()
        }.getOrDefault("")
        invoke.resolve(JSObject().put("text", text))
    }

    @Command
    fun dismiss(invoke: Invoke) {
        val args = invoke.parseArgs(DismissNotificationArgs::class.java)
        val id = args.id
        if (id.isNullOrBlank()) {
            invoke.resolve(JSObject().put("ok", false))
            return
        }
        BluNotificationStore.dismiss(activity, id)
        invoke.resolve(JSObject().put("ok", true))
    }

    companion object {
        private const val EXPENSE_NOTIFICATION_PERMISSION_REQUEST = 4826
        private const val MAX_CLIPBOARD_TEXT_CHARS = 8192
    }
}
