# GRAMMAR-REFERENCE-AUTHORING-B26 — REPORT

Batch: B26. Topic: `mood.directives`. Base: `a8d53dbf673287105eefee5829b00bc65250fb1e` (B25 accepted). Parent status: B26,
first submission.
Branch: `task/grammar-reference-authoring-b26`. Worktree: `ReaderHuider-grammar-reference-authoring-b26`.
Files: `experiments/grammar-reference-authoring-b26/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`mood.directives`) |
| Local claim IDs | 5 (`affirmative-command`, `negative-command`, `mitigated-request`, `nonimperative-directive`, `invitation-acceptance`) |
| Fixed cases | 20, `P26-C01`…`P26-C20`, exact strings and order |
| linked / negative | 15 / 5 |
| Sources | 4, **all read directly** |
| Entry usage | 341 words (limit 220–350) |

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| affirmative-command | 3 |
| negative-command | 3 |
| mitigated-request | 3 |
| nonimperative-directive | 3 |
| invitation-acceptance | 3 |

Each linked case carries exactly one claim ID; negative links carry none. No `ambiguous` case, no `readings` field.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P26-C01 | linked | affirmative-command | Pon las carpetas en el estante de arriba |
| P26-C02 | linked | affirmative-command | Cierren ustedes la puerta del almacén |
| P26-C03 | linked | affirmative-command | Llévate las llaves de repuesto |
| P26-C04 | linked | negative-command | No abras ese cajón |
| P26-C05 | linked | negative-command | No me devuelvas el libro todavía |
| P26-C06 | linked | negative-command | No salgan por la puerta de emergencia |
| P26-C07 | linked | mitigated-request | ¿Podrías acercarme el vaso de agua? |
| P26-C08 | linked | mitigated-request | Préstame el cargador un momento, por favor |
| P26-C09 | linked | mitigated-request | ¿Le importaría bajar un poco la música? |
| P26-C10 | linked | nonimperative-directive | Mañana me entregas las dos copias, sin falta |
| P26-C11 | linked | nonimperative-directive | Te quedarás aquí hasta que yo vuelva |
| P26-C12 | linked | nonimperative-directive | «No introducir alimentos» |
| P26-C13 | linked | invitation-acceptance | —Sí, pruébatela |
| P26-C14 | linked | invitation-acceptance | —Claro que no, siéntese |
| P26-C15 | linked | invitation-acceptance | —Por supuesto, úsenla |
| P26-C16 | negative | — | Cada tarde guardas las herramientas en el armario |
| P26-C17 | negative | — | Te pedí que recogieras las toallas |
| P26-C18 | negative | — | Ojalá termine pronto la reparación |
| P26-C19 | negative | — | ¿Dónde están los cuadernos de dibujo? |
| P26-C20 | negative | — | Ayer desconectaron la impresora |

C12 links the quoted sign text only. C13–C15 link the **response turn only**, including the permission cue (`Sí`, `Claro que
no`, `Por supuesto`) as contiguous text, not the preceding question. Each negative link contains only `start`, `end`, `text`.

**Short-span note:** `—Sí, pruébatela` is two words, below the three-word threshold the audit uses for automatic review. It
is kept deliberately: the GO requires the response turn including the affirmative cue, and the cue is what marks the
permission value. It was checked by hand against the prior corpora and sources, with zero collisions.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | Guarda el recibo en el sobre. | Put the receipt in the envelope. |
| contrast | No guardes el recibo en el sobre. | Do not put the receipt in the envelope. |

The distinction states both sentences address the same `tú` addressee about the same action; the first is an affirmative
imperative, the second a negative directive with no plus the present subjunctive; the difference is not merely adding no,
because polarity and verb form both change; neither establishes whether the receipt is inside or outside the envelope; and
the negative one does not imply it is currently out.

## 5. Pronoun and gender control

| Case | English | Spanish evidence | Verdict |
|---|---|---|---|
| P26-C09 | no gendered pronoun | `le` — no grammatical gender | neutral, no identity assigned |
| P26-C14 | no gendered pronoun | `le` — no grammatical gender | neutral, no identity assigned |
| all 20 | none | — | no gendered English pronoun anywhere |

Zero cases combine `le`/`les` with a gendered English pronoun. C09 and C14 both say in the explanation that Spanish `le`
carries no grammatical gender. C13–C15 keep the conversational roles intact without naming or gendering anyone. The
reference pair uses no pronoun. The Spanish auxiliary *he* does not occur in this batch's usage text.

## 6. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Form ≠ force | "The form of the verb does not tell you by itself how forceful the request is" |
| Limpia also indicative | "Limpia can also be a present indicative form in a statement" |
| Shared usted forms | "Directives addressed to usted or ustedes use forms shared with the present subjunctive" |
| Enclisis in affirmative | "are attached after the verb" |
| Negative standard pattern | "use the present subjunctive in the standard pattern" |
| Proclisis in negative | "The pronouns go before the verb" |
| Not merely no prefix | "not simply an affirmative imperative with no added" |
| Conditional question may literally ask | "in another setting the same question may literally seek information" |
| No automatic politeness | "neither a question nor por favor guarantees" |
| Not imperative forms | "These are not imperative verb forms, although the utterance gives an instruction" |
| Permission, not duty | "it need not oblige the person to take the leaflet" |
| No execution claim | "None of these forms establishes that the requested action was carried out" |

No regional, frequency or register comparison appears in the learner prose. No internal canonical identifiers or audit
prose in any learner field.

## 7. Tests actually run

### 7a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 7b. Independent local source-map integrity check — reported separately

| Invariant | Actual result |
|---|---|
| Unique topic / claim IDs | 1 topic, 5 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **5/5 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **4/4** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **4 — all `direct`, no `index` records** |

All four records were fetched (HTTP 200) and the cited passages located and read: the three NGLE sections in the retrieved
text, and the PCIC §9.3 and §9.4.1 rows read directly from the inventory. Both PCIC rows are cited as curricular evidence,
not frequency or difficulty measurement.

### 7c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 20 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 474 prior records inside `usage` | **0** |
| 1 — full record | 22 core records vs 474 prior | **0 clashes** |
| 2 — sentence/turn | case components inside `usage` | **0** |
| 2 — sentence/turn | new units vs 600-unit prior corpus (records + components + 370 prior spans) | **0** |
| 3 — annotated span | 20 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **1, manually verified** (`—Sí, pruébatela`, GO-required cue) |
| Learner illustrations | 8 TL illustrations present verbatim; = prior record / prior span / source | **8 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 1,063 source units across four pages, leading-word deletion + containment + ratio ≥0.85 | **0** |
| Structure | IDs, strings, order, 15 linked / 5 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives or `+`/`\|` strings | **PASS** |
| Learner fields | canonical IDs in `uncertainty` | **0** |

Corpus totals actually used: **474** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B25 407) and **372** prior annotated spans (370 unique). These match the
GO's expected 474 records and 372 spans.

## 8. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-42-3` | NGLE §42.3 | §42.3a, c, e, g, h, t, u |
| `ngle-42-2` | NGLE §42.2 | §42.2j, k, l, m, n |
| `ngle-42-5` | NGLE §42.5 | §42.5n, ñ, o, p |
| `pcic-b1` | PCIC B1–B2 §9.3 and §9.4.1 | imperative values; generalising sign infinitive |

Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields.

Two scope guards worth naming. The sign infinitive in C12 is supported by §42.3u and PCIC §9.4.1, **not** by the `a +
infinitive` construction of §42.5p, which is a different directive pattern and is not used as evidence. And the disputed
boundary of the imperative paradigm (§42.3a/d) is recorded as disputed; this batch does not settle it.

## 9. Boundaries observed

Initial `que` + subjunctive wishes and reported requests (C17, C18) belong to `mood.desire`. Habitual indicative (C16),
information question (C19) and past assertion (C20) are grammatical neighbours that could be directive in other discourse.
No full conjugation paradigm, no dialect/register frequency, no universal politeness scale, and no claim that nonstandard
forms do not occur.

## 10. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the four fetched pages only, so 1,063 units is a floor.
- The five claim labels are teaching contrasts, not an exhaustive or mutually exclusive classification, and no global
  classifier precedence is claimed.
- The pronoun check is pattern-based over a defined trigger list; it covers every case here but is not a general Spanish
  gender analyser.
