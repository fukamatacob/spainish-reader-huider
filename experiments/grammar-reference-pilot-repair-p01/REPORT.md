# GRAMMAR-REFERENCE-PILOT-REPAIR-P01 — REPORT

Task: grammar-reference-pilot-repair-P01. Base: `14bc243a6e09395a9674964e5e1b0b80f49e624d` (consolidation preflight accepted, TL comment 7715351036). GO: issue #142 comment 7715440468.
Branch: `task/grammar-reference-pilot-repair-p01`. Worktree: `ReaderHuider-pilot-repair-p01`.
Files (new only): `experiments/grammar-reference-pilot-repair-p01/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`.
The three pilot JSON files are the complete originals from `041cbf24b5760ed90f3a938eb574c71b5935ffe3`, `experiments/grammar-reference-design-01/`, with only the fields authorized by this GO changed. No PREP snapshot was copied; the PREP candidate `aef99fa296ca3ef53185c4a49d9f390e2125a97a` was inspected only for the specified fields.
Scope: `aspect.habit`, `aspect.continue`, `aspect.elapsed` only. No Codex, no paid calls, no merge, no runtime change, no catalog/queue/schema/validator change, no edits to earlier materials. The unrelated pilot topics, including `concession.aunque` and `degree.lo-que`, are unchanged.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries | 12 (unchanged IDs and order) |
| Cases | 17 (unchanged IDs and order) |
| Links | 18 (unchanged spans and targets) |
| Statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (unchanged) |
| Sources | 19 |

`C05`, shared with `concession.aunque`, is byte-identical to the original, as are all unrelated entries, cases and sources.

## 2. Exact changes (recursive diff against the original at `041cbf2`)

Diff was computed leaf by leaf over the three JSON files: **4 changed leaves in `pilot-reference.json`**, **2 in `pilot-context.json`**, **21 in `source-map.json`**, and none elsewhere.

### `pilot-reference.json`

| Path | Field | Change |
|---|---|---|
| `entries[0]` (`aspect.habit`) | `usage` | Replaced with the GO text: "The present and imperfect are the ordinary forms, in both indicative and subjunctive. The present perfect is documented but uncommon. DPD notes that soler is not used in the future, conditional or imperative." |
| `entries[0]` (`aspect.habit`) | `uncertainty` | Replaced with: "This construction describes a usual practice, not whether it happened on a particular occasion." |
| `entries[1]` (`aspect.continue`) | `function` | Replaced with: "Seguir + gerund presents a situation as holding before and continuing at the reference point. Seguir sin + infinitive presents the absence of an action as continuing." |
| `entries[2]` (`aspect.elapsed`) | `uncertainty` | Replaced with: "The measured duration does not tell us whether the activity stopped at the reference point or whether its goal was reached." |

### `pilot-context.json`

| Path | Field | Change |
|---|---|---|
| `cases[0]` (`C01`) | `explanation` | Replaced with: "Suela abrir presents opening on Sundays as a routine. Espero que supplies the context for the present subjunctive suela; the subjunctive does not remove the habitual meaning." |
| `cases[2]` (`C03`) | `explanation` | Replaced with: "Sigue supplies the persistence; sin contestar identifies the action that has not occurred in the relevant period up to the present reference point." |

### `source-map.json`

| Path | Field | Change |
|---|---|---|
| `topics[0]/claims[1]` (`aspect.habit`/`forms`) | `claim` | Appended the PREP sentence: "DPD states that soler is not used in the future, conditional or imperative." |
| `topics[1]/claims[1]` (`aspect.continue`/`interruption`) | `inference_step` | Added: "A continuing routine can consist of separate occasions; persistence of the routine does not require the activity at every instant." Status stays `inference`. |
| `topics[2]/claims[2]` (`aspect.elapsed`/`endpoint`) | `inference_step` | Added: "The construction measures elapsed duration up to a reference point; duration by itself does not entail successful completion, and a repeated activity need not occur at every instant." Status stays `inference`. |
| `sources.soler` | `supports` | Copied exact PREP text: "Lists the customary meaning; states that present and imperfect, indicative and subjunctive, are the most used forms, that compound tenses are very rare with the present perfect the most used, and that soler is not used in the future, conditional or imperative." |
| `sources.soler` | `limit` | Narrowed to §1 and recorded the 403/mirror access. |
| `sources.soler` | `access_date`, `retrieved_url` | Added `2026-12-15` and `https://temporalweb.asale.org/dpd/soler`. |
| `sources.gerund` | `section` | Narrowed to the passages used: `NGLE §28.15a–f, l–p, w`. |
| `sources.gerund` | `supports`, `limit` | Rewritten from the passages actually read (see §3). |
| `sources.gerund` | `access_date`, `retrieved_url` | Added `2026-12-15` and the fetched mirror URL. |
| `sources.gerund-alt` | `section` | Narrowed to `DPD gerundio §6.1`. |
| `sources.gerund-alt` | `supports`, `limit` | Rewritten from §6.1 (see §3). |
| `sources.gerund-alt` | `access_date`, `retrieved_url` | Added `2026-12-15` and `https://temporalweb.asale.org/dpd/gerundio`. |
| `sources.llevar` | `supports`, `limit` | Rewritten from §3 (see §3). |
| `sources.llevar` | `access_date`, `retrieved_url` | Added `2026-12-15` and `https://temporalweb.asale.org/dpd/llevar`. |

Original `url`, `access` ("direct") and source IDs were kept on all four source records. None of the four source records is referenced by a topic outside the three in scope, so no unrelated topic's evidence was touched; nothing had to be documented separately for a shared record.

