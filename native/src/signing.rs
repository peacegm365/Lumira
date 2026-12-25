// A-Bogus byte layout and stream transform adapted from F2, Copyright JohnserfSeed.
// Apache-2.0; see third_party/F2-LICENSE and THIRD_PARTY_NOTICES.md.
// Ported to Rust with explicit bytes, caller-supplied clock and random prefix.
use sm3::{Digest, Sm3};

const ALPHABET: &[u8; 64] = b"Dkdpgh2ZmsQB80/MfvV36XI1R45-WUAlEixNLwoqYTOPuzKFjJnry79HbGcaStCe";
const UA_ALPHABET: &[u8; 64] = b"ckdp1h4ZKsUB80/Mfvw36XIgR25+WQAlEi7NLboqYTOPuzmFjJnryx9HVGDaStCe";
const ORDER: [usize; 44] = [18,20,52,26,30,34,58,38,40,53,42,21,27,54,55,31,35,57,39,41,43,22,28,32,60,36,23,29,33,37,44,45,59,46,47,48,49,50,24,25,65,66,70,71];
const STREAM: [u8; 256] = [121,243,55,234,103,36,47,228,30,231,106,6,115,95,78,101,250,207,198,50,139,227,220,105,97,143,34,28,194,215,18,100,159,160,43,8,169,217,180,120,247,45,90,11,27,197,46,3,84,72,5,68,62,56,221,75,144,79,73,161,178,81,64,187,134,117,186,118,16,241,130,71,89,147,122,129,65,40,88,150,110,219,199,255,181,254,48,4,195,248,208,32,116,167,69,201,17,124,125,104,96,83,80,127,236,108,154,126,204,15,20,135,112,158,13,1,188,164,210,237,222,98,212,77,253,42,170,202,26,22,29,182,251,10,173,152,58,138,54,141,185,33,157,31,252,132,233,235,102,196,191,223,240,148,39,123,92,82,128,109,57,24,38,113,209,245,2,119,153,229,189,214,230,174,232,63,52,205,86,140,66,175,111,171,246,133,238,193,99,60,74,91,225,51,76,37,145,211,166,151,213,206,0,200,244,176,218,44,184,172,49,216,93,168,53,21,183,41,67,85,224,155,226,242,87,177,146,70,190,12,162,19,137,114,25,165,163,192,23,59,9,94,179,107,35,7,142,131,239,203,149,136,61,249,14,156];

fn encode(bytes: &[u8], alphabet: &[u8; 64]) -> String {
    let mut out = String::with_capacity(bytes.len().div_ceil(3) * 4);
    for block in bytes.chunks(3) {
        let n = ((block[0] as u32) << 16) | ((block.get(1).copied().unwrap_or(0) as u32) << 8)
            | block.get(2).copied().unwrap_or(0) as u32;
        for index in 0..4 {
            out.push(if index <= block.len() { alphabet[((n >> (18 - index * 6)) & 63) as usize] as char } else { '=' });
        }
    }
    out
}

fn rc4(bytes: &[u8]) -> Vec<u8> {
    let key = [0usize, 1, 14];
    let mut state = std::array::from_fn::<_, 256, _>(|i| i as u8);
    let mut j = 0;
    for i in 0..256 { j = (j + state[i] as usize + key[i % 3]) & 255; state.swap(i, j); }
    let (mut i, mut j) = (0usize, 0usize);
    bytes.iter().map(|b| {
        i = (i + 1) & 255; j = (j + state[i] as usize) & 255; state.swap(i, j);
        b ^ state[(state[i] as usize + state[j] as usize) & 255]
    }).collect()
}

pub fn sign(query: &str, body: &str, ua: &str, fingerprint: &str, start: u64, end: u64, random: [u16; 3]) -> String {
    let q = Sm3::digest(Sm3::digest(format!("{query}cus").as_bytes()));
    let b = Sm3::digest(Sm3::digest(format!("{body}cus").as_bytes()));
    let u = Sm3::digest(encode(&rc4(ua.as_bytes()), UA_ALPHABET).as_bytes());
    let mut values = [0u8; 72];
    values[18] = 44;
    for (offset, shift) in [24,16,8,0,32,40].into_iter().enumerate() { values[20 + offset] = (start >> shift) as u8; }
    values[31] = 1; values[37] = 14;
    values[38] = q[21]; values[39] = q[22]; values[40] = b[21]; values[41] = b[22];
    values[42] = u[23]; values[43] = u[24];
    for (offset, shift) in [24,16,8,0].into_iter().enumerate() { values[44 + offset] = (end >> shift) as u8; }
    values[48] = 3; values[49] = (end >> 32) as u8; values[50] = (end >> 40) as u8;
    values[57] = 6383u16 as u8; values[58] = (6383u16 >> 8) as u8;
    values[65] = fingerprint.len() as u8;
    let mut plaintext: Vec<_> = ORDER.iter().map(|i| values[*i]).collect();
    plaintext.extend_from_slice(fingerprint.as_bytes());
    plaintext.push(ORDER.iter().fold(0, |xor, i| xor ^ values[*i]));
    let mut output = Vec::with_capacity(12 + plaintext.len());
    for r in random { let r = r % 10000; output.extend_from_slice(&[
        (r as u8 & 170) | 1, (r as u8 & 85) | 2, ((r >> 8) as u8 & 170) | 5, ((r >> 8) as u8 & 85) | 40]); }
    let mut stream = STREAM;
    let mut index_b = stream[1] as usize;
    let mut initial = stream[index_b] as usize;
    stream[1] = initial as u8; stream[index_b] = index_b as u8;
    let mut value_e = 0usize;
    for (i, byte) in plaintext.into_iter().enumerate() {
        let n = if i == 0 { index_b + initial } else { initial + value_e } & 255;
        output.push(byte ^ stream[n]);
        let next = (i + 2) & 255;
        value_e = stream[next] as usize;
        let sum = (index_b + value_e) & 255;
        initial = stream[sum] as usize;
        stream[sum] = stream[next]; stream[next] = initial as u8; index_b = sum;
    }
    encode(&output, ALPHABET)
}


