#!/usr/bin/env python3
"""Phase 0 preflight: verify input, reference bundles and commands without inference."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

from benchmark_common import (
    BERGAMOT_EVIDENCE,
    SIMALIGN_EVIDENCE,
    check_hashes,
    sha256_file,
    validate_input,
)

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_INPUT = BASE_DIR.parent / "local-artifacts" / "final" / "generalization-input.jsonl"
DEFAULT_BERGAMOT = BASE_DIR.parents[5] / "bergamot-desktop-01"
DEFAULT_SIMALIGN = BASE_DIR.parents[5] / "simalign-desktop-01"
BERGAMOT_EXP = Path("experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01")
SIMALIGN_EXP = Path("experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01")


def git_head(path: Path) -> str | None:
    result = subprocess.run(
        ["git", "-C", str(path), "rev-parse", "HEAD"],
        check=False,
        capture_output=True,
        text=True,
    )
    return result.stdout.strip() if result.returncode == 0 else None


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--bergamot-worktree", type=Path, default=DEFAULT_BERGAMOT)
    parser.add_argument("--simalign-worktree", type=Path, default=DEFAULT_SIMALIGN)
    parser.add_argument(
        "--out", type=Path, default=BASE_DIR / "logs" / "phase0-preflight.json"
    )
    args = parser.parse_args()

    blockers: list[str] = []
    checks: dict[str, object] = {}
    try:
        bundle = validate_input(args.input)
        checks["input"] = {
            "status": "OK",
            "sha256": bundle["input_sha256"],
            "bytes": bundle["bytes"],
            "records": bundle["records"],
            "unique_sentences": bundle["unique_sentences"],
            "tap_only": bundle["tap_only"],
            "given_span": bundle["given_span"],
            "mwe_pairs": bundle["mwe_pairs"],
        }
    except Exception as exc:  # noqa: BLE001
        blockers.append(f"input: {type(exc).__name__}: {exc}")
        checks["input"] = {"status": "FAIL", "error": str(exc)}

    b_exp = args.bergamot_worktree / BERGAMOT_EXP
    s_exp = args.simalign_worktree / SIMALIGN_EXP
    b_commit = git_head(args.bergamot_worktree)
    s_commit = git_head(args.simalign_worktree)
    if b_commit != BERGAMOT_EVIDENCE["reference_commit"]:
        blockers.append(f"bergamot reference commit {b_commit}")
    if s_commit != SIMALIGN_EVIDENCE["reference_commit"]:
        blockers.append(f"simalign reference commit {s_commit}")

    b_paths = {
        "model": (
            args.bergamot_worktree / ".bergamot-model" / "model.esen.intgemm.alphas.bin",
            BERGAMOT_EVIDENCE["model_sha256"],
        ),
        "vocab": (
            args.bergamot_worktree / ".bergamot-model" / "vocab.esen.spm",
            BERGAMOT_EVIDENCE["vocab_sha256"],
        ),
        "shortlist": (
            args.bergamot_worktree / ".bergamot-model" / "lex.50.50.esen.s2t.bin",
            BERGAMOT_EVIDENCE["shortlist_sha256"],
        ),
        "config": (b_exp / "config.yml", BERGAMOT_EVIDENCE["config_sha256"]),
        "probe": (
            args.bergamot_worktree / ".bergamot-src" / "build-native" / "app" / "bergamot_probe",
            BERGAMOT_EVIDENCE["probe_sha256"],
        ),
        "probe_source": (b_exp / "bergamot_probe.cpp", BERGAMOT_EVIDENCE["probe_source_sha256"]),
    }
    b_paths["adapter"] = (b_exp / "run_bergamot.py", BERGAMOT_EVIDENCE["adapter_sha256"])
    b_errors = check_hashes(b_paths)
    blockers.extend(f"bergamot {item}" for item in b_errors)
    checks["bergamot"] = {
        "commit": b_commit,
        "hash_errors": b_errors,
        "model": "es-en base-memory Release",
        "engine_revision": BERGAMOT_EVIDENCE["engine_revision"],
        "adapter_sha256": BERGAMOT_EVIDENCE["adapter_sha256"],
        "file_hashes": {
            name: sha256_file(path)
            for name, (path, _expected) in b_paths.items()
            if path.exists()
        },
    }

    reference = json.loads((BASE_DIR / "reference-evidence.json").read_text(encoding="utf-8"))
    s_adapter = s_exp / "simalign_adapter.py"
    s_core = s_exp / "simalign_core.py"
    s_adapter_hash = sha256_file(s_adapter) if s_adapter.exists() else None
    s_core_hash = sha256_file(s_core) if s_core.exists() else None
    if s_adapter_hash != reference["simalign"]["adapter_sha256"]:
        blockers.append(f"simalign adapter hash {s_adapter_hash}")
    if s_core_hash != reference["simalign"]["core_sha256"]:
        blockers.append(f"simalign core hash {s_core_hash}")

    model_evidence_path = s_exp / "model-evidence.json"
    model_evidence = json.loads(model_evidence_path.read_text(encoding="utf-8"))
    model_dir = s_exp / ".model-cache" / "bert-base-multilingual-cased"
    model_file_errors = []
    model_file_hashes = {}
    for item in model_evidence["model"]["files"]:
        actual_path = model_dir / item["path"]
        if not actual_path.exists():
            model_file_errors.append(f"missing {item['path']}")
            continue
        actual_hash = sha256_file(actual_path)
        actual_bytes = actual_path.stat().st_size
        model_file_hashes[item["path"]] = actual_hash
        if actual_hash != item["sha256"]:
            model_file_errors.append(f"{item['path']} hash")
        if actual_bytes != item["bytes"]:
            model_file_errors.append(f"{item['path']} bytes")
    blockers.extend(f"simalign model file {item}" for item in model_file_errors)

    requirements_path = s_exp / "requirements.lock"
    pip_freeze = subprocess.run(
        [str(s_exp / ".venv" / "bin" / "pip"), "freeze"],
        check=False,
        capture_output=True,
        text=True,
    )
    lock_lines = [line for line in requirements_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    freeze_lines = [line for line in pip_freeze.stdout.splitlines() if line.strip()]
    lock_match = sorted(lock_lines) == sorted(freeze_lines)
    if pip_freeze.returncode != 0:
        blockers.append(f"simalign pip freeze failed: {pip_freeze.stderr.strip()}")
    elif not lock_match:
        blockers.append("simalign installed dependencies differ from requirements.lock")

    direct_urls = list(
        (s_exp / ".venv" / "lib").glob("python*/site-packages/simalign-*.dist-info/direct_url.json")
    )
    installed_simalign_commit = None
    if len(direct_urls) == 1:
        direct = json.loads(direct_urls[0].read_text(encoding="utf-8"))
        installed_simalign_commit = direct.get("vcs_info", {}).get("commit_id")
    if installed_simalign_commit != SIMALIGN_EVIDENCE["upstream_commit"]:
        blockers.append(f"simalign installed revision {installed_simalign_commit}")

    package_versions = {}
    version_result = subprocess.run(
        [
            str(s_exp / ".venv" / "bin" / "python"),
            "-c",
            "import importlib.metadata as m, json; print(json.dumps({n: m.version(n) for n in ['torch','transformers','numpy','scipy','scikit-learn','regex','jsonschema']}))",
        ],
        check=False,
        capture_output=True,
        text=True,
    )
    if version_result.returncode != 0:
        blockers.append(f"simalign installed version probe failed: {version_result.stderr.strip()}")
    else:
        package_versions = json.loads(version_result.stdout)
        expected_runtime = model_evidence.get("runtime", {})
        for name, key in (("torch", "torch"), ("transformers", "transformers"), ("numpy", "numpy"), ("scipy", "scipy"), ("scikit-learn", "scikit_learn"), ("jsonschema", "jsonschema")):
            expected = expected_runtime.get(key)
            if expected is not None and package_versions.get(name) != expected:
                blockers.append(f"runtime {name} {package_versions.get(name)} != {expected}")
        regex_module = subprocess.run(
            [str(s_exp / ".venv" / "bin" / "python"), "-c", "import regex; print(regex.__version__)"],
            check=False,
            capture_output=True,
            text=True,
        )
        if regex_module.returncode != 0:
            blockers.append(f"regex module version probe failed: {regex_module.stderr.strip()}")
        elif expected_runtime.get("regex") and regex_module.stdout.strip() != expected_runtime["regex"]:
            blockers.append(f"runtime regex module {regex_module.stdout.strip()} != {expected_runtime['regex']}")

    runbook = (BASE_DIR / "RUNBOOK.md").read_text(encoding="utf-8")
    runbook_paths = {}
    for name in ("PROJECT", "BENCH", "INPUT", "BERGAMOT_WT", "SIMALIGN_WT", "SIMALIGN_PY", "SIMALIGN_MODEL", "OUT1", "OUT2"):
        match = re.search(rf'^{name}="([^"]*)"$', runbook, re.MULTILINE)
        if not match:
            blockers.append(f"RUNBOOK {name} is not quoted")
            continue
        value = match.group(1)
        if not (value.startswith("/") or value.startswith("$")):
            blockers.append(f"RUNBOOK {name} is not absolute")
        runbook_paths[name] = value
    if '$INPUT' not in runbook or '--input "$INPUT"' not in runbook:
        blockers.append("RUNBOOK input is not quoted in the B1 command")

    s_paths = {
        "model": (
            s_exp / ".model-cache" / "bert-base-multilingual-cased" / "model.safetensors",
            SIMALIGN_EVIDENCE["model_sha256"],
        ),
        "protocol": (s_exp / "protocol.json", SIMALIGN_EVIDENCE["protocol_sha256"]),
        "requirements": (s_exp / "requirements.lock", SIMALIGN_EVIDENCE["requirements_sha256"]),
    }
    s_errors = check_hashes(s_paths)
    blockers.extend(f"simalign {item}" for item in s_errors)
    venv_python = s_exp / ".venv" / "bin" / "python"
    versions: dict[str, str] = {}
    if not venv_python.exists():
        blockers.append(f"missing simalign venv python: {venv_python}")
    else:
        result = subprocess.run(
            [
                str(venv_python),
                "-c",
                "import importlib.metadata as m; print(m.version('torch')); print(m.version('transformers'))",
            ],
            check=False,
            capture_output=True,
            text=True,
        )
        if result.returncode != 0:
            blockers.append(f"simalign venv import metadata failed: {result.stderr.strip()}")
        else:
            lines = result.stdout.strip().splitlines()
            versions = {"torch": lines[0], "transformers": lines[1]}
    checks["simalign"] = {
        "commit": s_commit,
        "hash_errors": s_errors,
        "venv_python": str(venv_python),
        "versions": versions,
        "package_versions": package_versions,
        "installed_simalign_commit": installed_simalign_commit,
        "requirements_match": lock_match,
        "model_file_errors": model_file_errors,
        "model_file_hashes": model_file_hashes,
        "adapter_sha256": s_adapter_hash,
        "core_sha256": s_core_hash,
        "regex_module_version": regex_module.stdout.strip() if regex_module.returncode == 0 else None,
        "model_revision": SIMALIGN_EVIDENCE["model_revision"],
        "upstream_commit": SIMALIGN_EVIDENCE["upstream_commit"],
    }
    checks["runbook_paths"] = runbook_paths

    commands = {
        "b1_run1": (
            f"python3 {BASE_DIR / 'run_bergamot_benchmark.py'}"
            f" --input {args.input}"
            f" --reference-worktree {args.bergamot_worktree}"
            " --output-dir local-artifacts/benchmark/run1/b1 --run-label b1-run1"
        ),
        "b1_run2": (
            f"python3 {BASE_DIR / 'run_bergamot_benchmark.py'}"
            f" --input {args.input}"
            f" --reference-worktree {args.bergamot_worktree}"
            " --output-dir local-artifacts/benchmark/run2/b1 --run-label b1-run2"
        ),
        "b2_prepare_run1": (
            f"python3 {BASE_DIR / 'prepare_simalign_benchmark_input.py'}"
            f" --input {args.input}"
            " --mt-only local-artifacts/benchmark/run1/b1/mt-only.jsonl"
            " --out-dir local-artifacts/benchmark/run1/b2"
        ),
        "b2_prepare_run2": (
            f"python3 {BASE_DIR / 'prepare_simalign_benchmark_input.py'}"
            f" --input {args.input}"
            " --mt-only local-artifacts/benchmark/run2/b1/mt-only.jsonl"
            " --out-dir local-artifacts/benchmark/run2/b2"
        ),
        "b2_run1": (
            f"{venv_python} {BASE_DIR / 'run_simalign_benchmark.py'}"
            " --input local-artifacts/benchmark/run1/b2/alignment-input.jsonl"
            " --metadata local-artifacts/benchmark/run1/b2/alignment-case-metadata.json"
            f" --reference-worktree {args.simalign_worktree}"
            f" --model-dir {s_exp / '.model-cache' / 'bert-base-multilingual-cased'}"
            " --output-dir local-artifacts/benchmark/run1/b2 --run-label b2-run1 --warmup"
        ),
        "b2_run2": (
            f"{venv_python} {BASE_DIR / 'run_simalign_benchmark.py'}"
            " --input local-artifacts/benchmark/run2/b2/alignment-input.jsonl"
            " --metadata local-artifacts/benchmark/run2/b2/alignment-case-metadata.json"
            f" --reference-worktree {args.simalign_worktree}"
            f" --model-dir {s_exp / '.model-cache' / 'bert-base-multilingual-cased'}"
            " --output-dir local-artifacts/benchmark/run2/b2 --run-label b2-run2 --warmup"
        ),
        "validate_run1": (
            f"python3 {BASE_DIR / 'validate_benchmark_predictions.py'}"
            " --dir local-artifacts/benchmark/run1"
        ),
        "validate_run2": (
            f"python3 {BASE_DIR / 'validate_benchmark_predictions.py'}"
            " --dir local-artifacts/benchmark/run2"
        ),
        "repeat_compare": (
            f"python3 {BASE_DIR / 'compare_benchmark_runs.py'}"
            " --run1 local-artifacts/benchmark/run1 --run2 local-artifacts/benchmark/run2"
        ),
    }
    output = {
        "schema_version": "generalization-benchmark-preflight-v1",
        "benchmark": "GENERALIZATION-01-B",
        "status": "READY_FOR_INFERENCE" if not blockers else "BLOCKED",
        "inference_run": False,
        "input": checks.get("input"),
        "references": {"bergamot": checks.get("bergamot"), "simalign": checks.get("simalign")},
        "runbook_paths": checks.get("runbook_paths"),
        "commands": commands,
        "blockers": blockers,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(output, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": output["status"], "blockers": blockers}, ensure_ascii=False))
    return 0 if not blockers else 1


if __name__ == "__main__":
    sys.exit(main())
