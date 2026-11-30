# PR 与合并策略（Mobile，2026-11 起）

> 适用分支：`main`（稳定发布线）、`alpha`（开发线）、`1.0`（冻结维护线，v1.6 及以前）。
> 目标：**三条线上每一次改动都可追溯、可验证、可回滚** —— 机器人先审、CI 再验、只有 PR 能合。
>
> 旧的「`main` 只在发布点从 `alpha` 快进」说法（`README.md` 分支表、`docs/HANDOVER.md` 分支策略）
> 自本文档起失效：`main` 同样只能通过 PR（squash）合入，不再直接快进。
> `README.md` / `docs/HANDOVER.md` 的文字同步另开 PR，不在本文件范围。

## 0. 一句话规则

1. 任何改动 → 开分支 → 开 PR（标题用 Conventional Commits）→ **PR Bot 审核 + PR Gate 构建** → squash 合并 → 自动删分支。
2. **`main` 与 `alpha` 都不允许直接 push**（保护已开，且对管理员同样生效）；`1.0` 冻结线同样只走 PR，但暂未加硬保护（§5.4）。
3. 协议红线与隐私红线是硬约束：登录只走 `:801/eportal/portal/login`；包名 `top.tssplus.stardustflashlink` 不改；账号 / 密码 / 日志 / 签名文件永不入库。
4. 发版从 `alpha` 走：alpha 绿 → 打 annotated tag `v{x.y.z.s}` → 开 `release/v{x.y.z.s}` → PR 到 `main`（squash）。
5. 本机 `git push` 只写普通形式 `git push origin <branch>`；**不要**写 `git push origin a:b` 这种 refspec —— 本机安全阀门会把它当成强推拦下。

## 1. 分支模型

| 分支 | 角色 | 谁能改 | 保护 |
| --- | --- | --- | --- |
| `main` | 稳定发布线（正式发版） | 只能通过 PR | ✅ classic protection（§5.2） |
| `alpha` | 开发线（日常提交） | 只能通过 PR | ✅ ruleset（§5.3） |
| `1.0` | 冻结维护（v1.6 及以前，`legacy-v1.6/` 同源；旧包名 `com.drcom.autologin`） | 只能通过 PR；仅安全 / 打包修复 | ⏸ 走 PR + 自带 CI；暂不套 PR Gate / PR Bot（§5.4） |
| `feat/...` `fix/...` `docs/...` `ci/...` `chore/...` `release/...` | 临时分支 | 作者 | 合并后自动删除 |

分支命名：`<type>/<简短描述>`，全小写，用 `-` / `.` / `_` 分隔，例如 `feat/2.0.3-status-refresh`、`ci/pr-gate`。

> `1.0` 是**只读维护线**：只接受安全修复与打包修复；新功能一律进 `alpha`。

## 2. PR 要求

- **标题**：`type(scope): 中文说明`（合并后就是 squash 提交标题）。
  - type 限：`feat` / `fix` / `chore` / `docs` / `ci` / `build` / `test` / `refactor` / `perf` / `style` / `revert`；scope 可选。
  - 例：`feat(core): 登录参数对齐真机抓包`、`fix: 修复换网后不重登`、`docs: 补充 PR 流程`。
  - **禁止 WIP**；标题超过 100 字符阻断。
- **正文**：用 `.github/PULL_REQUEST_TEMPLATE.md`；`## 这是什么` 与 `## 怎么验证` 必填，**贴真实命令输出摘要**，不要只写「已测试」。
- 一条 PR 只做一件事；大改动拆开（>80 文件 / >5000 行阻断，>30 文件 / >1500 行提示）。
- 本地先自己验证（和 PR Gate 用同一条命令）：

```bash
./gradlew :core:test :app:assembleDebug
# 期望：:core 109 项单测全绿 + BUILD SUCCESSFUL（贴自己的真实输出摘要）
```

- 改了协议层（`:core` 的登录 / 探测 / 参数，或 `:app` 的 net 层）：正文**必须**写明改了哪个参数、影响哪条链路（发现 / 登录 / 探测）、真机上怎么验证的。
- 改了服务 / 保活 / 通知：真机验证（写明机型与 HyperOS 版本、步骤）。

### 2.1 隐私红线（阻断）

以下任何一项都不许进仓库：

