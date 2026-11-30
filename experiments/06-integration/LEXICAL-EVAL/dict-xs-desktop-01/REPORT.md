# DICT-XS-DESKTOP-01 — reference desktop report

**Status:** READY FOR INDEPENDENT DESKTOP REVIEW
**Experiment ID:** `DICT-XS-DESKTOP-01`
**Dataset:** `lexical-eval-dev-v2`
**Input SHA-256:** `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725`
**Base:** `daf9b2b7e34b357b6c679514012f121025a2b23b`
**Branch:** `research/dict-xs-desktop-01`
**Checkpoint commit:** `020c6655ebd2c7c548d7d60c7b89b4fb6bf777bc` / tree `318fb0d0528732aaffe56fe68f0bedfca44aad5c`

## 1. Scope

Reference desktop inference for `ikhou/dict-xs` on all 120 frozen development
occurrences. The adapter reads only `v2/dev-input.jsonl`; gold and evaluation
metadata are not passed to the model. No accuracy, model selection, Android,
quantization or production claim is made.

## 2. Model and licence evidence

| Field | Value |
|---|---|
| Model | `ikhou/dict-xs` |
| HF revision | `6313038489e2352c27323383ad3211a58cf174b0` |
| Model card | `https://huggingface.co/ikhou/dict-xs` |
| Licence | Apache-2.0 |
| Base model | `Qwen/Qwen3-0.6B` (Apache-2.0) |
| Weights | `model.safetensors`, 1,192,135,096 bytes |
| Weights SHA-256 | `25f923a300baec24466e307c9b80615131caee3a727ce7f26399fd6805372223` |
| Config SHA-256 | `07e111ca5ddda0c65ffb269903677c43a592ec36ea1067648b848148fa8a2b6e` |
| Tokenizer SHA-256 | `aeb13307a71acd8fe81861d94ad54ab689df773318809eed3cbe794b4492dae4` |
| Model-card SHA-256 | `cf2129a23d3cb7fedd3bd696aa4dfa9b955aa51aa8a4d551a501e2a4e998abf4` |

The weights hash matches the HF LFS oid; the tokenizer hash matches the HF LFS
oid. The complete file list and sizes are in `model-evidence.json`. Weights
remain only in the ignored local `.model-cache/` and are not committed.

## 3. Runtime and protocol

- Host: MacBook M2 (`arm64`), macOS 26.5.2, 24 GiB RAM.
- Python 3.11.14 in a project-local `.venv`.
- PyTorch 2.8.0 CPU float32, 8 threads.
- Transformers 4.57.6, huggingface_hub 0.36.2.
- Cold model load: **1,288.629 ms**.
- MPS float16 was tested first; sampling produced NaN/inf, so the reference run
  uses CPU float32. This is a runtime limitation, not a model change.
- Transformers emitted an `incorrect regex pattern` tokenizer warning; the
  pinned tokenizer was not modified.

Fixed prompt/parser:

```text
System: model-card bilingual dictionary prompt
User:   Expression: "<tap or given surface>"
        Context: <sentence with the exact selected span in 【】>
        Source language: spa (Spanish)
        Definition language: eng (English)
        Return the single-line gloss now.
```

Generation: `enable_thinking=false`, `do_sample=true`, `temperature=0.3`,
`top_p=0.9`, `max_new_tokens=50`, seed `20261130 + case number`, CPU float32.
Parser: first non-empty line; leading grammar marker and markdown emphasis
removed; comma/semicolon-separated items become primary then alternatives.
Neither prompt nor parser was changed after the smoke run.

## 4. Smoke

Five cases before the full run:

```text
LEF-0001  mujer          tap_only single-word
LEF-0004  delante de     tap_only MWE
LEF-0005  por supuesto   given_span MWE
LEF-0011  Sin embargo    given_span MWE
LEF-0114  Todo el mundo  tap_only MWE
```

Result: 5/5 emitted, 5 OK, 0 ERROR/ABSTAIN/INVALID. Adapter validation passed.
Smoke p50/p95: 2,433.507 / 2,826.822 ms. The full run was started immediately
after this technical smoke; no prompt changes were made.

## 5. Full run

