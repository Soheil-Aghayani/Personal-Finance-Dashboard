use serde::de::DeserializeOwned;
use tauri::{
    plugin::{PluginApi, PluginHandle},
    AppHandle, Runtime,
};

use crate::models::*;

#[cfg(target_os = "ios")]
tauri::ios_plugin_binding!(init_plugin_blu_notifications);

// initializes the Kotlin or Swift plugin classes
pub fn init<R: Runtime, C: DeserializeOwned>(
    _app: &AppHandle<R>,
    api: PluginApi<R, C>,
) -> crate::Result<BluNotifications<R>> {
    #[cfg(target_os = "android")]
    let handle = api.register_android_plugin(
        "ir.soheilaghayani.blunotifications",
        "BluNotificationsPlugin",
    )?;
    #[cfg(target_os = "ios")]
    let handle = api.register_ios_plugin(init_plugin_blu_notifications)?;
    Ok(BluNotifications(handle))
}

/// Access to the blu-notifications APIs.
pub struct BluNotifications<R: Runtime>(PluginHandle<R>);

impl<R: Runtime> BluNotifications<R> {
    pub fn get_status(&self) -> crate::Result<ConnectionStatus> {
        self.0
            .run_mobile_plugin("getStatus", ())
            .map_err(Into::into)
    }

    pub fn set_bank_sms_notifications_enabled(
        &self,
        enabled: bool,
    ) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin(
                "setBankSmsNotificationsEnabled",
                SetBankSmsNotificationsEnabledRequest { enabled },
            )
            .map_err(Into::into)
    }

    pub fn open_settings(&self) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin("openSettings", ())
            .map_err(Into::into)
    }

    pub fn manage_expense_notifications(&self) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin("manageExpenseNotifications", ())
            .map_err(Into::into)
    }

    pub fn get_pending(&self) -> crate::Result<PendingNotificationsResponse> {
        self.0
            .run_mobile_plugin("getPending", ())
            .map_err(Into::into)
    }

    pub fn open_screen_reader_settings(&self) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin("openScreenReaderSettings", ())
            .map_err(Into::into)
    }

    pub fn get_balance_snapshots(&self) -> crate::Result<ScreenBalanceSnapshotsResponse> {
        self.0
            .run_mobile_plugin("getBalanceSnapshots", ())
            .map_err(Into::into)
    }

    pub fn dismiss_balance_snapshot(&self, source_id: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin(
                "dismissBalanceSnapshot",
                DismissBalanceSnapshotRequest { source_id },
            )
            .map_err(Into::into)
    }

    pub fn get_bank_app_mappings(&self) -> crate::Result<BankAppMappingsResponse> {
        self.0
            .run_mobile_plugin("getBankAppMappings", ())
            .map_err(Into::into)
    }

    pub fn begin_bank_app_mapping(
        &self,
        profile_id: String,
        profile_name: String,
        is_credit: bool,
        supports_bank_details: bool,
    ) -> crate::Result<BankAppMappingOperationResponse> {
        self.0
            .run_mobile_plugin(
                "beginBankAppMapping",
                BeginBankAppMappingRequest {
                    profile_id,
                    profile_name,
                    is_credit,
                    supports_bank_details,
                },
            )
            .map_err(Into::into)
    }

    pub fn confirm_bank_app_mapping(&self, profile_id: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin(
                "confirmBankAppMapping",
                BankAppMappingProfileRequest { profile_id },
            )
            .map_err(Into::into)
    }

    pub fn cancel_bank_app_mapping(&self, profile_id: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin(
                "cancelBankAppMapping",
                BankAppMappingProfileRequest { profile_id },
            )
            .map_err(Into::into)
    }

    pub fn remove_bank_app_mapping(&self, profile_id: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin(
                "removeBankAppMapping",
                BankAppMappingProfileRequest { profile_id },
            )
            .map_err(Into::into)
    }

    pub fn rename_bank_app_mapping(
        &self,
        profile_id: String,
        profile_name: String,
    ) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin(
                "renameBankAppMapping",
                BeginBankAppMappingRequest {
                    profile_id,
                    profile_name,
                    is_credit: false,
                    supports_bank_details: false,
                },
            )
            .map_err(Into::into)
    }

    pub fn get_secure_bank_vault(&self) -> crate::Result<SecureBankVaultResponse> {
        self.0
            .run_mobile_plugin("getSecureBankVault", ())
            .map_err(Into::into)
    }

    pub fn save_secure_bank_vault(&self, value: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin("saveSecureBankVault", SaveSecureBankVaultRequest { value })
            .map_err(Into::into)
    }

    pub fn read_clipboard_text(&self) -> crate::Result<ClipboardTextResponse> {
        self.0
            .run_mobile_plugin("readClipboardText", ())
            .map_err(Into::into)
    }

    pub fn share_text(&self, title: String, text: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin("shareText", ShareTextRequest { title, text })
            .map_err(Into::into)
    }

    pub fn dismiss(&self, id: String) -> crate::Result<OperationResponse> {
        self.0
            .run_mobile_plugin("dismiss", DismissNotificationRequest { id })
            .map_err(Into::into)
    }
}
