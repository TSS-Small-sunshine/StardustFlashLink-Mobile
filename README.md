# 星尘闪连 StardustFlashLink · Mobile

Android 版校园网（Dr.COM / ePortal）自动登录客户端。原生 Kotlin + Jetpack Compose，零第三方业务依赖。

> 上游产品线：[`StardustFlashLink`](https://github.com/TSS-Small-sunshine/StardustFlashLink)（Windows 2.x Vega / 3.0 Altair）。
> 本仓库是独立的移动端产品，版本与仓库独立演进。

## 当前状态

| 项 | 状态 |
| --- | --- |
| 认证协议 | ✅ 2026-11-30 真机验证通过（见 [docs/认证协议.md](docs/认证协议.md)） |
| 协议层 `:core` | ✅ 纯 Kotlin + 单测（参数解析 / URL 拼装 / JSONP 解析 / 退避） |
| Compose UI | 🚧 单页 MVP（状态卡片 + 账号配置 + 日志） |
| 前台服务 / 保活 | 🚧 通知骨架，状态机待接 |
| HyperOS 适配 | 🚧 清单已列（见 [docs/保活-HyperOS.md](docs/保活-HyperOS.md)） |

## 目录

```
StardustFlashLink-Mobile/
├── app/                 Compose UI + Android 平台代码
├── core/                认证协议纯 Kotlin 模块（无 Android 依赖，可单测）
├── docs/                协议 / 版本 / 保活 / 交接文档
├── legacy-v1.6/         旧实现归档（v1.6，含其 docs 与 CI，仅供查阅，不参与构建）
└── gradle/              版本目录 + wrapper
```

## 打开与构建

用 Android Studio / IntelliJ IDEA 直接 `Open` 本目录即可（标准 Gradle 工程）。

```bash
# 只跑协议层单测（最快，不需要真机）
./gradlew :core:test

# 编译 APK
./gradlew :app:assembleDebug
```

本机环境要求：JDK 17、Android SDK 34（`local.properties` 里配 `sdk.dir`）。

## 版本

版本号规则沿用 Windows 线的四段式，但代号独立：**北斗七星系列**。
当前：`2.0.0.0` — **天枢 Dubhe**。详见 [docs/VERSIONING.md](docs/VERSIONING.md)。

## 免责声明

仅供为自有账号做正常的校园网上网认证使用。遵守所在学校的网络管理规定。
