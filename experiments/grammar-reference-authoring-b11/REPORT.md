# GRAMMAR-REFERENCE-AUTHORING-B11 — READY FOR TL REVIEW

Base: `540ab05df53505874cd7f500dde155e9fa6c05e1`
Branch: `task/grammar-reference-authoring-b11`
Files: `experiments/grammar-reference-authoring-b11/{batch.json,source-map.json,REPORT.md}`. No `holds.json` — nothing was withheld.

## Result

1 article, 3 claims, 15 fixed cases. 11 linked, 1 ambiguous (P11-C07), 3 negative (P11-C13–C15). 5 sources, all `access: "direct"`. All 3 claims supported.

## Claim and variant mapping

| Variant | Claim | Status | Sources |
| --- | --- | --- | --- |
| `condition.si.open-condition` | `open-condition` | supported | ngle-47-8, ngle-47-7, dpd-si |
| `condition.si.hypothetical` | `hypothetical` | supported | ngle-47-8, gtg-condicional, dpd-si |
| `condition.si.counterfactual` | `counterfactual` | supported | ngle-47-8, ngle-47-4, dpd-si |

Every canonical variant ID for `condition.si` has exactly one claim whose ID is its suffix, and the entry's `claim_ids` equals the claim set. That is an identity check; the substantive mapping follows.

## Constraint → learner text → cases

The TL asked for every essential qualification in the ledger to be present in the learner text, with the report mapping each one to an actual phrase. The table below quotes the learner phrase from `usage` (or `function`) verbatim and names the cases that exercise it.

### Opening scope: condition versus consequence

| Qualification | Learner phrase | Cases |
| --- | --- | --- |
| Condition versus consequence named | "A conditional sentence has two parts: the si-clause, which states the condition, and the main clause, which states the consequence." | C01, C02, C04 |
| Condition not asserted true | "The condition is not automatically asserted as true." | C01, C03, C04 |
| si is not "only if" | "Nor does si mean only if … the 'only if' reading is an inference speakers often draw, not part of the meaning." | C02 |
| Consequence may be inference, not cause | "The consequence need not be a physical effect. It can be an inference the speaker draws … or an instruction" | C03 (inference), C04 (instruction) |
| Indicative ≠ factual | "Indicative forms are not a guarantee of fact" | C01–C05 |
| Subjunctive ≠ falsity | "subjunctive forms are not a statement of falsity" | C05, C07 |
| No numerical probability | "The article gives no numerical probability" | all |
| No future guarantee | "does not promise that a future consequence will occur" | C01 |

### open-condition

| Qualification | Learner phrase | Cases |
| --- | --- | --- |
| Present covers present, habit, future | "can refer to the present, to a habit, or to the future" + the routine and future-failure examples | C02 (habit), C01 (future) |
| Main clause present/future/imperative | "The main clause can be present, future or imperative." | C01 (future), C02 (present), C04 (imperative) |
| Past indicative as premise; no assertion of occurrence | "A past indicative is also possible; it often works as a premise for an inference about another time … and it does not by itself assert that the condition happened." | C03 |
| si-clause rejects future/conditional/present and perfect subjunctive | "the si-clause does not take the future indicative, the conditional, or the present or perfect subjunctive" | C01, C02 |
| Restriction is si-clause only | "The restriction applies to the si-clause only: the main clause takes futures and conditionals freely" | C01 (future main clause) |
| Indirect interrogative si admits them; "whether" | "the si that introduces an indirect question ('whether') admits them, as in No sé si vendrá" | C13 |
| Legal future subjunctive exception | "Legal formulas keep a future subjunctive, as in Si el solicitante no hubiere presentado la solicitud." | — (no fixed case; stated as a recognition boundary) |
| Regional conditional in si-clause; no nationality inference | "Conditional forms in the si-clause are documented in some regions of Spain and America; normative sources advise avoiding them, and hearing one tells you nothing about the speaker's nationality." | — (recognition boundary) |
| Norm, not absolute ban | "The ban is therefore a norm for the si-clause, not a claim that every si-sequence is impossible." | C13, C15 |

### hypothetical

| Qualification | Learner phrase | Cases |
| --- | --- | --- |
| Imagined/less immediate, still feasible in future | "presents an imagined or less immediate scenario. It can still be feasible in the future" | C05 |
| Imperfect subjunctive is not past | "The imperfect subjunctive here does not place the event in the past." | C05, C06, C07 |
| No mechanical probability distinction | "There is no mechanical probability difference between this pattern and the open one" | C05, C07 |
| Same pairing can be contrary-to-fact present | "the same pairing can describe a present situation known to be contrary to fact" | C06, C07 |
| Consequence not asserted as actual | "The consequence is presented as what would follow, not as something that happens." | C05, C06 |
| Labels not strict; grammarians disagree | "The traditional labels real, potential and unreal are useful, but they are not a strict classification." | C07 |
| Unknown past outcome exception (§47.8l) | "when the context states that the outcome of a past event is unknown, si with the pluperfect subjunctive and a simple conditional can entertain a past possibility without denying it … a documented exception to the default counterfactual reading" | C11 |

### counterfactual

