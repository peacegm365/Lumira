//! Wire fields and command IDs checked against the Douyin web IM SDK (1.1.3).
//! Text, official stickers and encrypted picture messages use their native wire types.
use crate::api::{Core, ApiResult, network, required};
use base64::{engine::general_purpose::STANDARD, Engine};
use prost::Message;
use serde_json::{json, Value};
use std::collections::HashMap;

#[derive(Clone, PartialEq, Message)]
struct Request {
    #[prost(int32, tag="1")] cmd:i32,
    #[prost(int64, tag="2")] sequence:i64,
    #[prost(string, tag="3")] sdk_version:String,
    #[prost(string, tag="4")] token:String,
    #[prost(int32, tag="5")] refer:i32,
    #[prost(int32, tag="6")] inbox:i32,
    #[prost(message, optional, tag="8")] body:Option<RequestBody>,
    #[prost(string, tag="9")] device_id:String,
    #[prost(string, tag="11")] platform:String,
    #[prost(int32, tag="18")] auth_type:i32,
    #[prost(string, tag="21")] biz:String,
    #[prost(string, tag="22")] access:String,
    #[prost(string, tag="23")] ts_sign:String,
    #[prost(string, tag="24")] certificate:String,
    // This misspelling is part of the web SDK's wire contract (reuqest_sign).
    #[prost(string, tag="25")] request_sign:String,
}
#[derive(Clone, PartialEq, Message)]
struct RequestBody {
    #[prost(message, optional, tag="609")] create:Option<CreateBody>,
    #[prost(message, optional, tag="100")] send:Option<SendBody>,
    #[prost(message, optional, tag="301")] history:Option<HistoryBody>,
    #[prost(message, optional, tag="2006")] list:Option<ListBody>,
}
#[derive(Clone, PartialEq, Message)]
struct CreateBody {
    #[prost(int32, tag="1")] kind:i32,
    #[prost(int64, repeated, packed="false", tag="2")] participants:Vec<i64>,
    #[prost(bool, tag="3")] persistent:bool,
    #[prost(string, tag="4")] idempotent_id:String,
}
#[derive(Clone, PartialEq, Message)]
struct CreateResult {
    #[prost(message, optional, tag="1")] conversation:Option<Conversation>,
    #[prost(int64, tag="2")] check_code:i64,
    #[prost(string, tag="3")] check_message:String,
    #[prost(int32, tag="5")] status:i32,
}
#[derive(Clone, PartialEq, Message)]
struct ListBody {
    #[prost(int32, tag="1")] sort_type:i32,
    #[prost(int64, tag="2")] cursor:i64,
    #[prost(int64, tag="4")] limit:i64,
    #[prost(bool, tag="8")] with_cold:bool,
}
#[derive(Clone, PartialEq, Message)]
struct HistoryBody {
    #[prost(string, tag="1")] id:String,
    #[prost(int32, tag="2")] kind:i32,
    #[prost(int64, tag="3")] short_id:i64,
    #[prost(int32, tag="4")] direction:i32,
    #[prost(int64, tag="5")] anchor:i64,
    #[prost(int32, tag="6")] limit:i32,
}
#[derive(Clone, PartialEq, Message)]
struct SendBody {
    #[prost(string, tag="1")] id:String,
    #[prost(int32, tag="2")] kind:i32,
    #[prost(int64, tag="3")] short_id:i64,
    #[prost(string, tag="4")] content:String,
    #[prost(map="string, string", tag="5")] ext:HashMap<String,String>,
    #[prost(int32, tag="6")] message_type:i32,
    #[prost(string, tag="7")] ticket:String,
    #[prost(string, tag="8")] client_id:String,
    #[prost(int64, repeated, packed="false", tag="9")] mentioned_users:Vec<i64>,
}
#[derive(Clone, PartialEq, Message)]
struct Response {
    #[prost(int32, tag="3")] status:i32,
    #[prost(string, tag="4")] error:String,
    #[prost(message, optional, tag="6")] body:Option<ResponseBody>,
}
#[derive(Clone, PartialEq, Message)]
struct ResponseBody {
    #[prost(message, optional, tag="609")] create:Option<CreateResult>,
    #[prost(message, optional, tag="100")] send:Option<SendResult>,
    #[prost(message, optional, tag="301")] history:Option<HistoryResult>,
    #[prost(message, optional, tag="2006")] list:Option<ListResult>,
}
#[derive(Clone, PartialEq, Message)]
struct ListResult {
    #[prost(message, repeated, tag="1")] items:Vec<Conversation>,
    #[prost(bool, tag="2")] has_more:bool,
    #[prost(int64, tag="3")] cursor:i64,
}
#[derive(Clone, PartialEq, Message)]
struct Conversation {
    #[prost(string, tag="1")] id:String,
    #[prost(int64, tag="2")] short_id:i64,
    #[prost(int32, tag="3")] kind:i32,
    #[prost(string, tag="4")] ticket:String,
    #[prost(int32, tag="9")] inbox:i32,
    #[prost(int32, tag="10")] badge:i32,
    #[prost(message, optional, tag="50")] core:Option<ConversationCore>,
    #[prost(message, optional, tag="51")] settings:Option<ConversationSettings>,
}
#[derive(Clone, PartialEq, Message)]
struct ConversationCore {
    #[prost(string, tag="5")] name:String,
    #[prost(string, tag="7")] icon:String,
}
#[derive(Clone, PartialEq, Message)]
struct ConversationSettings {
    #[prost(int32, tag="16")] read_badge:i32,
}
#[derive(Clone, PartialEq, Message)]
struct HistoryResult {
    #[prost(message, repeated, tag="1")] items:Vec<WireMessage>,
    #[prost(int64, tag="2")] cursor:i64,
    #[prost(bool, tag="3")] has_more:bool,
}
#[derive(Clone, PartialEq, Message)]
struct WireMessage {
    #[prost(int64, tag="3")] id:i64,
    #[prost(int32, tag="6")] kind:i32,
    #[prost(int64, tag="7")] sender:i64,
    #[prost(string, tag="8")] content:String,
    #[prost(map="string, string", tag="9")] ext:HashMap<String,String>,
    #[prost(int64, tag="10")] time:i64,
}
#[derive(Clone, PartialEq, Message)]
struct SendResult {
    #[prost(int64, tag="1")] id:i64,
    #[prost(int32, tag="3")] status:i32,
    #[prost(string, tag="4")] client_id:String,
    #[prost(int64, tag="5")] check_code:i64,
    #[prost(string, tag="6")] check_message:String,
}

