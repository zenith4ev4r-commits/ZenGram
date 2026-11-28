#!/usr/bin/env python3
"""Rename the user-visible 'Telegram' to 'ZenGram' in every res/values*/strings.xml.

Only XML *text nodes* are touched (never attribute values / string names), and
URLs, @handles, t.me/..., Telegram_xxx identifiers are left alone.
Idempotent: safe to run on every build.   Usage: python3 tools/zengram_rename.py [root]
"""
import os
import re
import sys

NEW = "ZenGram"
# not preceded by  / . @ # - _ or a word char; not followed by a word char or a .org/.me/.com domain
PAT = re.compile(r"(?<![\w/.@#\-])(Telegram|TELEGRAM)(?![\w]|\.(?:org|me|dog|com)\b)")
TEXT = re.compile(r">([^<>]+)<")


def repl(m):
    return NEW.upper() if m.group(1) == "TELEGRAM" else NEW


def fix_text(m):
    return ">" + PAT.sub(repl, m.group(1)) + "<"


def main(root):
    files = changed = hits = 0
    for dp, dn, fn in os.walk(root):
        dn[:] = [d for d in dn if d not in (".git", "build", "node_modules", ".gradle")]
        if not re.search(r"[/\\]res[/\\]values[^/\\]*$", dp):
            continue
        for f in fn:
            if f != "strings.xml":
                continue
            path = os.path.join(dp, f)
            files += 1
            with open(path, encoding="utf-8", newline="") as fh:
                src = fh.read()
            out = TEXT.sub(fix_text, src)
            if out != src:
                hits += len(PAT.findall(" ".join(TEXT.findall(src))))
                with open(path, "w", encoding="utf-8", newline="") as fh:
                    fh.write(out)
                changed += 1
    print(f"zengram_rename: {files} strings.xml scanned, {changed} changed, ~{hits} replacements")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ".")
