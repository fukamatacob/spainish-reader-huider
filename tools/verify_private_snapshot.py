#!/usr/bin/env python3
"""Fail unless a Git tree contains only the approved private snapshot paths.

This is a whole-tree guard, not a replacement for .gitignore. It is intended to
run from .githooks/pre-push against every tree-ish that is about to be pushed.
"""

from __future__ import annotations

import argparse
import subprocess
import sys

EXACT_ALLOWED = {
    ".gitignore",
    ".snapshot-source.json",
    ".githooks/pre-push",
    "tools/verify_private_snapshot.py",
    "AGENTS.md",
    "CLAUDE.md",
    "SPEC.md",
}

INT0_ROOT_ALLOWED = {
    ".gitignore",
    "ARCHITECTURE.md",
    "BACKLOG.md",
    "CHECKPOINT-A.md",
    "CHECKPOINT-B-D.md",
    "PROVENANCE.md",
    "README.md",
    "REPORT.md",
    "REVIEW-INT0-A-R9.md",
    "S25-CHECKLIST.md",
    "USER-DB-CONTRACT.md",
    "build.gradle.kts",
    "gradle.properties",
    "gradlew",
    "settings.gradle.kts",
}

EVAL_TESTS = {
    "EnglishPackAuditTest.kt",
    "FinalUnseenEvaluationTest.kt",
    "FreshNaturalEvaluationTest.kt",
    "NaturalSelectionEvaluationTest.kt",
    "RealPackSelectionTest.kt",
    "HomographDiagnosisTest.kt",
    "OrdinaryTextAuditTest.kt",
}

DENY_SUFFIXES = (
    ".apk",
    ".aab",
    ".apk.idsig",
    ".db",
    ".sqlite",
    ".sqlite3",
    ".epub",
    ".png",
    ".jpg",
    ".jpeg",
    ".webp",
    ".log",
    ".keystore",
    ".jks",
    ".p12",
    ".pem",
    ".key",
)

DENY_NAMES = {
    ".env",
    "local.properties",
    "id_rsa",
    "id_ed25519",
    ".DS_Store",
}

DENY_PATHS = (
    "experiments/05-integrations/",
    "experiments/06-integration/INT0/results/",
    "experiments/06-integration/INT0/device-smoke/",
    "experiments/06-integration/INT0/core/src/main/assets/int0-dictionary-v1.db",
    "experiments/06-integration/INT1/results/",
    "experiments/06-integration/INT1/research/fixtures/",
    "experiments/06-integration/LINGUISTIC-HARNESS/samples/",
)


def is_allowed(path: str) -> bool:
    if path in EXACT_ALLOWED:
        return True
    if path.startswith("docs/") and path.endswith(".md"):
        return True
    if path.startswith("experiments/06-integration/LINGUISTIC-HARNESS/") and path.endswith(".md"):
        return True
    if path.startswith("experiments/06-integration/INT1/"):
        if path.endswith(".md"):
            return True
        if path.startswith("experiments/06-integration/INT1/archive/") and (
            path.endswith(".gitignore") or path.endswith(".md")
        ):
            return True
        if path.startswith("experiments/06-integration/INT1/research/") and path.endswith(".py"):
            return True
        return False
    if path.startswith("experiments/06-integration/INT0/"):
        if path.split("/")[-1] in EVAL_TESTS:
            return False
        top = path[len("experiments/06-integration/INT0/") :]
        if top in INT0_ROOT_ALLOWED:
            return True
        if top.startswith("gradle/wrapper/"):
            return True
        if top.startswith(
            (
                "app/",
                "core/",
                "llm/",
                "secure/",
                "third-party/",
                "dictionary-fixture/",
                "schemas/",
            )
        ):
            return True
        return False
    return False


def is_denied(path: str) -> bool:
    if any(path.endswith(suffix) for suffix in DENY_SUFFIXES):
        return True
    if path.split("/")[-1] in DENY_NAMES:
        return True
    return any(path == prefix.rstrip("/") or path.startswith(prefix) for prefix in DENY_PATHS)


def tree_entries(tree: str) -> list[tuple[str, str]]:
    output = subprocess.check_output(
        ["git", "ls-tree", "-r", "-z", tree],
        text=True,
    )
    entries: list[tuple[str, str]] = []
    for item in output.split("\0"):
        if not item:
            continue
        meta, path = item.split("\t", 1)
        mode = meta.split()[0]
        entries.append((mode, path))
    return entries


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--tree",
        default="HEAD",
        help="Git tree-ish to inspect (default: HEAD)",
    )
    args = parser.parse_args()

    try:
        entries = tree_entries(args.tree)
    except subprocess.CalledProcessError as error:
        print(f"snapshot guard: cannot read tree {args.tree}: {error}", file=sys.stderr)
        return 2

    violations: list[str] = []
    for mode, path in entries:
        if mode in ("120000", "160000"):
            violations.append(f"{path}: symlink/submodule is forbidden")
        if is_denied(path):
            violations.append(f"{path}: denylisted path/extension")
        elif not is_allowed(path):
            violations.append(f"{path}: not in explicit allowlist")

    if violations:
        print(
            f"snapshot guard: {len(violations)} violation(s) in {args.tree}:",
            file=sys.stderr,
        )
        for item in violations[:50]:
            print(f"  - {item}", file=sys.stderr)
        if len(violations) > 50:
            print(f"  ... {len(violations) - 50} more", file=sys.stderr)
        return 1

    print(f"snapshot guard: OK ({len(entries)} files in {args.tree})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
