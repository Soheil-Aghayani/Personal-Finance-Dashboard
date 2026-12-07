package ir.soheilaghayani.blunotifications

import android.app.Activity
import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.ComponentName
import android.content.Intent
import android.hardware.biometrics.BiometricPrompt as PlatformBiometricPrompt
import android.hardware.fingerprint.FingerprintManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Telephony
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin
import javax.crypto.Cipher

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
class ShareTextArgs {
    var title: String? = null
    var text: String? = null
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

@InvokeArg
class CardCodeArgs {
    var cardId: String? = null
    var code: String? = null
}

@InvokeArg
class CardCodeStatusArgs {
    var cardIds: ArrayList<String>? = null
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
        val bankSmsNotificationsEnabled = BankSmsNotificationPreferences.isEnabled(activity)
        val response = JSObject().apply {
            put("supported", true)
            put("enabled", enabledListeners.split(':').contains(service))
            put("expenseAlertsEnabled", hasExpenseNotificationPermission())
            put("screenReaderEnabled", isScreenReaderEnabled())
            put("bankSmsNotificationsEnabled", bankSmsNotificationsEnabled)
            if (bankSmsNotificationsEnabled) {
                val defaultSmsPackage = Telephony.Sms.getDefaultSmsPackage(activity).orEmpty()
                if (defaultSmsPackage.isNotBlank()) put("defaultSmsNotificationPackage", defaultSmsPackage)
            }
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
        runCatching {
            val intent = activity.intent
            val notificationId = intent.getStringExtra(ExpenseFollowUpActions.EXTRA_NOTIFICATION_ID).orEmpty()
            val choice = intent.getStringExtra(ExpenseFollowUpActions.EXTRA_CHOICE).orEmpty()
            if (notificationId.isNotBlank() && choice.isNotBlank()) {
                BluNotificationStore.setExpenseFollowUpChoice(activity, notificationId, choice)
                intent.removeExtra(ExpenseFollowUpActions.EXTRA_NOTIFICATION_ID)
                intent.removeExtra(ExpenseFollowUpActions.EXTRA_CHOICE)
            }
            BluNotificationStore.read(activity)
        }
            .onSuccess { invoke.resolve(JSObject().put("items", it)) }
            .onFailure { invoke.reject("Could not securely read the local notification queue") }
    }

    @Command
    fun getBalanceSnapshots(invoke: Invoke) {
        runCatching { ScreenBalanceStore.read(activity) }
            .onSuccess { invoke.resolve(JSObject().put("items", it)) }
            .onFailure { invoke.reject("Could not securely read the local balance cache") }
    }

    @Command
    fun dismissBalanceSnapshot(invoke: Invoke) {
        val args = invoke.parseArgs(DismissBalanceSnapshotArgs::class.java)
        val sourceId = args.sourceId
        if (sourceId.isNullOrBlank()) {
            invoke.resolve(JSObject().put("ok", false))
            return
        }
        runCatching { ScreenBalanceStore.dismiss(activity, sourceId) }
            .onSuccess { invoke.resolve(JSObject().put("ok", true)) }
            .onFailure { invoke.reject("Could not securely update the local balance cache") }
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
    fun shareText(invoke: Invoke) {
        val args = invoke.parseArgs(ShareTextArgs::class.java)
        val text = args.text?.trim()?.take(4_000).orEmpty()
        if (text.isBlank()) {
            invoke.resolve(JSObject().put("ok", false))
            return
        }

        val title = args.title?.trim()?.take(80)?.ifBlank { null } ?: "اشتراک‌گذاری اطلاعات حساب"
        activity.runOnUiThread {
            runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    putExtra(Intent.EXTRA_TITLE, title)
                }
                activity.startActivity(Intent.createChooser(sendIntent, title))
            }.onSuccess {
                invoke.resolve(JSObject().put("ok", true))
            }.onFailure {
                invoke.reject("Could not open Android share sheet")
            }
        }
    }

    @Command
    fun getCardCodeStatus(invoke: Invoke) {
        val args = invoke.parseArgs(CardCodeStatusArgs::class.java)
        val available = canAuthenticateCardCode()
        val savedIds = org.json.JSONArray()
        args.cardIds.orEmpty().asSequence().distinct().take(200).forEach { cardId ->
            if (runCatching { CardVerificationCodeVault.hasCode(activity, cardId) }.getOrDefault(false)) {
                savedIds.put(cardId)
            }
        }
        invoke.resolve(JSObject().put("available", available).put("savedCardIds", savedIds))
    }

    @Command
    fun saveCardCvv2(invoke: Invoke) {
        val args = invoke.parseArgs(CardCodeArgs::class.java)
        val cardId = args.cardId?.take(100).orEmpty()
        val code = CardVerificationCodeVault.normalizeCode(args.code.orEmpty())
        if (code == null) {
            invoke.resolve(JSObject().put("ok", false).put("reason", "invalid_code"))
            return
        }
        if (!canAuthenticateCardCode()) {
            invoke.resolve(JSObject().put("ok", false).put("reason", "biometric_unavailable"))
            return
        }
        val cipher = runCatching { CardVerificationCodeVault.prepareEncryption(cardId) }
            .getOrElse {
                invoke.resolve(JSObject().put("ok", false).put("reason", "vault_unavailable"))
                return
            }
        authenticateCardCode(invoke, "ذخیره‌ی CVV2", cipher, onAuthenticated = { authenticatedCipher ->
            val saved = runCatching {
                CardVerificationCodeVault.save(activity, cardId, authenticatedCipher, code)
            }.isSuccess
            invoke.resolve(JSObject().put("ok", saved).put("reason", if (saved) "" else "save_failed"))
        })
    }

