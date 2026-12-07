const COMMANDS: &[&str] = &[
    "get_status",
    "set_bank_sms_notifications_enabled",
    "open_settings",
    "manage_expense_notifications",
    "get_pending",
    "dismiss",
    "open_screen_reader_settings",
    "get_balance_snapshots",
    "dismiss_balance_snapshot",
    "get_bank_app_mappings",
    "begin_bank_app_mapping",
    "confirm_bank_app_mapping",
    "cancel_bank_app_mapping",
    "remove_bank_app_mapping",
    "rename_bank_app_mapping",
    "get_secure_bank_vault",
    "save_secure_bank_vault",
    "read_clipboard_text",
    "share_text",
];

fn main() {
    tauri_plugin::Builder::new(COMMANDS)
        .android_path("android")
        .build();
}
