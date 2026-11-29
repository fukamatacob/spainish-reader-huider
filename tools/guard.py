#!/usr/bin/env python3
"""Fail-closed guard for the private Reader Huider repository.

Modes:
  --rev REV      check every commit reachable from REV (CI/independent check)
  --push         read git pre-push stdin and check every newly reachable commit

The policy is an exact path/type allowlist. A path not present in the policy is
rejected even if its extension looks harmless. Content scanning is secondary.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import urlsplit

HEX_RE = re.compile(r"^[0-9a-f]{40,64}$")
ZERO_RE = re.compile(r"^0{40,64}$")

DENY_SUFFIXES = (
    ".apk",
    ".aab",
    ".apk.idsig",
    ".db",
    ".sqlite",
    ".sqlite3",
    ".db-wal",
    ".db-shm",
    ".epub",
    ".png",
    ".jpg",
    ".jpeg",
    ".webp",
    ".gif",
    ".svg",
    ".zip",
    ".tar",
    ".gz",
    ".7z",
    ".rar",
    ".csv",
    ".xls",
    ".xlsx",
    ".log",
    ".keystore",
    ".jks",
    ".p12",
    ".pem",
    ".key",
    ".env",
)

DENY_NAMES = {
    ".env",
    ".DS_Store",
    "local.properties",
    "id_rsa",
    "id_ed25519",
    "secrets.properties",
}

DENY_PATH_PREFIXES = (
    "experiments/05-integrations/",
    "experiments/06-integration/INT0/results/",
    "experiments/06-integration/INT0/device-smoke/",
    "experiments/06-integration/INT0/core/src/main/assets/int0-dictionary-v1.db",
    "experiments/06-integration/INT1/results/",
    "experiments/06-integration/INT1/research/fixtures/",
    "experiments/06-integration/LINGUISTIC-HARNESS/samples/",
)

TEXT_TYPES = {
    "markdown",
    "kotlin",
    "python",
    "shell",
    "gradle",
    "xml",
    "sql",
    "tsv",
    "json",
    "properties",
    "proguard",
    "text",
    "yaml",
    "gitignore",
}


class GuardError(Exception):
    pass


def run_git(*args: str, text: bool = False) -> subprocess.CompletedProcess:
    result = subprocess.run(
        ["git", *args],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=text,
    )
    if result.returncode != 0:
        detail = result.stderr.strip() if text else result.stderr.decode("utf-8", "replace").strip()
        raise GuardError(f"git {' '.join(args)} failed: {detail}")
    return result


def git_text(*args: str) -> str:
    return run_git(*args, text=True).stdout


def classify_type(path: str) -> str | None:
    name = path.rsplit("/", 1)[-1]
    if name == ".gitignore":
        return "gitignore"
    if name in ("pre-push", "gradlew"):
        return "shell"
    if name in (".env", "local.properties"):
        return "config"
    suffix = Path(name).suffix.lower()
    return {
        ".md": "markdown",
        ".kt": "kotlin",
        ".kts": "kotlin",
        ".py": "python",
        ".sh": "shell",
        ".xml": "xml",
        ".sql": "sql",
        ".tsv": "tsv",
        ".json": "json",
        ".properties": "properties",
        ".pro": "proguard",
        ".txt": "text",
        ".yml": "yaml",
        ".yaml": "yaml",
        ".jar": "jar",
    }.get(suffix)


def is_denied(path: str) -> str | None:
    name = path.rsplit("/", 1)[-1]
    lower = path.lower()
    if any(lower.endswith(suffix) for suffix in DENY_SUFFIXES):
        return f"denied extension {Path(name).suffix.lower()}"
    if name in DENY_NAMES or name.startswith(".env."):
        return "denied filename"
    for prefix in DENY_PATH_PREFIXES:
        if path == prefix.rstrip("/") or path.startswith(prefix):
            return "denied path prefix"
    return None


def canonical_remote(url: str) -> str:
    value = url.strip()
    if not value:
        raise GuardError("empty remote URL")
    if value.startswith("git@"):
        user_host, path = value.split(":", 1)
        if user_host != "git@github.com" or not path or path.startswith("/"):
            raise GuardError("unsupported Git-over-SSH remote")
        path = path.lstrip("/")
    elif value.startswith("ssh://"):
        parsed = urlsplit(value)
        if (
            parsed.scheme != "ssh"
            or parsed.username != "git"
            or parsed.password is not None
            or parsed.hostname != "github.com"
            or parsed.port not in (None, 22)
            or parsed.query
            or parsed.fragment
        ):
            raise GuardError("unsupported SSH remote")
        path = parsed.path.lstrip("/")
    elif value.startswith("https://"):
        parsed = urlsplit(value)
        if (
            parsed.scheme != "https"
            or parsed.username is not None
            or parsed.password is not None
            or parsed.hostname != "github.com"
            or parsed.port not in (None, 443)
            or parsed.query
            or parsed.fragment
        ):
            raise GuardError("unsupported HTTPS remote")
        path = parsed.path.lstrip("/")
    else:
        raise GuardError("only HTTPS and Git-over-SSH remotes are allowed")
    path = path.rstrip("/")
    if path.endswith(".git"):
        path = path[:-4]
    if not path or ".." in path.split("/"):
        raise GuardError("invalid remote path")
    return "github.com/" + path


def load_policy(path: Path, require_sidecar: bool) -> dict:
    if path.is_symlink() or not path.is_file():
        raise GuardError(f"policy missing or not a regular file: {path}")
    sidecar = Path(str(path) + ".sha256")
    if sidecar.is_symlink():
        raise GuardError("policy sidecar is a symlink")
    if not sidecar.is_file():
        if require_sidecar:
            raise GuardError("installed policy SHA-256 sidecar is required")
    else:
        try:
            expected = sidecar.read_text(encoding="utf-8").split()[0].lower()
        except (OSError, IndexError) as error:
            raise GuardError(f"cannot read policy sidecar: {error}") from error
        if not re.fullmatch(r"[0-9a-f]{64}", expected):
            raise GuardError("policy sidecar has an invalid hash")
        actual = hashlib.sha256(path.read_bytes()).hexdigest()
        if expected != actual:
            raise GuardError("installed policy hash mismatch")
    try:
        policy = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        raise GuardError(f"cannot read policy: {error}") from error
    if policy.get("schema_version") != 2:
        raise GuardError("unsupported policy schema")
    files = policy.get("files")
    if not isinstance(files, dict) or not files:
        raise GuardError("policy files allowlist is empty")
    for key in ("allowed_ref_prefixes", "allowed_tag_prefixes", "secret_patterns"):
        if not isinstance(policy.get(key), list):
            raise GuardError(f"policy field {key} missing")
    if not isinstance(policy.get("allowed_remote_urls"), list):
        raise GuardError("policy field allowed_remote_urls missing")
    guard_sha = policy.get("guard_sha256")
    if not isinstance(guard_sha, str) or not re.fullmatch(r"[0-9a-f]{64}", guard_sha):
        raise GuardError("policy guard_sha256 is missing or invalid")
    return policy


def verify_guard(policy: dict) -> None:
    guard_path = Path(__file__).resolve()
    if guard_path.is_symlink() or not guard_path.is_file():
        raise GuardError("guard executable is missing")
    actual = hashlib.sha256(guard_path.read_bytes()).hexdigest()
    if actual != policy["guard_sha256"]:
        raise GuardError("guard executable hash does not match policy")
    sidecar = Path(str(guard_path) + ".sha256")
    if sidecar.is_symlink():
        raise GuardError("guard sidecar is a symlink")
    if sidecar.is_file():
        try:
            expected = sidecar.read_text(encoding="utf-8").split()[0].lower()
        except (OSError, IndexError) as error:
            raise GuardError(f"cannot read guard sidecar: {error}") from error
        if not re.fullmatch(r"[0-9a-f]{64}", expected):
            raise GuardError("guard sidecar has an invalid hash")
        if expected != actual:
            raise GuardError("guard sidecar hash mismatch")


def check_path(path: str, policy: dict, commit: str) -> str:
    denied = is_denied(path)
    if denied:
        raise GuardError(f"{path}: {denied}")
    root_only = policy.get("root_only_paths", {})
    if path in root_only and commit != root_only[path]:
        raise GuardError(f"{path}: historical path is allowed only in approved root commit")
    expected = policy["files"].get(path)
    if expected is None:
        raise GuardError(f"{path}: not in explicit allowlist")
    actual = classify_type(path)
    if actual is None:
        raise GuardError(f"{path}: unknown file type")
    if actual != expected:
        raise GuardError(f"{path}: type {actual} does not match policy {expected}")
    return actual


def scan_text(label: str, text: str, policy: dict) -> None:
    for pattern in policy["secret_patterns"]:
        try:
            match = re.search(pattern, text)
        except re.error as error:
            raise GuardError(f"invalid policy secret pattern: {error}") from error
        if match:
            raise GuardError(f"{label}: secret-like content matched policy pattern")


def check_blob(blob_sha: str, path: str, file_type: str, policy: dict, cache: set[str]) -> None:
    if blob_sha in cache:
        return
    size_text = git_text("cat-file", "-s", blob_sha).strip()
    try:
        size = int(size_text)
    except ValueError as error:
        raise GuardError(f"{path}: invalid blob size") from error
    if size > int(policy.get("max_blob_bytes", 2_000_000)):
        raise GuardError(f"{path}: blob exceeds size limit")
    data = run_git("cat-file", "blob", blob_sha).stdout
    if file_type in TEXT_TYPES:
        try:
            text = data.decode("utf-8")
        except UnicodeDecodeError as error:
            raise GuardError(f"{path}: allowed text file is not UTF-8") from error
        scan_text(path, text, policy)
    elif file_type == "jar":
        if b"PRIVATE KEY" in data:
            raise GuardError(f"{path}: private-key marker inside jar")
    cache.add(blob_sha)


def check_commit(commit: str, policy: dict, blob_cache: set[str]) -> int:
    raw = run_git("ls-tree", "-r", "-z", commit).stdout
    checked = 0
    for item in raw.split(b"\0"):
        if not item:
            continue
        meta, path_bytes = item.split(b"\t", 1)
        mode, object_type, object_sha = meta.decode("ascii").split()
        path = path_bytes.decode("utf-8", "strict")
        if mode in ("120000", "160000"):
            raise GuardError(f"{path}: symlink or submodule is forbidden")
        if object_type != "blob":
            raise GuardError(f"{path}: non-blob tree entry is forbidden")
        file_type = check_path(path, policy, commit)
        pins = policy.get("blob_sha1_pins", {})
        if path in pins and object_sha != pins[path]:
            raise GuardError(f"{path}: Git blob SHA-1 does not match approved pin")
        check_blob(object_sha, path, file_type, policy, blob_cache)
        checked += 1
    message = git_text("show", "-s", "--format=%B", commit)
    scan_text(f"commit {commit[:12]} message", message, policy)
    return checked


def check_tag(tag_sha: str, policy: dict) -> str:
    kind = git_text("cat-file", "-t", tag_sha).strip()
    if kind == "tag":
        message = run_git("cat-file", "tag", tag_sha).stdout.decode("utf-8", "replace")
        scan_text(f"tag {tag_sha[:12]} message", message, policy)
        try:
            return git_text("rev-parse", "--verify", f"{tag_sha}^{{commit}}").strip()
        except GuardError as error:
            raise GuardError("tag does not peel to a commit") from error
    if kind == "commit":
        return tag_sha
    raise GuardError("tag points to a non-commit object")


def ref_kind(ref: str, policy: dict) -> str:
    if ref.startswith("refs/heads/"):
        if not any(ref.startswith(prefix) for prefix in policy["allowed_ref_prefixes"]):
            raise GuardError(f"{ref}: branch ref is not allowed by policy")
        return "branch"
    if ref.startswith("refs/tags/"):
        if not any(ref.startswith(prefix) for prefix in policy["allowed_tag_prefixes"]):
            raise GuardError(f"{ref}: tag ref is not allowed by policy")
        return "tag"
    raise GuardError(f"{ref}: unsupported ref namespace")


def new_commits(local_ref: str, local_sha: str, remote_ref: str, remote_sha: str, policy: dict) -> set[str]:
    if not HEX_RE.fullmatch(local_sha):
        raise GuardError(f"{local_ref}: invalid local SHA")
    if ZERO_RE.fullmatch(local_sha):
        raise GuardError(f"{local_ref}: deleting refs is forbidden")
    kind = ref_kind(remote_ref, policy)
    if kind == "tag":
        if not ZERO_RE.fullmatch(remote_sha):
            raise GuardError(f"{remote_ref}: updating an existing tag is forbidden")
        commit = check_tag(local_sha, policy)
        return set(git_text("rev-list", commit).splitlines())
    if ZERO_RE.fullmatch(remote_sha):
        return set(git_text("rev-list", local_sha).splitlines())
    if not HEX_RE.fullmatch(remote_sha):
        raise GuardError(f"{remote_ref}: undefined remote baseline")
    try:
        run_git("cat-file", "-e", f"{remote_sha}^{{commit}}")
    except GuardError as error:
        raise GuardError(
            f"{remote_ref}: remote baseline object is unavailable locally; fetch before push"
        ) from error
    ancestor = subprocess.run(
        ["git", "merge-base", "--is-ancestor", remote_sha, local_sha],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    if ancestor.returncode != 0:
        raise GuardError(f"{remote_ref}: non-fast-forward update is forbidden")
    return set(git_text("rev-list", local_sha, "--not", remote_sha).splitlines())


def parse_push(stdin: str) -> list[tuple[str, str, str, str]]:
    refs = []
    for line in stdin.splitlines():
        line = line.strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) != 4:
            raise GuardError("malformed pre-push input")
        refs.append((parts[0], parts[1], parts[2], parts[3]))
    if not refs:
        raise GuardError("no refs on pre-push stdin")
    return refs


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--policy", required=True)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--rev")
    mode.add_argument("--push", action="store_true")
    parser.add_argument("--remote-name", default="")
    parser.add_argument("--remote-url", default="")
    args = parser.parse_args()

    try:
        policy = load_policy(Path(args.policy), require_sidecar=args.push)
        verify_guard(policy)
        if args.push:
            if not args.remote_url:
                raise GuardError("push mode requires --remote-url")
            if canonical_remote(args.remote_url) not in policy["allowed_remote_urls"]:
                raise GuardError(f"{args.remote_url}: remote URL is not allowed by policy")
            refs = parse_push(sys.stdin.read())
            commits: set[str] = set()
            for local_ref, local_sha, remote_ref, remote_sha in refs:
                commits.update(
                    new_commits(local_ref, local_sha, remote_ref, remote_sha, policy)
                )
            if not commits:
                raise GuardError("no newly reachable commits")
        else:
            try:
                local = git_text("rev-parse", "--verify", f"{args.rev}^{{commit}}").strip()
            except GuardError as error:
                raise GuardError(f"cannot resolve --rev {args.rev}") from error
            commits = set(git_text("rev-list", local).splitlines())
            if not commits:
                raise GuardError("revision has no commits")

        blob_cache: set[str] = set()
        total_files = 0
        for commit in sorted(commits):
            total_files += check_commit(commit, policy, blob_cache)
        print(
            f"guard: OK commits={len(commits)} files={total_files} "
            f"unique_blobs={len(blob_cache)}"
        )
        return 0
    except GuardError as error:
        print(f"guard: FAIL: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
