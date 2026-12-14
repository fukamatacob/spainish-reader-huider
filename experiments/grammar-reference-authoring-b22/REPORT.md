# GRAMMAR-REFERENCE-AUTHORING-B22 — REPORT

Batch: B22. Topic: `mood.fact-evaluation`. Base: `3903332bbe93256e8c5ea423dba2c3787ff57186` (B21 accepted).
Branch: `task/grammar-reference-authoring-b22`. Worktree: `ReaderHuider-grammar-reference-authoring-b22`.
Files: `experiments/grammar-reference-authoring-b22/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema change, no edits to earlier content.

All numbers below are generated from the final `batch.json` / `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`mood.fact-evaluation`) |
| Claim IDs | 2 (`emotive-factive`, `valuation-of-event`) |
| Fixed cases | 16, `P22-C01`…`P22-C16`, exact strings and order |
| linked / negative | 10 / 6 |
| Sources | 3 |
| Entry usage | 347 words |

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| emotive-factive | 5 |
| valuation-of-event | 5 |

Every linked case carries one claim ID (10 of 10); negative links carry none. No case is `ambiguous`, so no `readings` field
is present.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P22-C01 | linked | emotive-factive | Me alegra que hayas recuperado la maleta |
| P22-C02 | linked | emotive-factive | A Julia le molestó que el vecino dejara la puerta abierta |
| P22-C03 | linked | emotive-factive | Nos alegramos de que el equipo haya encontrado los documentos |
| P22-C04 | linked | emotive-factive | No lamento que cancelaran aquella reunión |
| P22-C05 | linked | emotive-factive | ¿Te sorprende que la impresora funcione sin cable? |
| P22-C06 | linked | valuation-of-event | Es una pena que hayan cerrado el mercado del barrio |
| P22-C07 | linked | valuation-of-event | Fue un acierto que el museo ampliara el horario |
| P22-C08 | linked | valuation-of-event | Es injusto que los suplentes cobren menos por el mismo trabajo |
| P22-C09 | linked | valuation-of-event | Me parece estupendo que la biblioteca abra también los domingos |
| P22-C10 | linked | valuation-of-event | Resultó extraño que nadie reconociera la melodía |
| P22-C11 | negative | — | Sería una lástima que talaran esos árboles |
| P22-C12 | negative | — | Me preocupa que el techo se derrumbe |
| P22-C13 | negative | — | Espero que el autobús llegue |
| P22-C14 | negative | — | Es necesario que entregues |
| P22-C15 | negative | — | confirmó que habían reparado la caldera |
| P22-C16 | negative | — | Dudo que el paquete esté |

Each negative link contains only `start`, `end`, `text`. C11–C16 are topic-relative, grammatical uses excluded because the
event is not taken as given (future evaluation, prospective concern, wish, necessity, assertion, doubt), not because of the
predicate label alone.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | Me alegra que hayan restaurado el mural. | I am glad they have restored the mural. |
| contrast | La directora confirmó que han restaurado el mural. | The director confirmed that they have restored the mural. |

Same subordinate event; subjunctive reaction vs indicative report, with necessarily different governing predicates. Neither
mood proves or denies the restoration.

## 5. Essential qualifications → actual text

Each fragment is a literal substring of the final `usage` (checked programmatically).

| Requirement | Exact fragment | Kind |
|---|---|---|
| Subjunctive ≠ doubt | "The subjunctive is not always a sign of doubt" | quote |
| Given situation | "the situation is treated as given, not independently established by the grammar" | quote |
| Negation preserves basis | "Negating the reaction need not negate the situation" | quote |
| Contextual permission reading | "could sound like permission for future use" | quote |
| Questions keep basis | "Questions about the reaction can also leave its basis in place" | quote |
| Construction contrast | "alegrarse takes a complement introduced by de que" | quote |
| Indicative documented | "Indicative alternatives are also documented with some emotional predicates" | quote |
| No regional ranking | "more often in American than in European Spanish" | quote |
| Not absolute | "not an absolute prohibition" | quote |
| Evaluation | "evaluates the price rather than expressing doubt" | quote |
| Temporal scope of judgement | "The judgment can concern a present, past or anticipated situation" | quote |
| Not all evaluative factive | "not every evaluative predicate treats the event as given" | quote |
| Hypothetical evaluation | "does not establish that such a train exists" | quote |
| Wish contrast | "expresses a wish, not a fact about a refund" | quote |
| Fear/necessity contrast | "Fear and necessity can likewise concern events that have not occurred" | quote |
| Tense vs factivity | "The tense of a subjunctive clause and its factual interpretation are separate questions" | quote |

## 6. Tests actually run

Parsed final JSON; normalization is NFC, casefold, whitespace collapse and final-punctuation removal. Components split at
sentence and turn boundaries with inverted marks stripped.

| Level | Test | Result |
|---|---|---|
| 1 — full record | 16 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 398 prior records inside `usage` | **0** |
| 1 — full record | 18 core records vs 398 prior | **0 clashes** |
| 2 — sentence/turn | 16 case components inside `usage` | **0** |
| 2 — sentence/turn | new units vs 423-unit prior component corpus | **0** |
| 3 — annotated span | 16 substantive spans inside `usage` | **0** |
| 3 — annotated span | spans equal to prior record / component | **0 / 0** |
| 3 — annotated span | spans equal to source exemplar | **0** |
| Near-verbatim | substantive learner units vs 162 source units, leading-word deletion + ratio ≥0.85 | **0** |
| Inline examples | 5 usage illustrations vs prior/current/spans/source | **0 / 0 / 0 / 0** |
| Overlay | `validate_submission` | PASS |
| Structure | IDs/ES/order; 10 linked / 6 negative; spans; negative allowlist; refs | PASS |
| Source copy | ledger sentences copied | **0** |
| English | no concatenated alternatives | PASS |

## 7. Source ledger (generated from source-map.json)

| source id | page | cited sections |
|---|---|---|
| `ngle-25-3` | NGLE §25.3 | §25.3q, r, u–x, z |
| `ngle-25-5` | NGLE §25.5 | §25.5b–d |
| `ngle-24-7` | NGLE §24.7 | §24.7z |

All three fetched this turn from the ASALE mirror (HTTP 200) and read. The indicative-alternation note is recorded without
frequency or regional ranking, and no claim rests on grammar proving event truth.

## 8. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers italicised runs in the three fetched pages only.
- Factivity is presented as an ordinary contextual reading, not a guarantee, and C09 notes a possible prospective reading in
  other contexts.
- No frequency or dialect-ranking claim; no claim that every emotional or evaluative predicate is factive.
