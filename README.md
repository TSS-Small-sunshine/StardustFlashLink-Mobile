# 星尘闪连 StardustFlashLink · Mobile

Android 版校园网（Dr.COM / ePortal）自动登录客户端。原生 Kotlin + Jetpack Compose，零第三方业务依赖。

> 上游产品线：[`StardustFlashLink`](https://github.com/TSS-Small-sunshine/StardustFlashLink)（Windows 2.x Vega / 3.0 Altair）。
> 本仓库是独立的移动端产品，版本与仓库独立演进。

## 当前状态

| 项 | 状态 |
| --- | --- |
| 认证协议 | ✅ 2026-11-30 真机验证通过（见 [docs/认证协议.md](docs/认证协议.md)） |
| 协议层 `:core` | ✅ 纯 Kotlin + 109 项单测（参数解析 / URL 拼装 / JSONP / 退避 / 方案 / 守卫 / 指标） |
| 运营商后缀 | ✅ `@yd` / `@dx` / `@lt`（默认校园用户，行为不变） |
| 多套配置方案 | ✅ 方案只装位置相关字段，可按 Wi-Fi 自动切换（账号密码不进方案） |
| 网络位置守卫 | ✅ SSID / 网段白名单，fail-open；不在校园网不发认证请求 |
| Compose UI | ✅ 参照 FlClash 的移动端语言：悬浮底栏 4 tab（状态 / 配置 / 日志 / 关于）+ 品牌 logo + 外观设置（主题 / 底栏 / 动画） |
| 前台服务 / 保活 | ✅ 状态机（探测 → 发现 → 登录 → 退避）+ 换网立即重试 + Doze 兜底闹钟 |
| 日志 / 诊断 | ✅ 文件日志（512 KB × 3 轮转，自动脱敏）+ 导出 + 脱敏诊断包 |
| 连接质量 | ✅ 在线率 / 掉线重登 / 平均恢复耗时（近 7 天，从日志推导） |
| 密码存储 | ✅ Android Keystore AES-256-GCM 加密（明文自动迁移） |
| HyperOS 适配 | ✅ 引导页 + 清单（见 [docs/保活-HyperOS.md](docs/保活-HyperOS.md)） |

## 目录

```
StardustFlashLink-Mobile/
├── app/                 Compose UI + Android 平台代码
├── core/                认证协议纯 Kotlin 模块（无 Android 依赖，可单测）
├── docs/                协议 / 版本 / 保活 / 交接文档
├── scripts/             本地工具（build-test-apk.ps1：release 优化 + debug 签名的自测包）
├── legacy-v1.6/         旧实现归档（v1.6，含其 docs 与 CI，仅供查阅，不参与构建）
└── gradle/              版本目录 + wrapper
```

## 分支

| 分支 | 定位 | 合入方式 |
| --- | --- | --- |
| `main` | 稳定线（发布 tag 落在这里） | **只能 PR**：必需检查 `PR Gate` + `PR Bot`，squash 合并 |
| `alpha` | 开发线 | **只能 PR**：同上 |
| `1.0` | 冻结维护（暂停功能开发） | v1.6 及以前的老实现（`legacy-v1.6/` 同源），仅安全 / 打包修复；走 PR + 自带 CI |

日常：`feat/…` `fix/…` 分支 → PR 到 `alpha` → 合并时 squash（一条 PR = 一个提交）。
发布：`alpha` 绿 → 打 tag `v{x.y.z.s}` → `release/…` PR 到 `main`。
流程细节（机器人规则、保护配置、应急通道、FAQ）见 [docs/PR-WORKFLOW.md](docs/PR-WORKFLOW.md)。

## 打开与构建

用 Android Studio / IntelliJ IDEA 直接 `Open` 本目录即可（标准 Gradle 工程）。

```bash
# 只跑协议层单测（最快，不需要真机）
./gradlew :core:test

# 编译 APK
./gradlew :app:assembleDebug
```

本机环境要求：JDK 17、Android SDK 34（`local.properties` 里配 `sdk.dir`）。

### 性能对比 / 测试包

debug APK 不跑 R8、带调试钩子，Compose 在 debug 下会明显更卡；看流畅度请用 release 构建。
仓库带一个本地脚本，产出「release 优化 + debug 签名」的自测包（**只能自测，不能分发**）：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\build-test-apk.ps1
# 产物：build/test-apk/StardustFlashLink-Mobile-release-test-<时间戳>.apk
```

## 版本

版本号规则沿用 Windows 线的四段式，但代号独立：**北斗七星系列**。
当前：`2.0.2.0` — **天枢 Dubhe**。详见 [docs/VERSIONING.md](docs/VERSIONING.md)。

## 免责声明

仅供为自有账号做正常的校园网上网认证使用。遵守所在学校的网络管理规定。
