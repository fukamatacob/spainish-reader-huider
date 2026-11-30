# LEXICAL-EVAL-FREEZE-01-R2 — prediction contract correction

**Status:** READY FOR INDEPENDENT R2 REVIEW
**Task:** LEXICAL-EVAL-FREEZE-01-R2
**Base:** `0d7a28db094d1c87d72c39d96621c20ad15a3e19` / tree
`9482d434c4f1a54a155f221e5bf9f368714391bf`
**Dataset:** `lexical-eval-dev-v2` — input/gold unchanged
**Contract:** prediction v3 + independent scoring v1

## 1. Scope

The independent review accepted the Roadmap merge and the development v2 input
for smoke, but requested changes to the prediction/scoring contract. R2 makes
only three corrections:

1. preserve predicted English alignment even when English gold is absent;
2. add semantic prediction validation and contradictory-record tests;
3. restore the leading-combining-mark regression check.

No model was run. Input, gold, case IDs, modes, source selection and provenance
are unchanged.

## 2. Preserve predicted English alignment

`PREDICTIONS.md` and `METRICS.md` no longer conflate missing gold with a missing
prediction.

For Bergamot, `machine_translation` records:

- exact MT sentence text;
- SHA-256 of the exact UTF-8 text;
- native raw alignment or HTML projection;
- extracted English target spans;
- target coordinate system and exact offset conversion.

The predicted `target_en_span` is preserved even though current v2 gold has no
annotated English span. The absence of gold is recorded independently:

```text
alignment.scoring.target_en_alignment = NOT_EVALUATED
alignment.scoring.na_reason = english_gold_not_annotated
```

English alignment **quality** remains `NOT_EVALUATED`; it is not `0%` and the
prediction is not nulled. No English gold was created.

`DICT-XS-DESKTOP-01` and `DICTIONARY-BASELINE-01` have no sentence-level MT or
interlingual alignment. They must have `machine_translation: null`, no target
spans, and `NOT_APPLICABLE` with a reason.

## 3. Prediction semantics and independent scoring

Prediction v3 (`schemas/predictions-v3.schema.json`) is evidence-only.
Predictions do **not** use `EXACT`/`PARTIAL`/`MISSING` for MWE discovery or
English alignment. Those statuses are produced by the independent scorer using
`schemas/scoring-v1.schema.json`.

`tools/validate_predictions.py` checks:

- experiment ID ↔ alignment method;
- `input_mode` ↔ `source_kind`;
- `OK` requires a non-null primary with non-empty translation;
- start/end order and bounds;
- source span equals the input tap/given span;
- target span bounds in the declared MT coordinate system;
- `machine_translation.sha256` matches the exact text;
- extracted primary spans match alignment spans;
- target span is present in `extracted_target_spans`;
- `na_reason` for `NOT_APPLICABLE`/`NOT_EVALUATED`;
- dict-xs/dictionary baseline do not fabricate machine translation or English
  spans;
- Bergamot native/HTML preserve raw alignment/HTML evidence.

The reviewer's previously accepted contradictions are now rejected:

| Contradiction | Rejection |
|---|---|
| `OK` with `primary: null` | JSON Schema + semantic validator |
| dict-xs with `bergamot_native` | experiment/method conditional + semantic validator |
| reversed offsets | semantic validator |
| `EXACT` with null span | v3 prediction status enum + scoring-schema conditional |

The scoring schema requires `gold_span` and `predicted_span` for `EXACT`, and a
predicted span for `PARTIAL`. Prediction records cannot self-assign correctness.

## 4. Combining-mark regression

`tools/validate_dev_set_v3.py` restores the leading-combining-mark check in
`check_span`. `tools/test_validator_v3.py` adds a negative test using an exact
slice that starts with a combining acute, and a positive decomposed-text test.

The historical v2 dataset validator and its manifest are preserved unchanged.
The v3 validator is the current dataset checker and also adds no dataset
changes.

## 5. Versioning and freeze

The historical v2 dataset freeze is untouched:

```text
input 55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725
gold  74450ec93e76db250ffeff97337c743d953a333190ff41bc98a09b44e3af195d
manifest e340a92640596e9fe7a20262f7d68977960acca83a01708220334ff37ffcdcb7
```

`dev-input.manifest.json` is not rewritten. The new contract is versioned in
`prediction-contract-v3.manifest.json`, which records the new schema, scoring
schema, validators, tests, docs and the unchanged input/gold hashes.

## 6. Tests

Commands:

```bash
python3 tools/validate_dev_set_v3.py --selftest
python3 -m unittest discover -s tools -p 'test_*.py' -v
python3 tools/validate_predictions.py <predictions.jsonl>
```

Current results:

```text
dataset validator v3: OK; distribution 120/109/11/115/5; selftest PASS
unit tests: 32 tests, OK
```

The 32 tests include 13 historical dataset tests, 16 prediction-contract tests
and 3 v3 validator tests. No model or network inference is part of any test.

## 7. Not changed

- No development v2 input, gold, case ID, mode or provenance change.
- No corpus expansion, no English gold, no blind holdout.
- No gold translation correction.
- No Android, Language Core, User DB or SPEC change.
- No model run, training/fine-tuning or paid live request.
- No PoC 02/03 audit restart.
- No `main` change or force-push.

## 8. Next

Independent R2 review of the prediction/scoring contract. After acceptance:
parallel dict-xs and Bergamot runs against the unchanged frozen input, preserving
raw MT/alignment evidence and using the independent scorer for correctness.
