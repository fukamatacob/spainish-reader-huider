# GRAMMAR-REFERENCE-AUTHORING-B12 — READY FOR TL REVIEW

Base: `129a33aabc58b22479b723e6a729c1e60b3daba6`
Branch: `task/grammar-reference-authoring-b12`
Files: `experiments/grammar-reference-authoring-b12/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.

## Result

1 article, 3 claims, 14 cases: 10 linked, 4 negative (P12-C11–C14). 5 sources, all direct. 3 supported, 0 inference. Article usage is 364 words.

## Claim and variant mapping

| Variant | Claim | Status | Sources |
| --- | --- | --- | --- |
| `aspect.progressive.ongoing` | `ongoing` | supported | ngle-28-12, dpd-estar |
| `aspect.progressive.gradual` | `gradual` | supported | ngle-28-13, ngle-28-12 |
| `aspect.progressive.accumulated-or-directional` | `accumulated-or-directional` | supported | ngle-28-13, ngle-28-14, ngle-28-15 |

The three canonical variant IDs each have one claim with the same suffix, and the entry covers all three. That is an identifier check; the substantive coverage is below.

## Constraint map

Where a phrase is quoted, it appears in the article verbatim. Where it is paraphrased, the row says so.

| Constraint | How the article carries it | Kind | Cases |
| --- | --- | --- | --- |
| Reference time is not only the moment of speech | "not only the moment of speech", with the past and future examples | quote | C02, C05 |
| Simple present/imperfect can also be ongoing | "Simple present or imperfect can also describe an ongoing situation" | quote | — article only |
| Spanish periphrasis is not the English progressive one-for-one | "not interchangeable one for one" | quote | — article only |
| Focus on development, not endpoint | "shows development, not the natural endpoint" | quote | C01–C04 |
| Bounded interval is not an achieved goal | "A bounded interval is not an achieved goal." | quote | C03, C04 |
| Even the preterite may leave completion open | "does not settle whether the wall was finished" | quote | C03 |
| Explicit continuations decide completion | the two continuations `y acabó a tiempo` / `pero dejó media pared sin pintar` | quote | C03, C04 |
| No inherent motion | "Nothing in the construction implies movement." | quote | — article only |
| Future estar + gerundio is legitimate | `Mañana a esta hora estaré pintando la fachada` | quote | C05 |
| Ir + gerundio is stage-by-stage or degree | "profiles progress in successive stages or changing degree" | quote | C06, C07 |
| No literal travel, not necessarily slow | "does not mean literal travel or necessarily slow speed" | quote | C06 |
| Adverbs reinforce the reading | `poco a poco` / `cada vez más` | quote | C06 |
| Course vs increment | "Estar shows the course, ir shows the increment" | quote | C06, C07 |
| Not mutually exclusive; estar can also show gradual change | "gradual change can also be expressed with estar" | quote | C06 |
| Durative predicates need stages; not every verb | "Durative verbs fit when the context supplies stages, and not every verb combines freely." | quote | — article only |
| Distributive reading | "distribute progress across items" | quote | C08 |
| Accumulation to a boundary | "accumulate a result up to a boundary" | quote | C09 |
| Accumulation does not settle the total | the paragraph says the total "is not necessarily settled" | paraphrase | C09 |
| Plural does not force one-by-one | "A plural group does not automatically produce a one-by-one reading" | quote | C08 |
| Venir covers an interval from earlier | "looks back from a reference point over an interval that started earlier" | quote | C10 |
| Venir present vs preterite | "a preterite presents a closed stretch" | quote | C10 |
| No guaranteed continuation | "It does not guarantee continuation" | quote | C10 |
| No literal approach | "imply literal approach" | quote | C10 |
| Not every ir/venir plus gerund is periphrastic | "not every ir or venir with a gerund is a periphrasis" | quote | C11 (as a boundary, not linked) |
| Real motion with an accompanying gerund | "describe accompanying action" | quote | C11 |

Boundaries the article names but does not develop: `llevar + gerundio` (elapsed duration, C13), `seguir + gerundio` (persistence, C12), `andar + gerundio` (intermittent repetition, not in a fixed case), and prospective `ir a + infinitive` (C14). These belong to accepted pilot topics or outside the article.

## Cases

| Case | Status | Linked text | Claims |
| --- | --- | --- | --- |
| P12-C01 | linked | whole sentence | ongoing |
| P12-C02 | linked | whole sentence | ongoing |
| P12-C03 | linked | whole sentence | ongoing |
| P12-C04 | linked | whole sentence | ongoing |
| P12-C05 | linked | whole sentence | ongoing |
| P12-C06 | linked | whole sentence | gradual |
| P12-C07 | linked | whole sentence | gradual |
| P12-C08 | linked | whole sentence | accumulated-or-directional |
| P12-C09 | linked | whole sentence | accumulated-or-directional |
| P12-C10 | linked | whole sentence | accumulated-or-directional |
| P12-C11 | negative | whole sentence | — |
| P12-C12 | negative | whole sentence | — |
| P12-C13 | negative | whole sentence | — |
| P12-C14 | negative | whole sentence | — |

Notes: C03 and C04 are the same periphrasis with opposite continuations, which is why the article keeps both cited. C07's `iba` is first or third person or `usted`; the English uses first person as one reading and the explanation says so. C08's `una por una` supplies the successive reading; the explanation says the sentence does not assert that all photos were classified. C10 says the interval starts in January and does not guarantee completion or continuation. C11–C14 are the four boundaries, each explained as outside the batch rather than ungrammatical. Negative links carry only `start`, `end`, `text`.

## Checks run in this executor

- `validate_submission` overlay against the frozen v1 `validate.py`, v2 topics map, this ledger. PASS.
- Exact 14 case IDs, Spanish strings and order; exact 3 claim IDs; entry claim set equals the topic's.
- Spans recomputed so `es[start:end]` equals `text`; negative links have no `topic` or `claim_ids`.
- 16 core strings unique against the 218 prior (B08 via `git show af9bef8`), 0 collision. The article's inline examples were checked separately against both sets: no collision, and none reproduces a fixed case. The one three-word overlap with C05 is the time phrase "Mañana a esta hora", which is not a distinctive string.
- The 26 qualifications in the table were checked by string search against the final article; every quoted phrase is present.

These are my checks. I did not rerun the TL's independent verification and do not present it as mine.

## Source status

All five read from the ASALE mirror `temporalweb.asale.org` (rae.es returns 403 here), each confirmed by body size and JSON-LD `DefinedTerm`: §28.12, §28.13, §28.14, §28.15, DPD `estar`. Full qualifications are in `source-map.json`; the article carries only what the learner needs.

No inference claims and no holds. The one place the article departs from a source's surface is the completion question: §28.12e–f phrase the non-completion effect as a suggestion, and the article follows that, saying the continuation decides.

## Status

READY FOR TL REVIEW. Source-only, no merge.
