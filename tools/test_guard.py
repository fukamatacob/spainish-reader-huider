#!/usr/bin/env python3
"""Negative and positive tests for tools/guard.py and the local hook."""

from __future__ import annotations

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

TOOL = Path(__file__).resolve().parent / "guard.py"
REMOTE = "https://github.com/fukamatacob/spainish-reader-huider-dev.git"
ZERO = "0" * 40


def git(repo: Path, *args: str, check: bool = True) -> subprocess.CompletedProcess:
    result = subprocess.run(
        ["git", *args],
        cwd=repo,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    if check and result.returncode != 0:
        raise AssertionError(f"git {' '.join(args)} failed: {result.stderr}")
    return result


class GuardTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.repo = self.root / "repo"
        self.repo.mkdir()
        git(self.repo, "init", "-q", "-b", "main")
        git(self.repo, "config", "user.name", "Guard Test")
        git(self.repo, "config", "user.email", "guard@test.invalid")
        self.policy = self.root / "policy.json"
        self.policy.write_text(json.dumps({
            "schema_version": 2,
            "allowed_ref_prefixes": ["refs/heads/review/", "refs/heads/task/"],
            "allowed_tag_prefixes": ["refs/tags/reviewed-"],
            "allowed_remote_urls": ["github.com/fukamatacob/spainish-reader-huider-dev"],
            "max_blob_bytes": 2_000_000,
            "secret_patterns": [
                "sk-[A-Za-z0-9]{20,}",
            ],
            "files": {"README.md": "markdown"},
        }), encoding="utf-8")
        self.base = self.commit("initial", {"README.md": "initial\n"})

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def commit(self, message: str, files: dict[str, str | None]) -> str:
        for path, content in files.items():
            target = self.repo / path
            if content is None:
                git(self.repo, "rm", "-q", path)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content, encoding="utf-8")
            git(self.repo, "add", path)
        git(self.repo, "commit", "-q", "-m", message)
        return git(self.repo, "rev-parse", "HEAD").stdout.strip()

    def push(self, refs: list[tuple[str, str, str, str]], remote_url: str = REMOTE):
        stdin = "\n".join(" ".join(item) for item in refs) + ("\n" if refs else "")
        return subprocess.run(
            [
                sys.executable,
                str(TOOL),
                "--policy",
                str(self.policy),
                "--push",
                "--remote-url",
                remote_url,
            ],
            cwd=self.repo,
            input=stdin,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )

    def branch_ref(self, name: str = "review/test") -> tuple[str, str]:
        return f"refs/heads/{name}", f"refs/heads/{name}"

    def assert_rejected(self, refs: list[tuple[str, str, str, str]]) -> None:
        result = self.push(refs)
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    # Required negative cases -------------------------------------------------
    def test_unknown_tsv_inside_core(self) -> None:
        head = self.commit("bad tsv", {"core/notes.tsv": "secret\n"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_unknown_kotlin_path_is_rejected(self) -> None:
        head = self.commit("new source path", {"core/extra.kt": "package x\n"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_csv_user_text_inside_app(self) -> None:
        head = self.commit("bad csv", {"app/user.csv": "text\n"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_env_production(self) -> None:
        head = self.commit("bad env", {".env.production": "TOKEN=x\n"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_file_added_then_removed(self) -> None:
        self.commit("add forbidden", {"core/bad.tsv": "x\n"})
        head = self.commit("remove forbidden", {"core/bad.tsv": None})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_forbidden_file_renamed(self) -> None:
        self.commit("add forbidden", {"core/bad.tsv": "x\n"})
        git(self.repo, "rm", "-q", "README.md")
        git(self.repo, "mv", "core/bad.tsv", "README.md")
        head = self.commit("rename", {})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_new_branch_with_forbidden_history(self) -> None:
        self.commit("add forbidden", {"core/bad.tsv": "x\n"})
        head = self.commit("remove forbidden", {"core/bad.tsv": None})
        local, remote = self.branch_ref("task/new")
        self.assert_rejected([(local, head, remote, ZERO)])

    def test_multiple_refs_one_bad(self) -> None:
        good = self.commit("good", {"README.md": "good\n"})
        bad = self.commit("bad", {"core/bad.tsv": "x\n"})
        good_local, good_remote = self.branch_ref("review/good")
        bad_local, bad_remote = self.branch_ref("review/bad")
        self.assert_rejected([
            (good_local, good, good_remote, ZERO),
            (bad_local, bad, bad_remote, ZERO),
        ])

    def test_tag_to_forbidden_commit(self) -> None:
        bad = self.commit("bad", {"core/bad.tsv": "x\n"})
        git(self.repo, "tag", "-a", "reviewed-bad", "-m", "reviewed tag", bad)
        tag_sha = git(self.repo, "rev-parse", "reviewed-bad").stdout.strip()
        self.assert_rejected([
            ("refs/tags/reviewed-bad", tag_sha, "refs/tags/reviewed-bad", ZERO),
        ])

    def test_undefined_remote_baseline(self) -> None:
        head = self.commit("safe", {"README.md": "safe\n"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, "not-a-sha")])

    def test_non_fast_forward_update(self) -> None:
        git(self.repo, "checkout", "-q", "--orphan", "other")
        git(self.repo, "rm", "-rf", ".")
        (self.repo / "README.md").write_text("other\n", encoding="utf-8")
        git(self.repo, "add", "README.md")
        git(self.repo, "commit", "-q", "-m", "orphan")
        head = git(self.repo, "rev-parse", "HEAD").stdout.strip()
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, self.base)])

    def test_delete_ref(self) -> None:
        local, remote = self.branch_ref()
        self.assert_rejected([(local, ZERO, remote, self.base)])

    def test_main_ref_forbidden(self) -> None:
        head = self.commit("safe", {"README.md": "safe\n"})
        self.assert_rejected([("refs/heads/main", head, "refs/heads/main", ZERO)])

    def test_no_refs_fails_closed(self) -> None:
        self.assert_rejected([])

    def test_public_remote_url_rejected(self) -> None:
        head = self.commit("safe", {"README.md": "safe\n"})
        local, remote = self.branch_ref()
        result = self.push(
            [(local, head, remote, ZERO)],
            remote_url="https://github.com/fukamatacob/spainish-reader-huider.git",
        )
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_secret_like_content(self) -> None:
        head = self.commit("secret", {"README.md": "sk-" + "a" * 24 + "\n"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, head, remote, ZERO)])

    # Positive controls ------------------------------------------------------
    def test_fast_forward_update_passes(self) -> None:
        head = self.commit("safe", {"README.md": "safe\n"})
        local, remote = self.branch_ref()
        result = self.push([(local, head, remote, self.base)])
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_new_safe_branch_passes(self) -> None:
        head = self.commit("safe", {"README.md": "safe\n"})
        local, remote = self.branch_ref()
        result = self.push([(local, head, remote, ZERO)])
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_no_verify_bypasses_local_hook(self) -> None:
        remote = self.root / "remote.git"
        git(self.root, "init", "-q", "--bare", str(remote))
        hooks = self.root / "hooks"
        hooks.mkdir()
        (hooks / "pre-push").write_text("#!/bin/sh\nexit 1\n", encoding="utf-8")
        (hooks / "pre-push").chmod(0o755)
        git(self.repo, "remote", "add", "origin", str(remote))
        target = "refs/heads/review/bypass"

        blocked = subprocess.run(
            ["git", "-c", f"core.hooksPath={hooks}", "push", "origin", f"HEAD:{target}"],
            cwd=self.repo,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        self.assertNotEqual(0, blocked.returncode)

        bypassed = subprocess.run(
            ["git", "-c", f"core.hooksPath={hooks}", "push", "--no-verify", "origin", f"HEAD:{target}"],
            cwd=self.repo,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        self.assertEqual(0, bypassed.returncode, bypassed.stdout + bypassed.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