fn request(core:&mut Core, path:&str, cmd:i32, inbox:i32, body:RequestBody)->Result<ResponseBody,String>{
    if core.user_id.is_empty() { core.call("account", &json!({}))?; }
    let credential = core.guard.credential()?;
    let token = credential.ticket.clone();
    let ts_sign = credential.ts_sign.clone();
    let certificate = STANDARD.encode(&credential.client_cert);
    let request_sign = match &body.send {
        Some(message) => core.guard.sign(&format!("content={}&conversation_id={}&conversation_short_id={}",
            message.content, message.id, message.short_id))?,
        None => String::new(),
    };
    let device_id = match core.cookie("tt_webid_v2") { id if !id.is_empty() => id, _ => core.user_id.clone() };
    core.sequence+=1;
    let packet=Request {cmd,sequence:core.sequence,sdk_version:"1.1.3".into(),token,refer:3,inbox,
        body:Some(body),device_id,platform:"douyin_pc".into(),auth_type:4,biz:"douyin_web".into(),access:"web_sdk".into(),
        ts_sign,certificate,request_sign};
    let response=core.client.post(format!("https://imapi.douyin.com/{path}"))
        .header("Origin", "https://www.douyin.com")
        .header("Content-Type","application/x-protobuf").body(packet.encode_to_vec()).send().map_err(network)?;
    if !response.status().is_success(){return Err(format!("私信服务器返回 HTTP {}",response.status().as_u16()));}
    let bytes=response.bytes().map_err(network)?;
    let result=Response::decode(bytes).map_err(|_|"私信协议响应无效，可能需要安全验证")?;
    if result.status!=0 {return Err(format!("私信请求失败：{}（{}），请确认登录状态",result.error,result.status));}
    result.body.ok_or_else(||"私信服务器未返回数据".into())
}
fn short_id(p:&Value)->Result<i64,String>{required(p,"short_id")?.parse().map_err(|_|"会话 ID 无效".into())}