    @Command
    fun copyCardCvv2(invoke: Invoke) {
        val args = invoke.parseArgs(CardCodeArgs::class.java)
        val cardId = args.cardId?.take(100).orEmpty()
        if (!canAuthenticateCardCode()) {
            invoke.resolve(JSObject().put("ok", false).put("reason", "biometric_unavailable"))
            return
        }
        val operation = runCatching { CardVerificationCodeVault.prepareDecryption(activity, cardId) }
            .getOrElse {
                invoke.resolve(JSObject().put("ok", false).put("reason", "code_unavailable"))
                return
            }
        authenticateCardCode(
            invoke,
            "کپی CVV2",
            operation.cipher,
            onAuthenticated = {
                val copied = runCatching { CardVerificationCodeVault.copyToClipboard(activity, operation) }.isSuccess
                operation.close()
                invoke.resolve(JSObject().put("ok", copied).put("reason", if (copied) "" else "copy_failed"))
            },
            onFailure = { operation.close() }
        )
    }

    @Command
    fun deleteCardCvv2(invoke: Invoke) {
        val args = invoke.parseArgs(CardCodeArgs::class.java)
        val cardId = args.cardId?.take(100).orEmpty()
        val deleted = runCatching { CardVerificationCodeVault.delete(activity, cardId) }.getOrDefault(false)
        invoke.resolve(JSObject().put("ok", deleted))
    }

    private fun canAuthenticateCardCode(): Boolean =
        CardVerificationCodeVault.canAuthenticate(activity)

    private fun authenticateCardCode(
        invoke: Invoke,
        title: String,
        cipher: Cipher,
        onAuthenticated: (Cipher) -> Unit,
        onFailure: () -> Unit = {}
    ) {
        if (!canAuthenticateCardCode()) {
            onFailure()
            invoke.resolve(JSObject().put("ok", false).put("reason", "biometric_unavailable"))
            return
        }

        activity.runOnUiThread {
            val cancellation = CancellationSignal()
            var completed = false
            fun finishSuccess(authenticatedCipher: Cipher?) {
                if (completed) return
                completed = true
                if (authenticatedCipher == null) {
                    onFailure()
                    invoke.resolve(JSObject().put("ok", false).put("reason", "authentication_failed"))
                    return
                }
                onAuthenticated(authenticatedCipher)
            }
            fun finishError(cancelled: Boolean) {
                if (completed) return
                completed = true
                cancellation.cancel()
                onFailure()
                invoke.resolve(JSObject().put("ok", false).put("cancelled", cancelled).put("reason", "authentication_failed"))
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = PlatformBiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle("برای ادامه، اثر انگشت را تأیید کن")
                    .setNegativeButton("لغو", executor) { _, _ -> finishError(true) }
                    .build()
                runCatching {
                    prompt.authenticate(
                        PlatformBiometricPrompt.CryptoObject(cipher),
                        cancellation,
                        executor,
                        object : PlatformBiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: PlatformBiometricPrompt.AuthenticationResult) {
                                finishSuccess(result.cryptoObject?.cipher)
                            }

                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                val cancelled = errorCode == PlatformBiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                                    errorCode == PlatformBiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                finishError(cancelled)
                            }
                        }
                    )
                }.onFailure { finishError(false) }
                return@runOnUiThread
            }

            @Suppress("DEPRECATION")
            val fingerprint = activity.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager
            if (fingerprint == null || !fingerprint.isHardwareDetected || !fingerprint.hasEnrolledFingerprints()) {
                finishError(false)
                return@runOnUiThread
            }

            lateinit var dialog: AlertDialog
            dialog = AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage("برای ادامه، اثر انگشت را تأیید کن")
                .setNegativeButton("لغو") { _, _ -> finishError(true) }
                .create()
            dialog.setOnCancelListener { finishError(true) }
            dialog.setOnDismissListener {
                if (!completed) finishError(true)
            }
            dialog.show()

            runCatching {
                fingerprint.authenticate(
                    FingerprintManager.CryptoObject(cipher),
                    cancellation,
                    0,
                    object : FingerprintManager.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: FingerprintManager.AuthenticationResult) {
                            if (completed) return
                            dialog.dismiss()
                            finishSuccess(result.cryptoObject?.cipher)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            val cancelled = errorCode == FingerprintManager.FINGERPRINT_ERROR_CANCELED ||
                                errorCode == FingerprintManager.FINGERPRINT_ERROR_USER_CANCELED
                            finishError(cancelled)
                            dialog.dismiss()
                        }
                    },
                    null
                )
            }.onFailure {
                finishError(false)
                dialog.dismiss()
            }
        }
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
        runCatching { BluNotificationStore.dismiss(activity, id) }
            .onSuccess { invoke.resolve(JSObject().put("ok", true)) }
            .onFailure { invoke.reject("Could not securely update the local notification queue") }
    }

    companion object {
        private const val EXPENSE_NOTIFICATION_PERMISSION_REQUEST = 4826
        private const val MAX_CLIPBOARD_TEXT_CHARS = 8192
    }
}
