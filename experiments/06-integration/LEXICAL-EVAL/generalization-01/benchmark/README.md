# LEXICAL-GENERALIZATION-01-B — frozen four-method benchmark

**Phase 0 status:** READY-FOR-INFERENCE (prepared; no inference run)
**Gate:** do not run Bergamot or SimAlign until the coordinator sends GO.
IKHOU-RECOVERY-01-R02 is not part of this benchmark.

## Frozen dataset

- Input: `../local-artifacts/final/generalization-input.jsonl`
- SHA-256: `50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e`
- Bytes: 47,434
- Records: 120; unique sentences: 100; `tap_only`: 100; `given_span`: 20
- Case IDs: `GEN-0001..GEN-0120`
- Model-visible fields only: `sentence`, `tap`, `given_span`
- Reviewer metadata and source annotations are not read by the benchmark.

## Four frozen methods

1. `BERGAMOT-NATIVE-ALIGNMENT` → `predictions-native.jsonl`
2. `BERGAMOT-HTML-PROJECTION` → `predictions-html.jsonl`
3. `SIMALIGN-ARGMAX-01` → `predictions-argmax.jsonl`
4. `SIMALIGN-ITERMAX-01` → `predictions-itermax.jsonl`

B1 freezes MT and produces the two Bergamot methods. B2 consumes only the
frozen MT-only file and produces both SimAlign methods from one upstream
`get_word_aligns` call per case.

## Prepared files

| File | Purpose |
|---|---|
| `benchmark_common.py` | Input/MT validation, model-visible hashes, pair identity |
| `validate_benchmark_input.py` | Gold-free input validation; writes `benchmark-input.manifest.json` |
| `preflight.py` | Phase 0 input/reference/model-hash preflight; no inference |
| `run_bergamot_benchmark.py` | B1 wrapper; delegates extraction to the frozen Bergamot adapter |
| `prepare_simalign_benchmark_input.py` | Joins B1 MT-only with the accepted input for B2 |
| `run_simalign_benchmark.py` | B2 wrapper; delegates alignment/extraction to the frozen SimAlign adapter |
| `validate_benchmark_predictions.py` | Complete four-method technical validator; no gold |
| `compare_benchmark_runs.py` | Repeat-run semantic comparison excluding timing/memory |
| `benchmark-predictions.schema.json` | Local extension schema; not a modified shared v3 schema |
| `reference-evidence.json` | Reference commits, model/config/engine hashes |
| `REFERENCE-DIFF.md` | Reference-to-wrapper changes and semantic-preservation argument |
| `RUNBOOK.md` | Exact commands for after GO |
| `test_benchmark_phase0.py` | Model-free Phase 0 tests |
| `benchmark-input.manifest.json` | Input hash/counts and per-case/model-visible hashes |

## Preflight

```bash
python3 preflight.py
python3 validate_benchmark_input.py
python3 -m unittest test_benchmark_phase0.py -v
```

Phase 0 preflight result: `READY_FOR_INFERENCE`, no blockers. No model, probe,
alignment, MT or prediction was run.

## Publication

The benchmark input, MT, alignment evidence, predictions and archives are
sentence-bearing and local-only. Public Git may contain only tooling,
documentation, source identifiers, non-sentence audit metadata and hashes.
