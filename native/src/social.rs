use crate::api::{Core, ApiResult, author, first_url, required, string};
use serde_json::{json, Value};

pub fn stickers(core:&mut Core,p:&Value)->ApiResult {
    let kind=p["kind"].as_str().unwrap_or("trending");
    let cursor=p["cursor"].as_str().unwrap_or("0").to_owned();
    let raw=match kind {
        "search"=>core.api("/aweme/v1/web/im/resource/emoticon/search",&[("aid","1128".into()),("app_id","1128".into()),("keyword",required(p,"keyword")?.into()),("cursor",cursor),("conv_id",string(&p["conversation"])),("need_effect","0".into())],None)?,
        "favorites"=>core.api("/aweme/v1/web/im/resource/list/aggregation",&[("aid","1128".into()),("app_id","1128".into()),("scenes","CUSTOM_STICKER_PAGE".into()),("custom_cursor",cursor),("custom_page_size","40".into())],None)?,
        _=>core.api("/aweme/v1/web/im/resources/emoticon/trending",&[("cursor",cursor),("count","40".into())],None)?,
    };
    let data=if kind=="favorites" {&raw["custom_sticker_page_list"]} else {&raw["emoticon_data"]};
    let mut source=Vec::new();
    if let Some(items)=data["stickers"].as_array().or_else(||data["sticker_list"].as_array()){source.extend(items);}
    if let Some(resources)=data["resources"].as_array(){for group in resources {if let Some(items)=group["stickers"].as_array(){source.extend(items);}}}
    let items:Vec<_>=source.into_iter().filter_map(sticker).collect();
    Ok(json!({"items":items,"cursor":string(data.get("next_cursor").or_else(||data.get("cursor")).unwrap_or(&Value::Null)),
        "has_more":if kind=="favorites"{data["is_completed"]!=true&&data["is_completed"]!=1}else{data["has_more"]==true||data["has_more"]==1}}))
}
fn sticker(value:&Value)->Option<Value> {
    let image=["animate_url","origin","static_url"].into_iter().map(|k|&value[k]).find(|v|!first_url(v).is_empty())?;
    let url=first_url(image);
    let id=string(value.get("id_str").or_else(||value.get("id")).unwrap_or(&Value::Null));
    if id.is_empty(){return None;}
    Some(json!({"id":id,"name":value["display_name"].as_str().or_else(||value["name"].as_str()).unwrap_or("表情包"),
        "url":url,"uri":image["uri"],"width":value.get("width").unwrap_or(&image["width"]),"height":value.get("height").unwrap_or(&image["height"]),
        "type":value["sticker_type"],"format":value["animate_type"],"author_sec_id":value["author"]["sec_uid"]}))
}
pub fn collect_sticker(core:&mut Core,p:&Value)->ApiResult {
    let enabled=p["enabled"].as_bool().unwrap_or(true);
    let id: u64=required(p,"id")?.parse().map_err(|_|"表情标识无效")?;
    core.api("/aweme/v1/web/im/resource/sticker/collect",&[("aid","1128".into()),("app_id","1128".into()),
        ("version_code","290100".into()),("version_name","29.1.0".into()),("sticker_type","2".into()),
        ("action",if enabled{"1"}else{"0"}.into()),("sticker_ids",json!([id]).to_string()),
        ("sticker_uri",string(&p["uri"])),("sticker_url",string(&p["url"]))],Some(&[]))?;
    Ok(json!({"enabled":enabled}))
}
pub fn mentions(core:&mut Core,p:&Value)->ApiResult {
    let query=p["query"].as_str().unwrap_or("");
    let raw=if query.is_empty(){core.api("/aweme/v1/web/familiar/atlist/",&[("need_page","true".into()),("scene","2".into()),("cursor","0".into()),("count","30".into())],None)?}
        else{core.api("/aweme/v1/web/api/suggest_words/",&[("query",query.into()),("count","20".into()),("business_id","30101".into()),("category_name","aweme_at_user".into()),("words_source","aweme_at_user".into()),("pd","aweme_at_user".into())],None)?};
    let items:Vec<Value>=if query.is_empty(){raw["user_list"].as_array().into_iter().flatten().map(author).collect()}else{
        if raw["errno"].as_i64().unwrap_or(0)!=0{return Err("暂时无法搜索用户".into());}
        raw["data"][0]["words"].as_array().into_iter().flatten().filter_map(|word|{
            let info:Value=serde_json::from_str(word["params"]["info"].as_str()?).ok()?;
            Some(json!({"id":string(&word["id"]),"sec_id":info["rich_sug_sec_uid"],"name":info["rich_sug_nickname"],"avatar":info["rich_sug_avatar_uri"]}))
        }).collect()
    };
    Ok(json!({"items":items}))
}
pub fn comment(value:&Value)->Value {
    let mut images:Vec<String>=value["image_list"].as_array().into_iter().flatten().map(|v|first_url(&v["origin_url"])).filter(|s|!s.is_empty()).collect();
    if let Some(s)=sticker(&value["sticker"]){if let Some(url)=s["url"].as_str(){images.push(url.into());}}
    let replies:Vec<_>=value["reply_comment"].as_array().into_iter().flatten().map(comment).collect();
    json!({"id":string(&value["cid"]),"author":author(&value["user"]),"text":value["text"],"likes":value["digg_count"],"images":images,"sticker":sticker(&value["sticker"]),
        "create_time":value["create_time"],"ip_label":value["ip_label"],"reply_count":value["reply_comment_total"],
        "liked":value["user_digged"]==1||value["user_digged"]==true,"replies":replies,
        "reply_id":string(&value["reply_id"]),"reply_to_id":string(&value["reply_to_reply_id"]),
        "reply_to_name":value["reply_to_username"],"reply_to_sec_id":value["reply_to_user_sec_id"]})
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn comments_preserve_nested_replies_targets_and_metadata() {
        let result=comment(&json!({"cid":"root","text":"[微笑]","user":{"uid":"one","nickname":"甲"},"reply_comment_total":4,
            "create_time":1700000000,"ip_label":"广东","user_digged":1,"digg_count":2,
            "reply_comment":[{"cid":"child","text":"回复内容","reply_id":"root","reply_to_reply_id":"other",
                "reply_to_username":"乙","reply_to_user_sec_id":"sec-other","user":{"uid":"two","nickname":"丙"}}]}));
        assert_eq!(result["reply_count"],4);
        assert_eq!(result["text"],"[微笑]");
        assert_eq!(result["liked"],true);
        assert_eq!(result["replies"][0]["reply_id"],"root");
        assert_eq!(result["replies"][0]["reply_to_id"],"other");
        assert_eq!(result["replies"][0]["reply_to_name"],"乙");
        assert_eq!(result["replies"][0]["reply_to_sec_id"],"sec-other");
    }
    #[test]
    fn comment_images_keep_sticker_identity_for_save_and_add_actions() {
        let value=comment(&json!({"cid":"one","text":"","user":{},
            "image_list":[{"origin_url":{"url_list":["https://cdn/photo.jpg"]}}],
            "sticker":{"id_str":"90071992547409939","display_name":"动图","width":200,"height":200,
                "animate_url":{"url_list":["https://cdn/sticker.gif"],"uri":"official-uri"}}}));
        assert_eq!(value["images"][0],"https://cdn/photo.jpg");
        assert_eq!(value["images"][1],"https://cdn/sticker.gif");
        assert_eq!(value["sticker"]["id"],"90071992547409939");
        assert_eq!(value["sticker"]["uri"],"official-uri");
        let ordinary=comment(&json!({"cid":"two","user":{},"image_list":[]}));
        assert_eq!(ordinary["sticker"],Value::Null);
    }
}
