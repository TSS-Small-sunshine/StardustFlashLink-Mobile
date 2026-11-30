# 交接说明（给下一个会话）

## 一句话

继续开发 **StardustFlashLink-Mobile**：Android 原生 Kotlin + Jetpack Compose 的校园网自动登录客户端。
协议已经验证通过，现在做工程实现。

## 现状

- 路径：`D:\ICT\StardustFlashLink-Mobile`
- 仓库：`TSS-Small-sunshine/StardustFlashLink-Mobile`（原 DrcomAutoLogin 改名）
- 分支：`main`（旧 v1.6 代码）/ `alpha`（开发线，待放入新工程 + legacy-v1.6）
- tag：`v1.6-final`（旧版）、`v2.0.0.0`（新首发，待打）
- 已完成：`:core` 协议层（含单测）、Compose 单页 MVP、前台服务骨架、文档

## 硬约束

1. **登录只走** `:801/eportal/portal/login`，参数见 `docs/认证协议.md`；
   **禁用** `/drcom/login`（80，会踢掉用户电脑）
2. `user_account` 必须带 `,1,` 前缀；`terminal_type=2`
3. 密码必须 percent-encode（`#` → `%23`）
4. 包名 `top.tssplus.stardustflashlink` 不可改
5. 版本：`2.0.0.0` 天枢 Dubhe，规则见 `docs/VERSIONING.md`
6. 没有 4G/5G 依赖；不引入第三方业务库（协议层只用 JDK 标准库）
7. 支持设备：Android 8+（minSdk 26）；优先小米 HyperOS

## 下一步任务（按顺序）

1. 把当前工程提交到 `alpha` 分支，旧代码留在 `legacy-v1.6/`
2. 补 `ConnectivityManager.NetworkCallback` 监听，换网/重连立即重试
3. 把 `KeepAliveService` 接上状态机（发现 → 登录 → 探测 → 退避）
4. 配置页 + 日志页拆屏（NavigationBar 三屏）
5. HyperOS 引导页：自启动 / 省电无限制 / 通知权限 / 电池优化豁免
6. 密码改用 EncryptedSharedPreferences + Keystore
7. 单测补齐：`:core:test` 必须全绿；补 `DrcomClient` 的可注入 HTTP 层测试
8. 真机自测：HyperOS 上跑 24 小时，记录掉线次数

## 环境

- JDK 17（`JAVA_HOME=D:\Program Files\Java\jdk-17`）
- Gradle wrapper 8.9；Android SDK 34（`D:\Agent工作区\android-toolchain\android-sdk`）
- 注意：本机当前网络对 `github.com` 的 git push 被 reset，但 `gh api` 可用
