# GRAMMAR-REFERENCE-AUTHORING-B23 — REPORT

Batch: B23. Topic: `tense.future-time`. Base: `0df353ddcab4540a25b5c67cfab34cfe1f50035a` (B23 FIX-01). Parent batch status:
**B23 CHANGES REQUESTED** — the first submission at `0df353ddcab4540a25b5c67cfab34cfe1f50035a` is not accepted yet. Accepted
total remains 37/139; launch 37/60 (61.7%).
Branch: `task/grammar-reference-authoring-b23`. Worktree: `ReaderHuider-grammar-reference-authoring-b23`.
Files: `experiments/grammar-reference-authoring-b23/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 0. FIX-01 — what the review found and what changed

The blocker was structural, not grammatical: claim `futurate-present` cited source id `ngle-23-6`, which was absent from
`source-map.sources`. The earlier `validate_submission` overlay PASS did not cover that invariant; `validate_catalog` lines
79–93 do, and the previous run never exercised them.

| Review item | Action taken |
|---|---|
| 1 — dangling `ngle-23-6` | Fetched §23.6 from the supplied URL (HTTP 200), read §23.6n, and added the `ngle-23-6` source record with the TL-approved paraphrase and limit. `access` is **direct** because the page was actually retrieved and read this run. |
| 2 — learner-text fixes | Usage: the previous completion/guarantee sentence was replaced by "It does not tell us whether the painting is already complete, or guarantee that it will be."; the previous certainty-ranking sentence was replaced by "No form alone guarantees the outcome". `uncertainty`: removed all internal canonical IDs and coverage bookkeeping. C02/C04/C05/C11/C17 rewritten per review. Ledger: person/speech-act tendencies scoped as contextual, register and frequency comparisons removed, §23.16r cited for the compound-conjecture reading. |
| 3 — map integrity check | Added and ran an independent local check over the actual source map, mirroring the validate_catalog invariants. Result below. The frozen validator was not modified. |
| 4 — reruns and report | All checks below rerun on the final JSON; this report's parent status is corrected. |

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`tense.future-time`) |
| Local claim IDs | 4 (`simple-future`, `planned-prospective`, `future-perfect-time`, `futurate-present`) |
| Fixed cases | 17, `P23-C01`…`P23-C17`, exact strings and order |
| linked / negative | 12 / 5 |
| Sources | **5** (`ngle-23-14`, `ngle-28-8`, `ngle-23-16`, `gtg-futuro-compuesto`, `ngle-23-6`) |
| Entry usage | 345 words (limit 220–350) |

This is a comparative temporal article over four constructions, not four new independent semantic capabilities. No
additional articles were added and coverage is not double-counted.

## 2. Canonical mapping (kept in source-map claims and in this report only)

| local claim ID | canonical | note |
|---|---|---|
| `simple-future` | `tense.future-time.simple-future` | its own canonical, not remapped |
| `planned-prospective` | `aspect.prospective.prospective` | shared with the prospective aspect article |
| `future-perfect-time` | `tense.anterior.future-anterior` | shared with the anterior future article |
| `futurate-present` | `tense.future-time.futurate-present` | already reached by B21's `scheduled` reading |

In FIX-01 these identifiers were removed from the learner `uncertainty` field; they remain only in each claim's prose in
`source-map.json` and in this report.

## 3. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| simple-future | 3 |
| planned-prospective | 3 |
| future-perfect-time | 3 |
| futurate-present | 3 |

Every linked case carries exactly one claim ID; negative links carry none. No case is `ambiguous`, so no `readings` field is
present.

## 4. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P23-C01 | linked | simple-future | En agosto publicarán el catálogo |
| P23-C02 | linked | simple-future | Te enviaré una copia cuando termine |
| P23-C03 | linked | simple-future | El próximo invierno la demanda de leña aumentará |
| P23-C04 | linked | planned-prospective | voy a reparar la mesa |
| P23-C05 | linked | planned-prospective | el estante va a ceder |
| P23-C06 | linked | planned-prospective | El año que viene vamos a instalar paneles solares |
| P23-C07 | linked | future-perfect-time | Para el jueves habremos embalado todos los cuadros |
| P23-C08 | linked | future-perfect-time | Cuando llegue la inspectora, ya habrán limpiado las máquinas |
| P23-C09 | linked | future-perfect-time | A finales de junio habré leído los cuatro tomos |
| P23-C10 | linked | futurate-present | Según el horario, mañana el ferry sale a las siete |
| P23-C11 | linked | futurate-present | El sábado que viene cenamos con los nuevos vecinos |
| P23-C12 | linked | futurate-present | Dentro de dos semanas empieza el curso de cerámica |
| P23-C13 | negative | — | estará en la ducha |
| P23-C14 | negative | — | las habré dejado en el coche |
| P23-C15 | negative | — | Cada lunes voy al taller a recoger los encargos |
| P23-C16 | negative | — | entregarían los planos el martes siguiente |
| P23-C17 | negative | — | Cuando vuelvas, avísame |

Each negative link contains only `start`, `end`, `text`. All negatives are grammatical; they are excluded because they fall
outside the four temporal readings (present conjecture, conjecture about an earlier event, actual directed motion with
purpose, conditional future from a past viewpoint, prospective subjunctive plus imperative).

## 5. Reference pair

| | Spanish | English |
|---|---|---|
| example | Cuando empiece el concierto, el técnico apagará las luces del vestíbulo. | When the concert starts, the technician will turn off the lobby lights. |
| contrast | Cuando empiece el concierto, el técnico ya habrá apagado las luces del vestíbulo. | When the concert starts, the technician will already have turned off the lobby lights. |

The distinction states that both share the same future anchor, that the simple future places the event at or on the onset
(possibly immediately after), and that the compound places it before that point with `ya` reinforcing the anteriority. It
explicitly says the difference is not carried by verb form alone and that neither sentence establishes the switching off
happened.

## 6. Required qualifications → actual learner text

Each fragment is a literal substring of the final `usage`, verified programmatically. The text is the TL draft plus only
the source-supported clarifications the GO asked for.

| Requirement (GO) | Exact fragment |
|---|---|
| Article compares four constructions but others exist | "other ways of expressing future time also exist" |
| Simple future as one conjugated form | "The simple future is a single conjugated verb" |
| Predictions not guaranteed to happen | "These uses do not establish that the event will actually happen" |
| Historical reference shift | "In historical narration a shifted reference point can also affect the interpretation of a future form" |
| Intention reading | "expresses an intention" |
| Prediction from circumstances | "expresses a prediction based on present circumstances" |
| No subject intention requirement | "No one needs to intend the event" |
| Not limited to immediate future | "The construction is not limited to the immediate future" |
| Simple future also covers plans | "the simple future can also describe plans" |
| Motion versus auxiliary | "ir instead describes movement to a place for a purpose" |
| Future perfect: anterior to a future point | "presents the painting as completed by a future reference point" |
| Not guaranteed already complete or that it will be | "It does not tell us whether the painting is already complete, or guarantee that it will be" |
| Reference point established by later event or time expression | "A later event or a time expression can establish that reference point" |
| Prospective present needs an anchor | "A schedule or other contextual cues usually supply the anchor" |
| Anchor need not be an explicit adverb | "an explicit time expression is not always required" |
| Form stays present | "the form itself remains present" |
| Present conjecture is different | "the speaker is making a guess about the present" |
| Compound conjecture is different | "The future perfect can also express a guess about an earlier situation" |
| Conjectural versus temporal | "Those conjectural readings differ from the temporal ones" |
| No form alone guarantees the outcome | "No form alone guarantees the outcome" |
| Read context before choosing | "compare the time expressions, the construction and the surrounding discourse" |

No regional, frequency or register comparison appears in the learner prose (checked: zero occurrences of
`American`, `European`, `dialect`, `frequency`, `more common`, `less common`, `register`). The learner `uncertainty` field
contains no canonical claim identifiers and no coverage bookkeeping.

## 7. Tests actually run

Parsed the final JSON. Normalization is NFC, casefold, whitespace collapse and final-punctuation removal. Components split
at sentence, em-dash, and semicolon boundaries with inverted marks stripped.

### 7a. Submission overlay (frozen `validate_submission`) — separate from ledger integrity

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 7b. Independent local source-map integrity check (validate_catalog invariants 79–93) — separate from overlay

Run over the actual `source-map.json` and `batch.json`; the frozen validator was not imported or modified.

| Invariant | Result |
|---|---|
| Unique topic IDs | **1 topic, no duplicates** |
| Unique claim IDs per topic | **4, no duplicates** |
| Every `claim.sources` ref exists in `sources` | **0 dangling** |
| Supported claims have nonempty refs, all `access == "direct"` | **4/4 resolvable** |
| Claim statuses valid (`supported`/`inference`/`unverified`) | **PASS** |
| Every cited source has `url`, `section`, `supports`, `limit`, https URL, valid access, access date | **5/5 complete** |
| Entry `claim_ids` equal the ledger's non-unverified claim set | **PASS** |
| Links match entry topic and cite only source-backed claims | **PASS** |
| Actual source count | **5** |
| Claim source refs resolvable | **4/4** |

### 7c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 17 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 416 prior records inside `usage` | **0** |
| 1 — full record | 19 core records vs 416 prior | **0 clashes** |
| 2 — sentence/clause | 21 case components inside `usage` | **0** |
| 2 — sentence/clause | new units vs 526-unit prior component corpus (records + components + 318 prior annotated spans) | **0** |
| 3 — annotated span | 17 substantive spans inside `usage` | **0** |
| 3 — annotated span | spans equal to prior record / prior annotated span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words requiring manual review | **0** |
| Learner illustrations | 7 TL illustrations present verbatim in usage; matches to prior record / prior span / source | **7 present; 0 / 0 / 0** |
| Near-verbatim | substantive units (usage, cases, spans, illustrations, example, contrast, explanations) vs 407 source units across all five consulted pages, leading-word deletion (1–3) + containment + token ratio ≥0.85 | **0** |
| Structure | IDs, Spanish strings, order, 12 linked / 5 negative, spans, negative allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives or `+`/`\|` strings | **PASS** |
| Learner register | canonical IDs in `uncertainty`; comparison terms in `usage` | **0 / 0** |

Corpus totals actually used: **416** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B22 349) and **320** prior annotated spans (318 unique). These match the
GO's expected 416 records and 320 spans.

## 8. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-23-14` | NGLE §23.14 | §23.14a, d, e, h, k, r, s |
| `ngle-28-8` | NGLE §28.8 | §28.8a, c, d, e, f, i, j, n |
| `ngle-23-16` | NGLE §23.16 | §23.16ñ, o, p, q, r, u |
| `gtg-futuro-compuesto` | GTG «futuro compuesto de indicativo» | temporal definition + complementaria information |
| `ngle-23-6` | NGLE §23.6 | §23.6n |

