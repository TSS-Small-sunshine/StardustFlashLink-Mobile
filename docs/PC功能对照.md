# PC 版功能对照（Mobile 借鉴清单）

> 目的：把 PC 线（`D:\Agent工作区\stardust-flash-link`，Windows 2.x 维护线 + 3.0 Altair + Rust 桌面版）
> 已经验证过的功能，按「移动端值得做 / 不值得做」逐条对照，避免重复踩坑，也避免盲目移植。
> 结论：**只借鉴功能与语义，不照抄 PC 的登录参数**（PC 用 `terminal_type=1`、无 `,1,` 前缀、
> `wlan_ac_*` 留空、`jsVersion=4.1.3`；移动端必须保持 `terminal_type=2` + `,1,` 前缀 + AC 参数，
> 否则会被判成 PC 并撞掉电脑的槽位，见 `docs/认证协议.md`）。

## 1. 总览

| PC 功能 | PC 实现 | 移动端现状 | 建议 | 目标 |
| --- | --- | --- | --- | --- |
| 运营商后缀 `suffix` | `联网_service.py:81 ALLOWED_SUFFIXES=("", "@yd", "@dx", "@lt")`；`protocol.py` 里 `user_account=account+suffix` | 无，账号纯数字 | **做**：`user_account = ",1," + 账号 + 后缀`；默认空 = 行为不变 | 2.0.2.0 |
| 多方案 `profiles` | `profiles.py`：方案 = 位置相关字段快照（host/port/检查间隔/守卫/白名单），**不含账号密码**；上限 12 个、名字 ≤24 字符；`active_profile` | 无，只有一套配置 | **做**：教室/宿舍/家里一键切换；方案不带凭据（密码泄露面不扩大） | 2.0.2.0 |
| 按 Wi-Fi 自动切方案 | `profiles.pick_by_ssid()` + `profiles_auto_switch`（默认关），命中 SSID 才切 | 无 | **做**：服务每轮拿 `NetworkMonitor.currentSsid()` 匹配；默认关，手动优先 | 2.0.2.0 |
| 网络位置守卫 | `protocol.guard_allows()`：SSID / 网段白名单，**fail-open**（读不到信息就放行） | 无 | **做**：不在校园网就不发认证请求，省电且减少无谓失败；与方案同源 | 2.0.2.0 |
| 检查间隔可配 | `config.auto_check_interval_min`（默认 30） | 硬编码 300s | **做**：配置项 1–1440 分钟，写进 `LinkPolicy` | 2.0.2.0 |
| 日志落盘 + 轮转 | `RotatingFileHandler` 5 MB × 3 份 | 只有内存 `LinkRuntime.logs`（500 行，进程死即失） | **做**：文件日志 + 轮转；日志页可导出/分享 | 2.0.2.0 |
| 日志脱敏（P7-2 教训） | `_scrub_url()` / `_safe_error_text()`：URL → `<url>`、`password=…` → `***` | **有同样的风险**：`TransportException.message` 可能带完整 URL（含密码），直接进日志 | **立刻做**：core 加擦除器，日志与 `Failed` 文案都过一遍 | 2.0.2.0 |
| 配置导出/导入 | `/api/config/export`、`/api/config/import`（zip，≤4 MB，防 zip 炸弹） | 无 | 做（可后置）：导出 JSON（**不含密码**）；导入先校验再落盘 | 2.0.2.0 |
| 测试连接（不保存） | 设置页「测试连接」用表单未保存的值试一次 | 无 | 做：配置页按钮 → 后台 probe+登录一次，结果进日志，不落盘 | 2.0.2.0 |
| 连接质量指标 | `metrics.py`：在线率 / 掉线次数 / 平均恢复耗时 / 平均探测次数 / 延迟，**全部从日志推导** | 无 | 做（后置）：先有持久日志，再做指标页 | 2.0.3.0 |
| 脱敏诊断包 | `_build_diagnostics_zip()`：日志 + 配置，账号打码、密码永不进包 | 无 | 做（后置）：移动端日志导出 + 配置快照打包 | 2.0.3.0 |
| 自动更新 | `auto_update.py` + 通道 + 回滚 | 无（也不应该做自更新） | **不做自更新**；只做「检查新版 → 打开 GitHub Releases」 | 2.0.3.0 |
| 运行自检 | `--selftest` / 界面「运行自检」 | 无 | 可做：一次「探测→发现→登录」dry-run 报告 | 2.0.3.0 |
| 门户检测 / 单实例 / 开机自启 | `联网_service.py` / 互斥锁 / 计划任务 | 已有：强门户探测 / 单进程 / `BOOT_COMPLETED` | 已覆盖，无需移植 | — |
| 托盘、Web UI、CLI、Slint 桌面壳 | `tray.py`、`web_api.py`、CLI | 不适用（Android） | 不做 | — |
| 多平台 CI（Win/Linux/macOS） | `.github/workflows` | 已有单 job Android CI | 不做 | — |