| 项 | 说明 |
| --- | --- |
| 运行时凭据 / 配置文件 | `password.txt`、`config.json`、`secrets.json` 等；确需模板请用 `.template` / `.example` 后缀 |
| 日志与诊断物 | `logs/` 目录下任何文件、脱敏诊断包、真机截图（可能带账号 / 密码 / 内网 IP） |
| 签名材料 | `*.keystore`、`*.jks`、`*.p12`、`*.pem` 等；release 签名走 CI Secrets |
| 密钥 | `TYPESAFE_API_KEY` 被赋具体值、`BEGIN ... PRIVATE KEY` 私钥内容、URL 里带 `password=` / `user_password=` 明文 |

> 测试 / 文档 / 截图里一律用占位账号（如 `20230000001`），**禁止真实学号 / 手机号**；机器人会扫新增行里的 9~12 位连续数字（见 §3.1 `pii`）。

### 2.2 协议红线（阻断）

| 项 | 规定 |
| --- | --- |
| 登录接口 | **只允许** `GET :801/eportal/portal/login`（REST、按终端类型分槽位）；**永不引入** `/drcom/login`（80 端口、单会话语义，会把用户电脑踢下线） |
| 账号参数 | `user_account` 必须带 `,1,` 前缀（URL 编码 `%2C1%2C`）；算子后缀 `@yd` / `@dx` / `@lt` 只追加在账号后 |
| 终端类型 | `terminal_type=2`（手机槽位）不能改；密码必须 percent-encode（`#` → `%23`） |
| 包名 | `top.tssplus.stardustflashlink` 不可改（`app/build.gradle.kts` 的 `applicationId` / `namespace`）；否则覆盖安装、Keystore 别名、配置迁移全断 |
| 共存结论 | 任何改动都不能破坏「手机与电脑可同时在线」——这是本项目相对 v1.6 的核心收益 |

> 细节与抓包证据见 `docs/认证协议.md`，交接期的硬约束见 `docs/HANDOVER.md`。

## 3. 机器人审核（PR Bot）

实现：`.github/workflows/pr-bot.yml` + `.github/scripts/pr_review.py`（**纯标准库、零第三方依赖、本地可跑**）。

它做什么：读 PR 标题 / 正文 / diff，跑一组**确定性规则**，把结论贴成**一条评论**（每次更新原地改，不刷屏）；有阻断项时退出码非 0 → job 变红 → 分支保护挡住合并。

它不做什么：不改代码、不 approve、不自动合并、不读凭据、不发版、不联网调 LLM。

### 3.1 阻断项（必须改）

| 规则 | 检查内容 |
| --- | --- |
| 标题 | 不符合 Conventional Commits（类型限 feat/fix/chore/docs/ci/build/test/refactor/perf/style/revert + 可选 scope）/ 含 WIP / 超过 100 字符 |
| 正文 | 少于 80 字符、缺 `## 这是什么` 或 `## 怎么验证` |
| 隐私 | 提交 `password.txt` / `config.json` / `secrets.json` / `logs/` / `*.keystore` / `*.jks`；新增行出现 `TYPESAFE_API_KEY` 赋值 / `BEGIN ... PRIVATE KEY` / URL 带 `password=` / `user_password=` 明文（模板占位 `<密码>`、`***`、`${{ secrets.X }}` 与明显测试假值 `abc` / `test` / `dummy` 不算） |
| `pii`（PII） | 新增行出现 **9~12 位连续数字**（真实学号 / 手机号 / 身份证片段），测试与文档里的号码同样拦；假手机号 `13800138000`、占位账号 `20230000001`、全同数字、`0123456789` 顺序串放行；13 位以上时间戳 / 8 位以下日期不拦，哈希 / 证书指纹里的数字段不算 |
| 协议 | 新增行出现 `/drcom/login`；改动 `app/build.gradle.kts` 的 `applicationId` / `namespace`（包名红线） |
| 版本同步 | `app/build.gradle.kts` 的 `versionCode` / `versionName` 变了但 `CHANGELOG.md` 没动 |
| 大小 | 0 改动；>80 文件；>5000 行 |

> 协议红线只扫**运行时代码 / 资源**（`.github/`、`docs/`、`*.md` 除外）：文档和审核脚本里提到禁用接口名是「描述」，不是「实现」，不拦。

### 3.2 提示项（可以合，但要确认）

PR 偏大（>30 文件 / >1500 行）、提交数 >8 条（合并会 squash 成一条）、改了 `core/src/main` 或 `app/src/main` 但没动 `CHANGELOG.md`、正文缺可选小节（`## 改动范围` / `## 风险与回滚` / `## 检查清单`）。

### 3.3 豁免与误报

