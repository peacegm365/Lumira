pub mod api;
mod playback;
mod guard;
mod emoji;
mod social;
mod categories;
mod upload;
mod im;
mod signing;

use jni::{JNIEnv, objects::{JClass, JString}, sys::jstring};
use serde_json::{json, Value};
use std::collections::VecDeque;
use std::sync::{Mutex, OnceLock};
static CORE: OnceLock<Mutex<Option<api::Core>>> = OnceLock::new();
static LOGS: OnceLock<Mutex<VecDeque<String>>> = OnceLock::new();

fn core() -> &'static Mutex<Option<api::Core>> { CORE.get_or_init(|| Mutex::new(None)) }

/// Queue a diagnostic line for the Android logger. Keep a bounded ring so
/// callers never accumulate unbounded memory if the UI never drains them.
pub(crate) fn push_log(message: impl Into<String>) {
    let mut line = message.into().replace('\n', " ");
    if line.chars().count() > 1800 { line = line.chars().take(1800).collect::<String>() + "…"; }
    if let Ok(mut logs) = LOGS.get_or_init(|| Mutex::new(VecDeque::new())).lock() {
        if logs.len() >= 500 { logs.drain(..100); }
        logs.push_back(format!("{} {}", api::now_ms(), line));
    }
}

fn take_logs() -> Vec<String> {
    LOGS.get_or_init(|| Mutex::new(VecDeque::new())).lock().map(|mut logs| logs.drain(..).collect()).unwrap_or_default()
}

fn sensitive_key(key: &str) -> bool {
    let lower = key.to_ascii_lowercase();
    ["cookie", "token", "session", "password", "passwd", "secret", "ticket", "sign", "phone", "mobile"]
        .iter().any(|word| lower.contains(word))
}

/// Produce a short, credential-safe preview of a JSON response for logs.
pub(crate) fn log_value_preview(value: &Value) -> String {
    fn preview(value: &Value, depth: usize) -> String {
        if depth > 3 { return "…".into(); }
        match value {
            Value::Null | Value::Bool(_) | Value::Number(_) => value.to_string(),
            Value::String(text) => {
                let mut short: String = text.chars().take(180).collect();
                if text.chars().count() > 180 { short.push('…'); }
                serde_json::to_string(&short).unwrap_or_else(|_| "\"\"".into())
            }
            Value::Array(items) => {
                let shown: Vec<String> = items.iter().take(6).map(|v| preview(v, depth + 1)).collect();
                if items.len() > 6 { format!("[{},…+{}]", shown.join(","), items.len() - 6) }
                else { format!("[{}]", shown.join(",")) }
            }
            Value::Object(map) => {
                let mut shown = Vec::new();
                for (index, (key, item)) in map.iter().enumerate() {
                    if index >= 24 { shown.push(format!("…+{}keys", map.len() - 24)); break; }
                    let rendered = if sensitive_key(key) { "\"[redacted]\"".to_owned() } else { preview(item, depth + 1) };
                    shown.push(format!("{}:{}", serde_json::to_string(key).unwrap_or_default(), rendered));
                }
                format!("{{{}}}", shown.join(","))
            }
        }
    }
    preview(value, 0)
}

fn initialize(session: &str) -> Value {
    let Ok(mut core) = core().lock() else { return json!({"ok":false,"error":"数据层不可用，请重新启动应用"}); };
    if core.is_some() { return json!({"ok":true}); }
    match api::Core::new(session) {
        Ok(instance) => { *core = Some(instance); json!({"ok":true}) },
        Err(error)=>json!({"ok":false,"error":error}),
    }
}
fn execute(command: &str, payload: &str) -> Value {
    let started = api::now_ms();
    push_log(format!("[execute] command={command} payloadBytes={}", payload.len()));
    let Ok(mut core) = core().lock() else { return json!({"ok":false,"error":"数据层不可用，请重新启动应用"}); };
    let Some(core) = core.as_mut() else { return json!({"ok":false,"error":"数据层尚未初始化"}); };
    let result=serde_json::from_str(payload).map_err(|_|"请求格式无效".to_owned()).and_then(|p|core.call(command,&p));
    let mut reply=match result {
        Ok(data)=>{push_log(format!("[execute] command={command} ok elapsed={}ms", api::now_ms().saturating_sub(started))); json!({"ok":true,"data":data})},
        Err(error)=>{push_log(format!("[execute] command={command} failed elapsed={}ms error={error}", api::now_ms().saturating_sub(started))); json!({"ok":false,"error":error})}
    };
    if let Ok(session)=core.session(){reply["session"]=json!(session);}
    reply
}
fn reply(env:&mut JNIEnv, operation:impl FnOnce(&mut JNIEnv)->Value)->jstring {
    let value=std::panic::catch_unwind(std::panic::AssertUnwindSafe(||operation(env)))
        .unwrap_or_else(|_|json!({"ok":false,"error":"数据处理失败，请重新启动应用"}));
    env.new_string(value.to_string()).map(|s|s.into_raw()).unwrap_or(std::ptr::null_mut())
}
#[no_mangle]
pub extern "system" fn Java_io_github_qingying_data_NativeCore_logs(mut env:JNIEnv,_class:JClass)->jstring {
    reply(&mut env, |_| json!(take_logs()))
}

#[no_mangle]
pub extern "system" fn Java_io_github_qingying_data_NativeCore_initialize(mut env:JNIEnv,_class:JClass,session:JString)->jstring {
    reply(&mut env,|env|{
        let session=env.get_string(&session).map(String::from);
        match session{Ok(session)=>initialize(&session),_=>json!({"ok":false,"error":"读取登录状态失败"})}
    })
}
#[no_mangle]
pub extern "system" fn Java_io_github_qingying_data_NativeCore_execute(mut env:JNIEnv,_class:JClass,command:JString,payload:JString)->jstring {
    reply(&mut env,|env|{
        let command=env.get_string(&command).map(String::from);
        let payload=env.get_string(&payload).map(String::from);
        match (command,payload){(Ok(c),Ok(p))=>execute(&c,&p),_=>json!({"ok":false,"error":"读取请求失败"})}
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn normalize_feed_for_native_player() {
        let raw=json!({"aweme_id":"7710522679677209875","desc":"原生视频","author":{"uid":"96288669275","nickname":"作者"},
            "video":{"play_addr_h264":{"url_list":["https://v.douyinvod.com/play.mp4"]},"duration":30467},
            "statistics":{"digg_count":1328},"user_digged":1});
        let v=api::video(&raw).unwrap();
        assert_eq!(v["id"],"7710522679677209875");
        assert_eq!(v["play_url"],"https://v.douyinvod.com/play.mp4");
        assert_eq!(v["likes"],1328);assert_eq!(v["liked"],true);
    }
}
