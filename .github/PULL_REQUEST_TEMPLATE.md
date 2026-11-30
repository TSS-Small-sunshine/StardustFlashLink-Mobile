<!--
  这个模板同时会被「PR 机器人审核」读取（.github/scripts/pr_review.py）：
    - 标题必须符合 Conventional Commits：feat(core): 中文说明 / fix: ...
    - 正文必须保留「## 这是什么」与「## 怎么验证」两个小节；
    - 不适用的条目请删掉，不要留空。
  完整策略见 docs/PR-WORKFLOW.md；机器人只做机械判定，设计取舍仍靠人。
-->

## 这是什么

<!-- 一句话：改了什么、为什么。相关 issue 用 #编号 关联。 -->

## 改动范围

- [ ] `:core` —— 协议 / 参数解析 / URL 拼装 / 退避 / 方案 / 守卫（纯 Kotlin，可单测）
- [ ] `:app` —— 平台代码（服务 / 数据 / 保活 / 通知）
- [ ] UI —— Compose 界面与交互
- [ ] 服务 / 保活 —— `KeepAliveService` / Doze 兜底闹钟 / 换网重试
- [ ] 文档
- [ ] CI / 发版流程

<!--
  涉及协议层（`:core` 的登录 / 探测 / 参数，或 `:app` 的 net 层）时**必须**在上面写明：
  改了哪个参数、影响哪条链路（发现 / 登录 / 探测）、手机上怎么验证的。
  协议红线见下面「检查清单」。
-->

## 怎么验证

<!-- 贴命令与真实输出摘要，不要只写「已测试」。 -->

```bash
./gradlew :core:test :app:assembleDebug
# 结果：:core ___ 项单测 0 失败；BUILD SUCCESSFUL（贴自己的真实输出摘要）
```

- [ ] 涉及服务 / 保活 / 通知：已在真机验证（写明机型、HyperOS 版本与步骤）
- [ ] 涉及协议 / 登录：已对照 `docs/认证协议.md`，并说明「手机与电脑可同时在线」没被破坏
- [ ] 纯文档 / CI 改动：写明怎么验证（如 `python .github/scripts/pr_review.py --self-test`）

## 风险与回滚

<!-- 会影响哪些用户行为？覆盖安装会不会丢配置 / 密码？出问题怎么回滚（revert PR / 手动步骤）？ -->

## 检查清单

- [ ] **隐私红线**：没有提交账号 / 密码 / 日志（`logs/`）/ 脱敏诊断包 / 真机截图 / `*.keystore` / `*.jks` / `secrets.json`
- [ ] **协议红线**：没有引入 `/drcom/login`；没有改包名 `top.tssplus.stardustflashlink`（`applicationId` / `namespace`）；`terminal_type=2` 与 `user_account` 的 `,1,` 前缀没有破
- [ ] 用户可见改动已更新 `CHANGELOG.md`
- [ ] 版本号改动已同步 `CHANGELOG.md` + `README.md`（按 `docs/VERSIONING.md`，本 PR 发版时才需要）
- [ ] 没有引入第三方业务库（OkHttp / Retrofit / security-crypto / navigation-compose）
- [ ] 改动过大时已在「风险与回滚」说明为什么必须一次改
