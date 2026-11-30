#!/usr/bin/env python3
"""Reference CPU inference adapter for ikhou/dict-xs on lexical-eval-dev-v2.

The adapter reads only the frozen input. It never loads gold or evaluation
metadata. It preserves raw output, prompt/tokenized-input evidence, and writes
one prediction-v3 record per attempted case.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import os
import platform
import re
import resource
import statistics
import sys
import time
from pathlib import Path

import torch
import transformers
from transformers import AutoModelForCausalLM, AutoTokenizer

PROJECT_DIR = Path(__file__).resolve().parent
WORKTREE = PROJECT_DIR.parents[3]
DEFAULT_INPUT = PROJECT_DIR.parent / "v2" / "dev-input.jsonl"
DEFAULT_MODEL_DIR = WORKTREE / ".model-cache"
EXPERIMENT_ID = "DICT-XS-DESKTOP-01"
MODEL_ID = "ikhou/dict-xs"
MODEL_REVISION = "6313038489e2352c27323383ad3211a58cf174b0"
DATASET = "lexical-eval-dev-v2"
INPUT_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"

SYSTEM_PROMPT = """You are a bilingual dictionary. Given a word/phrase in context, output a short gloss.

Rules:
- One line only, no labels
- Use grammar markers: nm./nf./nn. for gendered nouns, n. for others, adj., adv., verbs with tense info
- 1-4 short translations, comma-separated
- Apply markers based on definition language"""

MARKER_RE = re.compile(r"^(?:nm|nf|nn|n|adj|adv|pp|v|vi|vt|vti|vp)\.\s*", re.IGNORECASE)
PAREN_RE = re.compile(r"\s*\([^)]*\)\s*$")


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def utf16_len(text: str) -> int:
    return len(text.encode("utf-16-le")) // 2


def py_index(text: str, utf16_offset: int) -> int:
    return len(text.encode("utf-16-le")[: utf16_offset * 2].decode("utf-16-le"))


def highlight(sentence: str, start_utf16: int, end_utf16: int) -> str:
    start = py_index(sentence, start_utf16)
    end = py_index(sentence, end_utf16)
    assert sentence[start:end] == sentence[
        py_index(sentence, start_utf16):py_index(sentence, end_utf16)
    ]
    return sentence[:start] + "【" + sentence[start:end] + "】" + sentence[end:]


def canonical_model_input(row: dict) -> dict:
    return {
        "sentence": row["sentence"],
        "tap": row["tap"],
        "given_span": row["given_span"],
    }


def canonical_hash(value: dict) -> str:
    encoded = json.dumps(
        value, ensure_ascii=False, sort_keys=True, separators=(",", ":")
    ).encode("utf-8")
    return sha256_bytes(encoded)


def span_from_input(span: dict) -> dict:
    return {
        "surface": span["surface"],
        "start": span["start_utf16"],
        "end": span["end_utf16"],
    }


def parse_gloss(raw: str) -> list[str]:
    text = (raw or "").strip()
    if not text:
        return []
    text = re.sub(r"<think>.*?</think>", "", text, flags=re.DOTALL).strip()
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    if not lines:
        return []
    line = MARKER_RE.sub("", lines[0]).strip()
    items: list[str] = []
    for part in re.split(r"[,;]", line):
        item = PAREN_RE.sub("", part).strip().strip('"“”').strip(" .")
        item = re.sub(r"\s+", " ", item).strip()
        item = item.strip("*_`#").strip()
        if item and item not in items:
            items.append(item)
    return items


def peak_rss_kb() -> int:
    value = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
    return value // 1024 if sys.platform == "darwin" else value


def percentile(values: list[float], fraction: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    position = (len(ordered) - 1) * fraction
    lower = math.floor(position)
    upper = math.ceil(position)
    if lower == upper:
        return ordered[lower]
    return ordered[lower] + (ordered[upper] - ordered[lower]) * (position - lower)


def load_input(path: Path) -> tuple[list[dict], dict[str, str]]:
    text = path.read_text(encoding="utf-8")
    lines = [line for line in text.splitlines() if line.strip()]
    rows = [json.loads(line) for line in lines]
    line_hashes = {
        row["case_id"]: sha256_text(line) for row, line in zip(rows, lines)
    }
    return rows, line_hashes


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    parser.add_argument("--model-dir", type=Path, default=DEFAULT_MODEL_DIR)
    parser.add_argument("--predictions", type=Path, default=PROJECT_DIR / "predictions.jsonl")
    parser.add_argument("--model-inputs", type=Path, default=PROJECT_DIR / "model-inputs.jsonl")
    parser.add_argument("--run-manifest", type=Path, default=PROJECT_DIR / "run-manifest.json")
    parser.add_argument("--model-evidence", type=Path, default=PROJECT_DIR / "model-evidence.json")
    parser.add_argument("--limit", type=int, default=0)
    parser.add_argument("--case-ids", default="")
    parser.add_argument("--seed", type=int, default=20261130)
    parser.add_argument("--max-new-tokens", type=int, default=50)
    parser.add_argument("--temperature", type=float, default=0.3)
    parser.add_argument("--top-p", type=float, default=0.9)
    parser.add_argument("--device", default="cpu")
    parser.add_argument("--threads", type=int, default=8)
    args = parser.parse_args()

    if args.device != "cpu":
        raise SystemExit("this reference adapter supports --device cpu only")
    if not args.model_dir.is_dir():
        raise SystemExit(f"model directory not found: {args.model_dir}")

    rows, line_hashes = load_input(args.input)
    input_sha = sha256_file(args.input)
    if input_sha != INPUT_SHA256:
        raise SystemExit(f"input SHA-256 changed: {input_sha} != {INPUT_SHA256}")

    wanted = {item.strip() for item in args.case_ids.split(",") if item.strip()}
    if wanted:
        rows = [row for row in rows if row["case_id"] in wanted]
    if args.limit:
        rows = rows[: args.limit]

    torch.set_num_threads(max(1, args.threads))
    transformers.logging.set_verbosity_error()
    started = time.time()
    load_started = time.perf_counter()
    tokenizer = AutoTokenizer.from_pretrained(str(args.model_dir), local_files_only=True)
    model = AutoModelForCausalLM.from_pretrained(
        str(args.model_dir), local_files_only=True, dtype=torch.float32
    )
    model.to("cpu")
    model.eval()
    cold_load_ms = (time.perf_counter() - load_started) * 1000.0
    model_sha = sha256_file(args.model_dir / "model.safetensors")
    config_sha = sha256_file(args.model_dir / "config.json")
    model_size = (args.model_dir / "model.safetensors").stat().st_size
    runtime = (
        f"python {platform.python_version()}; torch {torch.__version__}; "
        f"transformers {transformers.__version__}; cpu float32; threads {args.threads}"
    )

    args.predictions.parent.mkdir(parents=True, exist_ok=True)
    args.model_inputs.parent.mkdir(parents=True, exist_ok=True)
    predictions_file = args.predictions.open("w", encoding="utf-8")
    inputs_file = args.model_inputs.open("w", encoding="utf-8")
    latencies: list[float] = []
    extraction_latencies: list[float] = []
    status_counts: dict[str, int] = {"OK": 0, "ABSTAIN": 0, "ERROR": 0, "INVALID": 0}
    errors: list[dict] = []

    try:
        for index, row in enumerate(rows, 1):
            case_id = row["case_id"]
            prompt_text = ""
            context = ""
            generation_started = None
            input_ids: list[int] = []
            prompt_sha = ""
            tokenized_sha = ""
            status = "ERROR"
            raw_output = ""
            error = None
            primary = None
            alternatives: list[dict] = []
            generation_ms = 0.0
            extraction_ms = 0.0
            evidence_span = row["tap"] if row["input_mode"] == "tap_only" else row["given_span"]
            source_span = span_from_input(evidence_span)
            try:
                build_started = time.perf_counter()
                expression = evidence_span["surface"]
                context = highlight(
                    row["sentence"],
                    evidence_span["start_utf16"],
                    evidence_span["end_utf16"],
                )
                user_prompt = (
                    f'Expression: "{expression}"\n'
                    f"Context: {context}\n"
                    "Source language: spa (Spanish)\n"
                    "Definition language: eng (English)\n\n"
                    "Return the single-line gloss now."
                )
                messages = [
                    {"role": "system", "content": SYSTEM_PROMPT},
                    {"role": "user", "content": user_prompt},
                ]
                prompt_text = tokenizer.apply_chat_template(
                    messages,
                    add_generation_prompt=True,
                    tokenize=False,
                    enable_thinking=False,
                )
                prompt_sha = sha256_text(prompt_text)
                tokenized = tokenizer(prompt_text, return_tensors="pt")
                input_ids = tokenized["input_ids"][0].tolist()
                tokenized_sha = sha256_text(
                    json.dumps(input_ids, separators=(",", ":"))
                )
                extraction_ms = (time.perf_counter() - build_started) * 1000.0

                torch.manual_seed(args.seed + int(case_id.split("-")[1]))
                generation_started = time.perf_counter()
                with torch.inference_mode():
                    output = model.generate(
                        **tokenized,
                        max_new_tokens=args.max_new_tokens,
                        do_sample=True,
                        temperature=args.temperature,
                        top_p=args.top_p,
                        pad_token_id=tokenizer.pad_token_id,
                        eos_token_id=tokenizer.eos_token_id,
                    )
                generation_ms = (time.perf_counter() - generation_started) * 1000.0
                raw_output = tokenizer.decode(
                    output[0][tokenized["input_ids"].shape[1]:],
                    skip_special_tokens=True,
                )
                parsed = parse_gloss(raw_output)
                if parsed:
                    primary = {
                        "translation": parsed[0],
                        "source_mwe_span": None,
                        "target_en_span": None,
                        "score": None,
                    }
                    alternatives = [
                        {
                            "translation": item,
                            "source_mwe_span": None,
                            "target_en_span": None,
                            "score": None,
                        }
                        for item in parsed[1:]
                    ]
                    status = "OK"
                else:
                    status = "ABSTAIN"
            except Exception as exc:  # preserve the failure as an ERROR record
                generation_ms = (
                    (time.perf_counter() - generation_started) * 1000.0
                    if generation_started is not None
                    else 0.0
                )
                status = "ERROR"
                error = {"code": "GENERATION_ERROR", "message": str(exc)}
                raw_output = ""
                primary = None
                alternatives = []

            model_input_sha = canonical_hash(canonical_model_input(row))
            record = {
                "schema_version": "lexical-eval-prediction-v3",
                "case_id": case_id,
                "experiment_id": EXPERIMENT_ID,
                "engine": {
                    "name": MODEL_ID,
                    "revision": MODEL_REVISION,
                    "runtime": runtime,
                    "model_sha256": model_sha,
                    "config_sha256": config_sha,
                },
                "input": {
                    "dataset": DATASET,
                    "input_mode": row["input_mode"],
                    "input_sha256": input_sha,
                    "case_sha256": line_hashes[case_id],
                    "model_input_sha256": model_input_sha,
                },
                "raw_output": raw_output,
                "machine_translation": None,
                "extracted": {
                    "primary": primary,
                    "alternatives": alternatives,
                },
                "status": status,
                "error": error,
                "latency_ms": round(generation_ms, 3),
                "memory": {"peak_rss_kb": int(peak_rss_kb())},
                "alignment": {
                    "method": "not_applicable",
                    "source_kind": "tap" if row["input_mode"] == "tap_only" else "given_span",
                    "source_span": source_span,
                    "discovered_mwe_span": None,
                    "target_en_span": None,
                    "source_coordinate_system": "utf16_code_units",
                    "target_coordinate_system": None,
                    "offset_conversion": None,
                    "evidence_status": "NOT_APPLICABLE",
                    "scoring": {
                        "mwe_discovery": (
                            "NOT_APPLICABLE_GIVEN"
                            if row["input_mode"] == "given_span"
                            else "UNSCORED"
                        ),
                        "target_en_alignment": "NOT_APPLICABLE",
                        "na_reason": "lexical translation has no sentence-level interlingual alignment",
                    },
                },
            }
            predictions_file.write(json.dumps(record, ensure_ascii=False) + "\n")
            sidecar = {
                "case_id": case_id,
                "model_input_sha256": model_input_sha,
                "case_sha256": line_hashes[case_id],
                "expression": evidence_span["surface"],
                "context": context,
                "prompt_text": prompt_text,
                "prompt_sha256": prompt_sha,
                "input_ids": input_ids,
                "tokenized_input_sha256": tokenized_sha,
                "token_count": len(input_ids),
                "prompt_build_and_tokenize_ms": round(extraction_ms, 3),
                "generation_ms": round(generation_ms, 3),
                "status": status,
            }
            inputs_file.write(json.dumps(sidecar, ensure_ascii=False) + "\n")
            predictions_file.flush()
            inputs_file.flush()
            if generation_ms:
                latencies.append(generation_ms)
            extraction_latencies.append(extraction_ms)
            status_counts[status] = status_counts.get(status, 0) + 1
            if error:
                errors.append({"case_id": case_id, **error})
            print(f"{index}/{len(rows)} {case_id} {status} {generation_ms:.0f}ms", flush=True)
    finally:
        predictions_file.close()
        inputs_file.close()

    finished = time.time()
    manifest = {
        "schema_version": "dict-xs-run-manifest-v1",
        "experiment_id": EXPERIMENT_ID,
        "dataset": DATASET,
        "input_path": str(args.input),
        "input_sha256": input_sha,
        "model_id": MODEL_ID,
        "model_revision": MODEL_REVISION,
        "model_dir": str(args.model_dir),
        "model_sha256": model_sha,
        "config_sha256": config_sha,
        "model_size_bytes": model_size,
        "runtime": runtime,
        "host": {
            "platform": platform.platform(),
            "machine": platform.machine(),
            "python": platform.python_version(),
            "torch": torch.__version__,
            "transformers": transformers.__version__,
        },
        "generation": {
            "system_prompt_sha256": sha256_text(SYSTEM_PROMPT),
            "prompt_format": "model-card chat template; tap/given span highlighted with 【】; spa/eng",
            "enable_thinking": False,
            "do_sample": True,
            "temperature": args.temperature,
            "top_p": args.top_p,
            "max_new_tokens": args.max_new_tokens,
            "seed": args.seed,
            "seed_policy": "seed + numeric case suffix",
            "device": "cpu",
            "dtype": "float32",
            "threads": args.threads,
        },
        "started_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(started)),
        "finished_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(finished)),
        "cold_load_ms": round(cold_load_ms, 3),
        "attempted": len(rows),
        "emitted": sum(status_counts.values()),
        "status_counts": status_counts,
        "errors": errors,
        "latency_ms": {
            "n": len(latencies),
            "p50": round(percentile(latencies, 0.50), 3) if latencies else None,
            "p95": round(percentile(latencies, 0.95), 3) if latencies else None,
            "min": round(min(latencies), 3) if latencies else None,
            "max": round(max(latencies), 3) if latencies else None,
            "mean": round(statistics.mean(latencies), 3) if latencies else None,
        },
        "extraction_ms": {
            "n": len(extraction_latencies),
            "p50": round(percentile(extraction_latencies, 0.50), 3) if extraction_latencies else None,
            "p95": round(percentile(extraction_latencies, 0.95), 3) if extraction_latencies else None,
        },
        "peak_rss_kb": int(peak_rss_kb()),
        "predictions_path": str(args.predictions),
        "predictions_sha256": sha256_file(args.predictions),
        "model_inputs_path": str(args.model_inputs),
        "model_inputs_sha256": sha256_file(args.model_inputs),
        "adapter_sha256": sha256_file(Path(__file__)),
        "model_evidence_path": str(args.model_evidence),
        "notes": [
            "Gold was not read or passed to the model.",
            "English alignment is NOT_APPLICABLE; no machine translation is produced.",
            "MWE discovery is UNSCORED for tap_only and NOT_APPLICABLE_GIVEN for given_span; the independent scorer owns EXACT/PARTIAL/MISSING.",
            "CPU float32 was used because MPS float16 sampling produced NaN/inf in a smoke attempt.",
        ],
    }
    args.run_manifest.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
