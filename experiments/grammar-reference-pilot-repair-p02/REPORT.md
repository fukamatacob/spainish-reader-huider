# GRAMMAR-REFERENCE-PILOT-REPAIR-P02 — REPORT

Task: grammar-reference-pilot-repair-P02. Base: `97a57e5cc0542dde9cb5294dbe4a9d0f98421c35` (P01 accepted, TL comment 7717453418). GO: issue #142 comment 7717508155.
Branch: `task/grammar-reference-pilot-repair-p02`. Worktree: `ReaderHuider-pilot-repair-p02`.
Files (new only): `experiments/grammar-reference-pilot-repair-p02/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`.
The three JSON files are complete copies of the accepted P01 snapshot at base (`experiments/grammar-reference-pilot-repair-p01/`), not of the original pilot and not of the PREP snapshot. All cumulative P01 changes are preserved. Only the fields authorized for `concession.aunque` changed.
Scope: `concession.aunque` only. No Codex, no paid calls, no merge, no runtime change, no catalog/queue/schema/validator change, no edits to other topics or earlier snapshots.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries | 12 (IDs and order unchanged) |
| Cases | 17 (IDs and order unchanged) |
| Links | 18 (spans, offsets and targets unchanged) |
| Statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (unchanged) |
| Sources | 19 |

`C05`, shared with the accepted `aspect.continue`, is identical to the P01 snapshot. No new cases, no new word quota.

## 2. Exact changes (recursive diff against the accepted P01 snapshot)

Leaf-by-leaf diff: **2 changed leaves in `pilot-reference.json`**, **2 in `pilot-context.json`**, **11 in `source-map.json`**; nothing else differs anywhere.

### `pilot-reference.json` — `concession.aunque`

| Field | Change |
|---|---|
| `usage` | Replaced with the GO text: "An obstacle can be presented as a fact or as a possibility. Both moods can occur when the obstacle is factual. Compare Aunque el ascensor está averiado, podemos subir a pie with Aunque el ascensor esté averiado, podemos subir a pie. In a context where both speakers know the lift is broken, the indicative can present the obstacle as information, while the subjunctive can treat the same fact as granted background. The subjunctive is also possible when the obstacle is only hypothetical. The mood alone does not tell you whether to translate aunque as even though or even if; look at what the surrounding text establishes." |
| `uncertainty` | Replaced with: "Without more context, a subjunctive concession may leave open whether the obstacle is accepted as a fact or considered as a possibility. Mood alone does not settle this distinction." |

`pattern`, `function`, `example`/`contrast` (`esté` pair), `contrast.distinction` and `claim_ids` are unchanged.

### `pilot-context.json` — `C06`

| Field | Change |
|---|---|
| `en` | `Even though she's exhausted, she'll finish the shift.` (one factual English reading; the alternative stays in `readings`/`explanation`) |
| `explanation` | Exact GO text: "The speaker may grant the exhaustion as a fact or consider it a possibility. Esté alone does not settle the distinction; on the hypothetical reading, even if is also a possible translation. Agotada marks a feminine subject. Esté can refer to yo, ella or usted here; terminará can refer to that person if the subject is ella or usted, or to a different person. The English chooses one reading with she in both clauses." |

`status` stays `ambiguous`, both original `readings` are unchanged, and the link span/claims are unchanged. `C05` is untouched.

### `source-map.json`

| Path | Field | Change |
|---|---|---|
| `topics[3]/claims[1]` (`background`) | `claim` | Exact GO text: "Indicative can present a factual obstacle as information, while subjunctive can present a fact as granted background. Subjunctive also occurs with hypothetical obstacles. Mood alone does not determine factuality." |
| `topics[3]/claims[2]` (`resolution`) | `inference_step` | Added: "Because the subjunctive is compatible with both a granted fact and a hypothetical obstacle, a written example without context that settles factuality must allow both readings when each is coherent." Status stays `inference`. |
| `topics[3]/claims[0]` (`function`) | — | Unchanged. |
| `sources.aunque` | `section` | `NGLE §47.13a–d`. |
| `sources.aunque` | `supports` | Rewritten from the passages read (see §3). |
| `sources.aunque` | `limit`, `access_date`, `retrieved_url` | Narrowed to the section; access date `2026-12-15`; retrieved URL recorded. |
| `sources.aunque-info` | `supports` | Rewritten from §25.13i (see §3). |
| `sources.aunque-info` | `limit`, `access_date`, `retrieved_url` | Narrowed to §25.13i; access date `2026-12-15`; retrieved URL recorded. |

