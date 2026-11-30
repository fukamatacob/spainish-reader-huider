# REVIEW — LEXICAL-EVAL-FREEZE-01-R1

> **R1 outcome:** Roadmap merge **ACCEPTED**; development v2 input **ACCEPTED
> FOR SMOKE**; prediction/scoring contract **CHANGES REQUESTED**. The prediction
> contract is re-reviewed under [`REVIEW-R2.md`](REVIEW-R2.md); this file remains
> the historical dataset/contract checklist.

Reviewer: **pending independent lexical-eval reviewer**
Date: 30 November 2026
Task: LEXICAL-EVAL-FREEZE-01-R1
Dataset: `lexical-eval-dev-v2`
Research base: `57eb4305da787c1599d4b41fe3de64305da0b9e5`
Docs merge: `c72d754` (from `work/roadmap-v2-docs` `ee24cdb`)
Mode: read-only review; corrections require a separate assignment.

## 1. Scope

Review the v2 development input and contracts, not engine quality. No dict-xs,
Bergamot, dictionary baseline or other model was run for this checkpoint.

Artifacts:

- `dev-input.jsonl` — 120 occurrences, 109 single-word + 11 MWE;
- `dev-gold-draft.jsonl` — separate `UNREVIEWED` gold;
- `provenance.json` — source pages, revisions, licences, body hashes;
- `dev-input.manifest.json` — freeze hashes and derived distribution;
- `schemas/` — input, gold and prediction schemas;
- `tools/validate_dev_set.py` — JSON-Schema/offset/distribution validator;
- `tools/test_validator.py` — positive and negative tests;
- `README.md`, `REPORT.md`, `SELECTION.md`, `METRICS.md`,
  `PREDICTIONS.md`.

## 2. Acceptance criteria

| Criterion | Status | Evidence / required check |
|---|---|---|
| v1 is preserved unchanged and marked historical | REVIEW REQUIRED | `../v1/`; v1 hashes |
| v2 has 120 occurrences: 109 single-word + 11 MWE | SELF-CHECK PASS; reviewer reproduce | validator distribution |
| `tap_only`/`given_span` are explicit | SELF-CHECK PASS; reviewer reproduce | input schema and records |
| tap-only MWE input contains no full expression or gold MWE span | SELF-CHECK PASS; reviewer reproduce | input projection, validator |
| given-span MWE carries the expression boundary | SELF-CHECK PASS; reviewer reproduce | 5 given-span records |
| All 11 MWE cases have a defensible mode and tap | REVIEW REQUIRED | `REPORT.md` table, `SELECTION.md` |
| LEF-0114 is correctly reclassified as `Todo el mundo` | SELF-CHECK PASS; reviewer reproduce | input/gold LEF-0114 |
| Source, discovered-MWE and target-English spans are separate | SELF-CHECK PASS; reviewer reproduce | gold/prediction schemas |
| dict-xs / dictionary baseline do not fabricate alignment | REVIEW REQUIRED | `PREDICTIONS.md` N/A contract |
| Bergamot native and HTML projection are separate IDs/methods | REVIEW REQUIRED | prediction schema |
| Translation and alignment metrics are separate | REVIEW REQUIRED | `METRICS.md` |
| Mode-specific denominators are not mixed | REVIEW REQUIRED | `METRICS.md` |
| Validator uses published JSON Schema | SELF-CHECK PASS; reviewer reproduce | `jsonschema` 4.23 |
| Negative tests cover required failures | SELF-CHECK PASS; reviewer reproduce | 13 tests |
| Manifest distribution is derived, not masking | SELF-CHECK PASS; reviewer reproduce | manifest + validator |
| Roadmap v2 merged, R1 separated from critical path | REVIEW REQUIRED | docs diff, `PROJECT_STATE.md` |
| No model/engine/paid/live run | AUTHOR CONFIRMATION | no prediction files |
| No Android/Language Core/User DB/WSD change | AUTHOR CONFIRMATION | diff scope |

## 3. Specific review questions

1. **MWE mode assignment.** Is the 5 given-span / 6 tap-only split defensible?
   The rationale is opaque discourse markers → given-span; transparent or
   compositional expressions → tap-only. `LEF-0114` is tap-only.
2. **Tap choice.** For each MWE, is the selected tap the natural clicked word
   (`embargo`, `supuesto`, `fin`, `duda`, `repente`, `delante`, `cerca`,
   `cambio`, `eso`, `ejemplo`, `mundo`)?
3. **Gold MWE boundaries.** Are the 11 gold spans correct, especially
   `Todo el mundo` and the capitalized sentence-initial expressions?
4. **English target span.** The gold has no annotated English spans; is
   `NOT_ANNOTATED` / `NOT_EVALUATED` the right handling, or should annotation be
   added in a later task?
5. **Alignment N/A.** Is `method: not_applicable` plus a required `na_reason`
   sufficient for dict-xs and the dictionary baseline?
6. **Mode metrics.** Are the denominators and the prohibition on combined
   headline numbers clear enough for future scorers?
7. **Representativeness.** Is the one-work/31-single-word-type limitation
   correctly stated without implying final architecture evidence?
8. **R1 dependency.** Is R1 clearly separated from dict-xs/Bergamot critical
   path while still marked BLOCKED?

## 4. Verdict

**PENDING.** Not approved, not rejected, no accuracy claim. The author stops here
for independent lexical-eval R1 review.

After acceptance, the four experiment IDs may run against this frozen input.
Merge/default-branch decisions remain with the owner.
