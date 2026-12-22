#!/usr/bin/env python3
"""Play "What's new" text for a version, from its CHANGELOG.md section.

Usage: scripts/whatsnew.py VERSION [CHANGELOG.md] > whatsnew/whatsnew-en-US
Play caps release notes at 500 characters: entries that do not fit are cut whole.
"""
import re
import sys

LIMIT = 500


def notes(version: str, changelog: str) -> str:
    section, inside = [], False
    for line in changelog.splitlines():
        if line.startswith("## "):
            if inside:
                break
            inside = re.match(r"## \[?v?" + re.escape(version) + r"[\]\s]", line + " ") is not None
            continue
        if inside:
            section.append(line)

    out = []
    for line in section:
        if line.startswith("### "):
            out.append(line[4:].strip() + ":")
        elif line.startswith("* "):
            text = re.sub(r"\s*\(\[[^\]]*\]\([^)]*\)\)", "", line[2:])  # ([#9](...)) ([abc](...))
            text = re.sub(r"^\*\*[^*]+:\*\*\s*", "", text)  # **scope:**
            text = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", text).strip()
            if text:
                out.append("• " + text[0].upper() + text[1:])

    kept = []
    for line in out:
        if len("\n".join(kept + [line])) > LIMIT:
            break
        kept.append(line)
    # Drop a trailing heading left without entries.
    while kept and kept[-1].endswith(":"):
        kept.pop()
    text = "\n".join(kept)
    return text or "Bug fixes and improvements."


if __name__ == "__main__":
    version = sys.argv[1].removeprefix("v")
    path = sys.argv[2] if len(sys.argv) > 2 else "CHANGELOG.md"
    with open(path, encoding="utf-8") as f:
        print(notes(version, f.read()))
