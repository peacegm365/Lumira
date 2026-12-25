use reqwest::blocking::{Client, Response};
use reqwest::Url;
use reqwest_cookie_store::{CookieStore, CookieStoreMutex};
use serde_json::{json, Value};
use std::{io::{Cursor, Read}, sync::Arc, time::{Duration, SystemTime, UNIX_EPOCH}};
use crate::{guard::Guard, im, signing};

pub type ApiResult = Result<Value, String>;
pub const HOME: &str = "https://www.douyin.com/";
pub const UA: &str = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
pub(crate) const FINGERPRINT: &str = "1920|969|1920|1080|0|0|0|0|1920|1080|1920|1040|1920|969|24|24|Linux x86_64";

pub struct Core {
    pub client: Client,
    jar: Arc<CookieStoreMutex>,
    device_id: String,
    install_id: String,
    guest_ready: bool,
    pub guard: Guard,
    pub user_id: String,
    pub sequence: i64,
}

pub fn now_ms() -> u64 { SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_millis() as u64 }
fn device_id() -> String { (uuid::Uuid::new_v4().as_u128() % 9_000_000_000_000_000_000u128 + 1_000_000_000_000_000_000u128).to_string() }
fn saved_id(saved: &Value, key: &str) -> String { saved[key].as_str().filter(|value| !value.is_empty()).map(str::to_owned).unwrap_or_else(device_id) }
pub fn string(value: &Value) -> String { value.as_str().map(str::to_owned).unwrap_or_else(|| if value.is_null() { String::new() } else { value.to_string() }) }
pub fn required<'a>(value: &'a Value, name: &str) -> Result<&'a str, String> {
    value[name].as_str().filter(|s| !s.is_empty()).ok_or_else(|| format!("缺少参数 {name}"))
}
pub fn first_url(value: &Value) -> String {
    value["url_list"].as_array().into_iter().flatten().filter_map(Value::as_str)
        .find(|url| url.starts_with("https://")).unwrap_or("").to_owned()
}
pub fn author(value: &Value) -> Value {
    let id = string(&value["uid"]);
    let id = if id.is_empty() { string(&value["user_id"]) } else { id };
    let sec_id = string(&value["sec_uid"]);
    let sec_id = if sec_id.is_empty() { string(&value["sec_user_id"]) } else { sec_id };
    json!({"id":id,"sec_id":sec_id,
        "name":value["nickname"].as_str().or_else(||value["display_name"].as_str()).unwrap_or("抖音用户"),"avatar":first_url(&value["avatar_thumb"])} )
}
pub(crate) fn play_urls(video:&Value)->Vec<String>{
    let mut result=Vec::new();
    for key in ["play_addr_h264","play_addr"] {
        for value in video[key]["url_list"].as_array().into_iter().flatten().filter_map(Value::as_str){
            let url=if let Some(rest)=value.strip_prefix("http://"){format!("https://{rest}")}else{value.to_owned()};
            if url.starts_with("https://")&&!result.contains(&url){result.push(url);}
        }
    }
    // Keep the website-provided CDN ordering; the signed Douyin play API is a fallback.
    result
}
pub fn video(value: &Value) -> Option<Value> {
    let id = value["aweme_id"].as_str()?;
    let urls=play_urls(&value["video"]);let play=urls.first().cloned().unwrap_or_default();
    let images: Vec<_> = value["images"].as_array().into_iter().flatten().map(first_url).filter(|s| !s.is_empty()).collect();
    if play.is_empty() && images.is_empty() { return None; }
    let stats = &value["statistics"];
    Some(json!({"id":id,"description":value["desc"].as_str().unwrap_or(""),"author":author(&value["author"]),
        "play_url":play,"play_urls":urls,"qualities":crate::playback::qualities(&value["video"]),"cover":first_url(&value["video"]["cover"]),"images":images,
        "likes":stats["digg_count"],"comments":stats["comment_count"],"collects":stats["collect_count"],"shares":stats["share_count"],
        "liked":value["user_digged"].as_i64()==Some(1),"collected":value["collect_stat"].as_i64()==Some(1),"duration_ms":value["video"]["duration"],
        "authentication_token":value["authentication_token"].as_str().unwrap_or("")}))
}
fn feed(value: Value) -> Value {
    let source = value["aweme_list"].as_array().or_else(||value["data"].as_array());
    let items: Vec<_> = source.into_iter().flatten().filter_map(|v| video(v.get("aweme_info").unwrap_or(v))).collect();
    let cursor = value.get("max_cursor").or_else(||value.get("cursor")).or_else(||value.get("offset")).cloned().unwrap_or(json!(0));
    let has_more = value["has_more"].as_bool().unwrap_or_else(||value["has_more"].as_i64()==Some(1));
    json!({"items":items,"cursor":string(&cursor),"has_more":has_more})
}

