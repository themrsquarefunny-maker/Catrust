#!/usr/bin/env python3
"""Summarize an APK's internal composition (raw + compressed sizes)."""
import sys
import zipfile
from collections import defaultdict


def category(name: str) -> str:
    if name.startswith("lib/"):
        parts = name.split("/")
        return "lib/" + (parts[1] if len(parts) > 1 else "?")
    if name.startswith("res/"):
        return "res/"
    if name.startswith("assets/"):
        return "assets/"
    if name.startswith("META-INF/"):
        return "META-INF/"
    if name.endswith(".dex"):
        return "dex"
    if name == "resources.arsc":
        return "resources.arsc"
    if name.startswith("kotlin/"):
        return "kotlin/"
    return "other"


def main(path: str) -> None:
    raw = defaultdict(int)
    packed = defaultdict(int)
    entries = []
    with zipfile.ZipFile(path) as zf:
        for info in zf.infolist():
            cat = category(info.filename)
            raw[cat] += info.file_size
            packed[cat] += info.compress_size
            entries.append((info.file_size, info.compress_size, info.filename))
    lines = []
    import os
    lines.append("APK: %s total=%d bytes (%.1f MiB)" % (path, os.path.getsize(path), os.path.getsize(path)/1048576.0))
    for cat in sorted(raw, key=lambda c: -raw[c]):
        lines.append("  %s: raw=%.1f MiB compressed=%.1f MiB" % (cat, raw[cat]/1048576.0, packed[cat]/1048576.0))
    lines.append("Top entries (raw size):")
    for size, comp, name in sorted(entries, reverse=True)[:20]:
        lines.append("  %.2f MiB (compressed %.2f) %s" % (size/1048576.0, comp/1048576.0, name))
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as fh:
            fh.write("## APK size audit\n\n```\n" + "\n".join(lines) + "\n```\n")
    for line in lines:
        print(line)
        if os.environ.get("GITHUB_ACTIONS"):
            print("::notice::" + line[:400])


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.stderr.write("usage: apk_size_audit.py <apk>\n")
        raise SystemExit(2)
    main(sys.argv[1])
