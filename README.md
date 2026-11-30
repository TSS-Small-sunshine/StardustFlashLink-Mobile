<h1 align="center">星尘闪连 · Mobile（Android）</h1>

<p align="center">
  <b>StardustFlashLink-Mobile</b> · 校园网（Dr.COM / ePortal）自动登录客户端 —— 原生 Kotlin + Jetpack Compose
</p>

<p align="center">
  <img src="https://img.shields.io/badge/%E7%89%88%E6%9C%AC-2.0.3.0%20%E5%A4%A9%E6%9E%A2%20Dubhe-blue?style=flat-square" alt="version"/>
  <img src="https://img.shields.io/badge/%E5%B9%B3%E5%8F%B0-Android%208.0%2B%20(API%2026)-green?style=flat-square" alt="android"/>
  <img src="https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="kotlin"/>
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="compose"/>
  <img src="https://img.shields.io/badge/%E4%BE%9D%E8%B5%96-JDK%20%2B%20AndroidX%20%E9%9B%B6%E7%AC%AC%E4%B8%89%E6%96%B9%E4%B8%9A%E5%8A%A1%E5%BA%93-success?style=flat-square" alt="zero deps"/>
</p>

> ## ⚠️ 使用前必读
>
> - **仅供本人账号**做正常的校园网认证。**不要**用于他人账号、账号共享、绕过计费 / 限速 / 认证。
> - 认证接口是 **明文 HTTP**（协议本身如此），同一 Wi-Fi 下的其他人可能嗅探到流量；
>   不要在公共 / 不可信 Wi-Fi 上使用，也不要在意这些风险之外的场景依赖它。
> - 使用本软件可能违反你所在学校的网络管理规定，**后果自负**；作者不提供任何担保。
> - 密码只存在**本机**（Android Keystore 加密），日志与诊断包**默认脱敏**；
>   **不要把带真实学号 / 密码的截图或日志发到任何公开地方**（含 issue / 仓库）。
> - 后台保活受厂商限制（HyperOS / MIUI 尤其严格），**不保证**一定不掉线。

<details>
<summary>📑 目录</summary>

