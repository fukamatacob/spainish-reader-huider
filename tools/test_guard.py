#!/usr/bin/env python3
"""Negative and positive tests for tools/guard.py and the local hook."""

from __future__ import annotations

import hashlib
import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

TOOL = Path(__file__).resolve().parent / "guard.py"
REPO_ROOT = TOOL.parents[1]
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
        self.write_policy()
        self.base = self.commit("initial", {"README.md": "initial\n"})

    def write_policy(
        self,
        files: dict[str, str] | None = None,
        pins: dict[str, str] | None = None,
        guard_sha: str | None = None,
        root_only: dict[str, str] | None = None,
    ) -> None:
        guard_sha = guard_sha or hashlib.sha256(TOOL.read_bytes()).hexdigest()
        payload = {
            "schema_version": 2,
            "allowed_ref_prefixes": ["refs/heads/review/", "refs/heads/task/"],
            "allowed_tag_prefixes": ["refs/tags/reviewed-"],
            "allowed_remote_urls": ["github.com/fukamatacob/spainish-reader-huider-dev"],
            "max_blob_bytes": 2_000_000,
            "secret_patterns": ["sk-[A-Za-z0-9]{20,}"],
            "guard_sha256": guard_sha,
            "blob_sha1_pins": pins or {},
            "root_only_paths": root_only or {},
            "files": files or {"README.md": "markdown"},
        }
        self.policy.write_text(json.dumps(payload), encoding="utf-8")
        Path(str(self.policy) + ".sha256").write_text(
            hashlib.sha256(self.policy.read_bytes()).hexdigest() + "  policy.json\n",
            encoding="utf-8",
        )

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

    # Guard integrity and transport ------------------------------------------
    def test_missing_policy_sidecar_fails(self) -> None:
        Path(str(self.policy) + ".sha256").unlink()
        local, remote = self.branch_ref()
        self.assert_rejected([(local, self.base, remote, ZERO)])

    def test_wrong_policy_sidecar_fails(self) -> None:
        Path(str(self.policy) + ".sha256").write_text("0" * 64 + "  policy.json\n", encoding="utf-8")
        local, remote = self.branch_ref()
        self.assert_rejected([(local, self.base, remote, ZERO)])

    def test_corrupt_policy_fails(self) -> None:
        self.policy.write_text("{not-json", encoding="utf-8")
        Path(str(self.policy) + ".sha256").write_text(
            hashlib.sha256(self.policy.read_bytes()).hexdigest() + "  policy.json\n",
            encoding="utf-8",
        )
        local, remote = self.branch_ref()
        self.assert_rejected([(local, self.base, remote, ZERO)])

    def test_guard_hash_mismatch_fails(self) -> None:
        self.write_policy(guard_sha="0" * 64)
        local, remote = self.branch_ref()
        self.assert_rejected([(local, self.base, remote, ZERO)])

    def test_guard_sidecar_mismatch_fails(self) -> None:
        copied = self.root / "guard.py"
        shutil.copy2(TOOL, copied)
        Path(str(copied) + ".sha256").write_text("0" * 64 + "  guard.py\n", encoding="utf-8")
        self.write_policy(guard_sha=hashlib.sha256(copied.read_bytes()).hexdigest())
        result = subprocess.run(
            [sys.executable, str(copied), "--policy", str(self.policy), "--rev", "HEAD"],
            cwd=self.repo,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_remote_transport_validation(self) -> None:
        local, remote = self.branch_ref()
        invalid = [
            "http://github.com/fukamatacob/spainish-reader-huider-dev.git",
            "git://github.com/fukamatacob/spainish-reader-huider-dev.git",
            "file:///tmp/spainish-reader-huider-dev.git",
            "https://evil.example/fukamatacob/spainish-reader-huider-dev.git",
            "https://user@github.com/fukamatacob/spainish-reader-huider-dev.git",
            "ssh://evil@github.com/fukamatacob/spainish-reader-huider-dev.git",
            "git@evil.example:fukamatacob/spainish-reader-huider-dev.git",
            "https://github.com:8443/fukamatacob/spainish-reader-huider-dev.git",
            "https://github.com/fukamatacob/spainish-reader-huider-dev/extra",
        ]
        for url in invalid:
            with self.subTest(url=url):
                result = self.push([(local, self.base, remote, ZERO)], remote_url=url)
                self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        for url in [
            REMOTE,
            "git@github.com:fukamatacob/spainish-reader-huider-dev.git",
            "ssh://git@github.com/fukamatacob/spainish-reader-huider-dev.git",
        ]:
            with self.subTest(url=url):
                result = self.push([(local, self.base, remote, ZERO)], remote_url=url)
                self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_gradle_wrapper_blob_pin(self) -> None:
        jar_base = self.commit("jar base", {"gradle-wrapper.jar": "baseline"})
        blob = git(self.repo, "rev-parse", "HEAD:gradle-wrapper.jar").stdout.strip()
        self.write_policy(
            files={"README.md": "markdown", "gradle-wrapper.jar": "jar"},
            pins={"gradle-wrapper.jar": blob},
        )
        changed = self.commit("jar changed", {"gradle-wrapper.jar": "changed"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, changed, remote, ZERO)])

    def test_historical_v1_path_only_at_approved_root(self) -> None:
        root = self.commit("root v1", {"tools/verify_private_snapshot.py": "v1"})
        self.write_policy(
            files={"README.md": "markdown", "tools/verify_private_snapshot.py": "python"},
            root_only={"tools/verify_private_snapshot.py": root},
        )
        changed = self.commit("modify v1", {"tools/verify_private_snapshot.py": "v2"})
        local, remote = self.branch_ref()
        self.assert_rejected([(local, changed, remote, ZERO)])

    def test_install_guard_in_linked_worktree(self) -> None:
        tools = self.repo / "tools"
        hooks = self.repo / ".githooks"
        tools.mkdir()
        hooks.mkdir()
        shutil.copy2(TOOL, tools / "guard.py")
        shutil.copy2(TOOL.parent / "install_guard.sh", tools / "install_guard.sh")
        shutil.copy2(self.policy, tools / "guard_policy.json")
        shutil.copy2(REPO_ROOT / ".githooks" / "pre-push", hooks / "pre-push")
        git(self.repo, "add", "tools", ".githooks")
        git(self.repo, "commit", "-q", "-m", "install fixture")
        linked = self.root / "linked"
        git(self.repo, "worktree", "add", "-q", "-b", "linked-branch", str(linked))
        self.assertTrue((linked / ".git").is_file(), "linked worktree .git must be a file")
        result = subprocess.run(
            ["sh", "tools/install_guard.sh"],
            cwd=linked,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        guard_dir = Path(git(linked, "rev-parse", "--git-path", "reader-huider-guard").stdout.strip())
        if not guard_dir.is_absolute():
            guard_dir = linked / guard_dir
        self.assertTrue((guard_dir / "policy.json").is_file())
        self.assertTrue((guard_dir / "guard.py").is_file())
        self.assertTrue((guard_dir / "policy.json.sha256").is_file())
        self.assertTrue((guard_dir / "guard.py.sha256").is_file())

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
