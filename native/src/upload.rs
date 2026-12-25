use crate::api::{Core, ApiResult, network, required, now_ms};
use percent_encoding::{utf8_percent_encode, NON_ALPHANUMERIC};
use ring::{digest::{digest,SHA256}, hmac};
use serde_json::{json,Value};
use std::{collections::BTreeMap,fs};
const ENCODE: &percent_encoding::AsciiSet = &NON_ALPHANUMERIC.remove(b'-').remove(b'_').remove(b'.').remove(b'~');
fn hex(bytes:&[u8])->String{bytes.iter().map(|b|format!("{b:02x}")).collect()}
fn sha(bytes:&[u8])->String{hex(digest(&SHA256,bytes).as_ref())}
fn mac(key:&[u8],data:&str)->Vec<u8>{hmac::sign(&hmac::Key::new(hmac::HMAC_SHA256,key),data.as_bytes()).as_ref().to_vec()}
fn date()->String {
    let seconds=(now_ms()/1000) as i64;let days=seconds/86400;let daytime=seconds%86400;
    let z=days+719468;let era=z/146097;let doe=z-era*146097;let yoe=(doe-doe/1460+doe/36524-doe/146096)/365;
    let mut year=yoe+era*400;let doy=doe-(365*yoe+yoe/4-yoe/100);let mp=(5*doy+2)/153;
    let day=doy-(153*mp+2)/5+1;let month=mp+if mp<10{3}else{-9};if month<=2{year+=1;}
    format!("{year:04}{month:02}{day:02}T{:02}{:02}{:02}Z",daytime/3600,daytime%3600/60,daytime%60)
}
fn signed(core:&Core,token:&Value,service:&str,params:&[(&str,String)],post:bool,body:Option<Value>)->ApiResult {
    let access=token["access_key"].as_str().or_else(||token["access_key_id"].as_str()).ok_or("上传授权缺少 AccessKey")?;
    let secret=token["secret_key"].as_str().or_else(||token["secret_access_key"].as_str()).ok_or("上传授权缺少密钥")?;
    let session=required(token,"session_token")?;let timestamp=date();let day=&timestamp[..8];
    let query=params.iter().map(|(k,v)|(k.to_string(),v.to_owned())).collect::<BTreeMap<_,_>>().iter()
        .map(|(k,v)|format!("{}={}",utf8_percent_encode(k,ENCODE),utf8_percent_encode(v,ENCODE))).collect::<Vec<_>>().join("&");
    let payload=body.as_ref().map(Value::to_string).unwrap_or_default();let hash=sha(payload.as_bytes());
    let mut headers=BTreeMap::from([("x-amz-date",timestamp.clone()),("x-amz-security-token",session.to_owned())]);
    if body.is_some(){headers.insert("x-amz-content-sha256",hash.clone());}
    let canonical_headers=headers.iter().map(|(k,v)|format!("{k}:{v}\n")).collect::<String>();
    let signed_headers=headers.keys().copied().collect::<Vec<_>>().join(";");
    let canonical=format!("{}\n/\n{query}\n{canonical_headers}\n{signed_headers}\n{hash}",if post{"POST"}else{"GET"});
    let scope=format!("{day}/cn-north-1/{service}/aws4_request");
    let to_sign=format!("AWS4-HMAC-SHA256\n{timestamp}\n{scope}\n{}",sha(canonical.as_bytes()));
    let key=mac(format!("AWS4{secret}").as_bytes(),day);let key=mac(&key,"cn-north-1");let key=mac(&key,service);let key=mac(&key,"aws4_request");
    let auth=format!("AWS4-HMAC-SHA256 Credential={access}/{scope}, SignedHeaders={signed_headers}, Signature={}",hex(&mac(&key,&to_sign)));
    let url=format!("https://{service}.bytedanceapi.com/?{query}");
    let mut request=if post{core.client.post(url)}else{core.client.get(url)};
    for (key,value) in headers{request=request.header(key,value);}
    request=request.header("Authorization",auth);
    if body.is_some(){request=request.header("Content-Type","application/json").body(payload);}
    let value=Core::json(request.send().map_err(network)?)?;
    if !value["ResponseMetadata"]["Error"].is_null(){return Err("图片服务拒绝上传，请重新登录后重试".into());}
    Ok(value)
}
fn crc32(bytes:&[u8])->u32 {let mut crc=!0u32;for byte in bytes {crc^=*byte as u32;for _ in 0..8 {crc=(crc>>1)^if crc&1==1{0xEDB88320}else{0};}}!crc}
fn read(p:&Value)->Result<Vec<u8>,String>{
    let path=required(p,"path")?;let metadata=fs::metadata(path).map_err(|_|"待发送图片已不可用，请重新选择")?;
    if metadata.len()==0||metadata.len()>20*1024*1024{return Err("图片大小无效，最大支持 20 MB".into());}
    fs::read(path).map_err(|_|"无法读取待发送图片".into())
}
fn put(core:&Core,address:&Value,host:&str,bytes:Vec<u8>)->Result<(),String>{
    let store=&address["StoreInfos"][0];
    let base=if host.starts_with("https://"){host.to_owned()}else{format!("https://{host}")};
    let mut request=core.client.put(format!("{}/{}",base.trim_end_matches('/'),required(store,"StoreUri")?))
        .header("Authorization",required(store,"Auth")?).header("Content-Type","application/octet-stream")
        .header("Content-CRC32",format!("{:08x}",crc32(&bytes)))
        .header("X-Storage-U",utf8_percent_encode(&core.user_id,ENCODE).to_string());
    if let Some(headers)=address["UploadHeader"].as_object(){for (name,value) in headers {if let Some(value)=value.as_str(){request=request.header(name.as_str(),value);}}}
    let response=request.body(bytes).send().map_err(network)?.error_for_status().map_err(network)?;
    let uploaded:Value=response.json().map_err(network)?;
    if uploaded.get("code").and_then(Value::as_i64).is_some_and(|v|v!=2000&&v!=0)
        || uploaded.get("success").and_then(Value::as_i64).is_some_and(|v|v!=0){return Err("图片上传未完成".into());}
    Ok(())
}
pub fn comment_image(core:&mut Core,p:&Value)->ApiResult {
    let bytes=read(p)?;
    let auth=core.api("/aweme/v1/web/comment/upload/auth/",&[("content_type","0".into())],None)?;
    let service=required(&auth,"service_id")?.to_owned();
    let apply=signed(core,&auth,"imagex",&[("Action","ApplyImageUpload".into()),("Version","2018-08-01".into()),("ServiceId",service.clone())],false,None)?;
    let address=&apply["Result"]["UploadAddress"];let uri=required(&address["StoreInfos"][0],"StoreUri")?;
    put(core,address,address["UploadHosts"][0].as_str().ok_or("未返回图片上传地址")?,bytes)?;
    let committed=signed(core,&auth,"imagex",&[("Action","CommitImageUpload".into()),("Version","2018-08-01".into()),
        ("ServiceId",service),("SessionKey",required(address,"SessionKey")?.into())],true,None)?;
    let result=&committed["Result"]["Results"][0];
    if result["Uri"].as_str()!=Some(uri){return Err("图片服务未确认上传结果".into());}
    Ok(json!({"uri":uri,"width":result.get("ImageWidth").unwrap_or(&p["width"]),"height":result.get("ImageHeight").unwrap_or(&p["height"]),
        "format":result["ImageFormat"].as_str().ok_or("图片服务未返回图片格式")?}))
}
pub fn message_image(core:&mut Core,p:&Value)->ApiResult {
    let bytes=read(p)?;let gif=bytes.starts_with(b"GIF87a")||bytes.starts_with(b"GIF89a");
    let auth=core.api("/aweme/v1/web/im/upload/config/v2",&[],None)?;
    let token=&auth["public_image_config"];let space=required(token,"space_name")?.to_owned();
    let apply=signed(core,token,"vod",&[("Action","ApplyUploadInner".into()),("Version","2020-11-19".into()),
        ("SpaceName",space.clone()),("FileType","image".into()),("IsInner","1".into()),("FileSize",bytes.len().to_string())],false,None)?;
    let address=&apply["Result"]["InnerUploadAddress"]["UploadNodes"][0];
    put(core,address,required(address,"UploadHost")?,bytes)?;
    let policy=if gif {json!({"policy-set":"still","still-width":"480","still-height":"480"})}else{json!({"policy-set":"check,thumb,medium,large"})};
    let committed=signed(core,token,"vod",&[("Action","CommitUploadInner".into()),("Version","2020-11-19".into()),("SpaceName",space)],true,
        Some(json!({"SessionKey":required(address,"SessionKey")?,"Functions":[{"name":"Encryption","input":{"Config":{"copies":"cipher_v2"},"PolicyParams":policy}}]})))?;
    let encryption=&committed["Result"]["Results"][0]["Encryption"];let extra=&encryption["Extra"];
    let size=crate::api::string(&extra["img_size"]).parse::<u64>().map_err(|_|"图片加密结果不完整")?;
    let width=crate::api::string(&extra["img_width"]).parse::<u64>().map_err(|_|"图片加密结果不完整")?;
    let height=crate::api::string(&extra["img_height"]).parse::<u64>().map_err(|_|"图片加密结果不完整")?;
    let md5=required(encryption,"SourceMd5")?;
    Ok(json!({"resource_url":{"oid":required(encryption,"Uri")?,"skey":required(encryption,"SecretKey")?,"data_size":size,"md5":md5},
        "cover_height":height,"cover_width":width,"check_pics":[],"md5":md5,"from_gallery":1,"aweType":if gif{2703}else{2702}}))
}