## 3. Evidence actually read

| Source | Record | Read | Verified against the record |
|---|---|---|---|
| DPD **soler §1** | `soler` | Fetched from the ASALE mirror, HTTP 200; `www.rae.es/dpd/soler` returned HTTP **403** | §1 says soler is a defective verb used with an infinitive, that the most used tenses are present and imperfect in indicative and subjunctive, that compound tenses are very rare with the present perfect the most used, and "no se emplea en futuro, condicional e imperativo". The usage sentence, C01 explanation and `forms` claim match this. |
| NGLE **§28.15** | `gerund` | Fetched `temporalweb.asale.org/.../perífrasis-de-gerundio-iv-otras-perífrasis`, HTTP 200; read a–x | §28.15a–f: llevar + gerundio takes a duration expression, admits present/imperfect/conditional, and with telic predicates suspends the final limit or reads iteratively. §28.15m: seguir + gerundio presupposes the situation held earlier and implies it persists at the reference point. §28.15l, w: seguir sin + infinitivo is treated as the periphrasis of a negated gerund. |
| DPD **gerundio §6.1** | `gerund-alt` | Fetched the ASALE mirror, HTTP 200; `www.rae.es/dpd/gerundio` returned HTTP **403** | §6.1 ("Verbo auxiliado en perífrasis") lists estar, ir, andar, venir, llevar, tener, seguir among the auxiliaries and says the periphrases present actions or processes in development or show that a state of affairs persists. |
| DPD **llevar §3** | `llevar` | Fetched the ASALE mirror, HTTP 200; `www.rae.es/dpd/llevar` returned HTTP **403** | §3 gives 'estar durante un periodo de tiempo en una misma situación o lugar', says the usual constructions for an action are the affirmative with gerund and the negative with «sin + infinitivo», and notes that in some American areas tener is used with this sense. |

No source sentence is reproduced in the ledger fields (checked with a five-to-six-word shingle comparison against the fetched text: 0 hits). The DPD entries were read from the official ASALE mirror because `www.rae.es` returned 403 to the fetcher; the `limit` field records this and the `retrieved_url` stores the mirror actually used.

## 4. Target entries and cases verified

- **aspect.habit**: `usage` and `uncertainty` are the GO strings; `function` and the reference pair are unchanged; `forms` claim copies the PREP wording; `sources.soler.supports` copies the PREP wording exactly; the `analysis` claim stays `unverified` with its `hold_reason` and is not used in any learner field.
- **aspect.continue**: `function` is the PREP text; `C03.explanation` is the PREP text; C02 and the shared C05 are unchanged; `interruption` remains `inference` and now carries the required `inference_step`; `absence` remains `supported`.
- **aspect.elapsed**: `function`, `usage`, examples and C04 are unchanged; `endpoint` remains `inference` and now carries the required `inference_step`; `uncertainty` is the GO sentence; no learner text mentions regional tener variants.
- **C01** carries the new explanation; its link span and claim IDs are unchanged.

## 5. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` pilot overlay (`expected = set(topics)`, topics/maps from the copied source map) | **PASS** |
| Separate local source-map integrity: unique topic/claim IDs, all source refs resolvable, `supported`/`inference` refs all `direct`, `unverified` has no refs and a `hold_reason`, required source fields and https URLs, entry claim coverage equals ledger | **PASS** (0 problems; 12 topics, 30 claims, 19 sources; 20 supported / 8 inference / 2 unverified) |
| Recursive leaf diff vs original `041cbf2` | 4 + 2 + 21 changed leaves, all in §2 |
| C05 identical to original | **PASS** |
| Entry IDs/order, case IDs/order, statuses, links/spans/targets unchanged | **PASS** |
| All other entries, cases, sources and topics unchanged | **PASS** (diff shows no other leaves) |
| Source-surfaces read; ledger paraphrase not copying source sentences | **PASS** |
| ES strings unchanged, so corpus/source uniqueness screen not rerun (per GO) | not rerun |

## 6. Boundary notes

- **B12 (`aspect.progressive`)** covers estar/ir/venir + gerundio and explicitly leaves "Llevar + gerundio, seguir + gerundio and andar + gerundio" to their own topics. Its "development, not the natural endpoint" statement is the same boundary that `aspect.elapsed` keeps with `endpoint` as an inference: elapsed duration does not entail culmination.
- **Habitual** (`aspect.habit`, soler + infinitive): a customary practice, not one occasion in time. **Continued** (`aspect.continue`, seguir + gerund and seguir sin + infinitive): a situation held before and persists at the reference point; absence can likewise persist. **Elapsed** (`aspect.elapsed`, llevar + duration + gerund / sin + infinitive): a measured interval up to a reference point. The three are distinct: none of the `elapsed` wording claims a continuation beyond the reference point or a repeated practice.

## 7. Unresolved notes for TL

- DPD soler §1 describes compound tenses as very rare and, among them, the present perfect as the most used; the GO learner wording "documented but uncommon" is a deliberate simplification and is used unchanged.
- The `aspect.elapsed` topic-level `operational_limit` still reads "Other models with tener need precise regional handling." It was not an authorized field and was left unchanged; no learner prose mentions it.
- The `aspect.continue` `meaning` claim cites `gerund` and `gerund-alt`; neither source describes the difference between the two verbs' temporal frames beyond what is stated in the claims.
- Nothing was found that contradicts the exact TL wording; no item has to be stopped.
