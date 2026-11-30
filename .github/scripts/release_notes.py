#!/usr/bin/env python3
"""release_notes.py — 从 CHANGELOG 生成 GitHub Release 正文（纯标准库）。

为什么单独写一个脚本：发版正文必须和仓库里的 CHANGELOG 一致（不手抄、不漂移），
同时把「安装包信息（文件名 / 大小 / SHA256 / 构建提交 / 系统要求）」和校验命令固定下来，
对标 Windows 线 packaging/RELEASE-NOTES.md 的结构。

用法：
  python3 .github/scripts/release_notes.py \
    --changelog CHANGELOG.md --version 2.0.2.0 \
    --apk-name StardustFlashLink-Mobile-v2.0.2.0.apk --apk-size 6252683 \
    --sha256 <hex> --commit ac49217 --date 2026-11-30 --out NOTES.md

只读 CHANGELOG、只写 --out 指定的文件；找不到版本段落时退化成「本次发布」+ 提示，不抛异常。
"""

import argparse
import re
import sys


def extract_section(changelog_text, version):
    """取 `## {version}` 到下一个 `## ` 之间的正文；找不到返回 None。"""
    pattern = re.compile(r"^##\s+" + re.escape(version) + r"\b.*$", re.M).search(changelog_text)
    if not pattern:
        return None
    start = pattern.end()
    nxt = re.compile(r"^##\s+", re.M).search(changelog_text, start)
    end = nxt.start() if nxt else len(changelog_text)
    return changelog_text[start:end].strip("\n")


def one_line_summary(section):
    """从变更段落里挑第一句能当标题的话（去掉 markdown 修饰，截到 60 字）。"""
    if not section:
        return ""
    for raw in section.splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or line.startswith(">") or line.startswith("|"):
            continue
        if line.startswith("-") or line.startswith("*"):
            text = line[1:].strip()
            text = re.sub(r"\*\*|`", "", text)
            if text:
                return text if len(text) <= 60 else text[:59] + "…"
    return ""


def build_notes(args, section):
    body = section if section else "（CHANGELOG 里没有找到 `## " + args.version + "` 段落，请人工补充）"
    size_mb = (args.apk_size / 1024.0 / 1024.0) if args.apk_size else 0.0
    lines = [
        "Android APK **v" + args.version + "**（CI 构建 · 无需安装运行时）。",
        "",
        "## 本版变更",
        "",
        body,
        "",
        "## 安装包信息",
        "",
        "| 项 | 值 |",
        "| --- | --- |",
        "| 应用版本 | " + args.version + " |",
        "| 文件名 | `" + args.apk_name + "` |",
        "| 大小 | {:,} bytes（约 {:.1f} MB） |".format(args.apk_size or 0, size_mb),
        "| SHA256 | `" + (args.sha256 or "-") + "` |",
        "| 构建提交 | `" + (args.commit or "-") + "` |",
        "| 构建时间 | " + args.date + " |",
        "| 系统要求 | Android 8.0（API 26）及以上；优先小米 HyperOS |",
        "",
        "首次使用：**设置 → 账户与登录密码** 填账号 / 运营商 / 密码 → 状态页点大圆「立即登录」。",
        "要锁屏 / 换网后自动重连：**设置 → 常驻与自启** 打开常驻，并按状态页「HyperOS 保活」卡片的清单放行系统限制。",
        "",
        "## 校验",
        "",
        "```",
        "certutil -hashfile " + args.apk_name + " SHA256",
        "# 应与上面 SHA256 / 附件 SHA256SUMS.txt 一致",
        "```",
    ]
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--changelog", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--apk-name", required=True)
    parser.add_argument("--apk-size", type=int, default=0)
    parser.add_argument("--sha256", default="")
    parser.add_argument("--commit", default="")
    parser.add_argument("--date", default="")
    parser.add_argument("--summary-out", default="")
    parser.add_argument("--summaries", default="", help="可选 JSON：{版本: 一句话标题}")
    parser.add_argument("--out", required=True)
    parser.add_argument("--check", action="store_true", help="只校验能解析，不写文件")
    args = parser.parse_args()

    try:
        with open(args.changelog, "r", encoding="utf-8") as handle:
            text = handle.read()
    except OSError as exc:
        print("读取 CHANGELOG 失败：{}".format(exc), file=sys.stderr)
        return 2

    section = extract_section(text, args.version)
    notes = build_notes(args, section)
    summary = one_line_summary(section)
    if args.summaries:
        try:
            import json
            with open(args.summaries, "r", encoding="utf-8") as handle:
                mapping = json.load(handle)
            summary = str(mapping.get(args.version, "")).strip() or summary
        except (OSError, ValueError) as exc:
            print("读取 summary 映射失败（继续用自动摘要）：{}".format(exc), file=sys.stderr)

    if args.check:
        print("section_found={} chars={} summary={!r}".format(section is not None, len(section or ""), summary))
        return 0

    with open(args.out, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(notes)
    if args.summary_out:
        with open(args.summary_out, "w", encoding="utf-8", newline="\n") as handle:
            handle.write(summary)
    print("notes written: {} ({} bytes), summary={!r}".format(args.out, len(notes.encode("utf-8")), summary))
    return 0


if __name__ == "__main__":
    sys.exit(main())