# 流映 · Lumira

流映（Lumira）是一款面向 Android 的第三方抖音客户端，使用 Kotlin、Jetpack Compose、Miuix 和 Rust 构建。项目与抖音及字节跳动无隶属关系。

## 项目地址

- GitHub：<https://github.com/peacegm365/Lumira>
- GitLab：<https://gitlab.com/FengGuan/lumira>

## 功能

- **内容浏览**：推荐、朋友、关注、精选、搜索、作者主页、作品、收藏和观看历史。
- **视频播放**：Media3 / ExoPlayer、画质与倍速选择、进度拖动、相邻视频预加载和本机媒体缓存。
- **弹幕与互动**：弹幕显示及屏蔽、评论和回复、点赞、收藏、分享、评论图片与表情。
- **账号与消息**：支持抖音官网登录和导入登录状态；提供消息会话与聊天功能。
- **个性化**：主题、底部导航排序、界面缩放、播放器控件、屏蔽词及返回手势设置。

功能依赖抖音服务端接口、账号状态和地区权限，接口变化可能造成部分功能暂不可用。项目不实现视频发布、直播或音视频通话；代码已接入的功能不代表所有场景均已完成设备实测。

## 技术结构

| 模块 | 职责 |
| --- | --- |
| `app` | Android Activity、Miuix Glass UI、导航、设置和页面状态 |
| `core/domain` | 视频、评论等领域模型及数据端口 |
| `core/data` | Android 数据适配器、JNI、Media3 播放器/缓存及媒体保存 |
| `native/src` | Rust 网络请求、签名、数据处理和 JNI 实现 |
| `third_party` | 直接改写或参考项目的许可证文件 |

## 构建

构建环境需要 JDK 21、Android SDK（API 37.2、Build Tools 37.0.0）、Android NDK、Rust 1.90.0 和 `cargo-ndk` 3.5.4。配置 `ANDROID_HOME`、`ANDROID_NDK_HOME`、`ANDROID_NDK_VERSION` 和 Rust 工具链后，在项目根目录执行：

```sh
rustup target add aarch64-linux-android --toolchain 1.90.0
cargo install cargo-ndk --version 3.5.4 --locked
./gradlew :core:data:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

Debug APK 位于 `app/build/outputs/apk/debug/`。当前 Android 构建仅配置 `arm64-v8a`。

## 隐私与免责声明

应用直接连接平台服务，不通过本项目的中转服务器转发账号请求。登录状态保存在应用私有目录。

使用者应遵守所在地法律法规、抖音服务条款和内容版权要求。第三方代码来源与许可证见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。
