use tauri::{command, AppHandle, Runtime};

use crate::models::*;
use crate::BluNotificationsExt;
use crate::Result;

#[command]
pub(crate) async fn get_status<R: Runtime>(app: AppHandle<R>) -> Result<ConnectionStatus> {
    app.blu_notifications().get_status()
}

#[command]
pub(crate) async fn open_settings<R: Runtime>(app: AppHandle<R>) -> Result<OperationResponse> {
    app.blu_notifications().open_settings()
}

#[command]
pub(crate) async fn manage_expense_notifications<R: Runtime>(
    app: AppHandle<R>,
) -> Result<OperationResponse> {
    app.blu_notifications().manage_expense_notifications()
}

#[command]
pub(crate) async fn get_pending<R: Runtime>(
    app: AppHandle<R>,
) -> Result<PendingNotificationsResponse> {
    app.blu_notifications().get_pending()
}

#[command]
pub(crate) async fn open_screen_reader_settings<R: Runtime>(
    app: AppHandle<R>,
) -> Result<OperationResponse> {
    app.blu_notifications().open_screen_reader_settings()
}

#[command]
pub(crate) async fn get_balance_snapshots<R: Runtime>(
    app: AppHandle<R>,
) -> Result<ScreenBalanceSnapshotsResponse> {
    app.blu_notifications().get_balance_snapshots()
}

#[command]
pub(crate) async fn dismiss_balance_snapshot<R: Runtime>(
    app: AppHandle<R>,
    source_id: String,
) -> Result<OperationResponse> {
    app.blu_notifications().dismiss_balance_snapshot(source_id)
}

#[command]
pub(crate) async fn get_bank_app_mappings<R: Runtime>(
    app: AppHandle<R>,
) -> Result<BankAppMappingsResponse> {
    app.blu_notifications().get_bank_app_mappings()
}

#[command]
pub(crate) async fn begin_bank_app_mapping<R: Runtime>(
    app: AppHandle<R>,
    profile_id: String,
    profile_name: String,
    is_credit: bool,
    supports_bank_details: bool,
) -> Result<BankAppMappingOperationResponse> {
    app.blu_notifications().begin_bank_app_mapping(
        profile_id,
        profile_name,
        is_credit,
        supports_bank_details,
    )
}

#[command]
pub(crate) async fn confirm_bank_app_mapping<R: Runtime>(
    app: AppHandle<R>,
    profile_id: String,
) -> Result<OperationResponse> {
    app.blu_notifications().confirm_bank_app_mapping(profile_id)
}

#[command]
pub(crate) async fn cancel_bank_app_mapping<R: Runtime>(
    app: AppHandle<R>,
    profile_id: String,
) -> Result<OperationResponse> {
    app.blu_notifications().cancel_bank_app_mapping(profile_id)
}

#[command]
pub(crate) async fn remove_bank_app_mapping<R: Runtime>(
    app: AppHandle<R>,
    profile_id: String,
) -> Result<OperationResponse> {
    app.blu_notifications().remove_bank_app_mapping(profile_id)
}

#[command]
pub(crate) async fn rename_bank_app_mapping<R: Runtime>(
    app: AppHandle<R>,
    profile_id: String,
    profile_name: String,
) -> Result<OperationResponse> {
    app.blu_notifications()
        .rename_bank_app_mapping(profile_id, profile_name)
}

#[command]
pub(crate) async fn get_secure_bank_vault<R: Runtime>(
    app: AppHandle<R>,
) -> Result<SecureBankVaultResponse> {
    app.blu_notifications().get_secure_bank_vault()
}

#[command]
pub(crate) async fn save_secure_bank_vault<R: Runtime>(
    app: AppHandle<R>,
    value: String,
) -> Result<OperationResponse> {
    app.blu_notifications().save_secure_bank_vault(value)
}

#[command]
pub(crate) async fn read_clipboard_text<R: Runtime>(
    app: AppHandle<R>,
) -> Result<ClipboardTextResponse> {
    app.blu_notifications().read_clipboard_text()
}

#[command]
pub(crate) async fn share_text<R: Runtime>(
    app: AppHandle<R>,
    title: String,
    text: String,
) -> Result<OperationResponse> {
    app.blu_notifications().share_text(title, text)
}

#[command]
pub(crate) async fn dismiss<R: Runtime>(
    app: AppHandle<R>,
    id: String,
) -> Result<OperationResponse> {
    app.blu_notifications().dismiss(id)
}
