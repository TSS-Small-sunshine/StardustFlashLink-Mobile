# 交接说明（给下一个会话）

## 一句话

继续开发 **StardustFlashLink-Mobile**：Android 原生 Kotlin + Jetpack Compose 的校园网自动登录客户端。
协议已真机验证，2.0.1.0 已把状态机、保活、三屏 UI、密码加密全部落地。

## 现状（2.0.1.0 天枢 Dubhe）

- 路径：`D:\ICT\StardustFlashLink-Mobile`
- 仓库：`TSS-Small-sunshine/StardustFlashLink-Mobile`
- 构建：`./gradlew :core:test :app:assembleDebug` 通过；`:core` **51 项单测全绿**；CI（`.github/workflows/android.yml`）同命令
- 代码分层：
  - `:core` 纯 Kotlin：协议（发现/登录/探测）、`LinkPolicy`（重试策略）、`LinkState`（对外状态）、可注入 `HttpTransport`
  - `:app`：`KeepAliveService`（状态机）+ `KeepAliveAlarm`（Doze 兜底）+ `NetworkMonitor`（换网即醒）
    + `Prefs`/`SecurePrefs`（Keystore AES-GCM）+ `LinkRuntime`（进程内 StateFlow）+ Compose 三屏 + 保活引导页

## 分支策略

| 分支 | 定位 | 说明 |
| --- | --- | --- |
| `main` | 稳定线 | 只在发布点从 `alpha` 快进，始终指向已发布 commit |
| `alpha` | 开发线 | 日常提交；CI 与 `main` 同一套检查 |
| `1.0` | 冻结维护 | v1.6 及以前的老实现（`legacy-v1.6/` 同源），仅安全/打包修复，不再加功能 |

发布流程：`alpha` 绿 → 打 tag `v{x.y.z.s}` → `main` 快进到该提交。

## 硬约束（不要推翻）

1. **登录只走** `:801/eportal/portal/login`；**禁用** `/drcom/login`（80 端口，单会话语义，会把用户电脑踢下线）
2. `user_account` 必须带 `,1,` 前缀；`terminal_type=2`；密码必须 percent-encode（`#` → `%23`）
3. 包名 `top.tssplus.stardustflashlink` 不可改
4. 不引第三方业务库（含 OkHttp / Retrofit / security-crypto）；只用 JDK + AndroidX 基础件
5. 版本规则见 `docs/VERSIONING.md`（四段 + 北斗七星代号；2.0.x = 天枢 Dubhe）
6. 手机与电脑可同时在线（已实测）；任何改动都不能破坏这个结论

## 已完成（原交接清单 1–7）

1. ✅ 工程提交到 `alpha`，旧代码留 `legacy-v1.6/`
2. ✅ `ConnectivityManager.NetworkCallback`（`net/NetworkMonitor`），换网/重连立即重试
3. ✅ `KeepAliveService` 接状态机（探测 → 发现 → 登录 → 退避；凭据错停止重试）
4. ✅ 三屏（状态 / 配置 / 日志）+ `NavigationBar`
5. ✅ HyperOS 引导页（自启动 / 省电无限制 / 通知 / 电池优化豁免）
6. ✅ 密码改 Android Keystore（AES-256-GCM）+ 旧明文自动迁移
7. ✅ 单测：`:core:test` 51 项；`DrcomClient` 用假 `HttpTransport` 测（URL 逐字断言）

## 下一步

1. **真机 24 小时自测**：HyperOS 上记录掉线次数 / 恢复耗时（唯一还没做的原清单项）
2. **PC 功能对齐**：见 `docs/PC功能对照.md` —— 日志持久化与导出、多方案（按 Wi-Fi 自动切）、
   运营商后缀（`@yd` / `@dx` / `@lt`）、网络位置守卫、检查间隔可配、连接质量指标
3. 版本线：下一批向后兼容功能 → `2.0.2.0`（仍是天枢 Dubhe，规则见 `docs/VERSIONING.md`）

## 环境

- JDK 17（`JAVA_HOME=D:\Program Files\Java\jdk-17`）
- Gradle wrapper 8.9；Android SDK 34（`D:\Agent工作区\android-toolchain\android-sdk`，见 `local.properties`）
- `git push` 到 github.com 需要网络可用（曾出现 Connection reset；`git ls-remote` 先探测一次）
- 查 CI：`gh api repos/TSS-Small-sunshine/StardustFlashLink-Mobile/actions/runs`
- 构建输出中文在 GBK 终端会乱码，看 `BUILD SUCCESSFUL` 即可