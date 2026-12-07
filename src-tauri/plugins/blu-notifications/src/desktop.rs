use serde::de::DeserializeOwned;
use std::{fs, path::PathBuf};
use tauri::{plugin::PluginApi, AppHandle, Manager, Runtime};

use crate::models::*;

pub fn init<R: Runtime, C: DeserializeOwned>(
    app: &AppHandle<R>,
    _api: PluginApi<R, C>,
) -> crate::Result<BluNotifications<R>> {
    Ok(BluNotifications(app.clone()))
}

/// Access to the blu-notifications APIs.
pub struct BluNotifications<R: Runtime>(AppHandle<R>);

impl<R: Runtime> BluNotifications<R> {
    pub fn get_status(&self) -> crate::Result<ConnectionStatus> {
        Ok(ConnectionStatus {
            supported: false,
            enabled: false,
            expense_alerts_enabled: false,
            screen_reader_enabled: false,
            bank_sms_notifications_enabled: false,
        })
    }

    pub fn set_bank_sms_notifications_enabled(
        &self,
        _enabled: bool,
    ) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn open_settings(&self) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn manage_expense_notifications(&self) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn get_pending(&self) -> crate::Result<PendingNotificationsResponse> {
        Ok(PendingNotificationsResponse::default())
    }

    pub fn open_screen_reader_settings(&self) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn get_balance_snapshots(&self) -> crate::Result<ScreenBalanceSnapshotsResponse> {
        Ok(ScreenBalanceSnapshotsResponse::default())
    }

    pub fn dismiss_balance_snapshot(&self, _source_id: String) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn get_bank_app_mappings(&self) -> crate::Result<BankAppMappingsResponse> {
        Ok(BankAppMappingsResponse::default())
    }

    pub fn begin_bank_app_mapping(
        &self,
        _profile_id: String,
        _profile_name: String,
        _is_credit: bool,
        _supports_bank_details: bool,
    ) -> crate::Result<BankAppMappingOperationResponse> {
        Ok(BankAppMappingOperationResponse {
            ok: false,
            permission_required: false,
        })
    }

    pub fn confirm_bank_app_mapping(
        &self,
        _profile_id: String,
    ) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn cancel_bank_app_mapping(&self, _profile_id: String) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn remove_bank_app_mapping(&self, _profile_id: String) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn rename_bank_app_mapping(
        &self,
        _profile_id: String,
        _profile_name: String,
    ) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn get_secure_bank_vault(&self) -> crate::Result<SecureBankVaultResponse> {
        let path = secure_bank_vault_path(&self.0)?;
        match fs::metadata(&path) {
            Ok(metadata) if metadata.len() > 129 * 1024 => {
                return Err(crate::Error::Vault(
                    "Encrypted bank vault exceeds the local size limit".into(),
                ))
            }
            Ok(_) => {}
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
                return Ok(SecureBankVaultResponse { value: "{}".into() })
            }
            Err(error) => {
                return Err(crate::Error::Vault(format!(
                    "Could not inspect the encrypted bank vault: {error}"
                )))
            }
        }
        let encrypted = match fs::read(&path) {
            Ok(bytes) => bytes,
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
                return Ok(SecureBankVaultResponse { value: "{}".into() })
            }
            Err(error) => {
                return Err(crate::Error::Vault(format!(
                    "Could not read the encrypted bank vault: {error}"
                )))
            }
        };
        if encrypted.len() > 129 * 1024 {
            return Err(crate::Error::Vault(
                "Encrypted bank vault exceeds the local size limit".into(),
            ));
        }
        let mut plaintext = platform_crypto::unprotect(&encrypted)?;
        let result = (|| -> crate::Result<(String, bool)> {
            let value = std::str::from_utf8(&plaintext).map_err(|error| {
                crate::Error::Vault(format!(
                    "The encrypted bank vault is not valid UTF-8: {error}"
                ))
            })?;
            sanitize_vault_json(value)
        })();
        plaintext.fill(0);
        let (value, removed_sensitive_data) = result?;
        if removed_sensitive_data {
            self.save_secure_bank_vault(value.clone())?;
        }
        Ok(SecureBankVaultResponse { value })
    }

    pub fn save_secure_bank_vault(&self, value: String) -> crate::Result<OperationResponse> {
        let (sanitized, _) = sanitize_vault_json(&value)?;
        let mut plaintext = sanitized.into_bytes();
        let encrypted_result = platform_crypto::protect(&plaintext);
        plaintext.fill(0);
        let encrypted = encrypted_result?;
        let path = secure_bank_vault_path(&self.0)?;
        let temporary_path = path.with_extension("dpapi.tmp");
        fs::write(&temporary_path, encrypted).map_err(|error| {
            crate::Error::Vault(format!("Could not write the encrypted bank vault: {error}"))
        })?;
        platform_crypto::replace_file(&temporary_path, &path)?;
        Ok(OperationResponse { ok: true })
    }

    pub fn read_clipboard_text(&self) -> crate::Result<ClipboardTextResponse> {
        Ok(ClipboardTextResponse::default())
    }

    pub fn share_text(&self, _title: String, _text: String) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }

    pub fn dismiss(&self, _id: String) -> crate::Result<OperationResponse> {
        Ok(OperationResponse { ok: false })
    }
}