fn home_feed_query(cursor: &str) -> Vec<(&'static str, String)> {
    let first_page = cursor == "0";
    vec![("module_id", "3003101".into()), ("count", "20".into()), ("tag_id", String::new()),
        ("refresh_index", (cursor.parse::<u64>().unwrap_or(0) + 1).to_string()),
        ("refer_type", "10".into()), ("pull_type", if first_page { "0" } else { "2" }.into()),
        ("use_lite_type", if first_page { "2" } else { "0" }.into()),
        ("awemePcRecRawData", r#"{"is_xigua_user":0,"danmaku_switch_status":0,"is_client":false}"#.into())]
}

fn author_profile_query(p: &Value) -> Result<Vec<(&'static str, String)>, String> {
    Ok(vec![("user_id", required(p, "user_id")?.into()), ("sec_user_id", required(p, "sec_id")?.into())])
}
fn comment_list_query(p: &Value, cursor: &str) -> Result<Vec<(&'static str, String)>, String> {
    let mut query = vec![("aweme_id", required(p, "id")?.into()), ("cursor", cursor.into()),
        ("count", "20".into()), ("item_type", "0".into())];
    if let Some(token) = p["authentication_token"].as_str().filter(|value| !value.is_empty()) {
        query.push(("authentication_token", token.into()));
    }
    Ok(query)
}
fn comment_reply_query(p: &Value, cursor: &str) -> Result<Vec<(&'static str, String)>, String> {
    let mut query = vec![("comment_id", required(p, "comment_id")?.into()), ("cursor", cursor.into()),
        ("count", "20".into()), ("top_ids", String::new()), ("item_id", required(p, "id")?.into()),
        ("insert_ids", String::new()), ("two_level_insert_ids", String::new()), ("channel_id", "0".into()),
        ("item_type", "0".into()), ("comment_level", "2".into())];
    if let Some(token) = p["authentication_token"].as_str().filter(|value| !value.is_empty()) {
        query.push(("authentication_token", token.into()));
    }
    Ok(query)
}

impl Core {
    pub fn new(session: &str) -> Result<Self, String> {
        let saved: Value = if session.is_empty() { Value::Null } else {
            serde_json::from_str(session).map_err(|_|"本机登录数据已损坏，请重新登录")?
        };
        let guard = Guard::restore(&saved["guard"])?;
        let device_id = saved_id(&saved, "device_id");
        let install_id = saved_id(&saved, "install_id");
        let mut store = match saved["cookies"].as_str() {
            Some(cookies) => CookieStore::load_json(Cursor::new(cookies)).map_err(|_|"本机登录数据已损坏，请重新登录")?,
            None if saved.is_null() => CookieStore::default(),
            _ => return Err("本机登录数据已损坏，请重新登录".into()),
        };
        let home = Url::parse(HOME).unwrap();
        store.parse(&format!("bd_ticket_guard_client_data={}; Domain=.douyin.com; Path=/; Secure", guard.client_cookie()), &home)
            .map_err(|_|"无法初始化本机认证")?;
        store.parse("bd_ticket_guard_client_web_domain=2; Domain=.douyin.com; Path=/; Secure", &home)
            .map_err(|_|"无法初始化本机认证")?;
        let jar = Arc::new(CookieStoreMutex::new(store));
        let client = Client::builder().user_agent(UA).cookie_provider(jar.clone())
            .timeout(Duration::from_secs(20)).connect_timeout(Duration::from_secs(8))
            .pool_idle_timeout(Duration::from_secs(90)).https_only(true)
            .default_headers({let mut h=reqwest::header::HeaderMap::new();
                h.insert("Referer",HOME.parse().unwrap());
                h.insert("Accept-Language","zh-CN,zh;q=0.9".parse().unwrap());h})
            .build().map_err(|e|format!("无法建立网络客户端：{e}"))?;
        let guest_ready = jar.lock().map_err(|_|"会话不可用")?.get_request_values(&home)
            .any(|(name,_)| name=="ttwid");
        crate::push_log(format!("[core] created source=web session={} device_id={device_id} install_id={install_id}",
            if saved.is_null() { "empty" } else { "loaded" }));
        Ok(Self { client, jar, device_id, install_id, guest_ready, guard, user_id:String::new(), sequence:10000 })
    }
    pub fn session(&self) -> Result<String, String> {
        let mut output = Vec::new();
        self.jar.lock().map_err(|_|"会话不可用")?.save_incl_expired_and_nonpersistent_json(&mut output).map_err(|_|"会话保存失败")?;
        let cookies = String::from_utf8(output).map_err(|_|"会话编码失败")?;
        Ok(json!({"cookies": cookies, "guard": self.guard.snapshot(), "device_id": self.device_id, "install_id": self.install_id}).to_string())
    }
    pub fn observe_response(&mut self, response: &Response) -> Result<(), String> {
        let encoded = response.headers().get("bd-ticket-guard-server-data").and_then(|value| value.to_str().ok())
            .map(str::to_owned).unwrap_or_else(|| self.cookie("bd_ticket_guard_server_data"));
        self.guard.accept(&encoded)?;
        if !encoded.is_empty() {
            self.jar.lock().map_err(|_|"会话不可用")?.parse(
                "bd_ticket_guard_server_data=; Domain=.douyin.com; Path=/; Max-Age=0; Secure", &Url::parse(HOME).unwrap())
                .map_err(|_|"无法更新登录凭证")?;
        }
        Ok(())
    }
    pub fn cookie(&self, name: &str) -> String {
        let home = Url::parse(HOME).unwrap();
        self.jar.lock().ok().and_then(|jar|jar.get_request_values(&home)
            .find(|(n,_)| *n==name).map(|(_,v)|v.to_owned())).unwrap_or_default()
    }
    fn guest(&mut self) -> Result<(), String> {
        if self.guest_ready { return Ok(()); }
        let r=self.client.post("https://ttwid.bytedance.com/ttwid/union/register/").json(&json!({
            "region":"cn","aid":1768,"needFid":false,"service":"www.iesdouyin.com","union":true,
            "migrate_info":{"ticket":"","source":"node"},"cbUrlProtocol":"https"})).send().map_err(network)?;
        Self::json(r)?;
        // The registration host scopes its cookie to .bytedance.com. Douyin's
        // web API also needs that visitor token on its own domain.
        let mut store = self.jar.lock().map_err(|_|"会话不可用")?;
        let registration = Url::parse("https://ttwid.bytedance.com/").unwrap();
        let token = store.get_request_values(&registration).find(|(name, _)| *name == "ttwid")
            .map(|(_, value)| value.to_owned()).ok_or("服务器未提供游客会话")?;
        store.parse(&format!("ttwid={token}; Domain=.douyin.com; Path=/; Secure"), &Url::parse(HOME).unwrap())
            .map_err(|_|"无法保存游客会话")?;
        self.guest_ready = true;
        Ok(())
    }
    fn web_visitor(&mut self) -> Result<(), String> {
        if !self.cookie("UIFID").is_empty() || !self.cookie("UIFID_TEMP").is_empty() { return Ok(()); }
        let response = self.client.get(HOME).header("Accept", "text/html").send().map_err(network)?;
        let status = response.status();
        self.observe_response(&response)?;
        drop(response);
        if !status.is_success() { return Err(format!("初始化访客会话失败（HTTP {}）", status.as_u16())); }
        if !self.cookie("UIFID").is_empty() || !self.cookie("UIFID_TEMP").is_empty() { return Ok(()); }
        let nonce = self.cookie("__ac_nonce");
        if nonce.is_empty() { return Err("官网未提供访客验证信息，请稍后重试".into()); }
        let signature = signing::visitor_sign(HOME, &nonce, UA, now_ms() / 1000);
        {
            let mut store = self.jar.lock().map_err(|_|"会话不可用")?;
            let home = Url::parse(HOME).unwrap();
            for (name, value) in [("__ac_signature", signature.as_str()), ("__ac_referer", "__ac_blank")] {
                store.parse(&format!("{name}={value}; Domain=.douyin.com; Path=/; Secure"), &home)
                    .map_err(|_|"无法保存访客验证信息")?;
            }
        }
        let response = self.client.get(HOME).header("Accept", "text/html").send().map_err(network)?;
        let status = response.status();
        self.observe_response(&response)?;
        drop(response);
        if !status.is_success() { return Err(format!("初始化访客会话失败（HTTP {}）", status.as_u16())); }
        if self.cookie("UIFID").is_empty() && self.cookie("UIFID_TEMP").is_empty() {
            return Err("抖音要求完成官网安全验证后再加载作品".into());
        }
        self.guest_ready = !self.cookie("ttwid").is_empty();
        Ok(())
    }
    pub fn json(response: Response) -> ApiResult {
        let status = response.status();
        let header_summary: Vec<String> = response.headers().iter()
            .filter_map(|(name, value)| value.to_str().ok().map(|v| format!("{name}={v}")))
            .filter(|line| {
                let lower = line.to_ascii_lowercase();
                lower.starts_with("content-type=") || lower.starts_with("x-tt-logid=") || lower.starts_with("x-tt-trace-id=")
                    || lower.starts_with("x-vc-bdturing-parameters=") || lower.starts_with("x-whale-throughput-abort-data=")
                    || lower.starts_with("server=")
            })
            .collect();
        if !status.is_success() {
            crate::push_log(format!("[http] status={} headers=[{}]", status.as_u16(), header_summary.join("; ")));
            return Err(format!("服务器返回 HTTP {}",status.as_u16()));
        }
        if response.headers().contains_key("x-vc-bdturing-parameters") || response.headers().contains_key("x-whale-throughput-abort-data") {
            crate::push_log(format!("[http] security challenge headers=[{}]", header_summary.join("; ")));
            return Err("抖音要求安全验证，请在官方浏览器完成验证后更新本机登录状态".to_owned());
        }
        let mut bytes=Vec::new(); response.take(8*1024*1024+1).read_to_end(&mut bytes).map_err(|_|"读取服务器响应失败")?;
        if bytes.len()>8*1024*1024 { return Err("服务器响应超出大小限制".to_owned()); }
        let value:Value=serde_json::from_slice(&bytes).map_err(|_|{
            crate::push_log(format!("[http] non-json status={} bytes={} headers=[{}]", status.as_u16(), bytes.len(), header_summary.join("; ")));
            "抖音未返回数据，可能需要登录或浏览器安全验证"
        })?;
        let code=value.get("status_code").or_else(||value.get("error_code"))
            .or_else(||value["data"].get("error_code")).and_then(Value::as_i64).unwrap_or(0);
        if code!=0 || value["message"].as_str()==Some("error") {
            let description=value["status_msg"].as_str().or_else(||value["description"].as_str())
                .or_else(||value["data"]["description"].as_str()).unwrap_or("请求被拒绝，可能需要登录或完成安全验证");
            crate::push_log(format!("[http] rejected code={} description={} body={}", code, description, crate::log_value_preview(&value)));
            return Err(format!("{description}（{code}）"));
        }
        crate::push_log(format!("[http] ok status={} bytes={} body={}", status.as_u16(), bytes.len(), crate::log_value_preview(&value)));
        Ok(value)
    }
    pub fn api(&mut self,path:&str,extra:&[(&str,String)],form:Option<&[(&str,String)]>) -> ApiResult {
        let method = if form.is_some() { "POST" } else { "GET" };
        let extra_keys = extra.iter().map(|(key, _)| *key).collect::<Vec<_>>().join(",");
        crate::push_log(format!("[api] source=web method={method} path={path} extraKeys=[{extra_keys}]"));
        self.guest()?;
        let signs_visitor = matches!(path, "/aweme/v1/web/aweme/post/" | "/aweme/v1/web/aweme/favorite/");
        if signs_visitor { self.web_visitor()?; }
        let uifid = self.cookie("UIFID");
        let uifid = if uifid.is_empty() { self.cookie("UIFID_TEMP") } else { uifid };
        let mut query=Url::parse(&format!("{HOME}{}",path.trim_start_matches('/'))).map_err(|_|"接口地址错误")?;
        {
            let mut pairs=query.query_pairs_mut();
            pairs.extend_pairs([("device_platform","webapp"),("aid","6383"),("channel","channel_pc_web"),
                ("pc_client_type","1"),("update_version_code","170400"),("version_code","170400"),("version_name","17.4.0"),
                ("cookie_enabled","true"),("screen_width","1920"),("screen_height","1080"),("browser_language","zh-CN"),
                ("browser_platform","Linux x86_64"),("browser_name","Chrome"),("browser_version","124.0.0.0"),
                ("browser_online","true"),("engine_name","Blink"),("engine_version","124.0.0.0"),
                ("os_name","Linux"),("os_version","x86_64"),("cpu_core_num","8"),("device_memory","8"),
                ("platform","PC"),("support_h265","0"),("support_dash","0")].into_iter().filter(|(key,_)| !extra.iter().any(|(other,_)|other==key)));
            for (key,value) in extra { pairs.append_pair(key,value); }
            let token = self.cookie("msToken");
            if !token.is_empty() { pairs.append_pair("msToken", &token); }
            if !uifid.is_empty() { pairs.append_pair("uifid", &uifid); }
        }
        let body=form.map(|fields|reqwest::Url::parse_with_params("https://unused.invalid",fields).unwrap().query().unwrap_or("").to_owned()).unwrap_or_default();
        if signs_visitor { query.set_query(Some(&signing::canonical_query(&query))); }
        let random=*uuid::Uuid::new_v4().as_bytes(); let now=now_ms();
        let signature=signing::sign(query.query().unwrap_or(""),&body,UA,FINGERPRINT,now,now+1,
            [u16::from_le_bytes([random[0],random[1]]),u16::from_le_bytes([random[2],random[3]]),u16::from_le_bytes([random[4],random[5]])]);
        query.query_pairs_mut().append_pair("a_bogus",&signature);
        let signed_at = now_ms() / 1000;
        let web_signature = if signs_visitor && !uifid.is_empty() { Some(signing::web_sign(&mut query, &uifid, signed_at)) } else { None };
        let mut request=if form.is_some(){self.client.post(query).header("Origin", "https://www.douyin.com").header("Content-Type","application/x-www-form-urlencoded").body(body)}else{self.client.get(query)};
        if !uifid.is_empty() { request = request.header("uifid", &uifid); }
        if let Some(signature) = web_signature {
            request = request.header("x-secsdk-web-expire", signed_at.to_string()).header("x-secsdk-web-signature", signature);
        }
        if matches!(path, "/aweme/v1/web/user/profile/other/" | "/aweme/v1/web/aweme/post/" | "/aweme/v1/web/aweme/favorite/") {
            if let Some((_, sec_id)) = extra.iter().find(|(key, _)| *key == "sec_user_id") {
                let mut referer = Url::parse(HOME).unwrap();
                referer.path_segments_mut().unwrap().extend(["user", sec_id]);
                request = request.header("Referer", referer.as_str());
            }
        }
        request = request.headers(self.guard.headers(path, now_ms() / 1000)?);
        let csrf=self.cookie("passport_csrf_token");if !csrf.is_empty(){request=request.header("x-secsdk-csrf-token",csrf);}
        let response = request.send().map_err(network)?;
        self.observe_response(&response)?;
        Self::json(response)
    }
    pub fn call(&mut self,command:&str,p:&Value) -> ApiResult {
        let cursor=string(&p["cursor"]);let cursor=if cursor.is_empty(){"0".to_owned()}else{cursor};
        match command {
            "danmaku"=>crate::playback::danmaku(self,p),
            "featured_categories"=>crate::categories::list(self),
            "feed"=>{
                let kind=p["kind"].as_str().unwrap_or("home");
                let value=match kind {
                    "history"=>self.api("/aweme/v1/web/history/read/",&[("max_cursor",cursor),("count","20".into()),("status","0".into())],None)?,
                    "following"=>self.api("/aweme/v1/web/follow/feed/",&[("cursor",cursor),("count","12".into())],None)?,
                    "friends"=>self.api("/aweme/v1/web/familiar/feed/",&[("cursor",cursor),("count","12".into())],None)?,
                    "collection"=>self.api("/aweme/v1/web/aweme/listcollection/",&[],Some(&[("cursor",cursor),("count","12".into())]))?,
                    "search"=>self.api("/aweme/v1/web/search/item/",&[("keyword",required(p,"keyword")?.into()),("offset",cursor),("count","12".into()),("search_channel","aweme_video_web".into()),("search_source","normal_search".into()),("query_correct_type","1".into()),("is_filter_search","0".into())],None)?,
                    "liked"=>self.api("/aweme/v1/web/aweme/favorite/",&[("sec_user_id",required(p,"sec_id")?.into()),("max_cursor",cursor),("count","12".into())],None)?,
                    "posts"=>self.api("/aweme/v1/web/aweme/post/",&[("sec_user_id",required(p,"sec_id")?.into()),("max_cursor",cursor),("count","12".into()),("locate_query","false".into()),
                        ("show_live_replay_strategy","1".into()),("need_time_list","0".into()),("time_list_query","0".into()),
                        ("cut_version","1".into()),("from_user_page","1".into()),("publish_video_strategy_type","2".into()),
                        ("version_code","290100".into()),("version_name","29.1.0".into())],None)?,
                    "featured"=>self.api("/aweme/v2/web/module/feed/",&[("module_id","3003101".into()),("count","12".into()),("tag_id",string(&p["category"])),("refresh_index",(cursor.parse::<u64>().unwrap_or(0)+1).to_string()),("pull_type","2".into()),("use_lite_type","0".into()),("refer_type","10".into()),("awemePcRecRawData",r#"{"is_xigua_user":0,"is_client":false}"#.into())],Some(&[]))?,
                    "home"=>self.api("/aweme/v2/web/module/feed/",&home_feed_query(&cursor),Some(&[]))?,
                    _=>return Err("不支持的视频分类".into()),
                }; Ok(feed(value))
            },
            "author"=>{
                let mut params=author_profile_query(p)?;
                params.extend([("publish_video_strategy_type","2".into()),
                    ("source","channel_pc_web".into()),("personal_center_strategy","1".into()),
                    ("profile_other_record_enable","1".into()),("land_to","1".into())]);
                let v=self.api("/aweme/v1/web/user/profile/other/",&params,None)?;
                let u=&v["user"];
                if u["uid"].is_null(){return Err("暂时无法获取作者主页".into());}
                Ok(json!({"author":author(u),"signature":u["signature"],"following":u["following_count"],"followers":u["follower_count"],"likes":u["total_favorited"],"follow_status":u["follow_status"]}))
            },
            "search_users"=>{
                let v=self.api("/aweme/v1/web/discover/search/",&[("keyword",required(p,"keyword")?.into()),("offset",cursor),
                    ("count","20".into()),("search_channel","aweme_user_web".into()),("search_source","normal_search".into()),
                    ("query_correct_type","1".into()),("is_filter_search","0".into())],None)?;
                let items:Vec<_>=v["user_list"].as_array().into_iter().flatten().map(|v|author(&v["user_info"])).collect();
                Ok(json!({"items":items,"cursor":string(v.get("cursor").unwrap_or(&v["offset"])),"has_more":v["has_more"]==1||v["has_more"]==true}))
            },
            "follow"=>{
                let desired=p["enabled"].as_bool().unwrap_or(false);
                let v=self.api("/aweme/v1/web/commit/follow/user/",&[],Some(&[("user_id",required(p,"user_id")?.into()),
                    ("type",if desired{"1"}else{"0"}.into())]))?;
                let status=v["follow_status"].as_i64().ok_or("服务器未确认关注结果")?;
                if (status!=0)!=desired{return Err("服务器返回的关注状态不一致".into());}
                Ok(json!({"follow_status":status}))
            },
            "relationship_users"=>{
                let following=p["kind"].as_str()!=Some("followers");
                let path=if following{"/aweme/v1/web/user/following/list/"}else{"/aweme/v1/web/user/follower/list/"};
                let v=self.api(path,&[("user_id",required(p,"user_id")?.into()),("sec_user_id",required(p,"sec_id")?.into()),
                    ("offset",cursor),("max_time",string(&p["max_time"])),("min_time","0".into()),("count","20".into()),
                    ("source_type","2".into()),("gps_access","0".into()),("address_book_access","0".into()),("is_top","1".into())],None)?;
                let key=if following{"followings"}else{"followers"};
                let items:Vec<_>=v[key].as_array().into_iter().flatten().map(author).collect();
                Ok(json!({"items":items,"cursor":string(v.get("offset").unwrap_or(&v["cursor"])),"max_time":v["max_time"],
                    "has_more":v["has_more"]==1||v["has_more"]==true}))
            },
            "emojis"=>crate::emoji::list(self),
            "sync_emojis"=>crate::emoji::sync(self,std::path::Path::new(required(p,"directory")?)),
            "stickers"=>crate::social::stickers(self,p),
            "collect_sticker"=>crate::social::collect_sticker(self,p),
            "mentions"=>crate::social::mentions(self,p),
            "account"=>{
                let v=self.api("/aweme/v1/web/query/user/",&[],None)?;
                let u=v.get("user").filter(|value| value.is_object())
                    .or_else(||v["data"].get("user").filter(|value| value.is_object()))
                    .unwrap_or(&v["data"]);
                let id=string(&u["uid"]);
                let id=if id.is_empty(){string(&u["user_id"])}else{id};
                if id.is_empty()||id=="0"{return Err("请先登录抖音账号".into());}
                self.user_id=id;
                Ok(json!({"author":author(u),"signature":u["signature"],"following":u["following_count"],"followers":u["follower_count"],"likes":u["total_favorited"],"follow_status":u["follow_status"]}))
            },
            "like"=>{
                let desired=p["enabled"].as_bool().unwrap_or(false);
                let v=self.api("/aweme/v1/web/commit/item/digg/",&[],Some(&[("aweme_id",required(p,"id")?.into()),("type",if desired{"1"}else{"0"}.into()),("item_type","0".into())]))?;
                let result=v["is_digg"].as_bool().or_else(||v["is_digg"].as_i64().map(|v|v==1));
                if result!=Some(desired){return Err("服务器未确认点赞结果".into());} Ok(json!({"enabled":desired}))
            },
            "collect"=>{
                let desired=p["enabled"].as_bool().unwrap_or(false);
                let v=self.api("/aweme/v1/web/aweme/collect/",&[],Some(&[("aweme_id",required(p,"id")?.into()),("action",if desired{"1"}else{"0"}.into())]))?;
                if v["status_code"].as_i64()!=Some(0){return Err("服务器未确认收藏结果".into());}
                Ok(json!({"enabled":desired}))
            },
            "comments"=>{
                let params=comment_list_query(p,&cursor)?;
                let v=self.api("/aweme/v1/web/comment/list/",&params,None)?;
                let items:Vec<_>=v["comments"].as_array().into_iter().flatten().map(crate::social::comment).collect();
                Ok(json!({"items":items,"cursor":string(&v["cursor"]),"has_more":v["has_more"]==1}))
            },
            "comment_replies"=>{
                let params=comment_reply_query(p,&cursor)?;
                let v=self.api("/aweme/v1/web/comment/list/reply/",&params,None)?;
                let items:Vec<_>=v["comments"].as_array().into_iter().flatten().map(crate::social::comment).collect();
                Ok(json!({"items":items,"cursor":string(&v["cursor"]),"has_more":v["has_more"]==1||v["has_more"]==true}))
            },
            "comment_like"=>{
                let desired=p["enabled"].as_bool().unwrap_or(false);
                let v=self.api("/aweme/v1/web/comment/digg",&[("cid",required(p,"comment_id")?.into()),
                    ("aweme_id",required(p,"id")?.into()),("digg_type",if desired{"1"}else{"2"}.into()),
                    ("channel_id","0".into()),("app_name","aweme".into()),("item_type","0".into()),
                    ("level",if p["reply"].as_bool().unwrap_or(false){"2"}else{"1"}.into())],Some(&[]))?;
                if v["status_code"].as_i64()!=Some(0){return Err("服务器未确认评论点赞结果".into());}
                Ok(json!({"enabled":desired}))
            },
            "delete_comment"=>{
                let v=self.api("/aweme/v1/web/comment/delete",&[("cid",required(p,"comment_id")?.into()),
                    ("channel_id","0".into()),("app_name","aweme".into())],Some(&[]))?;
                if v["status_code"].as_i64()!=Some(0){return Err("服务器未确认评论删除结果".into());}
                Ok(json!({"deleted":true}))
            },
            "comment"=>{
                let mut fields=vec![("aweme_id",required(p,"id")?.into()),("text",p["text"].as_str().unwrap_or("").to_owned()),
                    ("text_extra",p.get("text_extra").cloned().unwrap_or(json!([])).to_string())];
                if let Some(reply_id)=p["reply_id"].as_str().filter(|s|!s.is_empty()&&*s!="0") {
                    fields.push(("reply_id",reply_id.into()));
                    if let Some(reply_to)=p["reply_to_reply_id"].as_str().filter(|s|!s.is_empty()&&*s!="0") {
                        fields.push(("reply_to_reply_id",reply_to.into()));
                    }
                }
                if let Some(image)=p.get("image"){
                    let uploaded=crate::upload::comment_image(self,image)?;
                    fields.extend([("image_uri_list",required(&uploaded,"uri")?.into()),("image_widths",string(&uploaded["width"])),
                        ("image_heights",string(&uploaded["height"])),("image_formats",string(&uploaded["format"]))]);
                }
                if let Some(sticker)=p.get("sticker"){
                    fields.extend([("sticker_id",required(sticker,"id")?.into()),("sticker_uri",required(sticker,"uri")?.into()),
                        ("sticker_width",string(&sticker["width"])),("sticker_height",string(&sticker["height"])),("sticker_type",string(&sticker["type"])),("sticker_format",string(&sticker["format"])),("sticker_author_sec_uid",string(&sticker["author_sec_id"]))]);
                }
                let v=self.api("/aweme/v1/web/comment/publish",&[("app_name","aweme".into())],Some(&fields))?;
                let c=&v["comment"];if c["cid"].is_null(){return Err("服务器未确认评论发布".into());}
                Ok(crate::social::comment(c))
            },
            "import_session"=>{
                let text=required(p,"cookies")?;if text.len()>32768||text.contains('\n')||text.contains('\r'){return Err("登录状态格式无效".into());}
                let mut candidate=Core::new("")?;
                let url=Url::parse(HOME).unwrap();
                let mut store=candidate.jar.lock().map_err(|_|"会话不可用")?;
                for pair in text.trim().trim_start_matches("Cookie:").trim().split(';') {
                    let pair=pair.trim();if !pair.contains('='){continue;}
                    let name = pair.split_once('=').unwrap().0.trim();
                    // A browser's ticket is bound to its own private key. Keep
                    // this client's freshly generated key and registration data.
                    if name.starts_with("bd_ticket_guard_") || name=="_bd_ticket_crypt_cookie" { continue; }
                    store.parse(&format!("{pair}; Domain=.douyin.com; Path=/; Secure"),&url).map_err(|_|"Cookie 格式无效")?;
                }
                drop(store);
                candidate.guest_ready = !candidate.cookie("ttwid").is_empty();
                let account=candidate.call("account",&json!({}))?;
                *self=candidate;
                Ok(account)
            },
            "logout"=>{*self=Core::new("")?;Ok(json!({}))},
            "create_conversation"=>im::create_conversation(self,p),
            "conversations"=>im::conversations(self,&cursor),
            "messages"=>im::messages(self,p),
            "send_message"=>im::send(self,p),
            _=>Err("不支持的请求".into())
        }
    }
}
pub fn network(error:reqwest::Error)->String {
    let timeout = error.is_timeout();
    let detail = error.without_url().to_string();
    crate::push_log(format!("[net] failure timeout={timeout} detail={detail}"));
    if timeout {"连接抖音超时，请重试".into()}else{format!("连接抖音失败：{detail}")}
}


#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn home_feed_matches_live_web_module_feed_initial_and_next_page() {
        let first = home_feed_query("0");
        assert!(first.contains(&("module_id", "3003101".into())));
        assert!(first.contains(&("count", "20".into())));
        assert!(first.contains(&("refresh_index", "1".into())));
        assert!(first.contains(&("pull_type", "0".into())));
        assert!(first.contains(&("use_lite_type", "2".into())));
        assert!(first.contains(&("awemePcRecRawData", r#"{"is_xigua_user":0,"danmaku_switch_status":0,"is_client":false}"#.into())));

        let next = home_feed_query("1");
        assert!(next.contains(&("refresh_index", "2".into())));
        assert!(next.contains(&("pull_type", "2".into())));
        assert!(next.contains(&("use_lite_type", "0".into())));
    }

    #[test]
    fn author_request_contains_both_apk_user_identifiers() {
        let query = author_profile_query(&json!({"user_id":"123", "sec_id":"sec-user"})).unwrap();
        assert_eq!(query, vec![("user_id", "123".into()), ("sec_user_id", "sec-user".into())]);
        assert!(author_profile_query(&json!({"sec_id":"sec-user"})).is_err());
    }

    #[test]
    fn comment_requests_match_the_apk_ids_and_cursor_fields() {
        let comments = comment_list_query(&json!({"id":"aweme", "authentication_token":"auth"}), "0").unwrap();
        assert!(comments.contains(&("aweme_id", "aweme".into())));
        assert!(comments.contains(&("authentication_token", "auth".into())));
        assert!(comments.contains(&("count", "20".into())));

        let replies = comment_reply_query(&json!({"id":"aweme", "comment_id":"cid", "authentication_token":"auth"}), "12").unwrap();
        assert!(replies.contains(&("comment_id", "cid".into())));
        assert!(replies.contains(&("item_id", "aweme".into())));
        assert!(replies.contains(&("authentication_token", "auth".into())));
        assert!(replies.contains(&("cursor", "12".into())));
        assert!(replies.contains(&("comment_level", "2".into())));
    }

    #[test]
    fn play_urls_keep_web_cdn_priority_and_the_official_api_as_fallback() {
        let urls = play_urls(&json!({"play_addr_h264":{"url_list":[
            "https://v26-web.douyinvod.com/main.mp4",
            "https://v11-weba.douyinvod.com/backup.mp4",
            "https://www.douyin.com/aweme/v1/play/?video_id=1"
        ]}}));
        assert_eq!(urls, vec![
            "https://v26-web.douyinvod.com/main.mp4",
            "https://v11-weba.douyinvod.com/backup.mp4",
            "https://www.douyin.com/aweme/v1/play/?video_id=1"
        ]);
    }

    #[test]
    fn feed_uses_the_aweme_list_and_cursor() {
        let result = feed(json!({"aweme_list":[{"aweme_id":"1","authentication_token":"auth-token",
            "video":{"play_addr":{"url_list":["https://v.example/video.mp4"]}}}],"max_cursor":77,"has_more":1}));
        assert_eq!(result["items"][0]["id"], "1");
        assert_eq!(result["items"][0]["authentication_token"], "auth-token");
        assert_eq!(result["cursor"], "77");
        assert_eq!(result["has_more"], true);
    }

    #[test]
    fn web_core_keeps_cookies_on_douyin_domain() {
        let web = Core::new("").unwrap();
        let web_url = Url::parse(HOME).unwrap();
        web.jar.lock().unwrap().parse(
            "sessionid=web-session; Domain=.douyin.com; Path=/; Secure", &web_url).unwrap();
        assert_eq!(web.cookie("sessionid"), "web-session");
    }
}