Original `url`, `access` ("direct") and both source IDs were kept. Both sources (`aunque`, `aunque-info`) are exclusive to `concession.aunque`, so no unrelated topic's evidence was touched.

## 3. Evidence actually read

| Source | Record | Read | Verified against the record |
|---|---|---|---|
| NGLE **§47.13a–d** | `aunque` | Fetched `temporalweb.asale.org/.../tiempo-y-modo-en-las-oraciones-concesivas`, HTTP 200; read a–e | §47.13a: hypothetical concessive protases are built in subjunctive; factual protases describe an existing situation and admit both indicative and subjunctive. §47.13c: factual concessions admit indicative tenses and, under the right textual conditions, subjunctive. §47.13d: the information expressed in factual concessive protases is given as certain. |
| NGLE **§25.13i** | `aunque-info` | Fetched `temporalweb.asale.org/.../elección-del-modo-con-las-conjunciones-subordinantes`, HTTP 200; read §25.13i (with h, j context) | §25.13i: mood choice in concessive protases depends on information structure — whether the information introduced by aunque is a fundamental component of the assertion or part of the background, what is given as known or experienced; the subjunctive is described as thematic or presuppositional in these constructions. It does not say that every factual subjunctive must already be known. |

No source sentence is copied into the ledger. The `limit` on `aunque-info` records explicitly that the passage does not claim every factual subjunctive must already be known. No contradiction with the GO wording was found; no item was stopped.

## 4. Preflight of the two new lift illustrations

The two illustrations in `usage` are an intentional minimal pair:
`Aunque el ascensor está averiado, podemos subir a pie` / `Aunque el ascensor esté averiado, podemos subir a pie`.

Practice corpus for the screen: the current full accepted/dev corpus — original design pilot, B08 pinned at `af9bef818f32afa0c130159db8f394b9f1f58282`, authoring batches B05–B34, and the cumulative P01 pilot — yielding **703 raw example strings (662 unique)**, **560 raw annotated spans (540 unique)** and **864 normalised components**.

| Screen | Result |
|---|---|
| Exact full record | **0** |
| Normalised component | **0** |
| Annotated span | **0** |
| Containment of the candidate in a prior record/span | **0** |
| One-/two-/three-word leading and trailing deletion | **0** |
| Top token-sequence ratio vs prior corpus | **0.308** (indicative) / **0.333** (subjunctive, against `aunque esté agotada`) |
| Source exemplars from the two NGLE pages (148 `<em>` units) | exact/conta **0**; top ratios **0.267** / **0.316** |

No collision was found. The shared lexical frame inside this intentional pair is not treated as a collision. Nothing needed a TL replacement.

## 5. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` pilot overlay (topics/maps from the copied source map, `expected = set(topics)`) | **PASS** |
| Separate local source-map integrity: unique topic/claim IDs, all source refs resolvable, `supported`/`inference` refs all `direct`, `unverified` has no refs and a `hold_reason`, required source fields and https URLs, entry claim coverage equals ledger | **PASS** (0 problems) |
| Recursive leaf diff vs accepted P01 snapshot | 2 + 2 + 11 changed leaves, all listed in §2; no other leaves |
| Literal offsets: `es[start:end] == text` for all 18 links | **PASS** |
| C05 identical to P01 | **PASS** |
| Other entries and cases (P01 fields) unchanged | **PASS** |
| C06 status `ambiguous`, two original readings unchanged, link/claims unchanged | **PASS** |
| Entry IDs/order, case IDs/order, statuses, 30 claims / 19 sources | **PASS** |
| Corpus/source uniqueness of unchanged ES | not rerun (per GO) |

## 6. Unresolved notes for TL

- The entry `function` is unchanged: "Aunque sets up a possible obstacle and says what holds or is planned despite it. Mood helps the speaker present the obstacle as information, background, or a possibility."
- The `function` claim is unchanged: "Although/even-if relationship relies on obstacle and outcome; factual concessions can use either mood."
- The `resolution` claim keeps its original P01 wording ("When no context settles factuality, retain two possible readings.") and status `inference`; the new `inference_step` states the compositional step.
- No independent TL screen of the two lift strings was available; the preflight above is the executor's own screen.
