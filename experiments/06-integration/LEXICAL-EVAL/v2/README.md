# LEXICAL-EVAL v2 — tap-only / given-span development input

**Status:** READY FOR INDEPENDENT LEXICAL EVAL R1 REVIEW
**Task:** LEXICAL-EVAL-FREEZE-01-R1
**Dataset:** `lexical-eval-dev-v2`
**Supersedes:** `lexical-eval-dev-v1` (historical, [`../v1/`](../v1/))
**Research base:** `57eb4305da787c1599d4b41fe3de64305da0b9e5` / tree
`caad438bdaed8262ffc4ae05046808e72d7e44f9`
**Roadmap v2:** merged from `work/roadmap-v2-docs` `ee24cdb` in merge commit
`c72d754`; **data checkpoint:** `c9eefae` / tree `1f0aa65`; the accepted
document is
[`docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md`](../../../../docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md).

This is development data for `DICT-XS-DESKTOP-01`,
`BERGAMOT-NATIVE-ALIGNMENT`, `BERGAMOT-HTML-PROJECTION` and
`DICTIONARY-BASELINE-01`. No model, dictionary or MT engine was run. No
Language Core, Reader, User DB or WSD code was changed.

## What changed from v1

- v1 is preserved unchanged under [`../v1/`](../v1/). It is historical and
  **must not** be used for new experiments.
- v2 separates the clicked token (`tap`) from an optional supplied expression
  boundary (`given_span`).
- `tap_only` input contains the sentence and the tapped token only. It contains
  no full MWE surface and no gold MWE span.
- `given_span` input contains the sentence, the tapped token and the known
  expression boundary. It is an oracle-span mode and does not demonstrate MWE
  discovery.
- Gold carries `evaluation_target`, the gold `mwe_span` and the alignment
  contract. The gold MWE span is not model input in `tap_only`.
- `LEF-0114` (`Todo el mundo` / tap `mundo`) is reclassified from a single-word
  `mundo` case to an MWE case. The total remains 120 occurrences: **109
  single-word + 11 MWE**.
- Alignment separates the supplied source span, the discovered Spanish MWE span
  and the corresponding English span in an MT output.
- Predictions use explicit experiment IDs for dict-xs, Bergamot native
  alignment, Bergamot HTML projection and the neutral dictionary baseline.
- The validator now validates every record against the published JSON Schema,
  checks the actual distribution and has positive/negative tests.

## Freeze

| Artifact | SHA-256 |
|---|---|
| `dev-input.jsonl` | `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725` |
| `dev-gold-draft.jsonl` | `74450ec93e76db250ffeff97337c743d953a333190ff41bc98a09b44e3af195d` |
| `dev-input.manifest.json` | `e340a92640596e9fe7a20262f7d68977960acca83a01708220334ff37ffcdcb7` |
| `schemas/dev-input.schema.json` | `587c5cc69c843f3f9ca66ff5a9d2b5851377cc9080d859a13052ba80f0b00f10` |
| `schemas/dev-gold-draft.schema.json` | `ff55845dac142b3743d744a645442ee6f40926adcf753ef3bd5b50908b97a048` |
| `schemas/predictions.schema.json` | `825ff0de7d3c95c4fd2b3e29bdc2bdaed90d64f1bd8a6498b3bec04ffda254e8` |
| `provenance.json` | `3ce5def7148ae92569cbeb1b20ddcea27275a9ef06ed6f1b0d8f378a7083a0ba` |
| `tools/validate_dev_set.py` | `14b1367ccf4e0ccdb076700dd68ca1235d2968efdb2f6182d1d679f9b39cd4be` |
| `tools/test_validator.py` | `c1c196ba996c0a943bdee471508f3ae9016bd14b3bdc0c8ddfafdfad8c1e4ded` |

Freeze v2 is immutable. Any change to cases, modes, offsets, source selection or
gold requires a new dataset version and a separate decision. Do not mutate v2.

## Distribution

```text
cases                 120
single-word           109
MWE                    11
tap_only              115
given_span              5
tap_only single-word  109
tap_only MWE            6
given_span MWE          5
```

No translation or alignment metric may combine `tap_only` and `given_span`
without reporting them separately. MWE discovery is scored only on the six
`tap_only` MWE cases. The five `given_span` MWE cases are an oracle-span
translation subset; discovery there is `NOT_APPLICABLE_GIVEN`.

## Validate

```bash
python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements-dev.txt
python3 tools/validate_dev_set.py --selftest
python3 -m unittest discover -s tools -p 'test_*.py' -v
```

The positive check is expected to print `OK`, the distribution and
`offset_selftest=PASS`. The 13 tests cover wrong counts, missing fields, invalid
offsets, duplicate IDs, schema violations, MWE boundary mismatch, tap-only /
given-span leakage, manifest distribution mismatch and a valid/invalid
prediction-schema record.

## Source

Pedro Antonio de Alarcón, *El sombrero de tres picos* (1874), Spanish Wikisource.
Public-domain work (author died 1891); the Wikisource transcription is
attributed under CC BY-SA 4.0. Exact pages, revision IDs and extracted-body
hashes are in [`provenance.json`](provenance.json). Only selected sentence
excerpts are stored.

## Next use

- Wait for independent lexical-eval R1 review.
- After acceptance, run the four explicit experiment IDs against this frozen
  input and the shared prediction schema.
- Do not train, fine-tune, use word-specific heuristics, or use the gold MWE
  span as input in `tap_only`.
- Do not treat the five `given_span` MWE cases as evidence of MWE discovery.

Accuracy against `UNREVIEWED` gold is provisional. This set is development
data, not an independent blind holdout.
