# ALIGNER-COMPACT-01-EVIDENCE-R1 — corrected tensor evidence

**Status:** PASS — READY FOR INDEPENDENT EVIDENCE REVIEW

- Base SHA: `70dbf630d9b7a1bfe2843a45280c898815fe3061`
- Base tree: `249db827e991e68e9bec1c10c43aec3fbdbd5f32`
- Branch/worktree: `research/aligner-compact-01` / `aligner-compact-01`
- No commit or push was made.
- No model was regenerated, exported or quantized.

## Defect and fix

Historical `compact_aligner.py` captured both vectors from
`loader.last_outputs[0]`. All 800 historical NPZ files (4 configurations × 2
runs × 100 cases) therefore had source and target sharing the batch-row-0
prefix.

The corrected capture uses batch row 0 for source and batch row 1 for target.
It preserves per-row special-token exclusion and validates:

- output tensor is 3-D with batch size 2;
- source/target token counts are positive and fit the padded sequence;
- each attention mask has exactly `count + 2` active tokens;
- active masks are contiguous and padding is zero;
- sliced shapes are `(source_count, hidden)` and `(target_count, hidden)`.

Alignment, extraction, models, tokenizer and input were not changed.

## Corrected evidence

- Corrected runs: 4 configurations × 2 repeats = 8 serial runs.
- Predictions: 3,200 records; validation PASS, 0 errors.
- Vectors: 800 files; 0 invalid; 0 shared source/target prefixes.
- Historical defect reproduced for evidence: 800/800 historical files had the
  shared prefix.
- Original vs corrected: model inputs, alignment pairs and extraction outputs
  are identical for every configuration and repeat.
- Corrected repeat comparison: `IDENTICAL`; exact 100-file vector sets;
  source and target arrays both compared.
- Phase A corrected: pairs 200/200, extractions 400/400, tensor-exact 100/100,
  max abs diff 0.0.
- Phase B corrected: pairs 200/200, extractions 400/400, FP32 max abs diff
  `1.52587890625e-05`.
- Tests: 14/14 PASS.

## Model identity

| Artifact | SHA-256 |
| --- | --- |
| Full mBERT weights | `876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc` |
| Truncated 8-layer weights | `2f6fba92f1fc9b98fa2ebb69f3c40a241fce0d56e4d25d8f6c26f12060113b05` |
| ONNX FP32 | `21dac1f68fb5792c6767c9dbefe0a8443680b53451c61fa5e5b1c2241a3453f7` |
| ONNX INT8 | `41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c` |

## Evidence files

- `local-artifacts/evidence-r1/models-identity.json`
- `local-artifacts/evidence-r1/comparison-original-vs-corrected.json`
- `local-artifacts/evidence-r1/repeat-comparison-corrected.json`
- `local-artifacts/evidence-r1/phase-a-parity-corrected.json`
- `local-artifacts/evidence-r1/phase-b-parity-corrected.json`
- `local-artifacts/evidence-r1/validation.json`
- `local-artifacts/evidence-r1/original-hashes.json`
- `local-artifacts/evidence-r1/corrected-hashes.json`
- `local-artifacts/evidence-r1/GIT-DIFF-EVIDENCE-R1.txt`

Split local-only archives and their SHA-256 sidecars are in
`handoff/evidence-r1/`. Archives contain predictions, raw alignments, model
inputs, corrected vectors, logs, tests and code diff; they contain no model
weights or environments and no public sentence-bearing files.

## Reproduction

```bash
cd experiments/06-integration/LEXICAL-EVAL/aligner-compact-01
.venv-onnx/bin/python verify_evidence_models.py
for c in full truncated onnx_fp32 onnx_int8; do
  .venv-onnx/bin/python run_config.py --config "$c" --run-label corrected-run1 \
    --out-dir "local-artifacts/corrected/runs/$c"
  .venv-onnx/bin/python run_config.py --config "$c" --run-label corrected-run2 \
    --out-dir "local-artifacts/corrected/runs/${c}-run2"
done
.venv-onnx/bin/python compare_repeat.py \
  --root local-artifacts/corrected/runs \
  --out local-artifacts/evidence-r1/repeat-comparison-corrected.json
.venv-onnx/bin/python compare_phase_a.py \
  --task ALIGNER-COMPACT-01-EVIDENCE-R1 \
  --full local-artifacts/corrected/runs/full \
  --truncated local-artifacts/corrected/runs/truncated \
  --out local-artifacts/evidence-r1/phase-a-parity-corrected.json \
  --tensor-out local-artifacts/evidence-r1/phase-a-tensor-differences-corrected.jsonl
.venv-onnx/bin/python compare_phase_b.py \
  --task ALIGNER-COMPACT-01-EVIDENCE-R1 \
  --pytorch local-artifacts/corrected/runs/truncated \
  --onnx local-artifacts/corrected/runs/onnx_fp32 \
  --out local-artifacts/evidence-r1/phase-b-parity-corrected.json \
  --tensor-out local-artifacts/evidence-r1/phase-b-tensor-differences-corrected.jsonl
.venv-onnx/bin/python compare_evidence_r1.py
.venv-onnx/bin/python validate_evidence_r1.py
.venv-onnx/bin/python -m unittest test_compact.py -v
```
