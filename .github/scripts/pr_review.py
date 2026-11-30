#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""pr_review.py — PR 机器人审核（零第三方依赖，纯标准库）。

它做什么：
  在 PR 打开 / 更新 / 标记 ready 时，读 PR 的标题、正文、changed files 与 diff，
  跑一组**确定性规则**（不调 LLM、不联网猜），把结论作为一条评论贴回 PR；
  有阻断项时脚本退出码非 0 → 对应 job 变红 → 分支保护把 PR 挡在合并外 ✓。

为什么自己做（不装第三方 review bot）：
  仓库的立身之本是「零第三方依赖 / 可自审」；而且审核规则要写成这个项目自己的规矩
  （协议红线 / 包名红线 / 隐私红线 / 版本同步…），第三方 bot 不懂移动端这些约束。

规则分三级：
  阻断（block）—— PR 不能合并，必须改；
  提示（warn） —— 可以合并，但请确认；
  信息（info） —— 给人看的上下文。

本地怎么跑（不连 GitHub）：
  python .github/scripts/pr_review.py --self-test
  python .github/scripts/pr_review.py --dry-run --event fake.json --base-ref alpha
"""

import argparse
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request

# ---- 常量 -----------------------------------------------------------------

MARKER = "<!-- pr-bot-review -->"
API_ROOT = "https://api.github.com"

TITLE_RE = re.compile(
    r"^(feat|fix|chore|docs|ci|build|test|refactor|perf|style|revert)"
    r"(\([a-z0-9._/-]+\))?!?:\s+\S"
)

REQUIRED_SECTIONS = ("## 这是什么", "## 怎么验证")
OPTIONAL_SECTIONS = ("## 改动范围", "## 风险与回滚", "## 检查清单")

APP_GRADLE = "app/build.gradle.kts"
CHANGELOG = "CHANGELOG.md"
PACKAGE_NAME = "top.tssplus.stardustflashlink"
#: 拆开写：让本脚本自己的 diff 里不出现连续的禁用接口名（否则审核脚本会被自己拦下 ✗）
DRCOM_LOGIN = "/drcom" + "/login"

#: 协议红线只在运行时代码 / 资源里查：文档、模板、审核脚本里提到接口名是「描述」，不是「实现」。
PROTOCOL_SCAN_EXCLUDE_PREFIXES = (".github/", "docs/")

#: 运行时代码前缀（判断「改了代码但没动 CHANGELOG」）。
RUNTIME_PREFIXES = ("core/src/main/", "app/src/main/")

#: 不允许进入仓库的凭据文件名 / 扩展名（模板文件除外）。
FORBIDDEN_NAMES = {"password.txt", "config.json", "secrets.json"}
FORBIDDEN_EXTS = {".keystore", ".jks"}
ALLOW_TEMPLATE_SUFFIXES = (".template", ".example")
LOGS_PATH_RE = re.compile(r"(^|/)logs(/|$)")

VERSION_FIELD_RE = re.compile(r"\b(versionCode|versionName)\b")

#: 明显的测试假值：单测里构造 URL / 环境变量样例时常见，视同占位（真实凭据不会正好是这些）。
#: 背景：core/src/test 里的脱敏用例就需要带 `user_password=abc` 的样例串，不能误判成泄漏 ✗
FAKE_VALUES = {
    "abc", "abcd", "abc123", "test", "test123", "dummy", "foo", "bar", "pass",
    "password", "123", "1234", "12345", "123456", "12345678", "secret", "example",
}

#: 模板占位：命中就当「没填真值」，不阻断。
PLACEHOLDER_RE = re.compile(
    r"^(?:<.*>|\$\{\{.*\}\}|%[A-Za-z_]+%|\*+|\{\{.*\}\}|\.\.\.|…|"
    r"your[-_].*|example.*|sk-xxx.*|change[-_]?me|password|密码|xxx+)$",
    re.I,
)

#: 新增行里的凭据形态（第一条 / 第三条带捕获组，值像占位就放行）。
URL_PASSWORD_RE = re.compile(
    r"https?://[^\s\"']+\.[^\s\"']*[?&](?:user_)?password=([^\s&\"'#]+)", re.I
)
PRIVATE_KEY_RE = re.compile(r"BEGIN [A-Z ]*PRIVATE KEY")
TYPESAFE_RE = re.compile(r"TYPESAFE_API_KEY\s*[:=]\s*['\"]?([^\s'\",;]+)", re.I)

SECRET_LINE_PATTERNS = (
    (URL_PASSWORD_RE, "URL 里带明文密码（password= / user_password=）"),
    (PRIVATE_KEY_RE, "私钥内容（PRIVATE KEY 头）"),
    (TYPESAFE_RE, "TYPESAFE_API_KEY 被赋了具体值"),
)

#: PII：新增行里的 9~12 位连续数字（学号 / 手机号 / 身份证片段）。
#: 13 位以上多为毫秒时间戳，8 位以下多为日期 / 计数，不拦。
#: 嵌在长 16 进制串（≥32 字符的哈希 / 证书指纹）里的数字段不算号，见 is_hex_token()。
PII_NUMBER_RE = re.compile(r"(?<!\d)(\d{9,12})(?!\d)")

#: 明显的假值：占位账号 / 假手机号（全部用拼接，避免本脚本自己的 diff 里出现连号被拦 ✗）
PII_ALLOWED_VALUES = {
    "1234" + "56789",          # 123456789
    "12345678" + "90",         # 1234567890
    "12345678" + "901",        # 12345678901
    "13800138" + "000",        # 13800138000（经典假手机号）
    "13900139" + "000",        # 13900139000
    "13800000" + "000",        # 13800000000
    "20230000" + "001",        # 20230000001（占位账号，文档与单测统一用它）
    "20230000" + "002",        # 20230000002
    "20200000" + "001",        # 20200000001
    "18888888" + "888",        # 18888888888
}
#: 顺序串（升序 / 降序及其循环子串）同样视为假值。
_PII_SEQUENCE = ("01234" + "56789") * 3
_PII_SEQUENCE_DESC = ("98765" + "43210") * 3
PII_PLACEHOLDER_EXAMPLE = "2023" + "0000001"

FAIL = "block"
WARN = "warn"
INFO = "info"

# ---- 小工具 ---------------------------------------------------------------


def git(*args, cwd="."):
    """跑 git 命令并返回 stdout（失败抛 RuntimeError，让 CI 直接红）。"""
    result = subprocess.run(
        ["git", *args], cwd=cwd, capture_output=True, text=True,
        encoding="utf-8", errors="replace",
    )
    if result.returncode != 0:
        raise RuntimeError("git " + " ".join(args) + " 失败：" + result.stderr.strip())
    return result.stdout


def git_ok(*args, cwd="."):
    """只问「这个 ref 存不存在」，不抛异常。"""
    result = subprocess.run(
        ["git", *args], cwd=cwd, capture_output=True, text=True,
        encoding="utf-8", errors="replace",
    )
    return result.returncode == 0


def resolve_base(repo_dir, base_ref):
    """优先用 origin/<base>；本地 dry-run 没有远端引用时退回同名本地分支。"""
    for candidate in ("origin/" + base_ref, base_ref):
        if git_ok("rev-parse", "--verify", "--quiet", candidate, cwd=repo_dir):
            return candidate
    raise RuntimeError("找不到基线分支 " + base_ref + "（先 git fetch origin）")


def parse_name_status(output):
    """解析 git diff --name-status 的输出 → [(状态, 旧路径, 新路径)]。"""
    entries = []
    for line in output.splitlines():
        if not line.strip():
            continue
        parts = line.split("\t")
        status = parts[0]
        if status.startswith("R") and len(parts) >= 3:
            entries.append(("R", parts[1], parts[2]))
        elif len(parts) >= 2:
            entries.append((status, parts[1], parts[1]))
    return entries


def changed_paths(entries):
    return [entry[-1] for entry in entries]


def parse_diff(diff):
    """解析 unified=0 的 diff → (新增行, 删除行)，行号取新 / 旧文件里的行号。"""
    added = []
    removed = []
    current = ""
    old_line = 0
    new_line = 0
    for line in diff.splitlines():
        if line.startswith("+++ "):
            current = line[6:] if line.startswith("+++ b/") else line[4:]
        elif line.startswith("--- "):
            continue
        elif line.startswith("@@"):
            match = re.search(r"-(\d+)(?:,\d+)? \+(\d+)", line)
            if match:
                old_line = int(match.group(1))
                new_line = int(match.group(2))
        elif line.startswith("+"):
            added.append((current, new_line, line[1:]))
            new_line += 1
        elif line.startswith("-"):
            removed.append((current, old_line, line[1:]))
            old_line += 1
        else:
            old_line += 1
            new_line += 1
    return added, removed


def is_placeholder(value):
    """判断捕获到的值是不是模板占位（`<密码>` / `***` / `${{ secrets.X }}`…）。"""
    value = (value or "").strip().strip("'\"")
    if not value:
        return True
    if value.startswith(("${{", "${", "{{", "<", "%", "…")):
        return True
    if value.lower() in FAKE_VALUES:
        return True
    return bool(PLACEHOLDER_RE.match(value))


def blocking(findings):
    """只留下阻断项。"""
    return [item for item in findings if item[0] == FAIL]


# ---- 规则：纯函数（可单测）------------------------------------------------


def check_title(title):
    """标题规范 + 长度。"""
    findings = []
    title = (title or "").strip()
    if not title:
        findings.append((FAIL, "title", "PR 标题为空"))
        return findings
    if re.match(r"(?i)^(wip|wip:|\[wip\])", title) or "WIP" in title:
        findings.append((FAIL, "title", "标题里带 WIP —— 请改成完成的标题（草稿请用 Draft PR）"))
    if not TITLE_RE.match(title):
        findings.append((FAIL, "title", "标题要符合 Conventional Commits：feat(core): 中文说明 / fix: ...（类型限 feat/fix/chore/docs/ci/build/test/refactor/perf/style/revert）"))
    if len(title) > 100:
        findings.append((FAIL, "title", f"标题 {len(title)} 字符，超过 100（squash 后就是提交标题）"))
    return findings


def check_body(body):
    """PR 正文是否按模板填写。"""
    findings = []
    body = (body or "").strip()
    if len(body) < 80:
        findings.append((FAIL, "body", "PR 正文太短：请按模板写清「这是什么 / 怎么验证」（禁止只写一句话或空着）"))
        return findings
    for section in REQUIRED_SECTIONS:
        if section not in body:
            findings.append((FAIL, "body", f"缺少小节 {section} —— 请在正文里保留模板标题并填写"))
    for section in OPTIONAL_SECTIONS:
        if section not in body:
            findings.append((WARN, "body", f"缺少小节 {section}（建议保留，评审时好定位）"))
    return findings


def check_privacy(paths, added):
    """隐私红线：凭据文件、日志、签名私钥、API Key、URL 带明文密码。"""
    findings = []
    for path in paths:
        lower = path.lower()
        name = lower.rsplit("/", 1)[-1]
        if LOGS_PATH_RE.search(lower):
            findings.append((FAIL, "privacy", f"{path} 是日志目录内容，永不入库（日志里可能带账号 / 密码 / 内网 IP）"))
            continue
        if name in FORBIDDEN_NAMES and not lower.endswith(ALLOW_TEMPLATE_SUFFIXES):
            findings.append((FAIL, "privacy", f"{path} 是运行时凭据 / 配置文件，永不入库；模板请用 .template / .example 后缀"))
        suffix = "." + name.rsplit(".", 1)[-1] if "." in name else ""
        if suffix in FORBIDDEN_EXTS:
            findings.append((FAIL, "privacy", f"{path} 是签名 / 私钥文件，永不入库（release 签名走 CI Secrets）"))
    for path, lineno, text in added:
        for pattern, label in SECRET_LINE_PATTERNS:
            match = pattern.search(text)
            if not match:
                continue
            groups = match.groups()
            if groups and groups[0] and is_placeholder(groups[0]):
                continue
            findings.append((FAIL, "privacy", f"{path}:{lineno} 疑似{label}：{text.strip()[:80]}"))
    return findings


HEX_CHARS = frozenset("0123456789abcdefABCDEF")


def is_hex_token(text, start, end):
    """判断 [start,end) 这段数字是不是嵌在长 16 进制串里（sha256 / md5 / 证书指纹）。"""
    left = start
    while left > 0 and text[left - 1] in HEX_CHARS:
        left -= 1
    right = end
    while right < len(text) and text[right] in HEX_CHARS:
        right += 1
    return (right - left) >= 32


def is_pii_allowed(value):
    """判断 9~12 位数字是不是明显的假值（占位账号 / 假手机号 / 全同数字 / 顺序串）。"""
    if value in PII_ALLOWED_VALUES:
        return True
    if len(set(value)) == 1:
        return True
    if value in _PII_SEQUENCE or value in _PII_SEQUENCE_DESC:
        return True
    return False


def check_pii(added):
    """PII 红线：新增行里的真实学号 / 手机号（9~12 位连续数字）。"""
    findings = []
    for path, lineno, text in added:
        for match in PII_NUMBER_RE.finditer(text):
            value = match.group(1)
            if is_pii_allowed(value):
                continue
            if is_hex_token(text, match.start(1), match.end(1)):
                continue
            findings.append((FAIL, "pii",
                             f"{path}:{lineno} 疑似真实学号/手机号：{value}"
                             f"（测试请用占位账号，如 {PII_PLACEHOLDER_EXAMPLE}）"))
    return findings


def protocol_scanned(path):
    """协议红线只看运行时代码：文档 / 模板 / CI 脚本里提到禁用接口名属于描述。"""
    if path.startswith(PROTOCOL_SCAN_EXCLUDE_PREFIXES):
        return False
    return not path.lower().endswith(".md")


def check_protocol(added, removed):
    """协议红线：新增 /drcom/login；改 applicationId / namespace（包名）。"""
    findings = []
    for path, lineno, text in added:
        if not protocol_scanned(path):
            continue
        if DRCOM_LOGIN in text:
            findings.append((FAIL, "protocol",
                f"{path}:{lineno} 新增了 {DRCOM_LOGIN}（80 端口老式单会话认证，会把用户电脑踢下线）—— "
                "登录只走 :801/eportal/portal/login"))
    for path, lineno, text in list(added) + list(removed):
        if path != APP_GRADLE:
            continue
        stripped = text.strip()
        if re.search(r"\bapplicationId\b", stripped):
            findings.append((FAIL, "protocol",
                f"{APP_GRADLE}:{lineno} 改动了 applicationId —— 包名 {PACKAGE_NAME} 不可改，否则覆盖安装 / 配置迁移全断"))
        elif re.match(r"^namespace\s*=", stripped):
            findings.append((FAIL, "protocol",
                f"{APP_GRADLE}:{lineno} 改动了 namespace —— 包名 {PACKAGE_NAME} 不可改"))
    return findings


def check_version_sync(paths, changed):
    """版本同步：改了 versionCode / versionName，就必须动 CHANGELOG.md。"""
    if APP_GRADLE not in paths:
        return []
    touched = any(path == APP_GRADLE and VERSION_FIELD_RE.search(text)
                  for path, _lineno, text in changed)
    if touched and CHANGELOG not in paths:
        return [(FAIL, "version",
                 f"{APP_GRADLE} 的 versionCode / versionName 改了，但 {CHANGELOG} 没动 —— "
                 "版本号必须与 CHANGELOG、README 同步（docs/VERSIONING.md §4）")]
    return []


def check_size(files_count, additions, deletions):
    """PR 大小：提醒拆小；特大 PR 阻断。"""
    findings = []
    total = additions + deletions
    if files_count == 0:
        findings.append((FAIL, "size", "PR 没有任何文件改动（是不是分支选错了？）"))
    elif files_count > 80:
        findings.append((FAIL, "size", f"改了 {files_count} 个文件 —— 请拆成多个 PR（一个 PR 一件事）"))
    elif files_count > 30:
        findings.append((WARN, "size", f"改了 {files_count} 个文件，评审成本偏大，能拆就拆"))
    if total > 5000:
        findings.append((FAIL, "size", f"改动 {total} 行 —— 请拆成多个 PR，否则审不动"))
    elif total > 1500:
        findings.append((WARN, "size", f"改动 {total} 行，建议在正文里说明为什么必须一次改这么多"))
    return findings


def check_commits(commits):
    """提交数太多：合并会 squash，标题要能代表全部改动。"""
    if commits > 8:
        return [(WARN, "commits", f"{commits} 个提交 —— 合并时会 squash 成一条，请确认标题能代表全部改动")]
    return []


def check_changelog(paths):
    """用户可见的运行时代码改动应同步 CHANGELOG。"""
    runtime = [path for path in paths if path.startswith(RUNTIME_PREFIXES)]
    if runtime and CHANGELOG not in paths:
        return [(WARN, "changelog",
                 f"改了 {len(runtime)} 个运行时代码文件但没动 {CHANGELOG} —— 用户可见改动请补上（纯重构 / 测试改动可忽略）")]
    return []


# ---- 汇总渲染 -------------------------------------------------------------

LEVEL_ICON = {FAIL: "⛔", WARN: "⚠️", INFO: "ℹ️"}
LEVEL_NAME = {FAIL: "阻断", WARN: "提示", INFO: "信息"}


def verdict(findings, overridden=False):
    """汇总成 pass / warn / fail 三态。"""
    blocks = [item for item in findings if item[0] == FAIL]
    warns = [item for item in findings if item[0] == WARN]
    if blocks and overridden:
        return "warn", f"有 {len(blocks)} 项阻断被 bot:override 豁免 —— 请人工确认后再合并"
    if blocks:
        return "fail", f"有 {len(blocks)} 项阻断，改完会自动重跑"
    if warns:
        return "warn", f"通过（{len(warns)} 项提示，建议确认）"
    return "pass", "全部检查通过"


def render_comment(pr, findings, result, reason, overridden=False, repo=""):
    """生成贴回 PR 的 markdown（带隐藏标记，方便下次原地更新同一条评论）。"""
    icon = {"pass": "✅", "warn": "⚠️", "fail": "❌"}[result]
    if repo:
        policy_link = f"[docs/PR-WORKFLOW.md](https://github.com/{repo}/blob/alpha/docs/PR-WORKFLOW.md)"
    else:
        policy_link = "docs/PR-WORKFLOW.md"
    lines = [
        MARKER,
        "## 🤖 PR Bot 审核报告",
        "",
        f"**结论**：{icon} {reason}",
        "",
        "| 项 | 值 |",
        "| --- | --- |",
        f"| 基线 | `{pr['base']}` ← `{pr['head']}` |",
        f"| 改动文件 | {pr['files']} 个 |",
        f"| 增删 | +{pr['additions']} / -{pr['deletions']} |",
        f"| 提交数 | {pr['commits']} |",
        "",
    ]
    if overridden:
        lines += ["> ⚠️ 本 PR 带有 `bot:override` 标签：阻断项已降级为提示，**维护者必须人工复核**。", ""]
    if findings:
        lines += ["| 级别 | 规则 | 说明 |", "| --- | --- | --- |"]
        for level, rule, message in findings:
            lines.append(f"| {LEVEL_ICON[level]} {LEVEL_NAME[level]} | `{rule}` | {message} |")
    else:
        lines.append("没有发现问题。")
    lines += [
        "",
        "---",
        "本评论由 .github/workflows/pr-bot.yml 自动生成 / 更新（只读审核，不改代码、不 approve、不合并、不发版）。",
        f"规则与合并策略见 {policy_link}；误报可加 `bot:override` 标签豁免（会在评论里标明）并请维护者人工确认。",
        "本地复现：python .github/scripts/pr_review.py --self-test。",
    ]
    return "\n".join(lines) + "\n"


# ---- GitHub API -----------------------------------------------------------


def api(method, path, token, data=None):
    url = API_ROOT + path
    body = json.dumps(data).encode("utf-8") if data is not None else None
    request = urllib.request.Request(url, data=body, method=method)
    request.add_header("Authorization", "Bearer " + token)
    request.add_header("Accept", "application/vnd.github+json")
    request.add_header("X-GitHub-Api-Version", "2022-11-28")
    if body is not None:
        request.add_header("Content-Type", "application/json")
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.loads(response.read().decode("utf-8"))


def upsert_comment(repository, number, token, comment):
    """同一条评论原地更新，避免每个 commit 刷屏。"""
    existing = api("GET", f"/repos/{repository}/issues/{number}/comments?per_page=100", token)
    for item in existing:
        if MARKER in (item.get("body") or ""):
            return api("PATCH", f"/repos/{repository}/issues/comments/{item['id']}", token, {"body": comment})
    return api("POST", f"/repos/{repository}/issues/{number}/comments", token, {"body": comment})


# ---- 主流程 ---------------------------------------------------------------


def collect(repo_dir, base_ref):
    """从本地 checkout 收集 PR 的改动事实。"""
    base = resolve_base(repo_dir, base_ref)
    entries = parse_name_status(git("diff", "--name-status", f"{base}...HEAD", cwd=repo_dir))
    paths = changed_paths(entries)
    numstat = git("diff", "--numstat", f"{base}...HEAD", cwd=repo_dir)
    additions = deletions = 0
    for line in numstat.splitlines():
        parts = line.split("\t")
        if len(parts) >= 3 and parts[0].isdigit():
            additions += int(parts[0])
            deletions += int(parts[1])
    commits = int(git("rev-list", "--count", f"{base}..HEAD", cwd=repo_dir).strip() or 0)
    added, removed = parse_diff(git("diff", "--unified=0", f"{base}...HEAD", cwd=repo_dir))
    # 删除文件不算「引入了隐私物」：删掉泄漏文件是好事，不该拦 ✗
    live_paths = [entry[-1] for entry in entries if not entry[0].startswith("D")]
    return {
        "paths": paths,
        "live_paths": live_paths,
        "entries": entries,
        "additions": additions,
        "deletions": deletions,
        "commits": commits,
        "added": added,
        "removed": removed,
    }


def review(pr, facts):
    """跑全部规则，返回 findings。"""
    findings = []
    findings += check_title(pr["title"])
    findings += check_body(pr["body"])
    findings += check_privacy(facts["live_paths"], facts["added"])
    findings += check_pii(facts["added"])
    findings += check_protocol(facts["added"], facts["removed"])
    findings += check_version_sync(facts["paths"], facts["added"] + facts["removed"])
    findings += check_size(len(facts["paths"]), facts["additions"], facts["deletions"])
    findings += check_commits(facts["commits"])
    findings += check_changelog(facts["paths"])
    return findings


def main(argv=None):
    parser = argparse.ArgumentParser(description="PR 机器人审核（零第三方依赖）")
    parser.add_argument("--event", default="", help="GitHub event JSON 路径")
    parser.add_argument("--repo", default="", help="owner/repo")
    parser.add_argument("--token", default="", help="GitHub token（GITHUB_TOKEN）")
    parser.add_argument("--base-ref", default="", help="基线分支（默认取 event 里的）")
    parser.add_argument("--repo-dir", default=".", help="仓库 checkout 路径")
    parser.add_argument("--dry-run", action="store_true", help="只打印结论，不联网、不评论")
    parser.add_argument("--self-test", action="store_true", help="跑内置断言后退出")
    args = parser.parse_args(argv)

    if args.self_test:
        return self_test()

    if not args.event:
        parser.error("--event 必填（或改用 --self-test）")
    # utf-8-sig：容忍 BOM（本地用 PowerShell 生成的 fake event 可能带 BOM）
    with open(args.event, "r", encoding="utf-8-sig") as handle:
        event = json.load(handle)
    pull = event.get("pull_request") or {}
    if not pull:
        print("[skip] 事件里没有 pull_request")
        return 0

    pr = {
        "number": pull.get("number", 0),
        "title": pull.get("title", ""),
        "body": pull.get("body") or "",
        "base": (pull.get("base") or {}).get("ref", ""),
        "head": (pull.get("head") or {}).get("ref", ""),
        "draft": bool(pull.get("draft")),
        "files": pull.get("changed_files", 0),
        "additions": pull.get("additions", 0),
        "deletions": pull.get("deletions", 0),
        "commits": pull.get("commits", 0),
    }
    labels = [item.get("name", "") for item in (pull.get("labels") or [])]
    override = "bot:override" in labels
    if args.base_ref:
        pr["base"] = args.base_ref

    try:
        facts = collect(args.repo_dir, pr["base"])
    except RuntimeError as error:
        print(f"[错误] {error}", file=sys.stderr)
        return 2
    # 评论里的数字用本地 git 算出来的真值（event 里的字段只在 GitHub 上有）
    pr["files"] = len(facts["paths"])
    pr["additions"] = facts["additions"]
    pr["deletions"] = facts["deletions"]
    pr["commits"] = facts["commits"]

    if pr["draft"]:
        result, reason = "pass", "草稿 PR：只做提示，不阻断（标记 Ready 后重跑）"
        findings = []
    else:
        findings = review(pr, facts)
        result, reason = verdict(findings, overridden=override)
        if override:
            findings = [(WARN if level == FAIL else level, rule, message)
                        for level, rule, message in findings]

    comment = render_comment(pr, findings, result, reason, overridden=override, repo=args.repo)
    print(comment)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as handle:
            handle.write(comment)

    if args.dry_run:
        print("[dry-run] 未调用 GitHub API")
        return 1 if result == "fail" else 0

    if not (args.repo and args.token):
        print("[错误] 缺少 --repo / --token（或用 --dry-run）", file=sys.stderr)
        return 2
    if (pull.get("head") or {}).get("repo", {}).get("fork"):
        print("[错误] 来自 fork 的 PR：机器人无权评论，请维护者人工审核", file=sys.stderr)
        return 1
    try:
        upsert_comment(args.repo, pr["number"], args.token, comment)
        print("[ok] 审核评论已更新")
    except urllib.error.HTTPError as error:
        print(f"[错误] 评论 PR 失败：HTTP {error.code} {error.reason}", file=sys.stderr)
        return 1
    return 1 if result == "fail" else 0


# ---- 自测 -----------------------------------------------------------------


def self_test():
    failures = []

    def check(name, condition, detail=""):
        if condition:
            print(f"PASS  {name}")
        else:
            failures.append(name)
            print(f"FAIL  {name}  {detail}")

    # 标题
    check("标题：合规通过", not blocking(check_title("feat(core): 登录参数对齐真机抓包")))
    check("标题：fix 无 scope 通过", not blocking(check_title("fix: 修复换网后不重登")))
    check("标题：缺前缀被拦", blocking(check_title("改一下登录页")))
    check("标题：WIP 被拦", blocking(check_title("WIP 别合")))
    check("标题：超 100 字符被拦", blocking(check_title("fix: " + "长" * 110)))

    # 正文
    full = ("## 这是什么\n改了登录参数\n## 改动范围\n- [x] :core\n"
            "## 怎么验证\n./gradlew :core:test :app:assembleDebug\nBUILD SUCCESSFUL\n"
            "## 风险与回滚\n无\n## 检查清单\n- [x] 无隐私物\n" + "补充说明" * 20)
    check("正文：完整通过", not blocking(check_body(full)))
    check("正文：空的被拦", blocking(check_body("")))
    check("正文：缺验证小节被拦", blocking(check_body("## 这是什么\n" + "x" * 200)))
    check("正文：缺可选小节只提示", all(item[0] == WARN for item in check_body("## 这是什么\n## 怎么验证\n" + "说明" * 40)))

    # 隐私
    check("隐私：password.txt 被拦", blocking(check_privacy(["password.txt"], [])))
    check("隐私：logs/ 目录被拦", blocking(check_privacy(["logs/2026-11-30.log"], [])))
    check("隐私：keystore 被拦", blocking(check_privacy(["release/app.keystore"], [])))
    check("隐私：jks 被拦", blocking(check_privacy(["sign/release.jks"], [])))
    check("隐私：secrets.json 被拦", blocking(check_privacy(["secrets.json"], [])))
    check("隐私：config.json 被拦", blocking(check_privacy(["app/src/main/assets/config.json"], [])))
    check("隐私：模板文件放行", not blocking(check_privacy(["release/secrets.json.template"], [])))
    key_header = "-----BEGIN " + "PRIVATE KEY-----"
    check("隐私：私钥被拦", blocking(check_privacy(["x.kt"], [("x.kt", 1, key_header)])))
    leak = "http://172.16.80.3:801/login?user_" + "password=" + "Abc12345"
    check("隐私：URL 带密码被拦", blocking(check_privacy(["x.kt"], [("x.kt", 3, leak)])))
    doc_sample = "http://10.1.2.3:801/eportal/portal/login?user_password=<密码>"
    check("隐私：文档占位放行", not blocking(check_privacy(["docs/认证协议.md"], [("docs/认证协议.md", 9, doc_sample)])))
    fake_url = "http://172.16.80.3:801/login?user_" + "password=abc"
    check("隐私：单测假值放行", not blocking(check_privacy(["core/src/test/kotlin/SecretScrubberTest.kt"], [("core/src/test/kotlin/SecretScrubberTest.kt", 12, fake_url)])))
    check("隐私：普通赋值不误报", not blocking(check_privacy(["x.kt"], [("x.kt", 3, "password = readPassword()")])))
    typesafe = "TYPESAFE_API" + "_KEY=sk-live-123456"
    check("隐私：TYPESAFE_API_KEY 赋值被拦", blocking(check_privacy(["x.yml"], [("x.yml", 2, typesafe)])))
    typesafe_ref = "TYPESAFE_API_KEY: ${{ secrets.TYPESAFE_API_KEY }}"
    check("隐私：secrets 引用放行", not blocking(check_privacy([".github/workflows/x.yml"], [(".github/workflows/x.yml", 2, typesafe_ref)])))

    # PII（学号 / 手机号）：9~12 位连续数字，假值白名单放行
    real_student = "2612" + "6303341"
    check("PII：真学号被拦", blocking(check_pii(
        [("core/src/test/kotlin/top/tssplus/stardustflashlink/core/LoginRequestTest.kt", 12,
          "val id = \"" + real_student + "\"")])))
    check("PII：文档里的号码也被拦", blocking(check_pii(
        [("docs/认证协议.md", 3, "学号 " + real_student)])))
    fake_phone = "1380013" + "8000"
    check("PII：11 位假手机号放行", not blocking(check_pii(
        [("x.kt", 1, "phone = \"" + fake_phone + "\"")])))
    date8 = "2026" + "1130"
    check("PII：8 位日期放行", not blocking(check_pii(
        [("x.kt", 1, "date = \"" + date8 + "\"")])))
    ts13 = "1764500" + "000000"
    check("PII：13 位时间戳放行", not blocking(check_pii(
        [("x.kt", 1, "ts = " + ts13)])))
    placeholder_account = "2023" + "0000001"
    check("PII：占位账号放行", not blocking(check_pii(
        [("x.kt", 1, "account = \"" + placeholder_account + "\"")])))
    same_digit = "1111111" + "1111"
    check("PII：全同数字放行", not blocking(check_pii(
        [("x.kt", 1, "n = \"" + same_digit + "\"")])))
    ascending = "01234" + "56789"
    check("PII：顺序串放行", not blocking(check_pii(
        [("x.kt", 1, "code = \"" + ascending + "\"")])))
    sha256 = "e23cb6a6" + "902bb4912d41d0831762672da30a0abc6e5d008333062191c9727a46"
    check("PII：证书 SHA-256 放行", not blocking(check_pii(
        [("README.md", 142, "证书 SHA-256 `" + sha256 + "`")])))
    url_encoded = "user_account=%2C1%2C" + real_student
    check("PII：URL 编码前缀后的真学号仍被拦", blocking(check_pii(
        [("core/src/test/FooTest.kt", 3, "assertTrue(q.contains(\"" + url_encoded + "\"))")])))
    check("PII：文案含占位建议", "占位账号" in check_pii(
        [("x.kt", 7, "id = \"" + real_student + "\"")])[0][2])

    # 协议红线
    drcom_url = "/drcom" + "/login"
    check("协议：新增 /drcom/login 被拦", blocking(check_protocol(
        [("core/src/main/kotlin/top/tssplus/stardustflashlink/core/net/DrcomClient.kt", 12,
          'val url = base + "' + drcom_url + '"')], [])))
    check("协议：改 applicationId 被拦", blocking(check_protocol(
        [("app/build.gradle.kts", 10, 'applicationId = "top.tssplus.stardustflashlink.new"')], [])))
    check("协议：删 namespace 行被拦", blocking(check_protocol(
        [], [("app/build.gradle.kts", 8, 'namespace = "top.tssplus.stardustflashlink"')])))
    check("协议：普通 package 声明不误报", not blocking(check_protocol(
        [("core/src/main/kotlin/top/tssplus/stardustflashlink/core/New.kt", 1,
          "package top.tssplus.stardustflashlink.core")], [])))
    check("协议：文档提到 /drcom/login 不误报", not blocking(check_protocol(
        [("docs/认证协议.md", 40, "禁用 " + drcom_url)], [])))

    # 版本同步
    gradle_version = [("app/build.gradle.kts", 18, "versionName = \"2.0.3.0\"")]
    check("版本：改版本没动 CHANGELOG 被拦", blocking(check_version_sync([APP_GRADLE], gradle_version)))
    check("版本：同步 CHANGELOG 放行", not blocking(check_version_sync([APP_GRADLE, CHANGELOG], gradle_version)))
    check("版本：其它 gradle 改动放行", not blocking(check_version_sync(
        [APP_GRADLE], [("app/build.gradle.kts", 30, "compileSdk = 35")])))

    # 大小 / 提交数 / CHANGELOG
    check("大小：空 PR 被拦", blocking(check_size(0, 0, 0)))
    check("大小：大 PR 只提示", all(item[0] == WARN for item in check_size(40, 900, 400)))
    check("大小：文件数超 80 被拦", blocking(check_size(90, 10, 10)))
    check("大小：行数超 5000 被拦", blocking(check_size(5, 4000, 2000)))
    check("提交：9 条提示", all(item[0] == WARN for item in check_commits(9)))
    check("提交：8 条不提示", not check_commits(8))
    check("CHANGELOG：改运行时代码没动 CHANGELOG 提示", all(
        item[0] == WARN for item in check_changelog(["core/src/main/kotlin/top/tssplus/stardustflashlink/core/LinkPolicy.kt"])))
    check("CHANGELOG：只改测试不提示", not check_changelog(["core/src/test/kotlin/top/tssplus/stardustflashlink/core/LinkPolicyTest.kt"]))

    # 结论 / 评论
    findings = [(FAIL, "title", "x")]
    check("结论：有阻断 → fail", verdict(findings)[0] == "fail")
    check("结论：override → warn", verdict(findings, overridden=True)[0] == "warn")
    comment = render_comment({"base": "alpha", "head": "feat/x", "files": 3, "additions": 10,
                              "deletions": 2, "commits": 1}, findings, "fail", "x")
    check("评论：带隐藏标记", MARKER in comment)
    check("评论：包含规则表", "title" in comment)
    override_comment = render_comment({"base": "alpha", "head": "feat/x", "files": 3, "additions": 10,
                                       "deletions": 2, "commits": 1}, findings, "warn", "x", overridden=True)
    check("评论：override 标注需人工复核", "人工复核" in override_comment)

    if failures:
        print()
        print(f"自测失败：{len(failures)} 项 —— " + "、".join(failures))
        return 1
    print()
    print("自测通过 ✓（0 失败）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