// Match encodeURIComponent before either request signature is calculated.
pub fn canonical_query(url: &reqwest::Url) -> String {
    use percent_encoding::{utf8_percent_encode, NON_ALPHANUMERIC};
    const COMPONENT: &percent_encoding::AsciiSet = &NON_ALPHANUMERIC
        .remove(b'-').remove(b'_').remove(b'.').remove(b'~')
        .remove(b'!').remove(b'*').remove(b'\'').remove(b'(').remove(b')');
    url.query_pairs().map(|(key, value)| {
        format!("{}={}", utf8_percent_encode(&key, COMPONENT), utf8_percent_encode(&value, COMPONENT))
    }).collect::<Vec<_>>().join("&")
}

// SecSDK runs after A-Bogus. No query fields may be appended after this step.
pub fn web_sign(url: &mut reqwest::Url, visitor: &str, timestamp: u64) -> String {
    let mut query = canonical_query(url);
    if !query.is_empty() { query.push('&'); }
    query.push_str(&format!("timestamp={timestamp}"));
    let plaintext = format!("{visitor}_{timestamp}_A96D855A08C0A9707F8BEF0D9A527E4E_{query}");
    let signature = format!("{:x}", md5::Md5::digest(plaintext.as_bytes()));
    url.set_query(Some(&format!("{query}&x-secsdk-web-signature={signature}")));
    signature
}

// Visitor challenge algorithm reference: saermart/DouyinLiveWebFetcher ac_signature.py.
// AGPL-3.0; see third_party/DouyinLiveWebFetcher-LICENSE and THIRD_PARTY_NOTICES.md.
// Homepage visitor challenge: the 46-bit clock/site value and two 16-bit
// nonce/UA hashes are emitted as 6-bit symbols, followed by a byte checksum.
pub fn visitor_sign(site: &str, nonce: &str, ua: &str, timestamp: u64) -> String {
    fn hash(text: &str, seed: u32, xor: bool) -> u32 {
        text.encode_utf16().fold(seed, |value, unit| {
            if xor { (value ^ u32::from(unit)).wrapping_mul(65599) }
            else { value.wrapping_mul(65599).wrapping_add(u32::from(unit)) }
        })
    }
    const SYMBOLS: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-.";
    let site_hash = hash(site, hash(&timestamp.to_string(), 0, true), true) % 65521;
    let clock = (0x2030u64 << 32) | (timestamp ^ u64::from(site_hash) * 65521);
    let seed = hash(&clock.to_string(), 0, true);
    let identity = (u64::from(hash(ua, seed, true) % 65521) << 16)
        | u64::from(hash(nonce, seed, true) % 65521);
    let mut output = String::from("_02B4Z6wo00f01");
    let sections = [clock >> 2, (clock << 28) | ((clock >> 32) >> 4),
        ((clock >> 32) << 26) | ((582085784 ^ clock) >> 6), identity >> 2,
        (identity << 28) | ((524576 ^ clock) >> 4), u64::from(site_hash)];
    for (index, value) in sections.into_iter().enumerate() {
        if index == 3 { output.push(SYMBOLS[((582085784 ^ clock) & 63) as usize] as char); }
        for shift in [24, 18, 12, 6, 0] { output.push(SYMBOLS[((value >> shift) & 63) as usize] as char); }
    }
    let checksum = hash(&output, 0, false) as u8;
    output.push_str(&format!("{checksum:02x}"));
    output
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn matches_visitor_challenge_reference() {
        assert_eq!(visitor_sign(crate::api::HOME, "0123456789abcdef01234", crate::api::UA, 1797550000),
            "_02B4Z6wo00f01.a5C0wAAIDDfH65LzUTi8v2mQ.AAJaTcd");
    }
    #[test]
    fn matches_official_secsdk_query_and_digest() {
        let mut url = reqwest::Url::parse("https://www.douyin.com/aweme/v1/web/aweme/post/?aid=6383&uifid=operit-probe&a_bogus=test%2Bsign%3D&value=hello+world").unwrap();
        assert_eq!(web_sign(&mut url, "operit-probe", 1797597260), "85e2a7c3c562fb746dd3a839199138c6");
        assert_eq!(url.query().unwrap(), "aid=6383&uifid=operit-probe&a_bogus=test%2Bsign%3D&value=hello%20world&timestamp=1797597260&x-secsdk-web-signature=85e2a7c3c562fb746dd3a839199138c6");
    }
    #[test]
    fn matches_f2_reference_vector() {
        let result=sign("aid=6383&keyword=%E7%8C%AB","aweme_id=123&type=1",crate::api::UA,
            crate::api::FINGERPRINT,1797550000123,1797550000124,[1234,5678,9012]);
        assert_eq!(result,"E7mhBdu2krjihxWT5fQLfY3q61/hYkbq0SVkMD2fvjaGu639HMPa9exogftvA1SjFT/nIegjy4hbO3xprQC9MZwf7Wsx/2CZQg00t-P2so0j53intL6mE0hN4kb3SFlm5XNAEOk0y75nFmT0Wo9cmhK4bfebYyg6ifLGKVxnZjG89yu=");
    }
}
