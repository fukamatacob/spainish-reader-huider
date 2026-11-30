# LEXICAL-CANDIDATE-FREEZE-01 — Phase 0 / R2 / P1-FIX-01

**Status:** P1-FIX-01 COMPLETE — READY FOR FIX REVIEW; Phase 1 smoke remains blocked pending acceptance.

Phase 0 adds the orchestration layer, freeze validation and synthetic tests;
R1 hardens trusted identities, accepted-code/runtime verification, model-input
guards and strict input/output contracts. No neural inference was run.

- Base branch: `research/lexical-candidate-freeze-01`
- Base HEAD: `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`
- Base tree: `d89b9b8f3b21c427233b43342f39e37ce08b0819`
- Worktree: `lexical-candidate-freeze-01`

## Candidate roster

- **A:** Bergamot Native + U-LONGEST.
- **B:** Bergamot + U-LONGEST + SimAlign ArgMax using the accepted eight-layer
  ONNX dynamic INT8 model.
- FP32 remains a technical parity reference, not a third contestant.

## Contract

Input is an external JSONL with exactly:

```json
{"case_id":"...","sentence":"...","tap":{"surface":"...","start_utf16":0,"end_utf16":0}}
```

The runner accepts any number of unique cases and any case IDs. It rejects
malformed records, duplicates, invalid UTF-16 ranges, split surrogate pairs,
combining-mark boundaries and taps that do not equal the exact sentence slice.

For each case the runner:

1. verifies all frozen asset hashes;
2. selects the source span with the accepted U inventory and U-LONGEST
   selector;
3. generates one plain Bergamot translation for the case;
4. runs Candidate A native extraction and Candidate B INT8 SimAlign ArgMax
   extraction on that same translation and selected span;
5. preserves spans, hashes, statuses, abstention reasons and raw evidence.

There is no hardcoded case count, case ID, precomputed MT, oracle span or
preselected source span.

## Files

- `candidate_contracts.py` — single source of shared result/exception types.
- `candidate_cli.py` — documented CLI entrypoint.
- `candidate_runner.py` — input validation, freeze verification, orchestration,
  result/manifest assembly.
- `adapters.py` — lazy production adapters for the accepted Bergamot, U
  inventory and INT8 SimAlign components; accepted tokenizer loader and
  pre-session input guards.
- `model_guards.py` — pure BPE/mask/token-ID guards used before ONNX session
  execution.
- `freeze-spec.example.json` — asset-role template (placeholder paths).
- `manifests/freeze-identities.json` — public hash-only freeze identities.
- `test_candidate_runner.py` — synthetic Phase 0 tests; no model imports.
- `REPORT.md` — full Phase 0 evidence and limitations.

## Commands

Phase 0 preflight (hash and input validation only):

```bash
python3 candidate_cli.py preflight \
  --input /external/input.jsonl \
  --freeze-spec /external/freeze-spec.json \
  --out /external/output
```

Phase 1 run command is implemented but **must not be executed in Phase 0**:

```bash
python3 candidate_cli.py run \
  --input /external/input.jsonl \
  --freeze-spec /external/freeze-spec.json \
  --out /external/output
```

The freeze spec contains explicit external paths for the Bergamot model,
vocabulary, shortlist, config and probe, the U inventory, the INT8 ONNX model,
the SimAlign tokenizer files/config, and the two dependency locks. Use
`freeze-spec.example.json` as the schema; replace placeholders with local paths.

## Tests

```bash
"$ANALYSIS_PYTHON" -m unittest test_candidate_runner.py -v
```

Use the accepted analysis environment (for example `aligner-compact-01/.venv-onnx`) so the direct `mwe_core.select_longest` test executes. 32 synthetic tests cover arbitrary count/IDs, UTF-16 offsets and boundaries,
duplicate/malformed input, missing/mismatched assets, tap containment, result
completeness, ABSTAIN/ERROR behavior and shared MT identity. No neural module
is imported by the test path.

## Publication

Public: orchestration code, synthetic tests, documentation, hash-only freeze
identities and placeholder spec. Local-only: actual asset paths, U inventory,
model weights, sentence-bearing fixture and run artifacts. No weights,
inventory, sentence data or reviewer-only material is committed.
