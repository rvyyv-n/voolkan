#!/usr/bin/env python3
"""Cross-platform verification checks for voolkan (notices, lang keys, line-refs).

Mirrors tools/check-notices.ps1, tools/check-lang.ps1, and tools/check-linerefs.ps1
using Python 3 stdlib only so Linux, macOS, and Windows runners share one check command.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
UPSTREAM_FALLBACK_SHA = "7f69043"
SKIP_LANG_RE = re.compile(r"getProperty|getBoolean|Integer\.getInteger")
LANG_KEY_RE = re.compile(r'"((?:vulkanmod|voolkan)\.[A-Za-z0-9_.]+)"')


def resolve_upstream_base(requested: str) -> str:
    for candidate in (requested, UPSTREAM_FALLBACK_SHA):
        proc = subprocess.run(
            ["git", "-C", str(REPO_ROOT), "rev-parse", "--verify", "--quiet", f"{candidate}^{{commit}}"],
            capture_output=True,
            text=True,
        )
        if proc.returncode == 0:
            return candidate
    raise RuntimeError(
        f"Neither '{requested}' nor fallback commit '{UPSTREAM_FALLBACK_SHA}' exists in this clone."
    )


def check_notices(base: str) -> int:
    ref = resolve_upstream_base(base)
    proc = subprocess.run(
        ["git", "-C", str(REPO_ROOT), "diff", "--name-only", "--diff-filter=M", f"{ref}...HEAD", "--", "src/main/java"],
        capture_output=True,
        text=True,
        check=True,
    )
    changed = [line.strip() for line in proc.stdout.splitlines() if line.strip().endswith(".java")]
    missing: list[str] = []
    for rel in changed:
        if rel.startswith("src/main/java/dev/voolkan/"):
            continue
        text = (REPO_ROOT / rel).read_text(encoding="utf-8", errors="replace")
        if "Modified by the voolkan project" not in text:
            missing.append(rel)

    print(f"[notices] Modified upstream files ({ref}..HEAD): {len(changed)}, missing notice: {len(missing)}")
    for rel in missing:
        print(f"  MISSING NOTICE: {rel}")
    return 1 if missing else 0


def check_lang(lang_path: Path) -> int:
    lang_data = json.loads(lang_path.read_text(encoding="utf-8"))
    lang_keys = set(lang_data.keys())
    used: dict[str, str] = {}

    java_root = REPO_ROOT / "src/main/java"
    for java_file in sorted(java_root.rglob("*.java")):
        rel = java_file.relative_to(REPO_ROOT).as_posix()
        for idx, line in enumerate(java_file.read_text(encoding="utf-8", errors="replace").splitlines(), start=1):
            if SKIP_LANG_RE.search(line):
                continue
            for match in LANG_KEY_RE.finditer(line):
                key = match.group(1)
                if key.endswith("."):
                    continue
                used.setdefault(key, f"{rel}:{idx}")

    missing = sorted(k for k in used if k not in lang_keys)
    unused = sorted(k for k in lang_keys if k not in used)
    print(
        f"[lang] Keys used in code: {len(used)}, in language file: {len(lang_keys)}, "
        f"missing from language file: {len(missing)}"
    )
    for key in missing:
        print(f"  MISSING {key} ({used[key]})")
    if unused:
        print(f"  Unused in code (warning only): {len(unused)}")
    return 1 if missing else 0


def check_linerefs(report: bool) -> int:
    refs_file = REPO_ROOT / "docs/line-refs.txt"
    root = REPO_ROOT / "src/main/java/net/vulkanmod"
    bad = 0

    for raw in refs_file.read_text(encoding="utf-8").splitlines():
        entry = raw.strip()
        if not entry or entry.startswith("#"):
            continue
        parts = re.split(r"\s*\|\s*", entry, maxsplit=2)
        if len(parts) != 3:
            print(f"  MALFORMED line-ref entry: {entry}")
            bad += 1
            continue
        rel_path, line_str, pattern = parts
        line_no = int(line_str)
        target = root / rel_path.replace("\\", "/")
        lines = target.read_text(encoding="utf-8", errors="replace").splitlines() if target.exists() else []
        regex = re.compile(pattern)
        if 1 <= line_no <= len(lines) and regex.search(lines[line_no - 1]):
            continue

        bad += 1
        hint = ""
        if report and lines:
            matches = [i + 1 for i, text in enumerate(lines) if regex.search(text)]
            if matches:
                nearest = min(matches, key=lambda n: abs(n - line_no))
                hint = f" (found at line {nearest})"
        print(f"  DRIFT  {rel_path}:{line_no}  /{pattern}/{hint}")

    if bad:
        print(f"[linerefs] {bad} drifted")
        return 1
    print("[linerefs] All line refs OK")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Run voolkan repository verification checks.")
    parser.add_argument("--notices", action="store_true", help="Run LGPL modification notice check.")
    parser.add_argument("--lang", action="store_true", help="Run en_us.json translation key check.")
    parser.add_argument("--linerefs", action="store_true", help="Run docs/line-refs.txt check.")
    parser.add_argument("--report", action="store_true", help="Show nearest matching line on line-ref drift.")
    parser.add_argument("--base", default="upstream-base", help="Base ref for notice check (default: upstream-base).")
    args = parser.parse_args()

    run_default = not (args.notices or args.lang or args.linerefs)
    rc = 0
    if run_default or args.notices:
        rc |= check_notices(args.base)
    if run_default or args.lang:
        rc |= check_lang(REPO_ROOT / "src/main/resources/assets/vulkanmod/lang/en_us.json")
    if args.linerefs:
        rc |= check_linerefs(args.report)
    return rc


if __name__ == "__main__":
    sys.exit(main())
