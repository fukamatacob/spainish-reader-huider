# INT1 — provisional Language Pack (B2)

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** **internal integration prototype only.** Not accepted as a complete
Spanish–Russian dictionary and not distributable while source licences and
mapping are unresolved.

**Artifact location (outside Git):**
`ReaderHuider/reviews/ReaderHuider-int1-provisional-2026-11-28/provisional-pack.tsv`

**Build:** [research/build_provisional_pack.py](research/build_provisional_pack.py)
from the fixed corpus + holdout, FreeDict `spa-rus` 2025.11.23, Kaikki Russian
Wiktionary extract and read-only PoC 02 forms.
**Pack SHA-256:** `e5c91c34e236e299367dcf2aae413bec74d557e089e7d695461015896caa7904`

## Pack contents

| Measure | Value |
|---|---:|
| Meaning rows | 550 |
| Unique forms with a meaning | 70 |
| Source rows: FreeDict | 95 |
| Source rows: Kaikki | 455 |
| Expression rows | 0 |
| Expression forms without a meaning | 22 |

The pack stores dictionary/lemma meanings, not generated inflected Russian
forms. `contextual_russian` is empty unless a source-backed form is available;
the card must show the dictionary equivalent + grammar separately when it is not.
Source and licence IDs are stored per row. The data is not committed and must
not be published.

## Provisional coverage

| Set | Items | Any Russian row | Expected lemma/POS | Expected Russian exact |
|---|---:|---:|---:|---:|
| Development corpus (non-expression) | 85 | 79 | 68 | 43 |
| Development priority | 30 | — | 25 | 15 |
| Holdout (non-expression) | 23 | 22 | 19 | 9 |
| Expressions (both sets) | 22 | 0 | 0 | 0 |

`Expected Russian exact` is a strict normalized string check; synonyms and
source wording are not counted. It is not the final acceptance metric, but it is
below half of the full development corpus. This triggers the agreed source
review gate: the pack is sufficient for an integration prototype, not for
user-facing Language Core acceptance.

## Known gaps

- No expression meanings; the expression index is empty for production data.
- Regional meanings such as `guagua`/bus, `chamba`, `palta` are mostly absent.
- `no`/`sí`/`bajo` POS families are missing or inconsistent in the form bridge.
- The pack shows lemma meanings (`приходить`, `есть`) rather than reliable
  contextual forms (`пришёл`, `съел`); no automatic inflection is attempted.
- Mapping across sources has no shared sense IDs; the pack is a candidate set,
  not a curated sense mapping.
- Human review of the 33 priority cases and the 30 holdout items is pending.

## Use in C

The pack is allowed for the C integration prototype only:

- `DelimitedLanguagePack` parser exists in `:core`;
- no data file is committed;
- any APK containing it is internal/debug, not a distribution build;
- legal review and a stronger source/mapping remain required before user
  acceptance.

## Decision

Proceed with B2 → C using this provisional pack, while continuing the source
search. Do not call the Russian layer accepted, and do not mass-publish the pack.
