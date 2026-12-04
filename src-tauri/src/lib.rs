use serde_json::{json, Value};
use std::{fs, path::PathBuf, time::Duration};
use tauri::{AppHandle, Manager};

fn state_path(app: &AppHandle) -> Result<PathBuf, String> {
    let directory = app
        .path()
        .app_data_dir()
        .map_err(|error| format!("Could not find app data directory: {error}"))?;
    fs::create_dir_all(&directory)
        .map_err(|error| format!("Could not create app data directory: {error}"))?;
    Ok(directory.join("state.json"))
}

#[tauri::command]
fn load_app_state(app: AppHandle) -> Result<Value, String> {
    let path = state_path(&app)?;
    match fs::read_to_string(path) {
        Ok(contents) => serde_json::from_str(&contents)
            .map_err(|error| format!("Could not read saved app state: {error}")),
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
            Ok(json!({ "settings": {}, "transactions": [] }))
        }
        Err(error) => Err(format!("Could not open saved app state: {error}")),
    }
}

#[tauri::command]
fn save_app_state(app: AppHandle, state: Value) -> Result<(), String> {
    if !state.is_object() {
        return Err("App state must be a JSON object".into());
    }

    let path = state_path(&app)?;
    let temporary_path = path.with_extension("json.tmp");
    let contents = serde_json::to_vec_pretty(&state)
        .map_err(|error| format!("Could not serialize app state: {error}"))?;
    fs::write(&temporary_path, contents)
        .map_err(|error| format!("Could not write saved app state: {error}"))?;

    #[cfg(windows)]
    if path.exists() {
        fs::remove_file(&path)
            .map_err(|error| format!("Could not replace saved app state: {error}"))?;
    }

    fs::rename(&temporary_path, &path)
        .map_err(|error| format!("Could not finish saving app state: {error}"))
}

#[tauri::command]
async fn fetch_gold_price() -> Result<Value, String> {
    let client = reqwest::Client::builder()
        .user_agent("PersonalFinanceDashboard/0.2.0")
        .timeout(Duration::from_secs(10))
        .build()
        .map_err(|error| format!("Could not create price client: {error}"))?;

    let response = client
        .get("https://arznab.com/api/prices")
        .header(reqwest::header::ACCEPT, "application/json")
        .send()
        .await
        .map_err(|error| format!("Could not reach Arznab: {error}"))?
        .error_for_status()
        .map_err(|error| format!("Arznab returned an error: {error}"))?;

    let payload: Value = response
        .json()
        .await
        .map_err(|error| format!("Could not read Arznab price data: {error}"))?;
    if payload.get("ok").and_then(Value::as_bool) != Some(true) {
        return Err("Arznab did not return usable price data".into());
    }

    let item = payload
        .pointer("/items/IR_GOLD_18K")
        .ok_or_else(|| "The 18K gold price was missing from Arznab".to_string())?;
    if item.get("u").and_then(Value::as_str) != Some("irt") {
        return Err("Arznab returned an unexpected price unit".into());
    }

    let price = item
        .get("p")
        .and_then(Value::as_f64)
        .filter(|price| price.is_finite() && *price > 0.0)
        .ok_or_else(|| "Arznab returned an invalid 18K gold price".to_string())?;
    let updated_at = item
        .get("ux")
        .and_then(Value::as_i64)
        .or_else(|| payload.get("fetched").and_then(Value::as_i64))
        .unwrap_or_default();
    let stale = payload
        .get("stale")
        .and_then(Value::as_bool)
        .unwrap_or(true);

    Ok(json!({
        "priceToman": price.round() as i64,
        "updatedAt": updated_at,
        "stale": stale
    }))
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_blu_notifications::init())
        .invoke_handler(tauri::generate_handler![
            load_app_state,
            save_app_state,
            fetch_gold_price
        ])
        .run(tauri::generate_context!())
        .expect("error while running personal finance dashboard");
}