- 加标签 **`bot:override`** → 阻断项降级为提示（评论会标黄并写明「需要人工复核」）；合并前请自己把原因写进 PR。
- 机器人规则本身有 bug：改 `.github/scripts/pr_review.py` 并补 `--self-test` 用例，走正常 PR 修它。
- 评论用隐藏标记 `<!-- pr-bot-review -->` 定位，同一 PR 永远只有一条审核评论。
- 本地复现（不联网、不评论）：

```bash
# 规则断言（0 失败才算过）
python .github/scripts/pr_review.py --self-test

# 拿一个 fake event 本地预览结论（假 event 放临时目录，别提交）
python .github/scripts/pr_review.py --dry-run --event /tmp/fake-pr.json --base-ref alpha
```

### 3.4 规则之外仍要人看

机器人只查「可机械判定」的东西。以下靠人工评审：设计取舍、真机行为（保活 / 换网 / 通知）、协议参数为什么这样改、发布文案可读性、用户体验。

## 4. 合并策略

| 项 | 规定 |
| --- | --- |
| 合并方式 | **只允许 squash merge**：一条 PR = 一个提交，历史线性、好 revert |
| 合并后 | 自动删除头分支；允许 update branch（把 base 合进头分支，而不是反过来） |
| 禁止 | force push、直接 push 受保护分支、merge commit、rebase merge、删除受保护分支 |
| 回滚 | `git revert <squash 提交>` → 走 PR；紧急时管理员可临时关保护（§5.5） |

## 5. 必需检查与分支保护

两条受保护分支的合并要求：

| 分支 | 必需检查 | 来源 | 大约耗时 |
| --- | --- | --- | --- |
| `main` | **PR Gate** | `.github/workflows/pr-checks.yml`（`:core` 单测 + `:app:assembleDebug`） | 3–8 分钟（首次更久） |
| `main` | **PR Bot** | `.github/workflows/pr-bot.yml`（机器人审核） | ~15 秒 |
| `alpha` | **PR Gate** + **PR Bot** | 同上 | 同上 |

> **不要求人工 approve**：个人仓库只有一位维护者，自己不能批自己的 PR —— 机器人审核 + CI 就是硬闸门。
> `CODEOWNERS` 只是「谁会看」的提示；涉及发布 / 签名的 PR 请自觉把真机验证步骤写进正文。

> ⚠️ 本文件刚入库时保护**还没生效**（配置是代码，要执行一次 §5.1–§5.4 的命令）。在生效之前，PR 只是「有检查但没强制」。

### 5.1 仓库级合并设置

```powershell
# 只留 squash、合并后删头分支、允许 update branch
gh api -X PATCH repos/TSS-Small-sunshine/StardustFlashLink-Mobile `
  -F allow_squash_merge=true -F allow_merge_commit=false -F allow_rebase_merge=false `
  -F delete_branch_on_merge=true -F allow_update_branch=true
```

### 5.2 main：classic branch protection

配置文件：`.github/branch-protection-main.json`（strict、必需检查 `PR Gate` + `PR Bot`、对管理员生效、线性历史、禁止 force push / 删除、对话必须解决）。

```powershell
gh api -X PUT repos/TSS-Small-sunshine/StardustFlashLink-Mobile/branches/main/protection `
  --input .github/branch-protection-main.json

# 核对
gh api repos/TSS-Small-sunshine/StardustFlashLink-Mobile/branches/main/protection `
  --jq '{required_status_checks: .required_status_checks.contexts, enforce_admins: .enforce_admins}'
```

### 5.3 alpha：ruleset

配置文件：`.github/ruleset-alpha.json`（pull_request 要求对话解决、必需检查 `PR Gate` + `PR Bot`、禁止删除、禁止非快进、线性历史）。

```powershell
gh api -X POST repos/TSS-Small-sunshine/StardustFlashLink-Mobile/rulesets `
  --input .github/ruleset-alpha.json

# 核对
gh api repos/TSS-Small-sunshine/StardustFlashLink-Mobile/rulesets `
  --jq '.[] | select(.name=="alpha-protection") | {name, enforcement, conditions}'
```

> 为什么 alpha 用 ruleset、main 用 classic：`alpha` 是开发线，ruleset 可以在不动 classic 保护的情况下单独调整必需检查（`main` 的配置保持最严格、最稳定）；两套机制各自管一条线，互不覆盖。

### 5.4 1.0：冻结线，走 PR + 自带 CI（暂不套 PR Gate / PR Bot）

`1.0` 是 v1.6 老实现的冻结维护线：包名 `com.drcom.autologin`、没有 `:core` 模块、没有 Gradle wrapper，
CI 是它自带的 `.github/workflows/build-apk.yml`（push + workflow_dispatch，出 debug 签名 APK）。

