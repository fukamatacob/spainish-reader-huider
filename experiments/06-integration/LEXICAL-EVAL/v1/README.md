# LEXICAL-EVAL — frozen development input v1

> **HISTORICAL — CHANGES REQUESTED.** This is development v1, preserved for
> audit. It is superseded by [`../v2/`](../v2/). Do not use v1 for new
> experiments. Its data, gold, schemas and manifest are unchanged.

**Status:** HISTORICAL — CHANGES REQUESTED
**Task:** LEXICAL-EVAL-FREEZE-01
**Dataset:** `lexical-eval-dev-v1`
**Baseline:** `73a17053500bc125bbfac6ef96aa7750a40a0b32` / tree
`9aea6fd2022195996212065515e573ca94dd9dd3`
**Branch:** `research/lexical-eval-freeze-01`

This directory contains a frozen **development** input for two independent
desktop experiments: `DICT-XS-DESKTOP-01` and `BERGAMOT-DESKTOP-01`.

No dict-xs, Bergamot or other model was run. No Language Core, Reader, User DB
or WSD code was changed. The gold draft is **UNREVIEWED**, not verified gold,
and this is **not** a blind holdout.

## Freeze

| Artifact | SHA-256 |
|---|---|
| `dev-input.jsonl` | `d6af69dd9ecb7d201142583f3c2169c6e64056007969bfb31424511d7000f320` |
| `dev-gold-draft.jsonl` | `cd30259983e77fd3082ff7d7dc4e76f56424a0cded867f86e2a8c6b42f8a0ded` |
| `dev-input.manifest.json` | `7d16cf82d7e7eb6a492a1ed18295db902422dd87065166894fe20a80b1e31c46` |
| `schemas/dev-input.schema.json` | `c2d83dfe528101761546b081a941864dfed019bb0f34d67d55b2cbd4250da6eb` |
| `schemas/dev-gold-draft.schema.json` | `84c55732f199804b3e9178b69169492fc75e9e87264c4b4707558b9682f2c2d4` |
| `schemas/predictions.schema.json` | `d6b7377fc5ffcc328cb8f069ab960114a250a3f8256b3fd2173f171bf91ca08b` |
| `provenance.json` | `bee6577855a33168d5a5e6eb3b8951b78d20e98caeea3bc2292a46fc7c46cdd8` |
| `tools/validate_dev_set.py` | `2bf3137baead996d939f9e5f2b0339368b3394481b7b00510a2e0d8595438ae7` |

Freeze v1 is immutable. Any change to cases, offsets, source selection or gold
requires a new dataset version and a separate decision.

## Contents

- `dev-input.jsonl` — 120 target occurrences (110 single-word, 10 MWE).
- `dev-gold-draft.jsonl` — separate draft gold with acceptable English
  equivalents, all marked `UNREVIEWED`.
- `provenance.json` — source work, Wikisource pages/revisions, public-domain and
  transcription licence, per-chapter body hashes.
- `dev-input.manifest.json` — freeze manifest and checksums.
- `schemas/` — input, gold-draft and shared prediction schema.
- `tools/validate_dev_set.py` — minimal offset/schema/gold/manifest validator.
- `REPORT.md` — audit of the existing JVM runner/scorer and the selection method.
- `SELECTION.md` — deterministic selection record and per-target counts.
- `METRICS.md` — metric definitions, including translation vs alignment.
- `PREDICTIONS.md` — required result format for both desktop experiments.
- `REVIEW.md` — independent lexical-eval review checklist and open questions.

## Validate

```bash
cd experiments/06-integration/LEXICAL-EVAL
python3 tools/validate_dev_set.py --selftest
```

Expected:

```text
OK
input=... cases=120 single=110 mwe=10
offset_selftest=PASS
```

The validator checks UTF-16 offsets, exact target slices, surrogates, combining
marks, emoji/surrogate self-tests, source metadata, input/gold separation,
`UNREVIEWED` status, the exact `LEF-0001`…`LEF-0120` ID set, unique target spans
and all manifest checksums.

## Source

Public-domain work:

> Pedro Antonio de Alarcón, *El sombrero de tres picos* (1874), via Spanish
> Wikisource. Author died 1891; work is public domain. Wikisource transcription
> is attributed under CC BY-SA 4.0.

The exact pages, revision IDs and body SHA-256 values are in
`provenance.json`. Only selected sentence excerpts are stored; chapter headers
and navigation are removed. No INT1 corpus, old regression set or blind holdout
was used as a source.

## Next use

Both desktop experiments must use:

- the same `dev-input.jsonl` SHA-256;
- the shared `schemas/predictions.schema.json`;
- the same split: all 120 cases, with MWE subset reported separately;
- the fixed Bergamot alignment-to-span method specified in its future task;
- no tuning on the gold draft.

Accuracy computed against the current gold draft is **draft/provisional** until
independent review marks the translations and acceptable sets reviewed.