| Qualification | Learner phrase | Cases |
| --- | --- | --- |
| Common retrospective pattern | "si with the pluperfect subjunctive and, in the main clause, either the conditional perfect or the pluperfect subjunctive" | C08, C09 |
| -ra and -se both standard in consequence; -ra preferred, not a dialect rule | "Both the -ra and the -se forms are accepted in the main clause in standard usage, with -ra preferred; that is a preference, not a dialect rule." | C09 (-se protasis, -ra consequence) |
| Condition and result presented as not realized | "the condition and the projected result are presented as not realized" | C08, C09, C10 |
| Interpretation, not logical entailment | "That is the interpretation of such examples, not a logical entailment of every conditional; a false condition does not automatically make the consequence false in formal logic" | C08 |
| Present counterfactual, imperfect subjunctive + conditional | "A present counterfactual can use the imperfect subjunctive with the conditional" | C06, C07 |
| Mixed past condition / present consequence | "A past condition with a present consequence can use the pluperfect subjunctive with the simple conditional" | C10 |
| Colloquial present/present retrospective, context-driven (§47.8o) | "In conversational speech, present with present can carry a retrospective counterfactual when the context supports it" | C12 |
| Pluperfect form alone not proof | "The pluperfect form alone is not proof of counterfactuality, as the unknown-outcome case shows" | C11 |
| Shared forms | "the present counterfactual and the open hypothetical can share the same forms" | C07 |
| No single pattern | "No single tense pattern covers every counterfactual." | C09, C10, C12 |

### Article-level uncertainty field

The `uncertainty` field repeats the two structural limits in learner-facing terms: the traditional labels are not a strict classification, the unknown-outcome case is a documented exception, and the si-clause ban is a norm with regional and legal exceptions, carrying no information about a speaker's origin.

## Fixed cases

| Case | Status | Link span | Topic | Claims |
| --- | --- | --- | --- | --- |
| P11-C01 | linked | `Si mañana hace frío, encenderemos la calefacción` | condition.si | open-condition |
| P11-C02 | linked | `Si cierro tarde la tienda, vuelvo en taxi` | condition.si | open-condition |
| P11-C03 | linked | `Si perdió el último autobús, estará todavía en la terminal` | condition.si | open-condition |
| P11-C04 | linked | `Si necesitas otra manta, pídela en recepción` | condition.si | open-condition |
| P11-C05 | linked | `Si nos ofrecieran otro horario, podríamos cambiar la reserva` | condition.si | hypothetical |
| P11-C06 | linked | `No tengo coche. Si tuviera uno, te llevaría al aeropuerto` | condition.si | hypothetical |
| P11-C07 | ambiguous | `Si el salón estuviera libre, celebraríamos allí la reunión` | condition.si | hypothetical, counterfactual |
| P11-C08 | linked | `Si me hubieras avisado antes, habría preparado otra habitación` | condition.si | counterfactual |
| P11-C09 | linked | `Si hubiesen revisado la dirección, no se hubieran perdido` | condition.si | counterfactual |
| P11-C10 | linked | `Si hubiéramos reservado ayer, hoy tendríamos mesa` | condition.si | counterfactual |
| P11-C11 | linked | `Todavía no han publicado los resultados. Si hubiera aprobado, podría solicitar la beca` | condition.si | hypothetical |
| P11-C12 | linked | `Menos mal que frené. Si sigo, choco con el muro` | condition.si | counterfactual |
| P11-C13 | negative | `Me preguntó si vendría a cenar` | — | — |
| P11-C14 | negative | `Sí` | — | — |
| P11-C15 | negative | `De haber recibido tu mensaje, habría ido` | — | — |

Notes on the sensitive cases:

- **C07** is genuinely ambiguous and carries both `hypothetical` and `counterfactual` with two readings: an open potential scenario, or a present counterfactual if the hall is known to be taken. No world state is guessed.
- **C11** is linked to `hypothetical`, not `counterfactual`, because the first sentence fixes the outcome as unknown; the explanation says the pluperfect plus simple conditional entertains the possibility without denying it, that neither passing nor failing is claimed, and that the forms could also be first person.
- **C12** is a retrospective colloquial reading supported by `Menos mal que frené`; the explanation says it is about a moment already past, and the translation uses "If I hadn't braked, I would have crashed into the wall."
- **C13** is negative because interrogative `si` ("whether") is the boundary case: it admits the conditional, which is exactly why it is not a conditional si. **C14** is the accented affirmative `sí`. **C15** is conditionally meaningful but uses `de` + infinitive, outside the article's scope; its explanation says so explicitly rather than calling it ungrammatical.
- C03, C10, C11, C12 link the full relevant sentence(s) without final punctuation where the interpretation depends on the preceding clause. C09 and C11 explanations avoid deriving the subject's gender.

## Checks run

- `validate_submission` overlay against the frozen v1 `validate.py`, topics map from the v2 inventory, `maps` from this ledger. PASS.
- Exact 15 case IDs, Spanish strings and order; exact 3 claim IDs; entry claim set equals the topic's claim set.
- Every span recomputed by `str.find` and asserted `es[start:end] == text`; negative links carry only `start`, `end`, `text`; C07 has two distinct readings.
- Uniqueness: 17 core strings (15 cases + 2 reference strings) normalized against the 201 prior pilot+B05–B10 strings, with B08 via `git show af9bef8`. 17 unique, 0 collision.
- The article's inline examples are original and checked against both the core set and the prior set: no inline sentence reproduces a fixed case or a previous batch string.
- A programmatic audit confirmed 30 named qualifications appear in the learner `usage` text with the exact phrases quoted in the table above.

## Source access

All five pages read from the official ASALE mirror `temporalweb.asale.org`, because `www.rae.es` returns 403 here. Each was confirmed by body size and JSON-LD `DefinedTerm` naming the expected section (§47.8, §47.7, §47.4, DPD `si`, GTG conditional). `url` records the canonical address and `retrieved_url` the mirror read.

No inference claims: the three claims rest on passages read directly. No source example catalogue is reproduced; the ledger paraphrases and every example in the article is original.

## Status

READY FOR TL REVIEW. Source-only, no merge, no changes to prior materials or contracts.
