use crate::api::{Core,ApiResult,network};
use serde_json::{json,Value};
use std::collections::HashSet;

// This is the same public configuration source used by the official web TCC client.
const CONFIG:&str="https://lf3-config.bytetcc.com/obj/tcc-config-web/tcc-v2-data-douyin.pc.web-default";
fn extract(config:&Value)->Result<Vec<Value>,String>{
    let raw=config["data"]["discover_tab"].as_str().ok_or("官网未返回精选分类，请稍后重试")?;
    let list:Value=serde_json::from_str(raw).map_err(|_|"官网分类响应不完整")?;
    let list=list.as_array().filter(|v|!v.is_empty()).ok_or("官网分类列表无效")?;
    let mut ids=HashSet::new();
    list.iter().map(|v|{
        let id=v["key"].as_str().filter(|s|!s.is_empty()).ok_or("官网分类标识无效")?;
        let title=v["label"].as_str().filter(|s|!s.trim().is_empty()).ok_or("官网分类名称无效")?;
        if !ids.insert(id){return Err("官网分类列表不完整".into());}
        Ok(json!({"id":id,"title":title}))
    }).collect()
}
pub fn list(core:&mut Core)->ApiResult{
    let config=Core::json(core.client.get(CONFIG).send().map_err(network)?)?;
    Ok(json!({"items":extract(&config)?}))
}
#[cfg(test)] mod tests{
    use super::*;
    #[test]fn categories_follow_server_order_and_reject_incomplete_data(){
        let data=json!({"data":{"discover_tab":json!([{"key":"new","label":"新分类"},{"key":"all","label":"全部"}]).to_string()}});
        let parsed=extract(&data).unwrap();assert_eq!(parsed[0]["id"],"new");assert_eq!(parsed[1]["id"],"all");
        let updated=json!({"data":{"discover_tab":json!([{"key":"all","label":"改名"}]).to_string()}});
        assert_eq!(extract(&updated).unwrap(),vec![json!({"id":"all","title":"改名"})]);
        assert!(extract(&json!({})).is_err());
        assert!(extract(&json!({"data":{"discover_tab":"[{\"key\":\"broken\"}]"}})).is_err());
    }
}
