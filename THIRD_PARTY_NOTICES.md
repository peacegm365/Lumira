# 第三方代码说明

`native/src/signing.rs` 的 A-Bogus 字节布局、字母表和流变换根据 [F2 的 abogus.py](https://github.com/Johnserf-Seed/f2/blob/main/f2/utils/abogus.py) 改写，原作者为 JohnserfSeed，采用 Apache License 2.0。完整许可证保存在 [third_party/F2-LICENSE](third_party/F2-LICENSE)。

项目将这部分实现从 Python 改写为 Rust，使用 `sm3` crate 计算摘要，改为显式字节处理，由调用者传入时间、浏览器参数与随机前缀，并加入固定输入的参考向量测试。本轮 A-Bogus、访客挑战与 SecSDK 签名固定向量测试已通过，当前 Rust 数据层也已实际取得公开作者作品及评论元信息。

Miuix、AndroidX、Media3、Coil 及 Cargo 依赖由各自的软件包管理器引入，使用各自的许可证；这里记录的是本仓库直接改写的代码来源。二维码由抖音官网当前登录 SDK 在官方 HTTPS 页面生成，仓库未复制或重新编码官网登录二维码；ZXing 依赖已移除。

`native/src/signing.rs` 中 `visitor_sign` 的算法参考 [saermart/DouyinLiveWebFetcher 的 ac_signature.py](https://github.com/saermart/DouyinLiveWebFetcher/blob/main/ac_signature.py)，原仓库采用 GNU AGPL 3.0，完整许可证保存在 [third_party/DouyinLiveWebFetcher-LICENSE](third_party/DouyinLiveWebFetcher-LICENSE)。本项目将该访客挑战算法改写为显式无符号整数与 UTF-16 哈希的 Rust 实现，参数由调用方传入；本次改动日期为 2026-12-18。

`web_sign` 的查询参数编码、时间戳、MD5 明文结构和固定协议常量由官网 `runtime_bundler_34.js` 的 `webSignUrl` 输出核对；使用 RustCrypto 的 `md-5` 计算摘要。没有复制官方运行时代码，也没有把浏览器会话中的 Cookie 或访客标识写入工程。