fn sanitize_vault_json(value: &str) -> crate::Result<(String, bool)> {
    if value.len() > 128 * 1024 {
        return Err(crate::Error::Vault(
            "The bank vault exceeds the local size limit".into(),
        ));
    }
    let mut parsed: serde_json::Value = serde_json::from_str(value).map_err(|error| {
        crate::Error::Vault(format!("The bank vault is not valid JSON: {error}"))
    })?;
    if !parsed.is_object() {
        return Err(crate::Error::Vault(
            "The bank vault must be a JSON object".into(),
        ));
    }
    let removed_sensitive_data = strip_sensitive_card_values(&mut parsed);
    let sanitized = serde_json::to_string(&parsed).map_err(|error| {
        crate::Error::Vault(format!("The bank vault could not be sanitized: {error}"))
    })?;
    Ok((sanitized, removed_sensitive_data))
}

fn strip_sensitive_card_values(value: &mut serde_json::Value) -> bool {
    match value {
        serde_json::Value::Object(object) => {
            let sensitive_keys = object
                .keys()
                .filter(|key| is_sensitive_card_value_key(key))
                .cloned()
                .collect::<Vec<_>>();
            let mut removed = !sensitive_keys.is_empty();
            for key in sensitive_keys {
                object.remove(&key);
            }
            for child in object.values_mut() {
                if strip_sensitive_card_values(child) {
                    removed = true;
                }
            }
            removed
        }
        serde_json::Value::Array(items) => {
            let mut removed = false;
            for child in items {
                if strip_sensitive_card_values(child) {
                    removed = true;
                }
            }
            removed
        }
        _ => false,
    }
}

fn is_sensitive_card_value_key(key: &str) -> bool {
    let normalized = key
        .chars()
        .filter_map(|character| match character {
            '۰'..='۹' => char::from_u32('0' as u32 + character as u32 - '۰' as u32),
            '٠'..='٩' => char::from_u32('0' as u32 + character as u32 - '٠' as u32),
            'a'..='z' | '0'..='9' => Some(character),
            'A'..='Z' => Some(character.to_ascii_lowercase()),
            _ => None,
        })
        .collect::<String>();
    matches!(
        normalized.as_str(),
        "cvv"
            | "cvv2"
            | "cvc"
            | "cvc2"
            | "csc"
            | "cid"
            | "cav2"
            | "cardverificationcode"
            | "cardverificationvalue"
            | "cardverificationnumber"
            | "cardsecuritycode"
            | "cardsecurityvalue"
            | "securitycode"
            | "securitynumber"
    )
}

fn secure_bank_vault_path<R: Runtime>(app: &AppHandle<R>) -> crate::Result<PathBuf> {
    let directory = app.path().app_data_dir().map_err(|error| {
        crate::Error::Vault(format!("Could not find app data directory: {error}"))
    })?;
    fs::create_dir_all(&directory).map_err(|error| {
        crate::Error::Vault(format!("Could not create app data directory: {error}"))
    })?;
    Ok(directory.join("bank-vault.dpapi"))
}

#[cfg(test)]
mod tests {
    use super::sanitize_vault_json;
    use serde_json::Value;

    #[test]
    fn removes_sensitive_card_values_and_preserves_bank_details() {
        let (sanitized, removed) = sanitize_vault_json(
            r#"{"accounts":{"parsian":{"iban":"IR820540102680020817909002","accountNumber":"123456"}},"cards":[{"cardNumber":"4111111111111111","expiry":"09/28","cvv2":"123","cvv۲":"321","cardVerificationValue":"987"}],"pendingImports":[{"fields":{"cvc_2":"456","cardVerificationCode":"789"}}]}"#,
        )
        .expect("vault JSON should be valid");
        let parsed: Value =
            serde_json::from_str(&sanitized).expect("sanitized vault should be valid");

        assert!(removed);
        assert_eq!(
            parsed["accounts"]["parsian"]["iban"],
            "IR820540102680020817909002"
        );
        assert_eq!(parsed["cards"][0]["cardNumber"], "4111111111111111");
        assert_eq!(parsed["cards"][0]["expiry"], "09/28");
        assert!(parsed["cards"][0].get("cvv2").is_none());
        assert!(parsed["cards"][0].get("cvv۲").is_none());
        assert!(parsed["cards"][0].get("cardVerificationValue").is_none());
        assert!(parsed["pendingImports"][0]["fields"].get("cvc_2").is_none());
        assert!(parsed["pendingImports"][0]["fields"]
            .get("cardVerificationCode")
            .is_none());
    }

    #[test]
    fn rejects_non_object_vaults() {
        assert!(sanitize_vault_json("[]").is_err());
    }
}

#[cfg(windows)]
mod platform_crypto {
    use std::{ffi::c_void, io, path::Path, slice};

    const CRYPTPROTECT_UI_FORBIDDEN: u32 = 0x1;
    const MOVEFILE_REPLACE_EXISTING: u32 = 0x1;
    const MOVEFILE_WRITE_THROUGH: u32 = 0x8;

