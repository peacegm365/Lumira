//! Passport ticket guard used by the current web IM SDK.
//! P-256 keys are generated locally; only the public key enters web requests.
use base64::{engine::general_purpose::STANDARD, Engine};
use reqwest::header::HeaderMap;
use ring::{rand::SystemRandom, signature::{EcdsaKeyPair, KeyPair, ECDSA_P256_SHA256_ASN1_SIGNING}};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

#[derive(Deserialize, Serialize)]
pub struct Credential {
    pub ticket: String,
    pub ts_sign: String,
    pub client_cert: String,
}

pub struct Guard {
    key: EcdsaKeyPair,
    pkcs8: Vec<u8>,
    credential: Option<Credential>,
}

impl Guard {
    pub fn restore(value: &Value) -> Result<Self, String> {
        let rng = SystemRandom::new();
        let pkcs8 = if value.is_null() {
            EcdsaKeyPair::generate_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, &rng)
                .map_err(|_| "无法生成本机认证密钥")?.as_ref().to_vec()
        } else {
            STANDARD.decode(value["key"].as_str().ok_or("本机认证密钥损坏，请重新登录")?)
                .map_err(|_| "本机认证密钥损坏，请重新登录")?
        };
        let key = EcdsaKeyPair::from_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, &pkcs8, &rng)
            .map_err(|_| "本机认证密钥损坏，请重新登录")?;
        let credential: Option<Credential> = serde_json::from_value(value["credential"].clone())
            .map_err(|_| "本机登录凭证损坏，请重新登录")?;
        let guard = Self { key, pkcs8, credential };
        if let Some(credential) = &guard.credential { guard.check(credential)?; }
        Ok(guard)
    }
    pub fn snapshot(&self) -> Value {
        // The whole JNI session is encrypted by Android Keystore before storage.
        json!({"key": STANDARD.encode(&self.pkcs8), "credential": self.credential})
    }
    fn public_key(&self) -> String { STANDARD.encode(self.key.public_key().as_ref()) }
    pub fn client_cookie(&self) -> String {
        STANDARD.encode(json!({
            "bd-ticket-guard-version": 2, "bd-ticket-guard-iteration-version": 1,
            "bd-ticket-guard-ree-public-key": self.public_key(), "bd-ticket-guard-web-version": 2
        }).to_string())
    }
    fn check(&self, value: &Credential) -> Result<(), String> {
        if value.client_cert != format!("pub.{}", self.public_key()) {
            return Err("登录凭证与本机密钥不匹配，请使用扫码重新登录".into());
        }
        if value.ticket.is_empty() || value.ts_sign.is_empty() {
            return Err("服务器未提供完整的登录凭证，请重新登录".into());
        }
        Ok(())
    }
    pub fn accept(&mut self, encoded: &str) -> Result<(), String> {
        if encoded.is_empty() { return Ok(()); }
        if encoded.len() > 32768 { return Err("登录凭证格式无效".into()); }
        let decoded = percent_encoding::percent_decode_str(encoded).decode_utf8().map_err(|_| "登录凭证编码无效")?;
        let bytes = STANDARD.decode(decoded.as_bytes()).map_err(|_| "登录凭证编码无效")?;
        let value: Credential = serde_json::from_slice(&bytes).map_err(|_| "服务器登录凭证格式无效")?;
        self.check(&value)?;
        self.credential = Some(value);
        Ok(())
    }
    pub fn credential(&self) -> Result<&Credential, String> {
        self.credential.as_ref().ok_or_else(|| "此登录状态无法用于私信，请使用扫码重新登录".into())
    }
    pub fn sign(&self, content: &str) -> Result<String, String> {
        let signature = self.key.sign(&SystemRandom::new(), content.as_bytes()).map_err(|_| "本机认证签名失败")?;
        Ok(STANDARD.encode(signature.as_ref()))
    }
    pub fn headers(&self, path: &str, now: u64) -> Result<HeaderMap, String> {
        let mut headers = HeaderMap::new();
        for (name, value) in [("bd-ticket-guard-version", "2"), ("bd-ticket-guard-iteration-version", "1"),
            ("bd-ticket-guard-web-version", "2"), ("bd-ticket-guard-web-sign-type", "0")] {
            headers.insert(name, value.parse().map_err(|_| "认证请求头无效")?);
        }
        headers.insert("bd-ticket-guard-ree-public-key", self.public_key().parse().map_err(|_| "认证公钥无效")?);
        if let Some(credential) = &self.credential {
            let signature = self.sign(&format!("ticket={}&path={path}&timestamp={now}", credential.ticket))?;
            let client_data = json!({"ts_sign": credential.ts_sign, "req_content": "ticket,path,timestamp",
                "req_sign": signature, "timestamp": now});
            headers.insert("bd-ticket-guard-client-data", STANDARD.encode(client_data.to_string()).parse().map_err(|_| "认证请求头无效")?);
        }
        Ok(headers)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use ring::signature::{UnparsedPublicKey, ECDSA_P256_SHA256_ASN1};

    #[test]
    fn certificate_and_signature_remain_bound_to_persisted_key() {
        let mut guard = Guard::restore(&Value::Null).unwrap();
        let cert = format!("pub.{}", guard.public_key());
        let encoded = STANDARD.encode(json!({"ticket":"test-ticket", "ts_sign":"ts.2.test", "client_cert":cert}).to_string());
        guard.accept(&encoded).unwrap();
        let restored = Guard::restore(&guard.snapshot()).unwrap();
        let content = "content={\"text\":\"hello\"}&conversation_id=0:1&conversation_short_id=9223372036854775807";
        let signature = STANDARD.decode(restored.sign(content).unwrap()).unwrap();
        UnparsedPublicKey::new(&ECDSA_P256_SHA256_ASN1, guard.key.public_key()).verify(content.as_bytes(), &signature).unwrap();
        assert_eq!(restored.credential().unwrap().ticket, "test-ticket");
        assert!(Guard::restore(&Value::Null).unwrap().accept(&encoded).is_err());
    }
}