因此**不要**把 `branch-protection-main.json` 套到 `1.0`：`PR Gate` / `PR Bot` 这两个检查在 1.0 上不存在
（GitHub 的 PR 检查用的是**基线分支**上的 workflow），套上去会让每个 PR 永远卡在 “Expected”。

1.0 的约定：只能 PR 合入、只做安全 / 打包修复、合并后删头分支；人工确认 + 它自带的 CI 就是闸门。
若确实要把机器人搬过去：先把 `.github/scripts/pr_review.py` + `pr-bot.yml` 摘到 `1.0`，把命令改成 1.0 工程的写法
（老工程没有 wrapper，用 `gradle`；也没有 `:core`），再单独配保护。

### 5.5 应急通道（发版 / 安全修复被闸门卡住时）

只在确实需要时用，**用完立刻恢复**：

```powershell
# main：临时关闭 classic 保护（GitHub 审计日志会记录）
gh api -X DELETE repos/TSS-Small-sunshine/StardustFlashLink-Mobile/branches/main/protection
# 处理完立刻恢复
gh api -X PUT repos/TSS-Small-sunshine/StardustFlashLink-Mobile/branches/main/protection `
  --input .github/branch-protection-main.json

# alpha：ruleset 临时停用 / 恢复（$rid 从 rulesets 列表取）
$rid = gh api repos/TSS-Small-sunshine/StardustFlashLink-Mobile/rulesets --jq '.[] | select(.name=="alpha-protection") | .id'
gh api -X PATCH repos/TSS-Small-sunshine/StardustFlashLink-Mobile/rulesets/$rid -f enforcement=disabled
gh api -X PATCH repos/TSS-Small-sunshine/StardustFlashLink-Mobile/rulesets/$rid -f enforcement=active
```

或者：先给 PR 加 `bot:override` 标签放行机器人（人再确认内容），再正常 merge。

## 6. 提交信息与发布链路

### 6.1 提交信息

- 分支上可以有多次提交；**合并时 squash**，最终提交信息 = PR 标题（正文里的说明会拼进 commit body）。
- 因此 PR 标题要能独立说明这次改动；发版 PR 用 `chore(release): v{x.y.z.s} {代号}`。
- 合并后不需要再手工改提交信息；`required_linear_history` 保证主线上不出现 merge commit。

### 6.2 发布流程（alpha → main）

版本号规则见 `docs/VERSIONING.md`（四段 + 北斗七星代号；`versionCode` 必须单调递增）。

```powershell
# 1) alpha 绿（PR Gate + PR Bot 都过），确认版本号 / CHANGELOG / README 已同步
git switch alpha
git pull --ff-only

# 2) 在 alpha 的发布提交上打 annotated tag（tag 是发布事实，务必带说明）
git tag -a v2.0.3.0 -m "v2.0.3.0 天枢 Dubhe"
git push origin v2.0.3.0

# 3) 开 release 分支（内容 = alpha 当前提交）
git switch -c release/v2.0.3.0
git push -u origin release/v2.0.3.0

# 4) PR 到 main（squash）
gh pr create --base main --title "chore(release): v2.0.3.0 天枢 Dubhe" --body-file pr-body.md
gh pr checks --watch
gh pr merge --squash --delete-branch
```

- tag 指向 `alpha` 上的发布提交；`main` 上多出的一条 squash 提交只用于追溯历史，**发布产物以 tag 为准**。
- 发布前的版本号同步：`app/build.gradle.kts` 的 `versionCode` / `versionName`、`CHANGELOG.md` 新段落、`README.md` 版本行（`docs/VERSIONING.md` §4）。

### 6.3 发布流水线（tag 触发，已加入）

三条工作流分工：

| 工作流 | 触发 | 干什么 | 权限 |
| --- | --- | --- | --- |
| `pr-checks.yml`（PR Gate） | PR | `:core:test` + `assembleDebug`，**绝不发布** | contents: read |
| `android.yml` | push `main` / `alpha`、PR | 编译 debug APK 作为 artifact | read |
| `release.yml` | **push tag `v*`**（或手动填 tag） | 单测 → 构建 release APK → 签名 → 建 Release（APK + `SHA256SUMS`） | contents: write |

签名密钥放在仓库 **Secrets**（缺省时流水线用 debug 密钥并把该 release 标成 prerelease，避免误发）：

| Secret | 内容 |
| --- | --- |
| `SFL_KEYSTORE_BASE64` | 产品 p12 的 base64：`[Convert]::ToBase64String([IO.File]::ReadAllBytes('drcom-release.p12'))` |
| `SFL_KEYSTORE_PASSWORD` | 密钥库口令 |
| `SFL_KEY_ALIAS` | 密钥别名 |
| `SFL_KEY_PASSWORD` | 密钥口令 |

- Release 正文由 `.github/scripts/release_notes.py` 从 `CHANGELOG.md` 生成（本版变更 + 安装包信息表 + 校验），
  并读取 `.github/release-summaries.json` 里该版本的一句话标题；
- tag 已能覆盖：已存在 release 时改为 `upload --clobber` + `edit`（可重跑补发）；
- 手工补发：Actions → **Release APK** → Run workflow → 填已有 tag；
- `android.yml` 的 PR 触发与 `PR Gate` 有重复构建（历史遗留）；后续可以把它收敛为只在 push 上跑，PR 交给 `PR Gate`。
- `1.0` 线用它自带的 `.github/workflows/build-apk.yml`（老工程：无 wrapper、包名 `com.drcom.autologin`），与本流程无关。

## 7. 日常操作示例

### 7.1 alpha 上的功能 / 修复（最常见）

```powershell
# 1) 从最新 alpha 开分支
git switch alpha
git pull --ff-only
git switch -c feat/2.0.3-status-refresh