    #[repr(C)]
    struct DataBlob {
        cb_data: u32,
        pb_data: *mut u8,
    }

    #[link(name = "Crypt32")]
    extern "system" {
        fn CryptProtectData(
            data_in: *const DataBlob,
            description: *const u16,
            optional_entropy: *const DataBlob,
            reserved: *mut c_void,
            prompt_struct: *const c_void,
            flags: u32,
            data_out: *mut DataBlob,
        ) -> i32;
        fn CryptUnprotectData(
            data_in: *const DataBlob,
            description_out: *mut *mut u16,
            optional_entropy: *const DataBlob,
            reserved: *mut c_void,
            prompt_struct: *const c_void,
            flags: u32,
            data_out: *mut DataBlob,
        ) -> i32;
    }

    #[link(name = "Kernel32")]
    extern "system" {
        fn LocalFree(memory: *mut c_void) -> *mut c_void;
        fn MoveFileExW(existing: *const u16, replacement: *const u16, flags: u32) -> i32;
    }

    pub fn protect(plaintext: &[u8]) -> crate::Result<Vec<u8>> {
        let input = DataBlob {
            cb_data: u32::try_from(plaintext.len())
                .map_err(|_| crate::Error::Vault("Bank vault is too large".into()))?,
            pb_data: plaintext.as_ptr() as *mut u8,
        };
        let mut output = DataBlob {
            cb_data: 0,
            pb_data: std::ptr::null_mut(),
        };
        let description: Vec<u16> = "Personal Finance bank vault\0".encode_utf16().collect();
        let ok = unsafe {
            CryptProtectData(
                &input,
                description.as_ptr(),
                std::ptr::null(),
                std::ptr::null_mut(),
                std::ptr::null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut output,
            )
        };
        if ok == 0 {
            return Err(crate::Error::Vault(format!(
                "Windows could not encrypt the bank vault: {}",
                io::Error::last_os_error()
            )));
        }
        let encrypted =
            unsafe { slice::from_raw_parts(output.pb_data, output.cb_data as usize).to_vec() };
        unsafe {
            std::ptr::write_bytes(output.pb_data, 0, output.cb_data as usize);
        }
        unsafe {
            LocalFree(output.pb_data.cast());
        }
        Ok(encrypted)
    }

    pub fn unprotect(encrypted: &[u8]) -> crate::Result<Vec<u8>> {
        let input = DataBlob {
            cb_data: u32::try_from(encrypted.len())
                .map_err(|_| crate::Error::Vault("Encrypted bank vault is too large".into()))?,
            pb_data: encrypted.as_ptr() as *mut u8,
        };
        let mut output = DataBlob {
            cb_data: 0,
            pb_data: std::ptr::null_mut(),
        };
        let ok = unsafe {
            CryptUnprotectData(
                &input,
                std::ptr::null_mut(),
                std::ptr::null(),
                std::ptr::null_mut(),
                std::ptr::null(),
                CRYPTPROTECT_UI_FORBIDDEN,
                &mut output,
            )
        };
        if ok == 0 {
            return Err(crate::Error::Vault(format!(
                "Windows could not decrypt the bank vault: {}",
                io::Error::last_os_error()
            )));
        }
        let plaintext =
            unsafe { slice::from_raw_parts(output.pb_data, output.cb_data as usize).to_vec() };
        unsafe {
            std::ptr::write_bytes(output.pb_data, 0, output.cb_data as usize);
        }
        unsafe {
            LocalFree(output.pb_data.cast());
        }
        Ok(plaintext)
    }

    pub fn replace_file(source: &Path, destination: &Path) -> crate::Result<()> {
        use std::os::windows::ffi::OsStrExt;
        let source_wide: Vec<u16> = source.as_os_str().encode_wide().chain(Some(0)).collect();
        let destination_wide: Vec<u16> = destination
            .as_os_str()
            .encode_wide()
            .chain(Some(0))
            .collect();
        let ok = unsafe {
            MoveFileExW(
                source_wide.as_ptr(),
                destination_wide.as_ptr(),
                MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH,
            )
        };
        if ok == 0 {
            return Err(crate::Error::Vault(format!(
                "Could not replace the encrypted bank vault: {}",
                io::Error::last_os_error()
            )));
        }
        Ok(())
    }
}

#[cfg(not(windows))]
mod platform_crypto {
    use std::path::Path;

    pub fn protect(_plaintext: &[u8]) -> crate::Result<Vec<u8>> {
        Err(crate::Error::Vault(
            "Secure bank vault is supported only in the Android and Windows apps".into(),
        ))
    }

    pub fn unprotect(_encrypted: &[u8]) -> crate::Result<Vec<u8>> {
        Err(crate::Error::Vault(
            "Secure bank vault is supported only in the Android and Windows apps".into(),
        ))
    }

    pub fn replace_file(_source: &Path, _destination: &Path) -> crate::Result<()> {
        Err(crate::Error::Vault(
            "Secure bank vault is supported only in the Android and Windows apps".into(),
        ))
    }
}
