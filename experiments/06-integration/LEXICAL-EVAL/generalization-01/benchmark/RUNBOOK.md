# RUNBOOK — LEXICAL-GENERALIZATION-01-B

**Gate:** wait for coordinator GO. Run serially; do not overlap with IKHOU or
any other inference workload. All input/reference paths below are absolute and
quoted.

```bash
PROJECT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
BENCH="$PROJECT/worktrees/lexical-generalization-01/experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark"
INPUT="$PROJECT/worktrees/lexical-generalization-01/experiments/06-integration/LEXICAL-EVAL/generalization-01/local-artifacts/final/generalization-input.jsonl"
BERGAMOT_WT="$PROJECT/worktrees/bergamot-desktop-01"
SIMALIGN_WT="$PROJECT/worktrees/simalign-desktop-01"
SIMALIGN_PY="$SIMALIGN_WT/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.venv/bin/python"
SIMALIGN_MODEL="$SIMALIGN_WT/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/.model-cache/bert-base-multilingual-cased"
OUT1="$BENCH/local-artifacts/benchmark/run1"
OUT2="$BENCH/local-artifacts/benchmark/run2"
```

## 0. Pre-GO verification

```bash
cd "$BENCH"
python3 "$BENCH/preflight.py" --out "$BENCH/pre-go-verification.json"
python3 "$BENCH/validate_benchmark_input.py"
python3 -m unittest test_benchmark_phase0.py -v
```

## 1. B1 run 1 and run 2 (serial)

```bash
cd "$BENCH"
python3 "$BENCH/run_bergamot_benchmark.py" \
  --input "$INPUT" --reference-worktree "$BERGAMOT_WT" \
  --output-dir "$OUT1/b1" --run-label b1-run1

python3 "$BENCH/run_bergamot_benchmark.py" \
  --input "$INPUT" --reference-worktree "$BERGAMOT_WT" \
  --output-dir "$OUT2/b1" --run-label b1-run2
```

B1 must freeze `mt-only.jsonl` and `mt-manifest.json` before any B2 run.

## 2. B2 input preparation and inference (serial)

```bash
cd "$BENCH"
python3 "$BENCH/prepare_simalign_benchmark_input.py" \
  --input "$INPUT" --mt-only "$OUT1/b1/mt-only.jsonl" \
  --out-dir "$OUT1/b2"

"$SIMALIGN_PY" "$BENCH/run_simalign_benchmark.py" \
  --input "$OUT1/b2/alignment-input.jsonl" \
  --metadata "$OUT1/b2/alignment-case-metadata.json" \
  --reference-worktree "$SIMALIGN_WT" --model-dir "$SIMALIGN_MODEL" \
  --output-dir "$OUT1/b2" --run-label b2-run1 --warmup

python3 "$BENCH/prepare_simalign_benchmark_input.py" \
  --input "$INPUT" --mt-only "$OUT2/b1/mt-only.jsonl" \
  --out-dir "$OUT2/b2"

"$SIMALIGN_PY" "$BENCH/run_simalign_benchmark.py" \
  --input "$OUT2/b2/alignment-input.jsonl" \
  --metadata "$OUT2/b2/alignment-case-metadata.json" \
  --reference-worktree "$SIMALIGN_WT" --model-dir "$SIMALIGN_MODEL" \
  --output-dir "$OUT2/b2" --run-label b2-run2 --warmup
```

## 3. Validation and repeat comparison

```bash
python3 "$BENCH/validate_benchmark_predictions.py" --dir "$OUT1"
python3 "$BENCH/validate_benchmark_predictions.py" --dir "$OUT2"
python3 "$BENCH/compare_benchmark_runs.py" --run1 "$OUT1" --run2 "$OUT2"
```

The repeat comparator includes `b1/raw-probe.jsonl` and excludes only documented
timing fields (`translate_ms`, `total_ms`, `latency_ms`, `model_load_ms`,
`probe_wall_ms`, `peak_rss_kb`, `memory`, `timing`, run timestamps). All source
texts, token tables, matrices, HTML projections, statuses and extracted spans
remain in the semantic comparison.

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