# 2) 改代码 + 本地验证（与 PR Gate 同一条命令）
./gradlew :core:test :app:assembleDebug

# 3) 小步提交（提交信息同 PR 标题规则；只 add 自己的文件，别把构建产物带上）
git add app/src/main/kotlin/top/tssplus/stardustflashlink/ui/StatusScreen.kt
git commit -m "feat(ui): 状态页倒计时抽成独立 Composable"

# 4) push + 开 PR（普通形式，不要 a:b refspec）
git push -u origin feat/2.0.3-status-refresh
gh pr create --base alpha --title "feat(ui): 状态页倒计时抽成独立 Composable" --body-file pr-body.md

# 5) 等检查：PR Gate（构建）+ PR Bot（审核）
gh pr checks --watch

# 6) squash 合并并删头分支
gh pr merge --squash --delete-branch
```

### 7.2 1.0 上的安全 / 打包修复

```powershell
git switch 1.0
git pull --ff-only
git switch -c fix/1.0.6-packaging
# …只改 v1.6 相关代码（legacy-v1.6/ 或打包脚本），不要夹带 alpha 的功能…
git push -u origin fix/1.0.6-packaging
gh pr create --base 1.0 --title "fix: 修复 v1.6 安装包兼容性" --body-file pr-body.md
gh pr checks --watch
gh pr merge --squash --delete-branch
```

## 8. 常见问题

- **草稿 PR**：Draft 状态下机器人只做提示、不阻断（`draft` 为真时直接判 pass）；点「Ready for review」会触发 `ready_for_review` 事件重跑。
- **PR 显示 “Expected — Waiting for status to be reported”**：job 名被改过。`PR Gate` / `PR Bot` 是分支保护里的必需上下文，改名必须同步 `.github/branch-protection-main.json` 与 `.github/ruleset-alpha.json`。
- **机器人误报**：加 `bot:override` 标签放行（评论会标黄 + 需人工复核），在 PR 里说明原因；随后另开 PR 修 `.github/scripts/pr_review.py` 并补 `--self-test`。
- **改了 `.github/workflows/*.yml` 怎么验证**：本地跑 `python .github/scripts/pr_review.py --self-test`；workflow 本身没法本地执行，小步合并、观察下一次 PR / push 的实际运行；至少确认 YAML 缩进、`on:` 触发、`permissions:` 与 job `name` 没写错。
- **CI 红但本地绿**：先看是不是首次构建下载依赖（PR Gate 超时 25 分钟）；再看 runner 上 JDK 17 与本地是否一致（`temurin`）。
- **fork PR 不评论**：外部 fork 的 PR 机器人拿不到写权限，会判失败并提示维护者人工审（个人项目一般用不到 fork）。
- **直接 push 被拒（`GH006 Protected branch update failed`）**：保护已生效，改走 PR。
- **`git push` 被本机安全阀门拦**：多写了 refspec（`git push origin a:b`）。改成 `git push origin <branch>`；删除远程分支用 `git push origin --delete <branch>`。
- **自己不能 approve 自己的 PR**：个人仓库不要求人工 approve；硬闸门是 `PR Bot`（规则）+ `PR Gate`（构建）。
- **squash 后看不到分支上的提交**：正常。分支上的多次提交会被压成一条，最终提交信息 = PR 标题；要追溯细节看 PR。
