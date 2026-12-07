use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ConnectionStatus {
    pub supported: bool,
    pub enabled: bool,
    #[serde(default)]
    pub expense_alerts_enabled: bool,
    #[serde(default)]
    pub screen_reader_enabled: bool,
    #[serde(default)]
    pub bank_sms_notifications_enabled: bool,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BankNotification {
    pub id: String,
    pub title: String,
    pub text: String,
    pub posted_at: i64,
    #[serde(default)]
    pub source_id: String,
    #[serde(default)]
    pub source_name: String,
    #[serde(default)]
    pub source_package: String,
    #[serde(default)]
    pub follow_up_choice: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PendingNotificationsResponse {
    pub items: Vec<BankNotification>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScreenBalanceSnapshot {
    pub id: String,
    pub source_id: String,
    pub source_name: String,
    pub amount: String,
    pub unit: String,
    pub detected_at: i64,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScreenBalanceSnapshotsResponse {
    pub items: Vec<ScreenBalanceSnapshot>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BankAppMapping {
    pub profile_id: String,
    pub profile_name: String,
    pub package_name: String,
    pub app_name: String,
    #[serde(default)]
    pub is_credit: bool,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BankAppMappingRequestState {
    pub profile_id: String,
    pub profile_name: String,
    pub expires_at: i64,
    #[serde(default)]
    pub is_credit: bool,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BankAppMappingsResponse {
    #[serde(default)]
    pub mappings: Vec<BankAppMapping>,
    pub pending_candidate: Option<BankAppMapping>,
    pub mapping_request: Option<BankAppMappingRequestState>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BeginBankAppMappingRequest {
    pub profile_id: String,
    pub profile_name: String,
    pub is_credit: bool,
    pub supports_bank_details: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BankAppMappingProfileRequest {
    pub profile_id: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BankAppMappingOperationResponse {
    pub ok: bool,
    #[serde(default)]
    pub permission_required: bool,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OperationResponse {
    pub ok: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SetBankSmsNotificationsEnabledRequest {
    pub enabled: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DismissNotificationRequest {
    pub id: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DismissBalanceSnapshotRequest {
    pub source_id: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SaveSecureBankVaultRequest {
    pub value: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ShareTextRequest {
    pub title: String,
    pub text: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SecureBankVaultResponse {
    pub value: String,
}

#[derive(Debug, Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ClipboardTextResponse {
    pub text: String,
}
