# 交接说明（给下一个会话）

## 一句话

继续开发 **StardustFlashLink-Mobile**：Android 原生 Kotlin + Jetpack Compose 的校园网自动登录客户端。
协议已真机验证；2.0.2.0 已把「保活状态机 + 三屏/四屏 UI + 密码加密 + PC 版功能对齐（运营商后缀 / 配置方案 / 位置守卫 / 日志与诊断 / 连接质量）」落地。

## 现状（2.0.2.0 天枢 Dubhe）

- 路径：`D:\ICT\StardustFlashLink-Mobile`
- 仓库：`TSS-Small-sunshine/StardustFlashLink-Mobile`
- 构建：`./gradlew :core:test :app:assembleDebug` 通过；`:core` **109 项单测全绿**；CI（`.github/workflows/android.yml`）同命令
- 代码分层：
  - `:core` 纯 Kotlin：协议（发现/登录/探测）、`LinkPolicy`（重试策略）、`LinkState`（对外状态）、可注入 `HttpTransport`、
    `Profiles`/`ProfilesCodec`（配置方案）、`NetworkGuard`（位置守卫）、`LogEvents`/`LinkMetrics`（连接质量）、`SecretScrubber`（脱敏）
  - `:app`：`KeepAliveService`（状态机）+ `KeepAliveAlarm`（Doze 兜底）+ `NetworkMonitor`（换网即醒 / 本机 IP）
    + `Prefs`/`SecurePrefs`（Keystore AES-GCM）+ `ProfileStore`/`LogStore`/`AppLog`/`ConfigIO`/`TestConnection`
    + `LinkRuntime`（进程内 StateFlow）+ Compose（悬浮胶囊底栏 4 tab：状态/配置/日志/关于）

## 分支策略

| 分支 | 定位 | 合入方式 |
| --- | --- | --- |
| `main` | 稳定线（发布 tag 落这里） | **只能 PR**：必需检查 `PR Gate` + `PR Bot`，squash 合并 |
| `alpha` | 开发线 | **只能 PR**：同上 |
| `1.0` | 冻结维护 | v1.6 及以前的老实现（`legacy-v1.6/` 同源），仅安全/打包修复；PR + 自带 CI |

日常：临时分支 → `gh pr create --base alpha` → `gh pr checks --watch` → `gh pr merge --squash --delete-branch`。
发布：`alpha` 绿 → 打 tag `v{x.y.z.s}` → `release/…` PR 到 `main`。
完整流程与机器人规则见 `docs/PR-WORKFLOW.md`；分支保护配置在 `.github/`（`branch-protection-main.json` / `ruleset-alpha.json`）。

## 硬约束（不要推翻）

1. **登录只走** `:801/eportal/portal/login`；**禁用** `/drcom/login`（80 端口，单会话语义，会把用户电脑踢下线）
2. `user_account` 必须带 `,1,` 前缀；`terminal_type=2`；密码必须 percent-encode（`#` → `%23`）
3. 包名 `top.tssplus.stardustflashlink` 不可改
4. 不引第三方业务库（含 OkHttp / Retrofit / security-crypto / navigation-compose）；只用 JDK + AndroidX 基础件
5. 版本规则见 `docs/VERSIONING.md`（四段 + 北斗七星代号；2.0.x = 天枢 Dubhe）
6. 手机与电脑可同时在线（已实测）；任何改动都不能破坏这个结论
7. **日志必须走 `AppLog`**（自动脱敏 + 落盘 + 指标可解析），不要直接 `Log.d` 或自己拼时间戳

## 已完成

- 原交接清单 1–7：push/分支、NetworkCallback、KeepAliveService 状态机、三屏 UI、HyperOS 引导页、Keystore 密码、假传输层单测
- 2.0.2.0（对标 PC）：运营商后缀、配置方案（按 Wi-Fi 自动切）、网络位置守卫、检查间隔可配、
  日志落盘/导出/诊断包、连接质量指标、配置导出导入、测试连接、关于页、FlClash 风格 UI 重做
- 2.0.2.0 收尾：品牌 logo 回到应用图标与界面、外观设置（主题/底栏/切换动画）、
  状态页每秒整屏重组修复（倒计时独立 Composable）、tab 切换与底栏颜色动画、
  `scripts/build-test-apk.ps1`（release 优化 + debug 签名的自测包）
- 2.0.2.0 收尾第二轮：设置拆索引页 + 9 个子页；运营商后缀跟随配置方案；
  认证请求绑定 Wi-Fi + 无 Wi-Fi 暂停 + Wi-Fi 专属回调 + SSID/IP 只取 Wi-Fi（修「开流量读不到 SSID」）
- PR 流程（对标 Windows 线）：PR 模板 / PR Gate / PR Bot / 分支保护 / `docs/PR-WORKFLOW.md`
- 2.0.3.0 日志系统重做：结构化行 `[时间] [级别] [来源] 正文`（NET/SERVICE/DIAG/CRASH/APP…），
  内存 + 文件（512 KB × 3）+ **logcat**（`adb logcat -s StardustFlashLink`）三路输出；
  崩溃捕获（`filesDir/crash/`，最多 10 份）、请求级日志（网络/耗时/结果）、每轮环境快照、
  日志页级别/来源筛选 + 搜索 + 自动跟随 + 长按复制 + 崩溃横幅 + **一键诊断**（写 DIAG 日志并弹结论）

## 下一步

1. **真机 24 小时自测**（唯一没做的原清单项）：HyperOS 上记录掉线次数 / 恢复耗时；顺便扫一眼新 UI（深色模式、悬浮底栏与手势条）
2. PC 端剩余可选项：运行自检（dry-run 报告）、自动更新检查（目前只跳 Releases 页）、指标柱状图
3. 版本线：2.0.x 继续累积 → 收束时开 `2.1.0.0`（天璇 Merak）

## 环境

- JDK 17（`JAVA_HOME=D:\Program Files\Java\jdk-17`）
- Gradle wrapper 8.9；Android SDK 34（`D:\Agent工作区\android-toolchain\android-sdk`，见 `local.properties`）
- 本机**没有**模拟器/系统镜像（`emulator` 目录不存在），UI 只能靠真机验证；`adb devices` 当前为空
- `git push` 到 github.com 需要网络可用（曾出现 Connection reset；`git ls-remote` 先探测一次）
- 查 CI：`gh api repos/TSS-Small-sunshine/StardustFlashLink-Mobile/actions/runs`
- 真机排障：`adb logcat -s StardustFlashLink`（业务日志已脱敏）；崩溃看 `adb logcat -b crash` 或 App 内日志页的 CRASH 筛选
- 发布：打 tag `v*` 会触发 `Release APK` 流水线；正式签名需在仓库 Secrets 配 `SFL_KEYSTORE_BASE64` / `SFL_KEYSTORE_PASSWORD` / `SFL_KEY_ALIAS` / `SFL_KEY_PASSWORD`
- 构建输出中文在 GBK 终端会乱码，看 `BUILD SUCCESSFUL` 即可