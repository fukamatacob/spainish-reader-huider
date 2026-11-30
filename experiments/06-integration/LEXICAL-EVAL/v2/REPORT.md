# LEXICAL-EVAL-FREEZE-01-R1 — report

> **R1 outcome:** Roadmap merge **ACCEPTED**; development v2 input **ACCEPTED
> FOR SMOKE**; prediction/scoring contract **CHANGES REQUESTED**. R2 corrections
> are in [`R2-REPORT.md`](R2-REPORT.md). The v2 input/gold freeze is unchanged.

**Status:** DATASET ACCEPTED FOR SMOKE; R2 CONTRACT REVIEW PENDING
**Task:** LEXICAL-EVAL-FREEZE-01-R1
**Dataset:** `lexical-eval-dev-v2`; `lexical-eval-dev-v1` is historical
**Research base:** `57eb4305da787c1599d4b41fe3de64305da0b9e5` / tree
`caad438bdaed8262ffc4ae05046808e72d7e44f9`
**Roadmap merge:** `c72d754` merging `work/roadmap-v2-docs` `ee24cdb`
**Data checkpoint:** `c9eefaecbaadd5a03efac62bae27d65281f9f4ec` / tree
`1f0aa650afe29b8b529d09bc0add3f4e9457ccf2`

## 1. Scope

This checkpoint merges the accepted Roadmap v2 documentation with the lexical
evaluation research branch, then fixes the methodology contracts before any
model run:

- separate `tap_only` from `given_span`;
- separate source, discovered-MWE and target-English alignment;
- add explicit experiment IDs and N/A fields to the prediction schema;
- strengthen the validator with JSON Schema validation and negative tests;
- reclassify `LEF-0114` as `Todo el mundo`;
- preserve v1 as a historical dataset.

No dict-xs, Bergamot, dictionary baseline or other model was run. No Android,
Language Core, User DB or WSD code was changed.

## 2. Roadmap v2 merge

The accepted documentation branch `work/roadmap-v2-docs` (`ee24cdb`) was merged
into `research/lexical-eval-freeze-01` (`57eb430`). The merge commit is
`c72d754`. Only `docs/PROJECT_STATE.md` and `docs/TECHNICAL_DECISIONS.md`
overlapped; both were resolved to keep the lexical-eval checkpoint and the
Roadmap v2 status together rather than selecting one branch wholesale.

The merged documents now state:

- Roadmap v2 is the current plan.
- Modern candidates are not selected and no inference has been run.
- `LANG-ARCH-AUDIT-01 R1` is **BLOCKED** and separated from the critical path
  of dict-xs/Bergamot development smoke.
- v1 is historical; v2 is the current development input.

## 3. P1 — tap_only vs given_span

Input v2 contains:

```json
{
  "sentence": "...",
  "input_mode": "tap_only",
  "tap": {"surface": "embargo", "start_utf16": 4, "end_utf16": 11},
  "given_span": null
}
```

The model-visible projection is:

- `tap_only`: `sentence` + `tap` only;
- `given_span`: `sentence` + `tap` + `given_span`.

The input contains no `target`, `span_kind`, `categories`, `checks` or gold MWE
span. Those are evaluation metadata in the gold file, so a tap-only adapter
cannot accidentally receive the expression it must discover.

MWE mode assignment:

| Case | Expression | Tap | Mode | Rationale |
|---|---|---|---|---|
| LEF-0004 | `delante de` | `delante` | tap_only | transparent prepositional expression; discovery is meaningful |
| LEF-0005 | `por supuesto` | `supuesto` | given_span | opaque discourse marker; oracle span isolates translation |
| LEF-0008 | `cerca de` | `cerca` | tap_only | transparent prepositional expression |
| LEF-0011 | `Sin embargo` | `embargo` | given_span | idiomatic marker; oracle span isolates translation |
| LEF-0015 | `en fin` | `fin` | given_span | discourse marker with non-compositional use |
| LEF-0016 | `En cambio` | `cambio` | tap_only | contrast marker whose component is a useful cue |
| LEF-0032 | `por eso` | `eso` | tap_only | compositional connective; discovery is meaningful |
| LEF-0049 | `por ejemplo` | `ejemplo` | tap_only | transparent exemplifier |
| LEF-0079 | `sin duda` | `duda` | given_span | epistemic marker; oracle span isolates translation |
| LEF-0114 | `Todo el mundo` | `mundo` | tap_only | new MWE classification; gold `everyone`/`everybody`; discovery required |
| LEF-0118 | `De repente` | `repente` | given_span | fixed adverbial marker; oracle span isolates translation |

Totals: **6 tap-only MWE + 5 given-span MWE = 11 MWE**. Single-word cases are
109 and always `tap_only` in v2. Total: 115 `tap_only` + 5 `given_span`.

## 4. P1 — alignment separation

Gold v2 stores three different things:

