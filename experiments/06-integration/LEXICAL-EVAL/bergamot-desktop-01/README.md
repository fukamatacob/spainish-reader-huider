# BERGAMOT-DESKTOP-01 — reference desktop experiment

**Status:** READY FOR INDEPENDENT DESKTOP REVIEW
**Umbrella task:** `BERGAMOT-DESKTOP-01`
**Prediction-contract IDs:**
- `BERGAMOT-NATIVE-ALIGNMENT` — [`predictions-native.jsonl`](predictions-native.jsonl)
- `BERGAMOT-HTML-PROJECTION` — [`predictions-html.jsonl`](predictions-html.jsonl)

The frozen v3 prediction contract does not use the ambiguous ID
`BERGAMOT-DESKTOP-01`; it requires separate records for native alignment and
HTML projection. This directory is the umbrella experiment for both. They are
related views of the same translation, not independent confirmations.

**Dataset:** `lexical-eval-dev-v2`
**Input SHA-256:** `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725`
**Base commit:** `daf9b2b7e34b357b6c679514012f121025a2b23b`
**Branch:** `research/bergamot-desktop-01`
**Checkpoint commit:** `685887d9277e436981f7eb95a9cee70823ca034c` / tree `e2c3b305ac44bdf43f2ba975eb0996c6626646f7`

## What is here

| Artifact | Purpose |
|---|---|
| [`REPORT.md`](REPORT.md) | Results, limitations and exact evidence |
| [`bergamot_probe.cpp`](bergamot_probe.cpp) | Thin driver over the upstream Bergamot C++ API |
| [`run_bergamot.py`](run_bergamot.py) | Reads only `v2/dev-input.jsonl`; writes both prediction files |
| [`validate_adapter.py`](validate_adapter.py) | Gold-free schema/semantic validation |
| [`check_gold_aware.py`](check_gold_aware.py) | Shared validator; records the 109 expected MWE exceptions |
| [`test_adapter.py`](test_adapter.py) | Nine adapter unit tests |
| [`build_probe.sh`](build_probe.sh) | Reproducible pinned native build |
| [`fetch_model.sh`](fetch_model.sh) | Downloads the pinned Mozilla model into ignored `.bergamot-model/` |
| [`config.yml`](config.yml) | Bergamot runtime configuration |
| [`model-evidence.json`](model-evidence.json) | Model/runtime/licence/build hashes |
| [`registry.snapshot.json`](registry.snapshot.json) | Mozilla model-registry snapshot used for the pin |
| [`negative-scenarios.json`](negative-scenarios.json) | Controlled failure injections and ABSTAIN evidence |
| [`determinism.json`](determinism.json) | Repeat-run semantic comparison |
| [`summary.json`](summary.json) | Machine-readable counts and native/HTML agreement |
| [`patches/`](patches/) | Local build-compatibility patches only |
| [`smoke/`](smoke/) | Pre-full technical smoke evidence for the same five cases |

Model weights, the upstream source tree and the Python virtual environment are
local-only and ignored by git. They are not committed.

## Environment

- MacBook M2 (`arm64`), macOS 26.5.2, 24 GiB RAM.
- Python 3.11.14 in a worktree-local `.venv`; `jsonschema==4.23.0`.
  The exact validation dependency set is in `requirements.lock`.
- Upstream `browsermt/bergamot-translator`
  `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`, version
  `v1.9.56 2781d73`.
- Mozilla `es-en` / `base-memory` / `Release` model, weights
  `4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033`
  (31,561,787 bytes).
- CPU `int8shiftAlphaAll`, `beam-size: 1`, `cpu-threads: 1`,
  `alignment: soft`.

## Reproduce

```bash
# From this directory. The pinned source clone and model cache are local-only.
./fetch_model.sh
./build_probe.sh

# Five-case technical smoke before the full run.
../../../../.venv/bin/python run_bergamot.py \
  --case-ids LEF-0001,LEF-0004,LEF-0005,LEF-0011,LEF-0114 \
  --output-dir smoke --run-label smoke

# Full 120-case run.
../../../../.venv/bin/python run_bergamot.py --output-dir . --run-label full

# Gold-free adapter validation and unit tests.
../../../../.venv/bin/python validate_adapter.py \
  predictions-native.jsonl predictions-html.jsonl
../../../../.venv/bin/python -m unittest test_adapter.py -v

# Shared gold-aware validator: expected 109 MWE exceptions per file.
../../../../.venv/bin/python check_gold_aware.py \
  predictions-native.jsonl predictions-html.jsonl
```

The adapter never reads `dev-gold-draft.jsonl`. Gold is read only by the
independent shared validator and by `check_gold_aware.py`, which records the
known gold-dependent exceptions.

## Fixed protocol

- **Translation input:** the exact frozen sentence. No prompt.
- **Native method:** source span → overlapping source subword tokens; for each
  target subword choose the argmax source subword from the preserved soft
  matrix `P[target][source]`; keep target subwords whose argmax is selected;
  take the minimal contiguous byte range and trim ASCII whitespace.
- **HTML method:** wrap the exact source span in `<em>...</em>`, run upstream
  `HTML::restore` with the same soft matrix and
  `substituteInlineTagsWithSpaces=false`, and extract the text between the
  single `<em>` and `</em>`.
- **No MWE detector:** `discovered_mwe_span` is always `null`.
- **No gold in extraction:** gold is not passed to the probe or adapter.
- **No prompt/model changes after smoke.** See `REPORT.md` for the smoke
  checkpoint and the full-run results.

## Result at a glance

| Method | OK | ABSTAIN | ERROR/INVALID |
|---|---:|---:|---:|
| Native alignment | 113/120 | 7 | 0 |
| HTML projection | 110/120 | 10 | 0 |

Both files pass the gold-free schema/semantic validator. The shared gold-aware
validator reports exactly 109 expected `mwe_discovery` exceptions per file and
no other errors. No accuracy, model-selection or Android claim is made.
