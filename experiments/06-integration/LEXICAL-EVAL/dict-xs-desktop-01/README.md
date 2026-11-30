# DICT-XS-DESKTOP-01 — reference desktop adapter

**Status:** READY FOR INDEPENDENT DESKTOP REVIEW
**Experiment ID:** `DICT-XS-DESKTOP-01`
**Model:** `ikhou/dict-xs`
**Model revision:** `6313038489e2352c27323383ad3211a58cf174b0`
**Dataset:** `lexical-eval-dev-v2`
**Input SHA-256:** `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725`
**Checkpoint commit:** `020c6655ebd2c7c548d7d60c7b89b4fb6bf777bc` / tree `318fb0d0528732aaffe56fe68f0bedfca44aad5c`

This directory contains a reproducible CPU reference adapter for the frozen
development input. The adapter reads only `v2/dev-input.jsonl`; it does not
read gold or evaluation metadata.

## Local environment

The reference run used a project-local Python 3.11 virtual environment:

```bash
python3.11 -m venv .venv
.venv/bin/pip install -r requirements.lock
```

The exact resolved package set is in [`requirements.lock`](requirements.lock).
Model weights live in the ignored local cache `.model-cache/` and are not
committed. To recreate the cache:

```bash
.venv/bin/python download_model.py
```

The pinned snapshot is `ikhou/dict-xs` at
`6313038489e2352c27323383ad3211a58cf174b0`; file sizes and SHA-256 values are in
[`model-evidence.json`](model-evidence.json).

## Run

Full 120-case reference run:

```bash
.venv/bin/python run_dict_xs.py \
  --predictions predictions.jsonl \
  --model-inputs model-inputs.jsonl \
  --run-manifest run-manifest.json
```

Smoke subset (the five cases used before the full run):

```bash
.venv/bin/python run_dict_xs.py \
  --case-ids LEF-0001,LEF-0004,LEF-0005,LEF-0011,LEF-0114 \
  --predictions smoke/predictions.jsonl \
  --model-inputs smoke/model-inputs.jsonl \
  --run-manifest smoke/run-manifest.json
```

Validate the adapter output:

```bash
.venv/bin/python validate_adapter.py \
  --predictions predictions.jsonl \
  --model-inputs model-inputs.jsonl
.venv/bin/python -m unittest test_adapter.py -v
```

## Fixed protocol

- System prompt: the model-card bilingual dictionary prompt.
- User format: `Expression`, `Context` with the selected tap/given span wrapped
  in `【】`, `Source language: spa (Spanish)`, `Definition language: eng
  (English)`.
- `enable_thinking=false`; sampling with temperature 0.3, top_p 0.9,
  max_new_tokens 50, per-case seed `20261130 + case number`.
- CPU float32, 8 threads. MPS float16 was tested and rejected for this
  reference run after sampling produced NaN/inf.
- Parser: first non-empty line; leading grammar marker and markdown emphasis
  removed; comma/semicolon-separated items become primary then alternatives.
- No prompt was changed after smoke; no gold was used.

## Outputs

- `predictions.jsonl` — 120 prediction-v3 records; one experiment ID.
- `model-inputs.jsonl` — exact prompt text, prompt hash, token IDs, tokenized
  hash and timing per case.
- `run-manifest.json` — model/runtime/config/input hashes, protocol, counts,
  latency/RAM, output hashes.
- `gold-aware-validation-exceptions.json` — only the expected gold-aware
  `mwe_discovery` exceptions; see `REPORT.md`.
- `smoke/` — pre-full technical smoke evidence.
- `REPORT.md` — results and limitations.

Gold remains `UNREVIEWED`; no accuracy or model-selection claim is made here.
