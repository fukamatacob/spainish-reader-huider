# GRAMMAR-REFERENCE-AUTHORING-B25 — REPORT

Batch: B25. Topic: `mood.assertion`. Base: `d38a8e958f4dbe2ff635e8fa9a7b7d33c07e7ca3` (B24 accepted). Parent status: B25,
first submission.
Branch: `task/grammar-reference-authoring-b25`. Worktree: `ReaderHuider-grammar-reference-authoring-b25`.
Files: `experiments/grammar-reference-authoring-b25/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`mood.assertion`) |
| Local claim IDs | 3 (`assertion`, `rejected-assertion`, `negative-belief`) |
| Fixed cases | 17, `P25-C01`…`P25-C17`, exact strings and order |
| linked / negative | 13 / 4 |
| Sources | 3, **all read directly** |
| Entry usage | 331 words (limit 220–350) |

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| assertion | 5 |
| rejected-assertion | 4 |
| negative-belief | 4 |

Every linked case carries exactly one claim ID; negative links carry none. No `ambiguous` case, no `readings` field.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P25-C01 | linked | assertion | La portavoz afirmó que los fondos eran suficientes |
| P25-C02 | linked | assertion | Creo que la llave está en el cajón de arriba |
| P25-C03 | linked | assertion | Es evidente que falta una pieza del motor |
| P25-C04 | linked | assertion | El encargado aseguró que no había humedad en el sótano |
| P25-C05 | linked | rejected-assertion | No dije que el informe estuviera terminado |
| P25-C06 | linked | rejected-assertion | La testigo negó que hubiera visto el camión aquella noche |
| P25-C07 | linked | rejected-assertion | No he afirmado que el ascensor sea seguro |
| P25-C08 | linked | rejected-assertion | Nadie ha dicho que la entrada sea gratuita |
| P25-C09 | linked | negative-belief | No creo que el puente resista otra inundación |
| P25-C10 | linked | negative-belief | No pensamos que esa medida reduzca el consumo |
| P25-C11 | linked | negative-belief | No me parece que el segundo plano sea más nítido |
| P25-C12 | linked | negative-belief | Ella no se cree que ya hemos pagado la multa |
| P25-C13 | linked | assertion | No dudo de que el reloj funciona |
| P25-C14 | negative | — | Me alegra que hayan abierto el gimnasio |
| P25-C15 | negative | — | La enfermera le pidió que esperara fuera |
| P25-C16 | negative | — | Tal vez encuentren otro proveedor |
| P25-C17 | negative | — | El electricista no vino el lunes |

C04 keeps the subordinate negation inside an indicative complement, so it illustrates a reported claim rather than a
rejected assertion. C13 is an affirmative certainty stance expressed through negated doubt. Each negative link contains
only `start`, `end`, `text`; all four negatives are grammatical neighbouring constructions.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | El inspector dijo que el contador estaba averiado. | The inspector said the meter was faulty. |
| contrast | El inspector no dijo que el contador estuviera averiado. | The inspector did not say the meter was faulty. |

The distinction says the second adds main-clause negation **and** changes the subordinate mood, that the two changes go
together (no precedes the reporting verb, and the complement is presented as an attribution being rejected), that this is
therefore **not** a minimal mood-only pair, that neither sentence establishes the meter's actual condition, and that the
second does not assert it worked.

## 5. Pronoun and gender control (B25 acceptance criterion)

Every English gendered pronoun was checked against Spanish referent evidence.

| Case | English pronoun | Spanish evidence | Verdict |
|---|---|---|---|
| P25-C06 | she | `La testigo` — feminine noun with feminine article | OK |
| P25-C12 | She | `Ella` — explicit feminine pronoun subject | OK |
| all others | none | — | no gendered English pronoun |

- `le` / `les` never generated an English gendered pronoun: zero cases combine them with a gendered English form.
- C15 (`La enfermera le pidió que esperara fuera`) renders `le` as "the person", and its explanation states that `le` marks
  an indirect object **without grammatical gender**, that no gender is assigned, and that the identity of that person is not
  identified.
- C16 has no specified subject; "they" is used with no gender implication.
- The reference pair uses "the inspector", with no pronoun.
- Spanish *he* in the usage sample (*No he dicho*) is the auxiliary "I have", not an English pronoun; the check excludes it
  explicitly rather than silently.

This is the criterion that failed in B24 (C07/C14 used "him"); the mechanical check now runs on every case, the pair and
all entry fields.

## 6. Required qualifications → actual learner text

Each fragment is a literal substring of the final `usage`, verified programmatically.

| Requirement (GO) | Exact fragment |
|---|---|
| Indicative baseline | "the subordinate clause normally uses the indicative" |
| Report without endorsement | "A report can present another person's claim without endorsing it" |
| Belief not proof | "The indicative does not prove that the belief is correct" |
| Position of negation matters | "Notice where the negation occurs" |
| Negating the reporting verb is different | "Negating the reporting verb itself is different" |
| Meaning of the example | "No he dicho que falte dinero en la caja means I have not said that money is missing from the till" |
| Subjunctive usual in rejection | "The subjunctive is usual in this pattern of rejecting an attributed statement" |
| No entailment of not-p | "It does not establish that no money is missing" |
| Explicit denial is different | "An explicit denial of the missing money would make a different claim" |
| Sino scoped to communication | "In communication cases, a correction introduced by sino can show what was actually said" |
| Negation induces | "negation often induces the subjunctive" |
| Inference, not entailment | "not believing a proposition does not necessarily mean believing its opposite" |
| Indicative alternatives | "Indicative alternatives exist, for example when someone rejects a belief that the speaker presents as true" |
| Differing perspectives | "The perspective of the person who believes something and that of the person reporting the belief can differ" |
| No automatic rule | "Negation is not an automatic subjunctive rule" |
| Knowledge pair is a neighbour | "This pair is a neighbouring knowledge comparison, not a fourth claim" |
| Negated doubt as certainty | "Negated doubt can also express certainty" |
| Reporting verb changes meaning | "an affirmative reporting verb can change meaning" |
| Instruction, not report | "conveys an instruction, not a report that we check the orders" |
| Other subjunctive uses | "Other subjunctive constructions express reactions or wishes" |
| Read together | "Read the governing predicate, the position of negation and the context together" |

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
| Unique topic / claim IDs | 1 topic, 3 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **3/3 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **3/3** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **3 — all `direct`, no `index` records needed** |

All three pages were fetched (HTTP 200) and the cited lettered passages located and read in the retrieved text. Unlike B24,
the §25.4 URL provided in this GO is the correct slug and returned full content (5,324 words); it is marked `direct`.

### 7c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 17 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 455 prior records inside `usage` | **0** |
| 1 — full record | 19 core records vs 455 prior | **0 clashes** |
| 2 — sentence/clause | 18 case components inside `usage` | **0** |
| 2 — sentence/clause | new units vs 578-unit prior corpus (records + components + 353 prior spans) | **0** |
| 3 — annotated span | 17 substantive spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words requiring manual review | **0** |
| Learner illustrations | 6 TL illustrations present verbatim; = prior record / prior span / source | **6 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 229 source units across the three pages, leading-word deletion + containment + ratio ≥0.85 | **0** |
| Structure | IDs, strings, order, 13 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives or `+`/`\|` strings | **PASS** |
| Learner fields | canonical IDs in `uncertainty`; comparison terms in `usage` | **0 / 0** |

Corpus totals actually used: **455** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B24 388) and **355** prior annotated spans (353 unique). These match the
GO's expected 455 records and 355 spans.

## 8. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-25-3` | NGLE §25.3 | §25.3a, c, d, h, j, m, r |
| `ngle-25-7` | NGLE §25.7 | §25.7a, b, c, f, g, i, k, n, o |
| `ngle-25-4` | NGLE §25.4 | §25.4d, e, f, g |

Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields.

## 9. Boundaries observed

Factive reaction (C14), request complement (C15), independent modal adverb (C16) and simple matrix negation with no
subordinate (C17) are grammatical neighbouring topics. The `no sabía` pair in the usage is a knowledge/perception
comparison, not a fourth claim. No full scope-negation taxonomy, no frequency/dialect/register comparisons, and no equation
of indicative with truth or subjunctive with falsity.

## 10. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the three fetched pages only, so 229 source units is a floor,
  not a complete inventory of every quoted example.
- The pronoun check is pattern-based over a defined trigger list plus explicit pronouns; it covers every case in this batch
  but is not a general Spanish gender analyser, and a referent expressed only through unlisted agreement morphology could
  escape it.
- No frequency, regional or register comparison is made.
