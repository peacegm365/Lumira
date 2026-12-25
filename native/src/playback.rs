use serde_json::{json, Value};
use crate::api::{self, ApiResult, Core};

/// Only expose actual stream variants supplied by the video response.
pub fn qualities(video: &Value) -> Vec<Value> {
    let mut result = Vec::new();
    for rate in video["bit_rate"].as_array().into_iter().flatten() {
        let urls = api::play_urls(rate);
        let address = &rate["play_addr"];
        let width = address["width"].as_u64().or_else(|| rate["width"].as_u64()).unwrap_or(0);
        let height = address["height"].as_u64().or_else(|| rate["height"].as_u64()).unwrap_or(0);
        let resolution = width.min(height);
        if urls.is_empty() || resolution == 0 { continue; }
        let bitrate = rate["bit_rate"].as_u64().unwrap_or(0);
        let hevc = rate["is_h265"] == 1 || rate["is_h265"] == true || rate["is_bytevc1"] == 1;
        result.push(json!({"id":format!("{resolution}:{bitrate}:{}", if hevc {"hevc"} else {"avc"}),
            "label":format!("{resolution}p"),"resolution":resolution,"bitrate":bitrate,"hevc":hevc,"urls":urls}));
    }
    result.sort_by(|a,b| b["resolution"].as_u64().cmp(&a["resolution"].as_u64())
        .then_with(|| a["hevc"].as_bool().cmp(&b["hevc"].as_bool()))
        .then_with(|| b["bitrate"].as_u64().cmp(&a["bitrate"].as_u64())));
    result.dedup_by(|a,b| a["resolution"] == b["resolution"]);
    result
}

pub fn normalize_danmaku(value: &Value) -> Value {
    let mut items: Vec<Value> = value["danmaku_list"].as_array().into_iter().flatten().filter_map(|item| {
        let text = item["text"].as_str()?.trim();
        let id = api::string(&item["danmaku_id"]);
        if text.is_empty() || id.is_empty() { return None; }
        let time = item["offset_time"].as_u64().or_else(|| item["offset_time"].as_str()?.parse().ok())?;
        Some(json!({"id":id,"text":text,"time_ms":time}))
    }).collect();
    items.sort_by_key(|item| item["time_ms"].as_u64().unwrap_or(0));
    let mut seen = std::collections::HashSet::new();
    items.retain(|item| seen.insert(api::string(&item["id"])));
    json!({"items":items})
}

pub fn danmaku(core: &mut Core, p: &Value) -> ApiResult {
    let id = api::required(p,"id")?.to_owned();
    let start = p["start_time"].as_u64().unwrap_or(0);
    let duration = p["duration"].as_u64().unwrap_or(0);
    let end = if duration > 0 { start.saturating_add(30_000).min(duration) } else { start.saturating_add(30_000) };
    let response = core.api("/aweme/v1/web/danmaku/get_v2/", &[
        ("app_name","aweme".into()),("format","json".into()),("group_id",id.clone()),("item_id",id),
        ("start_time",start.to_string()),("end_time",end.to_string()),("duration",duration.to_string()),
        ("authentication_token",String::new()),("has_total","false".into()),("total","0".into())],None)?;
    Ok(normalize_danmaku(&response))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn portrait_streams_expose_real_resolutions_and_prefer_avc_per_resolution() {
        let video=json!({"aweme_id":"42","video":{"play_addr":{"url_list":["https://cdn/default.mp4"]},"bit_rate":[
            {"bit_rate":900000,"play_addr":{"width":720,"height":1280,"url_list":["https://cdn/720.mp4"]}},
            {"bit_rate":1800000,"is_h265":1,"play_addr":{"width":1080,"height":1920,"url_list":["https://cdn/hevc.mp4"]}},
            {"bit_rate":2200000,"play_addr":{"width":1080,"height":1920,"url_list":["https://cdn/1080.mp4"]}}
        ]}});
        let normalized=api::video(&video).unwrap();
        assert_eq!(normalized["qualities"][0]["label"],"1080p");
        assert_eq!(normalized["qualities"][0]["urls"][0],"https://cdn/1080.mp4");
        assert_eq!(normalized["qualities"][1]["label"],"720p");
        assert_eq!(normalized["qualities"].as_array().unwrap().len(),2);
        assert_eq!(normalized["play_url"],"https://cdn/default.mp4");
    }
    #[test]
    fn absent_or_unusable_variants_do_not_invent_quality_options() {
        assert!(qualities(&json!({})).is_empty());
        assert!(qualities(&json!({"bit_rate":[{"play_addr":{"width":1080,"height":1920,"url_list":[]}}]})).is_empty());
    }
    #[test]
    fn danmaku_timeline_retains_milliseconds_and_full_ids() {
        let response=json!({"danmaku_list":[
            {"danmaku_id":"90071992547409939","text":"后一句","offset_time":1500},
            {"danmaku_id":"90071992547409938","text":"前一句","offset_time":"500"},
            {"danmaku_id":"90071992547409938","text":"重复","offset_time":500},
            {"danmaku_id":"3","text":" ","offset_time":0}
        ]});
        let data=normalize_danmaku(&response);
        assert_eq!(data["items"].as_array().unwrap().len(),2);
        assert_eq!(data["items"][0]["time_ms"],500);
        assert_eq!(data["items"][0]["id"],"90071992547409938");
        assert_eq!(data["items"][1]["text"],"后一句");
    }
}
