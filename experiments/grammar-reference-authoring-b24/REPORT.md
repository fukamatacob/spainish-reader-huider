# GRAMMAR-REFERENCE-AUTHORING-B24 — REPORT

Batch: B24. Topic: `mood.desire`. Base: `c034e1157e5f6dac568bd869f158dff22bbf5747` (B23/FIX-01 accepted). Parent status:
B24, first submission.
Branch: `task/grammar-reference-authoring-b24`. Worktree: `ReaderHuider-grammar-reference-authoring-b24`.
Files: `experiments/grammar-reference-authoring-b24/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`mood.desire`) |
| Local claim IDs | 3 (`desire`, `directive-complement`, `pseudo-independence`) |
| Fixed cases | 18, `P24-C01`…`P24-C18`, exact strings and order |
| linked / negative | 12 / 6 |
| Sources | 6 records — 4 read directly, 2 index-only |
| Entry usage | 346 words (limit 220–350) |

Scope is the finite subordinate subjunctive under wish, preference, intention and influence predicates, plus independent
initial-que utterances expressing a wish or directive. The infinitive alternatives are neighbouring constructions shown for
discrimination, not a fourth target claim; the direct-command mood belongs to `mood.directives`.

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| desire | 4 |
| directive-complement | 4 |
| pseudo-independence | 4 |

Every linked case carries exactly one claim ID; negative links carry none. No case is `ambiguous`, so no `readings` field is
present. The case-level readings are construction-level, not an ambiguity between the three local claims.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P24-C01 | linked | desire | Quiero que los niños elijan el postre |
| P24-C02 | linked | desire | Deseábamos que la mudanza terminara antes de agosto |
| P24-C03 | linked | desire | Prefiero que me entreguen el paquete en recepción |
| P24-C04 | linked | desire | Espero que el ruido cese pronto |
| P24-C05 | linked | directive-complement | La supervisora pidió que cerráramos las ventanas |
| P24-C06 | linked | directive-complement | Te aconsejo que guardes una copia del recibo |
| P24-C07 | linked | directive-complement | El médico le prohibió que levantara cajas pesadas |
| P24-C08 | linked | directive-complement | Les permitieron que utilizaran el patio después de clase |
| P24-C09 | linked | pseudo-independence | ¡Que disfrutes de la excursión! |
| P24-C10 | linked | pseudo-independence | ¡Que nadie toque los cables! |
| P24-C11 | linked | pseudo-independence | ¡Que el viento amaine antes de la salida! |
| P24-C12 | linked | pseudo-independence | ¡Que retiren esas cajas del pasillo! |
| P24-C13 | negative | — | Quiero organizar las fotos por fecha |
| P24-C14 | negative | — | Le permitieron entrar por la puerta lateral |
| P24-C15 | negative | — | Me alegra que hayas aprobado el examen práctico |
| P24-C16 | negative | — | La directora anunció que el taller abriría en enero |
| P24-C17 | negative | — | Apaga la lámpara del escritorio |
| P24-C18 | negative | — | Ojalá mejore el tiempo para la regata |

Each negative link contains only `start`, `end`, `text`. All negatives are grammatical neighbouring constructions: same-subject
desire infinitive, object-controlled influence infinitive, factive reaction, indicative report with a conditional, a direct
imperative without que, and an ojalá wish outside the initial-que scope.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | La encargada dice que cierran la verja a las ocho. | The manager says they close the gate at eight. |
| contrast | La encargada dice que cierren la verja a las ocho. | The manager says they should close the gate at eight. |

The distinction states that both share the governing verb, the subordinate predicate and the time; that the indicative
reports a schedule or practice while the subjunctive conveys an instruction; that the natural reading of the second is
"tells them to close the gate at eight" without any claim that the recipients of the instruction are necessarily the people
who close it; that this is not a general rule for every decir construction; and that neither sentence establishes the gate
is actually closed. The servers are referred to as "they", and no gender is assigned in English.

## 5. Required qualifications → actual learner text

Each fragment is a literal substring of the final `usage`, verified programmatically.

| Requirement (GO) | Exact fragment |
|---|---|
| Wish reading, no fulfillment claim | "The sentence does not announce that she has obtained it" |
| Same-subject infinitive | "infinitive is usual when the same person is understood as the subject of both verbs" |
| Infinitive subject from governing expression | "Its understood subject comes from the governing expression" |
| Distinct subject → finite clause | "finite que clause with the subjunctive is common" |
| Not an absolute rule | "not a rule that every change of subject requires such a clause" |
| Request reported, not compliance | "reports a request, not that we complied" |
| Imperfect subjunctive with past governor | "The imperfect subjunctive fits the past governing verb" |
| Infinitive with a different subject | "infinitive with a different understood subject" |
| Object, not subject, supplies referent | "referred to by les, not necessarily by the subject" |
| Standalone wish | "expresses a wish" |
| Standalone directive | "directive in a suitable context" |
| No prior command needed | "No explicit governing verb or previous command is required" |
| Context decides | "Context helps decide among wish, request and order" |
| Not every initial-que utterance | "not every que-initial utterance is a wish or command" |
| Indicative reports and echoes exist | "indicative reports and echoes exist" |
| Not mood from que alone | "Do not identify mood from que alone" |
| Decir contrast | "Some predicates change interpretation with the mood, including decir" |
| Factive contrast | "Siento que no puedas acompañarnos expresses a reaction" |
| Infinitive outside scope | "outside the finite-clause and standalone readings compared here" |
| No futurity/uncertainty/unrealized claim | "does not by itself mean that the outcome is uncertain, future or unfulfilled" |
| No execution claim | "does not certify that anyone acted" |

No regional, frequency or register comparison appears in the learner prose. The learner `uncertainty` field contains no
internal canonical identifiers or coverage bookkeeping.

## 6. Tests actually run

Parsed the final JSON. Normalization is NFC, casefold, whitespace collapse and final-punctuation removal. Components split
at sentence, em-dash and semicolon boundaries with inverted marks stripped.

### 6a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 6b. Independent local source-map integrity check (`validate_catalog` invariants 79–93) — reported separately

Run over the actual `source-map.json` and `batch.json`; the frozen validator was not imported or modified.

| Invariant | Actual result |
|---|---|
| Unique topic IDs | 1 topic, no duplicates |
| Unique claim IDs per topic | 3, no duplicates |
| Dangling `claim.sources` refs | **0 unresolved** |
| Supported claims: nonempty refs, all `access == "direct"` | **3/3 resolvable** |
| Claim statuses valid | PASS |
| Every cited source has url/section/supports/limit, https URL, valid access, date | **6/6 complete** |
| Entry `claim_ids` equal the ledger's non-unverified claim set | PASS |
| Links match entry topic and cite only source-backed claims | PASS |
| Actual source count | **6** (4 `direct`, 2 `index`) |

The two `index` records (`ngle-25-4`, `pcic-c1`) back no claim and exist to document what was and was not retrieved; no
supported claim points at them.

### 6c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 18 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 435 prior records inside `usage` | **0** |
| 1 — full record | 20 core records vs 435 prior | **0 clashes** |
| 2 — sentence/clause | 18 case components inside `usage` | **0** |
| 2 — sentence/clause | new units vs 558-unit prior corpus (records + components + 335 prior annotated spans) | **0** |
| 3 — annotated span | 18 substantive spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words requiring manual review | **0** |
| Learner illustrations | 7 TL illustrations present verbatim; = prior record / prior span / source | **7 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 1,064 source units across all five consulted pages, leading-word deletion + containment + ratio ≥0.85 | **0** |
| Structure | IDs, strings, order, 12 linked / 6 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives or `+`/`\|` strings | **PASS** |
| Learner fields | canonical IDs in `uncertainty`; comparison terms in `usage` | **0 / 0** |

Corpus totals actually used: **435** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B23 368) and **337** prior annotated spans (335 unique). These match the
GO's expected 435 records and 337 spans.

## 7. Source ledger (generated from source-map.json)

| source id | page | access | cited passages |
|---|---|---|---|
| `ngle-25-3` | NGLE §25.3 | direct | §25.3k, l, m, n, z |
| `ngle-26-8` | NGLE §26.8 | direct | §26.8a, c, d |
| `ngle-43-2` | NGLE §43.2 | direct | §43.2g, h |
| `ngle-42-4` | NGLE §42.4 | direct | §42.4p, q |
| `ngle-25-4` | NGLE §25.4 | index | cross-reference from §42.4q only |
| `pcic-c1` | PCIC C1 §9.2.1 | index | catalog locator for traceability |

The four direct pages were fetched from the ASALE mirror (HTTP 200) and the cited lettered passages located and read in the
retrieved text. Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields.

**Recorded gap:** §42.4q cross-references §25.4d for the decir mood alternation, and every URL variant tried for §25.4
returned only the site shell (797 words, no section body). §25.4d was therefore **not** read directly. The decir contrast in
this batch rests on the §42.4q formulation, which was read, and the `ngle-25-4` record is marked `index`, backs no claim, and
says so. No claim access was falsely upgraded.

Person/speech-act claims are scoped as construction-level, not universal: the batch does not assert that influence verbs take
finite and infinitive complements interchangeably, and no claim asserts that a change of subject always requires a finite
clause.

## 8. Boundaries observed

Direct commands without que (C17) and the ojalá wish (C18) are grammatical neighbouring constructions, outside the three
readings. The factive reaction (C15) and the indicative report with a conditional (C16) show the contrast with other
subjunctive uses. The infinitive constructions (C13, C14) are discriminations, not a fourth claim.

## 9. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the five fetched pages only, and the PCIC C1 inventory row was
  not isolated and verified, so it is an index locator only.
- §25.4d could not be retrieved; the decir alternation is supported from §42.4q, which was read, and is limited to that
  formulation.
- No frequency, regional or register comparison is made, and the mood is not presented as a marker of futurity, uncertainty
  or unrealized outcome.
