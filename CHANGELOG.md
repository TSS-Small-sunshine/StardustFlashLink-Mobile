# CHANGELOG

本文件记录 Mobile 线的版本变更。版本规则见 `docs/VERSIONING.md`。

## 2.0.1.0 — 天枢 Dubhe

向后兼容的功能新增（不换版本线）。

### 保活

- `KeepAliveService` 接上状态机：探测 → 发现参数 → 登录 → 退避（5/10/30/60/300s 封顶），在线每 5 分钟复查
- `ConnectivityManager.NetworkCallback` 监听换网/重连，立即重试并复位退避
- 探测做成三态（在线 / 离线 / 网络不可达），断网不再被误判成密码错误，也不会被当成「仍在线」
- 凭据类错误（账号密码、AC 认证连败）停止自动重试，避免无意义重登
- 前台通知实时反映状态，带「立即重试」按钮；WakeLock 只在真正发请求时持有

### 界面

- 单页 MVP 拆成三屏：状态 / 配置 / 日志（NavigationBar，无新增依赖）
- HyperOS 保活引导页：自启动、省电策略、通知权限、电池优化豁免（含可用性检测与降级跳转）

### 安全

- 密码改用 Android Keystore（AES-256-GCM）加密后落盘，旧明文配置自动迁移并清除

### 工程

- `:core` 抽出可注入的 HTTP 层（`HttpTransport`），`DrcomClient` 迁到 core，可用假传输层单测，不再依赖真机
- `:core` 新增 `LinkPolicy`（重试策略）与 `LinkState`（对外状态），纯逻辑可测
- 新增单测：`DrcomClientTest`（URL 逐字断言，防 `,1,` 前缀 / `terminal_type` / 百分号编码回归）、`LinkPolicyTest`

## 2.0.0.0 — 天枢 Dubhe（首发）

首个重写版本（原生 Kotlin + Compose），替代 v1.6 的 HTTP/WebView 双路径实现。

### 协议

- 认证改为浏览器同款 REST 登录：`:801/eportal/portal/login` + `terminal_type=2`
- 账号带 `,1,` 前缀；密码强制 percent-encode
- **手机与电脑可同时在线**（v1.6 无法做到，会被判成 PC 并被踢）
- 修复 v1.6 的四个根因：`mac_type` 用错接口、缺 `terminal_type`、`jsVersion` 版本错、禁用会踢人的老接口

### 工程

- 新增 `:core` 纯 Kotlin 协议模块（参数解析 / URL 拼装 / JSONP 解析 / 退避）
- 新增 Compose 单页 MVP、前台服务骨架、文档体系
