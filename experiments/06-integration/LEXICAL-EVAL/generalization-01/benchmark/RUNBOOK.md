# RUNBOOK — LEXICAL-GENERALIZATION-01-B

**Gate:** wait for coordinator GO. Run serially; do not overlap with IKHOU or
any other inference workload.

Set local paths (outside public Git):

```bash
BENCH=experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark
INPUT=experiments/06-integration/LEXICAL-EVAL/generalization-01/local-artifacts/final/generalization-input.jsonl
BERGAMOT_WT=<path-to-worktrees/bergamot-desktop-01>
SIMALIGN_WT=<path-to-worktrees/simalign-desktop-01>
SIMALIGN_PY=$SIMALIGN_WT/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.venv/bin/python
SIMALIGN_MODEL=$SIMALIGN_WT/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.model-cache/bert-base-multilingual-cased
```

## 0. Phase 0 preflight (already run)

```bash
cd "$BENCH"
python3 validate_benchmark_input.py
python3 preflight.py
python3 -m unittest test_benchmark_phase0.py -v
```

## 1. B1 run 1 and run 2 (serial)

```bash
cd "$BENCH"
python3 run_bergamot_benchmark.py \
  --input "$INPUT" --reference-worktree "$BERGAMOT_WT" \
  --output-dir local-artifacts/benchmark/run1/b1 --run-label b1-run1

python3 run_bergamot_benchmark.py \
  --input "$INPUT" --reference-worktree "$BERGAMOT_WT" \
  --output-dir local-artifacts/benchmark/run2/b1 --run-label b1-run2
```

B1 must freeze `mt-only.jsonl` and `mt-manifest.json` before any B2 run.

## 2. B2 input preparation and inference (serial)

```bash
cd "$BENCH"
python3 prepare_simalign_benchmark_input.py \
  --input "$INPUT" --mt-only local-artifacts/benchmark/run1/b1/mt-only.jsonl \
  --out-dir local-artifacts/benchmark/run1/b2

$SIMALIGN_PY run_simalign_benchmark.py \
  --input local-artifacts/benchmark/run1/b2/alignment-input.jsonl \
  --metadata local-artifacts/benchmark/run1/b2/alignment-case-metadata.json \
  --reference-worktree "$SIMALIGN_WT" --model-dir "$SIMALIGN_MODEL" \
  --output-dir local-artifacts/benchmark/run1/b2 --run-label b2-run1 --warmup

python3 prepare_simalign_benchmark_input.py \
  --input "$INPUT" --mt-only local-artifacts/benchmark/run2/b1/mt-only.jsonl \
  --out-dir local-artifacts/benchmark/run2/b2

$SIMALIGN_PY run_simalign_benchmark.py \
  --input local-artifacts/benchmark/run2/b2/alignment-input.jsonl \
  --metadata local-artifacts/benchmark/run2/b2/alignment-case-metadata.json \
  --reference-worktree "$SIMALIGN_WT" --model-dir "$SIMALIGN_MODEL" \
  --output-dir local-artifacts/benchmark/run2/b2 --run-label b2-run2 --warmup
```

## 3. Validation and repeat comparison

```bash
cd "$BENCH"
python3 validate_benchmark_predictions.py --dir local-artifacts/benchmark/run1
python3 validate_benchmark_predictions.py --dir local-artifacts/benchmark/run2
python3 compare_benchmark_runs.py \
  --run1 local-artifacts/benchmark/run1 --run2 local-artifacts/benchmark/run2
```

## 4. Evidence handoffs

Archive 1 first:

```text
GENERALIZATION-01-B-MT-ONLY.zip
  b1/mt-only.jsonl
  b1/mt-manifest.json
  benchmark-input.manifest.json
  reference-evidence.json
  technical provenance (no predictions)
```

Archive 2, retained until independent English span annotation is frozen:

```text
GENERALIZATION-01-B-PREDICTIONS.zip
  four prediction JSONL files
  raw Bergamot probe evidence
  raw SimAlign alignments
  model-input evidence
  manifests and validation logs
  repeat-run evidence
  REPORT-B.md
  SHA256SUMS
```

Both archives are local-only. Do not commit sentence-bearing files.
