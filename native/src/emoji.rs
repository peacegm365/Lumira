use crate::api::{ApiResult, Core, first_url, network};
use reqwest::blocking::Client;
use ring::digest::{digest, SHA256};
use serde_json::{json, Value};
use std::{collections::{HashMap, HashSet}, fs::{self, File}, io::{Read, Write}, path::Path, time::{Duration, Instant}};

#[derive(Clone)]
struct Emoji { name: String, id: String, url: String, hidden: bool }

fn catalogue(value: &Value) -> Result<Vec<Emoji>, String> {
    if value["status_code"].as_i64() != Some(0) || value["has_more"] == true || value["has_more"] == 1 {
        return Err("官方表情列表未完整返回，保留已保存的表情".into());
    }
    let list = value["emoji_list"].as_array().filter(|v| !v.is_empty())
        .ok_or("官方表情列表为空或格式无效，保留已保存的表情")?;
    if let Some(total) = value["total"].as_u64() {
        if total != list.len() as u64 { return Err("官方表情列表不完整".into()); }
    }
    let mut names = HashSet::new();
    list.iter().map(|item| {
        let name = item["display_name"].as_str().filter(|s| !s.is_empty()).ok_or("表情名称缺失")?;
        let id = item["emoji_url"]["uri"].as_str().filter(|s| !s.is_empty()).ok_or("表情图片标识缺失")?;
        let url = first_url(&item["emoji_url"]);
        if url.is_empty() || !names.insert(name.to_owned()) { return Err("官方表情列表包含无效或重复项目".into()); }
        Ok(Emoji {name:name.into(), id:id.into(), url, hidden:item["hide"]==1 || item["hide"]==true})
    }).collect()
}

pub fn list(core: &mut Core) -> ApiResult {
    let raw = core.api("/aweme/v1/web/emoji/list/", &[("need_all","true".into())], None)?;
    let entries = catalogue(&raw)?;
    Ok(json!({"complete":true,"items":entries.into_iter().map(|e| json!({"name":e.name,"id":e.id,"url":e.url,"hidden":e.hidden})).collect::<Vec<_>>()}))
}

fn filename(id: &str) -> String {
    digest(&SHA256, id.as_bytes()).as_ref().iter().map(|b| format!("{b:02x}")).collect::<String>() + ".img"
}
fn valid_image(bytes: &[u8]) -> bool {
    bytes.starts_with(b"\x89PNG\r\n\x1a\n") || bytes.starts_with(b"GIF87a") || bytes.starts_with(b"GIF89a") ||
        bytes.starts_with(b"\xff\xd8\xff") || (bytes.len()>12 && &bytes[..4]==b"RIFF" && &bytes[8..12]==b"WEBP") ||
        (bytes.len()>12 && &bytes[4..8]==b"ftyp")
}
fn download(client: &Client, url: &str, deadline: Instant) -> Result<Vec<u8>, String> {
    let remaining = deadline.checked_duration_since(Instant::now()).ok_or("同步表情超时，保留已保存的表情")?;
    let response = client.get(url).timeout(remaining.min(Duration::from_secs(20))).send().map_err(network)?.error_for_status().map_err(network)?;
    let expected = response.content_length();
    let mut bytes = Vec::new();
    response.take(4*1024*1024+1).read_to_end(&mut bytes).map_err(|_| "下载表情图片失败")?;
    if bytes.len()>4*1024*1024 || expected.is_some_and(|len|len!=bytes.len() as u64) || !valid_image(&bytes) {
        return Err("表情图片未完整下载，保留已保存的表情".into());
    }
    Ok(bytes)
}
fn atomic_write(path: &Path, bytes: &[u8]) -> Result<(), String> {
    let pending = path.with_extension("pending");
    let mut file = File::create(&pending).map_err(|_|"无法保存表情")?;
    file.write_all(bytes).and_then(|_|file.sync_all()).map_err(|_|"无法保存表情")?;
    fs::rename(pending,path).map_err(|_|"无法更新表情存储".into())
}