All five fetched from the ASALE mirror this run or verified again in it (HTTP 200) and read; the cited lettered passages
were located in the retrieved text. Supports are paraphrased; no source sentence is reproduced in the ledger or learner
fields.

Person/speech-act tendencies are scoped as contextual in the ledger: second- and first-person futures *can* carry
requests or promises in appropriate contexts, and the section does not make this a universal rule. Register and frequency
remarks are not part of any claim.

## 9. Boundaries observed

Other modal, speech-act and retrospective uses are treated as boundaries only: present conjecture (C13), compound
conjecture (C14), actual directed motion with purpose (C15), conditional from a past viewpoint (C16), prospective
subjunctive plus imperative (C17). The theoretical tense/aspect dispute is not settled.

## 10. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers italicised runs on the five fetched pages only.
- No frequency, regional or register comparison is made, and no form is ranked for certainty.
- The future perfect is described as anterior to a future point, including "by that point"; no claim is made that the
  event has not occurred earlier than that point in every context, and no real-world completion is guaranteed.
- The earlier submission's `validate_submission` PASS was real but narrower than the contract: it did not exercise the
  source-pointer invariants. The new local map integrity check runs on every B23+ handoff; it is a batch-side script, not a
  change to the frozen validator, and it does not prove exhaustive correctness beyond the checks listed in 7b.