pub fn create_conversation(core:&mut Core,p:&Value)->ApiResult {
    let user:i64=required(p,"user_id")?.parse().map_err(|_|"用户 ID 无效")?;
    if user<=0 {return Err("用户 ID 无效".into());}
    let body=RequestBody {create:Some(CreateBody{kind:1,participants:vec![user],persistent:true,
        idempotent_id:format!("private-{user}")}),..Default::default()};
    let result=request(core,"v2/conversation/create",609,0,body)?.create.ok_or("服务器未返回会话")?;
    if result.status!=0||result.check_code!=0{return Err(format!("无法发起私信：{}（{}）",result.check_message,result.status));}
    let c=result.conversation.ok_or("服务器未确认会话")?;
    if c.id.is_empty()||c.short_id<=0||c.ticket.is_empty(){return Err("服务器返回的会话不完整".into());}
    Ok(json!({"id":c.id,"short_id":c.short_id.to_string(),"type":c.kind,"inbox":c.inbox,"ticket":c.ticket,
        "title":p["name"],"avatar":p["avatar"],"unread":0}))
}
pub fn conversations(core:&mut Core,cursor:&str)->ApiResult {
    let body=RequestBody {list:Some(ListBody{sort_type:4,cursor:cursor.parse().map_err(|_|"分页游标无效")?,limit:50,with_cold:true}),..Default::default()};
    let result=request(core,"v1/conversation/list",2006,1,body)?.list.ok_or("缺少会话列表")?;
    let items:Vec<_>=result.items.into_iter().map(|c|{
        let info=c.core.unwrap_or_default();let title=if info.name.is_empty(){format!("会话 {}",c.short_id)}else{info.name};
        json!({"id":c.id,"short_id":c.short_id.to_string(),"type":c.kind,"inbox":c.inbox,"ticket":c.ticket,
            "title":title,"avatar":info.icon,"unread":(c.badge-c.settings.unwrap_or_default().read_badge).max(0)})
    }).collect();
    Ok(json!({"items":items,"cursor":result.cursor.to_string(),"has_more":result.has_more}))
}
pub fn messages(core:&mut Core,p:&Value)->ApiResult {
    let body=RequestBody{history:Some(HistoryBody{id:required(p,"id")?.into(),kind:p["type"].as_i64().unwrap_or(1) as i32,
        short_id:short_id(p)?,direction:1,anchor:p["cursor"].as_str().and_then(|s|s.parse().ok()).unwrap_or(i64::MAX),limit:50}),..Default::default()};
    let result=request(core,"v1/message/get_by_conversation",301,p["inbox"].as_i64().unwrap_or(1) as i32,body)?.history.ok_or("缺少聊天记录")?;
    let items:Vec<_>=result.items.into_iter().map(|m|{
        let content:Value=serde_json::from_str(&m.content).unwrap_or(Value::Null);
        let text=match m.kind {
            7=>content["text"].as_str().unwrap_or("[无法解析的文字消息]").to_owned(),
            5=>String::new(),27=>"[图片]".into(),_=>format!("[暂不支持的消息类型 {}]",m.kind),
        };
        let images:Vec<String>=if m.kind==5 {let url=crate::api::first_url(&content["url"]);if url.is_empty(){vec![]}else{vec![url]}}else{vec![]};
        json!({"id":m.id.to_string(),"sender":m.sender.to_string(),"type":m.kind,"text":text,"time":m.time,
            "client_id":m.ext.get("s:client_message_id").cloned().unwrap_or_default(),"images":images})
    }).collect();
    Ok(json!({"items":items,"cursor":result.cursor.to_string(),"has_more":result.has_more}))
}
fn text_content(p:&Value)->Result<(Value,Vec<i64>),String>{
    let text=required(p,"text")?;if text.encode_utf16().count()>2000{return Err("消息最多 2000 字".into());}
    let mut users=Vec::new();let mut spans=Vec::new();
    let utf16:Vec<_>=text.encode_utf16().collect();
    for span in p["text_extra"].as_array().into_iter().flatten(){
        let start=span["start"].as_u64().ok_or("提及位置无效")? as usize;
        let end=span["end"].as_u64().ok_or("提及位置无效")? as usize;
        if start>=end||end>utf16.len()||utf16[start]!=b'@' as u16{return Err("提及内容已变化，请重新选择用户".into());}
        let uid: i64=required(span,"user_id")?.parse().map_err(|_|"提及用户标识无效")?;
        users.push(uid);
        spans.push(json!({"start":start,"end":end,"type":1,"info":{"uid":uid.to_string()}}));
    }
    Ok((json!({"text":text,"mention_users":users,"aweType":700,"richTextInfos":spans}),users))
}
fn sticker_content(sticker:&Value)->ApiResult{
    let id:u64=required(sticker,"id")?.parse().map_err(|_|"表情标识无效")?;
    Ok(json!({"aweType":if sticker["type"]==2{501}else{510},"createdAt":0,"display_name":sticker["name"],
        "height":sticker["height"],"width":sticker["width"],"image_id":id,"image_type":"gif","is_card":false,
        "may_show_special_effect":false,"msgHint":"","package_id":0,"updateConversationTime":true,
        "url":{"height":0,"uri":required(sticker,"uri")?,"url_list":[required(sticker,"url")?],"width":0}}))
}
pub fn send(core:&mut Core,p:&Value)->ApiResult {
    let client_id=required(p,"client_id")?;uuid::Uuid::parse_str(client_id).map_err(|_|"消息标识无效")?;
    // Validate the key-bound IM session before uploading any attachment.
    if core.user_id.is_empty(){core.call("account",&json!({}))?;}
    core.guard.credential()?;
    if p.get("image").is_some()&&p.get("sticker").is_some(){return Err("每次只能发送一张图片或一个表情".into());}
    if (p.get("image").is_some()||p.get("sticker").is_some())&&p["text"].as_str().is_some_and(|s|!s.is_empty()){
        return Err("图片和文字需要分别发送".into());
    }
    let (message_type,content,mentioned_users)=if let Some(image)=p.get("image"){
        (27,crate::upload::message_image(core,image)?,Vec::new())
    }else if let Some(sticker)=p.get("sticker"){
        (5,sticker_content(sticker)?,Vec::new())
    }else{let(content,users)=text_content(p)?;(7,content,users)};
    let body=RequestBody {send:Some(SendBody{id:required(p,"id")?.into(),short_id:short_id(p)?,
        kind:p["type"].as_i64().unwrap_or(1) as i32,content:content.to_string(),
        ext:HashMap::from([("s:client_message_id".into(),client_id.to_owned())]),message_type,mentioned_users,
        ticket:required(p,"ticket")?.into(),client_id:client_id.into()}),..Default::default()};
    let result=request(core,"v1/message/send",100,p["inbox"].as_i64().unwrap_or(1) as i32,body)?.send.ok_or("服务器未确认发送，请先刷新聊天记录")?;
    if result.status!=0||result.check_code!=0||result.id==0{return Err(format!("消息未发送：{}（{}）",result.check_message,result.status));}
    if result.client_id!=client_id{return Err("服务器返回的消息标识不一致，请刷新聊天记录".into());}
    Ok(json!({"id":result.id.to_string(),"client_id":client_id,"confirmed":true,"type":message_type}))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn attachments_and_mentions_preserve_official_fields(){
        let (content,users)=text_content(&json!({"text":"😀 @甲 ","text_extra":[{"start":3,"end":5,"user_id":"9223372036854775806"}]})).unwrap();
        assert_eq!(users,vec![i64::MAX-1]);assert_eq!(content["richTextInfos"][0]["start"],3);assert_eq!(content["aweType"],700);
        assert!(text_content(&json!({"text":"no at","text_extra":[{"start":0,"end":2,"user_id":"1"}]})).is_err());
        let sticker=sticker_content(&json!({"id":"9223372036854775806","type":2,"name":"动图","uri":"sticker/1","url":"https://example.com/a.gif"})).unwrap();
        assert_eq!(sticker["image_id"].as_u64(),Some(9223372036854775806));assert_eq!(sticker["aweType"],501);
    }
    #[test]
    fn create_conversation_uses_official_wire_contract() {
        let bytes=[8,1,16,254,255,255,255,255,255,255,255,127,24,1,34,9,116,101,115,116,45,117,115,101,114];
        let decoded=CreateBody::decode(bytes.as_slice()).unwrap();
        assert_eq!(decoded.kind,1);assert_eq!(decoded.participants,vec![i64::MAX-1]);
        assert!(decoded.persistent);assert_eq!(decoded.idempotent_id,"test-user");
        assert_eq!(decoded.encode_to_vec(),bytes);
    }
    #[test]
    fn web_protocol_preserves_64_bit_ids() {
        // Produced by the live web SDK's SendMessageRequestBody encoder.
        let bytes=[10,1,120,16,1,24,255,255,255,255,255,255,255,255,127,34,13,123,34,116,101,120,116,34,58,34,104,105,34,125,48,7,58,1,116,66,1,99];
        let decoded=SendBody::decode(bytes.as_slice()).unwrap();
        assert_eq!(decoded.short_id,i64::MAX);
        assert_eq!(decoded.message_type,7);
        assert_eq!(decoded.client_id,"c");
    }
}
