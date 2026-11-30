# REVIEW — LEXICAL-EVAL-FREEZE-01-R2

Reviewer: **pending independent reviewer**
Date: 30 November 2026
Task: LEXICAL-EVAL-FREEZE-01-R2
Base: `0d7a28db094d1c87d72c39d96621c20ad15a3e19`
Dataset: `lexical-eval-dev-v2` — unchanged
Mode: read-only review; corrections require a separate assignment.

## 1. Scope

Review only the R2 prediction/scoring contract correction and the combining-mark
regression. Do not re-review the accepted v2 input selection or Roadmap merge
unless a concrete contradiction is found.

Artifacts:

- `schemas/predictions-v3.schema.json`
- `schemas/scoring-v1.schema.json`
- `tools/validate_predictions.py`
- `tools/test_prediction_contract.py`
- `tools/validate_dev_set_v3.py`
- `tools/test_validator_v3.py`
- `PREDICTIONS.md`, `METRICS.md`
- `prediction-contract-v3.manifest.json`

## 2. Acceptance criteria

| Criterion | Status | Evidence |
|---|---|---|
| Predicted MT text/hash/raw alignment/HTML/spans are preserved | SELF-CHECK PASS; reviewer reproduce | v3 schema, examples |
| Missing English gold does not null predicted `target_en_span` | SELF-CHECK PASS; reviewer reproduce | `PREDICTIONS.md`, METRICS |
| English alignment quality is `NOT_EVALUATED`, not 0% | REVIEW REQUIRED | scoring contract |
| `OK` requires non-null primary | SELF-CHECK PASS; reviewer reproduce | schema + test |
| Experiment ID ↔ method is enforced | SELF-CHECK PASS; reviewer reproduce | schema + test |
| `input_mode` ↔ `source_kind` is enforced | SELF-CHECK PASS; reviewer reproduce | schema + test |
| Reversed offsets are rejected | SELF-CHECK PASS; reviewer reproduce | semantic test |
| Extracted spans match alignment spans | SELF-CHECK PASS; reviewer reproduce | semantic test |
| `na_reason` required for N/A/NOT_EVALUATED | SELF-CHECK PASS; reviewer reproduce | schema + test |
| dict-xs/dictionary baseline have no fake English spans | SELF-CHECK PASS; reviewer reproduce | schema + test |
| `EXACT`/`PARTIAL`/`MISSING` are scorer-owned, not prediction statuses | SELF-CHECK PASS; reviewer reproduce | prediction/scoring schemas |
| `EXACT` with null span is rejected | SELF-CHECK PASS; reviewer reproduce | scoring-schema test |
| Leading combining mark is rejected | SELF-CHECK PASS; reviewer reproduce | `test_validator_v3.py` |
| Input/gold hashes unchanged | SELF-CHECK PASS; reviewer reproduce | manifest + hashes |
| Historical v2 manifest/schema/validator preserved | SELF-CHECK PASS; reviewer reproduce | file hashes |
| No model/Android/Language Core/User DB/SPEC changes | AUTHOR CONFIRMATION | diff scope |

## 3. Specific questions

1. Is `machine_translation` sufficiently complete for Bergamot native and HTML
   projection evidence, including coordinate system and conversion?
2. Is the separation between prediction evidence and independent scoring clear
   enough for future raw-prediction runs?
3. Should `source_consistency` remain only in the scoring schema, or is a
   prediction-side consistency field needed? R2 intentionally keeps it out of
   predictions to avoid self-scoring.
4. Is the `target_en_span` presence check against
   `machine_translation.extracted_target_spans` strict enough?
5. Is the 32-test count and coverage sufficient for the three requested fixes?

## 4. Verdict

**PENDING.** Not approved, not rejected. No model quality claim is made.

After acceptance: run dict-xs and Bergamot native/HTML in parallel against the
unchanged input; preserve raw predictions and use the independent scorer.
