# CHANGELOG

本文件记录 Mobile 线的版本变更。版本规则见 `docs/VERSIONING.md`。

## 2.0.0.0 — 天枢 Dubhe（开发中）

首个重写版本（原生 Kotlin + Compose），替代 v1.6 的 HTTP/WebView 双路径实现。

### 协议

- 认证改为浏览器同款 REST 登录：`:801/eportal/portal/login` + `terminal_type=2`
- 账号带 `,1,` 前缀；密码强制 percent-encode
- **手机与电脑可同时在线**（v1.6 无法做到，会被判成 PC 并被踢）
- 修复 v1.6 的四个根因：`mac_type` 用错接口、缺 `terminal_type`、`jsVersion` 版本错、禁用会踢人的老接口

### 工程

- 新增 `:core` 纯 Kotlin 协议模块（参数解析 / URL 拼装 / JSONP 解析 / 退避）
- 新增 Compose 单页 MVP、前台服务骨架、文档体系