fn store(directory: &Path, entries: &[Emoji], fetch: impl Fn(&str)->Result<Vec<u8>,String> + Sync) -> ApiResult {
    let images = directory.join("images");
    fs::create_dir_all(&images).map_err(|_|"无法创建表情存储目录")?;
    let mut unique = HashMap::new();
    for entry in entries { unique.entry(filename(&entry.id)).or_insert(&entry.url); }
    let pending:Vec<_> = unique.iter().filter(|(file,_)| !images.join(file).is_file()).collect();
    // Download new assets before changing the catalogue. A failed download never authorizes deletion.
    std::thread::scope(|scope| -> Result<(), String> {
        let workers:Vec<_> = pending.chunks(pending.len().div_ceil(6).max(1)).map(|chunk| {
            let fetch = &fetch; let images = &images;
            scope.spawn(move || -> Result<(),String> {
                for (file,url) in chunk {
                    let bytes = fetch(url)?;
                    if !valid_image(&bytes) {return Err("表情图片格式无效".into());}
                    atomic_write(&images.join(file), &bytes)?;
                }
                Ok(())
            })
        }).collect();
        for worker in workers { worker.join().map_err(|_|"表情同步中断")??; }
        Ok(())
    })?;
    let value = json!({"complete":true,"items":entries.iter().map(|e|json!({
        "name":e.name,"id":e.id,"hidden":e.hidden,
        "url":reqwest::Url::from_file_path(images.join(filename(&e.id))).unwrap().as_str()
    })).collect::<Vec<_>>()});
    let manifest = directory.join("catalog.json");
    let previous:Option<Value> = fs::read(&manifest).ok().and_then(|v|serde_json::from_slice(&v).ok());
    if previous.as_ref()!=Some(&value) {
        atomic_write(&manifest, &serde_json::to_vec(&value).map_err(|_|"无法编码表情列表")?)?;
    }
    // The full response and every required image succeeded, and the replacement manifest is committed.
    for file in fs::read_dir(&images).map_err(|_|"无法读取表情存储")?.flatten() {
        if !unique.contains_key(&file.file_name().to_string_lossy().to_string()) { let _=fs::remove_file(file.path()); }
    }
    Ok(value)
}

pub fn sync(core: &mut Core, directory: &Path) -> ApiResult {
    let raw = core.api("/aweme/v1/web/emoji/list/", &[("need_all","true".into())], None)?;
    let entries = catalogue(&raw)?;
    let deadline=Instant::now()+Duration::from_secs(90);
    store(directory,&entries,|url|download(&core.client,url,deadline))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::atomic::{AtomicUsize,Ordering};
    fn item(name:&str,id:&str)->Value { json!({"display_name":name,"emoji_url":{"uri":id,"url_list":[format!("https://example.com/{id}")]}}) }
    #[test]
    fn incomplete_responses_never_become_a_replacement_catalogue() {
        for value in [json!({}),json!({"status_code":1,"emoji_list":[item("[a]","a")]}),
            json!({"status_code":0,"emoji_list":[]}),json!({"status_code":0,"emoji_list":[item("[a]","a"),{}]}),
            json!({"status_code":0,"has_more":1,"emoji_list":[item("[a]","a")]}),
            json!({"status_code":0,"total":2,"emoji_list":[item("[a]","a")]})] {
            assert!(catalogue(&value).is_err(),"{value}");
        }
    }
    #[test]
    fn persistent_refresh_is_atomic_unchanged_data_is_untouched_and_removed_assets_are_deleted() {
        let root=std::env::temp_dir().join(format!("douyin-emoji-{}",uuid::Uuid::new_v4()));
        let first=catalogue(&json!({"status_code":0,"emoji_list":[item("[a]","a"),item("[b]","b")]})).unwrap();
        let calls=AtomicUsize::new(0);
        let image=b"\x89PNG\r\n\x1a\nlocal-test-image";
        let fetch=|_:&str| {calls.fetch_add(1,Ordering::SeqCst);Ok(image.to_vec())};
        store(&root,&first,&fetch).unwrap();
        let manifest=root.join("catalog.json");let original=fs::read(&manifest).unwrap();let modified=fs::metadata(&manifest).unwrap().modified().unwrap();
        store(&root,&first,&fetch).unwrap();assert_eq!(calls.load(Ordering::SeqCst),2);assert_eq!(fs::metadata(&manifest).unwrap().modified().unwrap(),modified);
        let second=catalogue(&json!({"status_code":0,"emoji_list":[item("[b]","b"),item("[c]","c")]})).unwrap();
        assert!(store(&root,&second,|_|Err("network timeout".into())).is_err());
        assert_eq!(fs::read(&manifest).unwrap(),original);assert!(root.join("images").join(filename("a")).exists());
        store(&root,&second,&fetch).unwrap();assert!(!root.join("images").join(filename("a")).exists());assert!(root.join("images").join(filename("c")).exists());
        let saved:Value=serde_json::from_slice(&fs::read(&manifest).unwrap()).unwrap();assert_eq!(saved["items"][0]["name"],"[b]");assert_eq!(saved["items"].as_array().unwrap().len(),2);
        fs::remove_dir_all(root).unwrap();
    }
}