1. `alignment.source_span` — the Spanish tap or provided given-span.
2. `alignment.mwe_span` — the gold Spanish MWE span. For `tap_only` it is
   gold-only and is not input. For `given_span` it equals the provided span.
3. `alignment.target_en_span` — the corresponding English span in an MT output.
   It is currently `null` with `target_en_status: NOT_ANNOTATED`; no English
   span gold was invented.

Prediction v2 records:

- `alignment.source_status` — whether the engine's reported source span matches
  the input span; this is a consistency check, not translation quality;
- `alignment.mwe_discovery_status` — `EXACT`/`PARTIAL`/`MISSING` only for
  tap-only MWE, `NOT_APPLICABLE_GIVEN` for given-span MWE,
  `NOT_APPLICABLE_SINGLE_WORD` for single words;
- `alignment.target_en_status` — `EXACT`/`PARTIAL`/`MISSING` only when gold has
  an annotated English span, otherwise `NOT_ANNOTATED` or `NOT_APPLICABLE`;
- `alignment.status` — overall `SCORED`, `PARTIALLY_SCORED`,
  `NOT_APPLICABLE` or `UNSCORED`;
- `alignment.na_reason` — required explicit reason for N/A.

For dict-xs and the neutral dictionary baseline, interlingual alignment is
`NOT_APPLICABLE`; they must not fabricate an English span. Bergamot reports
`bergamot_native` and `bergamot_html_projection` as separate experiment IDs and
separate methods. They are related views of one alignment, not independent
confirmations.

## 5. P1 — prediction schema

`schemas/predictions.schema.json` accepts exactly:

```text
DICT-XS-DESKTOP-01
BERGAMOT-NATIVE-ALIGNMENT
BERGAMOT-HTML-PROJECTION
DICTIONARY-BASELINE-01
```

The ambiguous `BERGAMOT-DESKTOP-01` ID is not used in v2. Each record carries
`input.input_mode`, `input_sha256`, `case_sha256` and `model_input_sha256`, so
tap-only and given-span results cannot be silently mixed. `model_input_sha256`
covers the exact projection passed to the engine.

## 6. P2 — validator and tests

The v2 validator:

- validates every input and gold record against the published JSON Schema using
  `jsonschema` 4.23 / Draft 2020-12;
- independently checks UTF-16 offsets, exact slices, surrogates, combining marks
  and emoji self-tests;
- checks the actual distribution and compares it with both the manifest and the
  v2 contract;
- checks tap-only/given-span separation, gold MWE boundaries, input/gold
  separation and freeze hashes;
- does not read the distribution from a fixed manifest value as its only source
  of truth.

Negative tests cover wrong counts, missing fields, invalid offsets, duplicate
IDs, schema violations, MWE boundary mismatch, tap-only/given-span leakage,
manifest distribution mismatch, mode/discovery mismatch and an invalid
prediction experiment ID.

## 7. LEF-0114 correction

v1 had `mundo` as a single-word case in `Todo el mundo tendría lástima...` and
accepted `everyone`/`everybody`. That translation belongs to the whole
expression, not to `mundo` alone. v2 reclassifies the case as MWE:

```text
evaluation_target = "Todo el mundo"
tap               = "mundo" (tap_only)
gold mwe_span     = "Todo el mundo"
translation       = everyone / everybody
mwe_discovery     = REQUIRED
```

v1 remains unchanged under `../v1/`.

## 8. Representativeness

The set is one 19th-century literary work, 97 unique sentences, 31 single-word
types (mostly nouns) and 11 MWE occurrences. It is suitable for contract and
smoke/development work only. It is not balanced across senses, parts of speech,
registers or dialects, and it is not sufficient for a final architecture
decision. No scope expansion was made in this task.

## 9. Evidence and tests

Positive validator:

```text
OK
distribution={'cases': 120, 'single_word': 109, 'mwe': 11, 'tap_only': 115,
'given_span': 5, 'tap_only_single_word': 109, 'tap_only_mwe': 6,
'given_span_mwe': 5}
offset_selftest=PASS
```

Negative/positive unit tests: 13 tests, all pass. Commands and exit codes are in
the task report; the test file is `tools/test_validator.py`.

## 10. Not changed

- No dict-xs, Bergamot, dictionary baseline or other model run.
- No training or fine-tuning.
- No word-specific heuristics.
- No Android, Language Core, User DB or WSD changes.
- No merge to `main`, no force-push, no GitHub settings changes.
- No APK, dictionary, blind holdout or closed gold publication.
- `LANG-ARCH-AUDIT-01 R1` remains **BLOCKED** and separate.

## 11. Freeze rule

`lexical-eval-dev-v2` is frozen by the hashes in `dev-input.manifest.json`. Any
change to cases, modes, offsets, source selection or gold requires a new version
ID and a separate decision. v1 is historical and must not be edited.