| Metric | Value |
|---|---|
| Attempted | 120 |
| Emitted | 120 |
| Status | 120 OK, 0 ABSTAIN, 0 ERROR, 0 INVALID |
| Modes | 115 tap_only OK, 5 given_span OK |
| Alternatives | 12 records with 0, 41 with 1, 65 with 2, 2 with 3 |
| Run window | 2026-11-30T01:41:24Z – 2026-11-30T01:44:50Z |
| Warm latency p50 | 1,549.553 ms |
| Warm latency p95 | 2,561.638 ms |
| Warm latency min/max | 652.003 / 5,174.671 ms |
| Warm latency mean | 1,695.465 ms |
| Extraction p50/p95 | 0.661 / 0.964 ms |
| Peak process RSS | 3,825,360 KiB (~3.65 GiB) |
| Model size | 1,192,135,096 bytes (~1.11 GiB) |

All 12 raw outputs containing markdown emphasis were preserved raw; the parser
stripped emphasis from extracted translations. No `<think>` output was observed.
Raw outputs frequently contain non-English tokens and are preserved exactly;
this is an observation, not a quality score. Examples include
`LEF-0001` → `nf. phụ nữ, женina, babae` and `LEF-0011` → Arabic-script output.

## 6. Prediction contract and validation

Every record has:

```text
schema_version = lexical-eval-prediction-v3
experiment_id  = DICT-XS-DESKTOP-01
machine_translation = null
alignment.method = not_applicable
target_en_span = null
discovered_mwe_span = null
evidence_status = NOT_APPLICABLE
```

- One experiment ID per file; all 120 case IDs unique.
- `model_input_sha256` is the canonical `{sentence,tap,given_span}` hash.
- `case_sha256` is the exact input JSONL line hash.
- `model-inputs.jsonl` preserves exact prompt text, prompt hash, token IDs,
  tokenized hash and timing.
- All alternatives were checked for fabricated English or MWE spans.

Commands and results:

```bash
.venv/bin/python validate_adapter.py --predictions predictions.jsonl \
  --model-inputs model-inputs.jsonl
# OK; 120 cases; 120 OK

.venv/bin/python -m unittest test_adapter.py -v
# 7 tests, OK

cd ../v2 && ../../../../.venv/bin/python -m unittest discover -s tools -p 'test_*.py'
# 32 tests, OK
```

### Gold-aware validation exception

Running the shared gold-aware validator over the predictions produces exactly
109 exceptions, all of one kind:

```text
mwe_discovery must be NOT_APPLICABLE_SINGLE_WORD for single_word/tap_only
```

This is expected for a gold-free adapter: the adapter cannot know whether a
tap-only input is a single word or an MWE, so it records `UNSCORED` for every
tap-only case. The 11 MWE cases and 5 given_span cases do not trigger it. The
complete exception list is preserved in
`gold-aware-validation-exceptions.json`. The adapter-local validator checks
schema and all dict-xs-specific rules without reading gold; the independent
scorer must assign the final MWE status. The frozen contract was not changed.

## 7. Artifacts and hashes

| Artifact | SHA-256 |
|---|---|
| `predictions.jsonl` | `05146fffe8817f345cd79fe9c7dcc5ba4f103522c13d681ae89b5982d821403a` |
| `model-inputs.jsonl` | `171bea2e1b7d0a709e408f57e6cb71d9c274c668387848f93b88f6d508baf5fb` |
| `run-manifest.json` | `5b8af57946fab3dd0db756f8f35940041b8a12cacf23437086149af1ccb3fe50` |
| `model-evidence.json` | `2dd4e1b0b9d228778e6d36aaf0dda05b3feec8d3ae8b6f801d79f1135fa5de7e` |
| `requirements.lock` | see file |
| `gold-aware-validation-exceptions.json` | see file |

## 8. Limitations

- One model revision, one CPU desktop runtime; no quantization, Android or
  performance optimization.
- The model outputs are often not English; no lexical accuracy was computed and
  no model-selection claim is made.
- Gold is `UNREVIEWED`; no final quality statement is possible.
- Tokenizer warning and MPS float16 NaN are runtime limitations; CPU float32
  was used consistently.
- The model does not produce sentence-level English alignment, so all English
  alignment is `NOT_APPLICABLE`.
- No MWE boundaries are produced by dict-xs; no fabricated MWE spans.
- Full raw outputs and prompts are preserved for later independent scoring.
