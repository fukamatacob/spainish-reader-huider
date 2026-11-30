# SIMALIGN-DESKTOP-01

**Status:** READY FOR INDEPENDENT DESKTOP REVIEW

Frozen-Bergamot word-alignment experiment. The Spanish → English machine
translation is copied unchanged from `BERGAMOT-DESKTOP-01`; only the alignment
technology changes. This is not an accuracy result and not a product decision.

## Base

- Base commit: `0fb5b289960ed2b9a7792ce4523491af9a8844c9`
- Base branch: `research/bergamot-desktop-01`
- Experiment branch: `research/simalign-desktop-01`
- Experiment directory: `experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/`

## Pinned inputs and model

| Component | Pin |
|---|---|
| Frozen input | `v2/dev-input.jsonl` SHA-256 `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725` |
| Frozen MT | `bergamot-desktop-01/predictions-html.jsonl` SHA-256 `39f497c489add2e1a5f2eb174aa408069f025a1e464df8c848949de9a7a1f2c3` |
| SimAlign | `cisnlp/simalign` commit `ca1932a3655e54880f6f92b73c59100c171c31da`, tree `5f99f17bc68db5d525e960644f6457c21e00f14b`, MIT |
| Model | `google-bert/bert-base-multilingual-cased` revision `3f076fdb1ab68d5b2880cb87a0886f315b8146f8` |
| Weights | `model.safetensors`, `876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc`, 714,290,682 bytes |
| Runtime | Python 3.11.14, PyTorch 2.2.2 CPU float32, transformers 4.44.2, 8 threads |

The model card declares `apache-2.0`; the snapshot has no separate LICENSE file.
Licence evidence is preserved under `licenses/`. Weights, the local snapshot and
the venv are ignored and are not committed.

## Protocol

- One fixed Unicode-aware tokenizer for both languages:
  `[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*|[^\s]`.
- No lowercasing or normalization before tokenization. Original text, accents and
  combining marks are preserved. Punctuation is separate except internal
  apostrophes. Offsets are converted from code points to UTF-16 code units.
- One `SentenceAligner(... token_type="bpe", matching_methods="ai",
  distortion=0.0, device="cpu", layer=8)` call per case. It returns ArgMax
  (`inter`) and IterMax (`itermax`) from the same forward pass.
- The extraction rule selects the exact frozen tap or given span, collects linked
  target tokens, trims edge punctuation, abstains on no lexical target or on an
  unselected intervening lexical token, and returns the exact contiguous MT
  substring. No word-specific rules, thresholds, MWE discovery or alternatives.
- Local schema: `simalign-predictions-v1.schema.json`. This is not the shared
  `lexical-eval-prediction-v3` schema and is not claimed to pass it.

## Reproduce

```bash
python3.11 -m venv .venv
.venv/bin/pip install -r requirements.lock
.venv/bin/python fetch_model.py

.venv/bin/python prepare_alignment_input.py

.venv/bin/python simalign_adapter.py \
  --out-dir smoke --run-label smoke \
  --case-ids LEF-0001,LEF-0004,LEF-0005,LEF-0011,LEF-0114 --warmup

.venv/bin/python simalign_adapter.py --out-dir . --run-label full --warmup
.venv/bin/python simalign_adapter.py --out-dir repeat --run-label repeat --warmup
.venv/bin/python compare_runs.py

.venv/bin/python validate_predictions.py --dir . --expected-count 120
.venv/bin/python -m unittest test_simalign.py -v
```

The adapter never reads gold, previous extracted spans, previous alignment
matrices or previous statuses. `prepare_alignment_input.py` reads only
`case_id`, `machine_translation.text` and `machine_translation.sha256` from the
Bergamot file. The 120-case alignment input contains exactly:
`case_id`, `input_mode`, `sentence`, `tap`, `given_span`, `mt_text`, `mt_sha256`.

## Artifacts

| File | Purpose |
|---|---|
| `alignment-input.jsonl` | 120 gold-free alignment records |
| `alignment-input.manifest.json` | Hashes, per-case SHA-256 and MT provenance sidecar |
| `predictions-argmax.jsonl` | `SIMALIGN-ARGMAX-01`, 120 records |
| `predictions-itermax.jsonl` | `SIMALIGN-ITERMAX-01`, 120 records |
| `raw-alignments.jsonl` | Both methods, upstream pairs and token tables |
| `model-inputs.jsonl` | Exact tokenizer/model-input evidence |
| `model-evidence.json` | Pinned model, hash, licence and runtime evidence |
| `mt-verification.json` | Per-case verification of all 120 frozen MT hashes |
| `run-manifest.json` | Run identity, hashes, timing, validation and repeat evidence |
| `summary.json` | Status and latency summaries |
| `smoke/` | Five-case technical smoke, both methods |
| `repeat/` | Identical-config repeat run |
| `repeat-comparison.json` | Semantic comparison excluding timing/memory |
| `validation.txt`, `tests.txt` | Final validator and unit-test output |
| `REPORT.md` | Full results and limitations |