- [这是什么](#这是什么)
- [快速开始](#快速开始)
- [界面](#界面)
- [配置与隐私](#配置与隐私)
- [校园网协议要点](#校园网协议要点)
- [测试环境与验证记录](#测试环境与验证记录)
- [已知限制](#已知限制)
- [分支、PR 与发布](#分支pr-与发布)
- [文档索引](#文档索引)
- [免责声明](#免责声明)
</details>

---

## 这是什么

「星尘闪连」的 **Android 原生客户端**：把 PC 线（`StardustFlashLink`，Windows 2.x / 3.x）已经验证过的
认证协议与功能搬到手机上，**手机与电脑可以同时在线**（登录走 REST 的终端类型分槽位，不会互相踢）。

- **零第三方业务依赖**：协议层只用 JDK 标准库；UI 只用 AndroidX / Compose；不引 OkHttp / Retrofit / navigation-compose
- **密码落盘即加密**：Android Keystore（AES-256-GCM），旧版明文密码自动迁移并清除
- **协议参数逐字对齐真机抓包**：`,1,` 前缀、`terminal_type=2`、密码百分号编码、从门户 302 拿 AC / MAC
- **登录只走 `:801/eportal/portal/login`**：老式 `/drcom/login` 是单会话语义，会把你的电脑顶下线，本项目**禁用**

| 能力 | 状态 |
| --- | --- |
| 认证协议（发现 / 登录 / 在线探测） | ✅ 2026-11-30 真机验证（见 [docs/认证协议.md](docs/认证协议.md)） |
| 常驻保活（状态机 / 换网即醒 / Doze 兜底闹钟） | ✅ |
| 运营商后缀（`@yd` / `@dx` / `@lt`，可随方案切换） | ✅ |
| 配置方案（教室 / 宿舍 …，按 Wi-Fi 自动切，账号密码不进方案） | ✅ |
| 网络位置守卫（SSID / 网段白名单，fail-open） | ✅ |
| 日志（落盘 512 KB × 3 轮转、自动脱敏、导出、脱敏诊断包） | ✅ |
| 连接质量（在线率 / 掉线重登 / 平均恢复耗时，近 7 天） | ✅ |
| 配置导入导出（不含密码）、测试连接 | ✅ |
| 外观（主题 / 底栏 / 切换动画）与 HyperOS 保活引导 | ✅ |

> 上游 Windows 线：[`StardustFlashLink`](https://github.com/TSS-Small-sunshine/StardustFlashLink)。
> 本仓库是**独立的移动端产品**，包名 `top.tssplus.stardustflashlink`，版本与仓库独立演进。

## 快速开始

### 装 APK

1. 到 [Releases](https://github.com/TSS-Small-sunshine/StardustFlashLink-Mobile/releases) 下载最新 `vX.Y.Z` 的 APK（附 `SHA256SUMS.txt`）
2. 校验：`certutil -hashfile 文件名.apk SHA256`，与 release 正文里的 SHA256 对比
3. 安装后打开 → **设置 → 账户与登录密码**：填账号 / 运营商 / 密码 → 保存
4. 状态页点大圆按钮「立即登录」；要在锁屏 / 换网后自动重连，再到 **设置 → 常驻与自启** 打开常驻
5. 按状态页的「HyperOS 保活」卡片把系统的**自启动 / 省电策略 / 通知 / 电池优化**都放行

### 从源码构建

```powershell
.\gradlew.bat :core:test            # 协议层单测（不需要真机，也不需要 Android SDK）
.\gradlew.bat :app:assembleDebug    # 编译 debug APK
```

本机要求：**JDK 17**、**Android SDK 34**（`local.properties` 里配 `sdk.dir`），Gradle wrapper 8.9。

### 看流畅度请用 release 包

debug 包不跑 R8、带调试钩子，Compose 在 debug 下明显更卡。仓库带一个本地脚本，
产出「release 优化 + debug 签名」的自测包（**只能自测，不能分发**）：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\build-test-apk.ps1
# 产物：build/test-apk/StardustFlashLink-Mobile-release-test-<时间戳>.apk
```

## 界面

参照 FlClash 的移动端设计语言：浅灰底 + 纯白 24dp 大圆角卡片 + 悬浮胶囊底栏，
底部四个 tab：**状态 / 状态**以外的 **设置 / 日志 / 关于**。

- **状态**：hero 卡（当前状态 / 本机 IP / SSID / AC + 大圆「立即登录」）→ KPI（在线率 / 掉线重登 / 平均恢复 / 上次检查 / 上次错误 / 下次检查倒计时）→ 连接质量 → 保活 → 配置摘要
- **设置**：索引页（账户 / 自动化 / 位置 / 外观 / 保活 / 数据）→ 点进子页；**密码留空 = 不修改**，账户页带「测试连接」（用表单值试一次，不保存）
- **日志**：落盘日志（倒序 / 等宽）+ 刷新 / 导出 / 脱敏诊断包 / 清空
- **关于**：品牌区、版本、检查更新、项目与依赖、免责声明（整页分节）
- 外观可在 **设置 → 主题与外观** 里改：主题（跟随系统 / 浅色 / 深色）、底栏（悬浮 / 固定）、切换动画（淡入 / 滑动）

## 配置与隐私

| 数据 | 位置 / 保护 |
| --- | --- |
| 账号 / 运营商 / 网关 / 间隔 / 守卫白名单 / 方案 | `SharedPreferences`（`config` / `profiles`），明文不加密（不是秘密） |
| 密码 | **Android Keystore AES-256-GCM** 密文（`secrets`）；密钥不出 TEE |
| 日志 | `filesDir/logs/sfl.log`，512 KB × 3 轮转；**写入前脱敏**（URL → `<url>`、`password=` → `***`） |
| 诊断包 | 日志 + 打码后的配置 + 设备信息（zip）；**账号打码、密码永不进包** |
| 配置导出 | JSON，**不含密码** |

- 所有业务请求只发往**你配置的校园网关**；不做代理、不转发、不上传任何数据。
- 卸载即删除上述所有本地数据（`allowBackup=false`，不进系统备份）。

## 校园网协议要点

> 完整细节与「五个坑」见 [docs/认证协议.md](docs/认证协议.md)，这里只列最容易搞错的几条。

| 项 | 值 | 为什么 |
| --- | --- | --- |
| 登录接口 | `http://<网关>:801/eportal/portal/login` | REST，按终端类型分槽位，**可与电脑共存** |
| 禁用接口 | `/drcom/login`（80 端口） | 老式**单会话**语义，会把你的电脑顶下线 |
| `user_account` | `,1,` + 账号 + 运营商后缀 | 不带前缀会「无法获取用户认证账号」 |
| `terminal_type` | `2`（手机） | 不带 / 填 1 会被算成 PC，撞 PC 槽位 |
| 密码 | 必须 percent-encode | 密码里的 `#` 不编码会把后面参数全部截断（表现为 ldap auth error） |
| AC 参数 | `wlan_user_mac` / `wlan_ac_ip` / `wlan_ac_name` 从 302 取 | 填占位会「AC认证失败」 |
| 运营商后缀 | `""` / `@yd` / `@dx` / `@lt` | 部分校区按宽带运营商区分认证域；**可随配置方案切换**（宿舍带、校园内不带） |

## 排障：日志在哪看

出问题（连不上 / 掉线 / 崩溃）时按这个顺序取证，不需要 root：

1. **App 内日志页**：底部「日志」tab —— 可按级别（信息 / 警告 / 错误）、来源（NET / SERVICE / UI / CRASH）筛选，
   支持关键字搜索与「自动跟随」；长按单行可复制。
2. **logcat**（手机连电脑）：
   ```bash
   adb logcat -s StardustFlashLink    # 所有业务日志（已脱敏）
   adb logcat -b crash                # 系统侧崩溃记录
   ```
3. **崩溃**：未捕获异常会写 `files/crash/crash-<时间戳>.txt`（堆栈脱敏），下次启动时日志页顶部会出现「上次运行崩溃过」横幅。
4. **导出 / 诊断包**：日志页「导出」拿纯文本；「诊断包」是 zip（日志 + 账号打码的配置 + 设备信息），
   发 issue 时用它比截图准。

每条日志都带来源与时间，请求类日志会写明「实际走的网络（Wi-Fi 名 + 本机 IP）/ 耗时 / 结果」，
账号打码、密码永不进日志。

## 测试环境与验证记录

| 项 | 环境 | 结论 |
| --- | --- | --- |
| 协议真机验证 | 福建农业职业技术学院 · AC `Ruijie_Ac_cc73fa` · `DrcomServer1.0` · 门户 4.0 · 小米 HyperOS 真机（2026-11-30） | ✅ 登录成功，**手机与电脑同时在线** |
| 抓包工具 | ProxyPin（Android，免 root） | ✅ 逐条回放与浏览器一致 |
| 开发 / 构建 | Windows + JDK 17.0.12 + Gradle 8.9 + Android SDK 34（AGP 8.5.2 / Kotlin 1.9.24 / Compose BOM 2024.06.00） | ✅ `:core:test` 118 项 + `:app:assembleDebug` |
| CI | GitHub Actions `ubuntu-latest` + temurin 17（`.github/workflows/pr-checks.yml` / `android.yml`） | ✅ PR Gate 与 push 构建均绿 |
| 签名 | 产品 release 密钥（PKCS12，`CN=TSS-Small-sunshine`）；证书 SHA-256 `e23cb6a6902bb4912d41d0831762672da30a0abc6e5d008333062191c9727a46` | ✅ Release APK 用它签名 |

**尚未覆盖（如实说明）**：

- ❌ **24 小时挂机长测**（HyperOS 夜间冻结 / deep-idle）未做，掉线率数据待补
- ❌ Android 8–11 旧机型未测（minSdk 26，但只在 HyperOS 上验证过）
- ❌ 其它校区 / 其它 AC 厂商未验证（协议参数按上述校区抓包）；运营商后缀只按 PC 线白名单实现，未在本校区实测
- ❌ UI 视觉与流畅度未在真机逐屏验收（本机无模拟器 / avd）；**欢迎装 release 测试包后反馈**

## 已知限制

- **保活不是 guarantee**：部分 ROM 在夜间 deep-idle 仍会冻结进程；已用状态机 + 换网回调 + `setAndAllowWhileIdle` 闹钟做兜底，但无法对抗系统级限制。
- **明文 HTTP**：协议如此；同 Wi-Fi 可被嗅探，公网 / 热点环境不要用。
- **一次只能守一个默认 Wi-Fi 场景**：靠 SSID 匹配的自动方案切换需要**定位 / 附近设备权限**才能读到 Wi-Fi 名。
- 只支持 Android；不支持 iOS（上游也不支持）。

## 分支、PR 与发布

| 分支 | 定位 | 合入方式 |
| --- | --- | --- |
| `main` | 稳定线（发布 tag 落这里） | **只能 PR**：必需检查 `PR Gate` + `PR Bot`，squash 合并 |
| `alpha` | 开发线 | **只能 PR**：同上 |
| `1.0` | 冻结维护（v1.6 及以前） | PR + 自带 CI |

- 日常：临时分支 → PR 到 `alpha` → `PR Gate`（`:core:test` + `assembleDebug`）+ `PR Bot`（标题 / 正文 / 隐私 / 协议红线 / 版本同步）→ squash 合并
- 发布：`alpha` 绿 → 打 tag `v{x.y.z.s}` → `release/…` PR 到 `main` → 合并后出 Release（APK + `SHA256SUMS.txt`）
- 流程细节、机器人规则、应急通道见 [docs/PR-WORKFLOW.md](docs/PR-WORKFLOW.md)；版本规则见 [docs/VERSIONING.md](docs/VERSIONING.md)

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [docs/认证协议.md](docs/认证协议.md) | 真机验证过的登录协议 + 五个坑 + 运营商后缀 |
| [docs/保活-HyperOS.md](docs/保活-HyperOS.md) | HyperOS / MIUI 保活清单与容错策略 |
| [docs/PC功能对照.md](docs/PC功能对照.md) | 与 Windows 线的功能对照与落地情况 |
| [docs/PR-WORKFLOW.md](docs/PR-WORKFLOW.md) | 分支模型、机器人规则、分支保护、发布流程 |
| [docs/VERSIONING.md](docs/VERSIONING.md) | 四段版本号 + 北斗七星代号 |
| [docs/HANDOVER.md](docs/HANDOVER.md) | 交接说明（现状 / 已完成 / 下一步 / 环境） |
| [CHANGELOG.md](CHANGELOG.md) | 逐版本变更 |

## 免责声明

本软件仅供**为自有账号做正常的校园网上网认证**使用，与任何学校、运营商、Dr.COM / 锐捷官方**无关**；
不提供任何代理、转发、账号共享、绕过认证 / 计费 / 限速的能力。
使用者应自行遵守所在学校的网络管理规定与当地法律法规，因使用本软件产生的后果由使用者自行承担。
软件按「现状」提供，不附带任何明示或暗示的担保。

<p align="center">
  <a href="https://github.com/deepseek-ai/deepseek-harness"><img src="https://img.shields.io/badge/powered_by-dsh-4D6BFE?style=flat-square&logo=deepseek&logoColor=white" alt="powered by dsh"/></a>
</p>