## 2. 落地顺序（2.0.2.0 建议）

1. **日志脱敏**（安全，最先做）：core 加 `SecretScrubber`，所有日志行与失败文案统一擦 URL / `password=`。
2. **运营商后缀**：配置项 + 配置页下拉；`LoginRequest` 增 suffix 参数，单测断言 `,1,账号@yd`。
3. **检查间隔可配**：`Prefs.intervalMinutes` → `LinkPolicy.probeIntervalSeconds`。
4. **日志落盘与导出**：`LogStore`（文件 + 轮转）+ 日志页「导出/分享」（FileProvider，无第三方库）。
5. **多方案 + 按 Wi-Fi 自动切 + 网络位置守卫**：core 里做纯逻辑（`Profiles` / `Guard`，可单测），
   app 里做配置页与服务的接入；方案只存位置相关字段，账号密码不进方案。

## 3. 明确不移植的东西

- PC 的登录参数组合（`terminal_type=1`、无 `,1,`、空 `wlan_ac_*`、`jsVersion=4.1.3`）——会破坏手机/电脑共存。
- PC 的退避档位（5/10/20/40/60）——移动端已定 5/10/30/60/300，见 `core/Backoff`。
- PC 的「服务器 / 服务安装 / 托盘常驻」模型——Android 用前台服务 + 通知。
- PC 的自动更新与安装器——Android 渠道不同，只做版本检查。

## 4. 参考坐标（PC 仓库）

- 协议与守卫：`02-DEV-开发测试/protocol.py`
- 多方案：`02-DEV-开发测试/profiles.py`
- 指标：`02-DEV-开发测试/metrics.py`
- 配置项与后缀白名单：`02-DEV-开发测试/联网_service.py`（`ALLOWED_SUFFIXES` / `LOG_ROTATE_BACKUPS`）
- Web 接口与界面文案：`02-DEV-开发测试/web_api.py`
- 变更史（踩坑细节）：`02-DEV-开发测试/CHANGELOG.md`（搜 P7-2 日志脱敏、B4 指标、B5 方案）
## 5. 2.0.2.0 落地情况

| 项 | 状态 | 移动端实现 |
| --- | --- | --- |
| 运营商后缀 | ✅ 已做 | `core/AccountSuffix` + 配置页「运营商」药丸分段（默认校园用户） |
| 多方案 | ✅ 已做 | `core/Profiles*` + `data/ProfileStore` + 配置页「配置方案」卡（上限 12、名称 ≤24、凭据不进方案） |
| 按 Wi-Fi 自动切 | ✅ 已做 | `ProfileStore.maybeAutoSwitch()`，服务每轮先切方案再判守卫 |
| 网络位置守卫 | ✅ 已做 | `core/NetworkGuard`（SSID + CIDR，fail-open）+ `NetworkMonitor.currentLocalIps()` |
| 检查间隔可配 | ✅ 已做 | `Prefs.intervalMinutes`（1–1440，默认 30）+ 配置页校验 |
| 日志落盘 + 轮转 | ✅ 已做 | `data/LogStore`（512 KB × 3）+ `AppLog` 统一入口 |
| 日志脱敏 | ✅ 已做 | `core/SecretScrubber`，`AppLog` 落盘前统一擦 URL / password |
| 日志导出 | ✅ 已做 | 日志页「导出」（FileProvider 分享） |
| 脱敏诊断包 | ✅ 已做 | `LogStore.diagnosticsZip()`：日志 + 脱敏配置 + 设备信息 |
| 配置导出/导入 | ✅ 已做 | `data/ConfigIO` + 配置页「备份与恢复」卡（SAF，导出不含密码） |
| 测试连接 | ✅ 已做 | `data/TestConnection`（不保存、不写业务日志）+ 配置页按钮 |
| 连接质量指标 | ✅ 已做（数字版） | `core/LinkMetrics` + 状态页 KPI / 质量卡；柱状图未做 |
| 自动更新 | ⚠️ 部分 | 关于页「检查更新」只跳 GitHub Releases，不做应用内自更新 |
| 运行自检 | ❌ 未做 | 可后续：探测→发现→登录 dry-run 报告 |
| 托盘 / Web UI / CLI / 多平台 CI | — 不适用 | Android 不移植 |

> 2.0.2.0 的协议注意：只借功能，不借参数 —— 登录仍是 `terminal_type=2` + `,1,` 前缀 + AC 参数。