use tauri::{
    plugin::{Builder, TauriPlugin},
    Manager, Runtime,
};

pub use models::*;

#[cfg(desktop)]
mod desktop;
#[cfg(mobile)]
mod mobile;

mod commands;
mod error;
mod models;

pub use error::{Error, Result};

#[cfg(desktop)]
use desktop::BluNotifications;
#[cfg(mobile)]
use mobile::BluNotifications;

/// Extensions to [`tauri::App`], [`tauri::AppHandle`] and [`tauri::Window`] to access the blu-notifications APIs.
pub trait BluNotificationsExt<R: Runtime> {
    fn blu_notifications(&self) -> &BluNotifications<R>;
}

impl<R: Runtime, T: Manager<R>> crate::BluNotificationsExt<R> for T {
    fn blu_notifications(&self) -> &BluNotifications<R> {
        self.state::<BluNotifications<R>>().inner()
    }
}

/// Initializes the plugin.
pub fn init<R: Runtime>() -> TauriPlugin<R> {
    Builder::new("blu-notifications")
        .invoke_handler(tauri::generate_handler![
            commands::get_status,
            commands::open_settings,
            commands::manage_expense_notifications,
            commands::get_pending,
            commands::dismiss,
            commands::open_screen_reader_settings,
            commands::get_balance_snapshots,
            commands::dismiss_balance_snapshot,
            commands::get_bank_app_mappings,
            commands::begin_bank_app_mapping,
            commands::confirm_bank_app_mapping,
            commands::cancel_bank_app_mapping,
            commands::remove_bank_app_mapping,
            commands::rename_bank_app_mapping,
            commands::get_secure_bank_vault,
            commands::save_secure_bank_vault,
            commands::read_clipboard_text,
            commands::share_text
        ])
        .setup(|app, api| {
            #[cfg(mobile)]
            let blu_notifications = mobile::init(app, api)?;
            #[cfg(desktop)]
            let blu_notifications = desktop::init(app, api)?;
            app.manage(blu_notifications);
            Ok(())
        })
        .build()
}
