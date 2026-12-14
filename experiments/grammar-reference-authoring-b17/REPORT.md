# GRAMMAR-REFERENCE-AUTHORING-B17 — REPORT

Batch: B17. Topic: `argument.governed-prep`. Base: `870b10642d54d02145bedeaed0cf7f0fd6b88a15` (B16 FIX-01 accepted).
Branch: `task/grammar-reference-authoring-b17`. Worktree: `ReaderHuider-grammar-reference-authoring-b17`.
Files added: `experiments/grammar-reference-authoring-b17/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no credentials inspected, no merge, no runtime change, no edit to earlier accepted material,
the frozen contracts or the validator.

## 1. What was produced

| Item | Count |
|---|---|
| Reference entries | 1 (`argument.governed-prep`) |
| Claim IDs | 2, exactly as assigned |
| Fixed cases | 15, `P17-C01`…`P17-C15`, exact strings and order |
| Linked / negative | 11 / 4 (C12–C15) |
| Sources | 5, all `access: "direct"`, retrieved 2026-12-14 |
| Entry usage | 334 words (guidance 220–350) |

Both claims are `supported`.

## 2. Multi-claim contract

The contract is recorded here so it cannot be misread later: a link's `claim_ids` is a **list** and may hold several
**unique** IDs. `status` counts distinct **topics** across a case's links, not the number of claim IDs. Several claim IDs on
one link is neither several topics nor ambiguity. In this batch every link carries one claim ID, so the distinction does not
arise in the data — but nothing in the article, the ledger or this report turns a multi-ID list into an ambiguity.

## 3. Reported separately

### 3.1 Identifier coverage
`entry.claim_ids` equals the two supported IDs. Each claim cites at least one source.

### 3.2 Substantive treatment
| Claim | Where | Original example |
|---|---|---|
| `verb-governed` | ¶1–2 | `Confío en tus cálculos`; `Ya no insistas`; `Hablaba de los gastos en la cocina`; `Insistió en que aplazáramos la reunión`; `Se olvidó de que tenía una cita` / `Olvidó que tenía una cita`; `residir en` |
| `adjective-governed` | ¶3 | `El local es apto para la venta de alimentos`; `El local es apto`; `dependiente de`, `dispuesto a`, `resistente a` |

The reference pair is `El equipo insistió en repetir la prueba` vs `El equipo repitió la prueba en el laboratorio` — the same
main predicate, selected complement vs location adjunct. Neither is a fixed case.

### 3.3 Case coverage
`verb-governed`: C01–C07. `adjective-governed`: C08–C11. Every claim is exercised; four negatives are outside both claims.

## 4. Essential qualifications → actual article text

Every fragment is a literal substring of `usage` (verified by substring test), so all labels are "quote".

| Requirement | Exact fragment | Kind |
|---|---|---|
| Preposition belongs to the sense | "The preposition is part of that sense" | quote |
| Needs not keep spatial meaning | "need not keep its spatial meaning" | quote |
| Complement can be omitted | "can stay unsaid when context supplies it" | quote |
| Not every PP is governed | "not automatically governed" | quote |
| Topic vs location contrast | "names what we talked about, while en la cocina only says where" | quote |
| Co-occurring direct object | "convencer a alguien de algo" | quote |
| Noun / infinitive / que-clause fill | "filled by a noun, an infinitive or a que-clause" | quote |
| Preposition stays before clause | "that preposition stays before the clause" | quote |
| `olvidarse de que` vs `olvidar que` | "both are standard in their own frames" | quote |
| Pronoun keeps preposition, not a test | "a hint rather than a full test" | quote |
| Several prepositions in one sense | "Some verbs allow more than one preposition in the same sense" | quote |
| No universal one-preposition rule | "the sense decides, not a universal rule" | quote |
| Locative argument vs free circumstance | "boundary with a free circumstance is not always sharp" | quote |
| Adjective selects the preposition | "the choice belongs to the adjective, not to the copula or English" | quote |
| Suitability ≠ licence or use | "not that the premises are used for selling or that a licence exists" | quote |
| Omission not always possible | "recoverable, not always" | quote |
| Adjectives differ / allow alternatives | "Different adjectives choose different prepositions" | quote |
| Noun-governed out of scope | "they belong elsewhere" | quote |

The learner fields contain none of: "ledger", "review", "claim", "batch", "TL", "this article", "B15", "B16".

## 5. The fixed cases

| ID | Status | Claim | Note |
|---|---|---|---|
| P17-C01 | linked | verb-governed | `en` = object of trust, not location |
| P17-C02 | linked | verb-governed | infinitival complement; no claim review done |
| P17-C03 | linked | verb-governed | `de` retained before `que`; no claim appointment missed |
| P17-C04 | linked | verb-governed | whole sentence spans topic + location; target is topic |
| P17-C05 | linked | verb-governed | `sobre` topic; `de` possible; present/preterite not forced |
| P17-C06 | linked | verb-governed | `a` selected by renunciar, not motion or recipient |
| P17-C07 | linked | verb-governed | dependence relation, not material or origin |
| P17-C08 | linked | adjective-governed | `del` = de + el; no exact economic share claimed |
| P17-C09 | linked | adjective-governed | willingness, not actual review; gender noted |
| P17-C10 | linked | adjective-governed | resistance, not indestructibility |
| P17-C11 | linked | adjective-governed | suitability, not licence or actual sales |
| P17-C12 | negative | — | non-pronominal `olvidar` + direct clause; standard, outside |
| P17-C13 | negative | — | locative adjunct |
| P17-C14 | negative | — | personal `a` direct object + locative adjunct |
| P17-C15 | negative | — | material predicate, no adjective selection |

Negative links carry only `start`, `end`, `text`. Spans are Python `str.find` half-open offsets verified by the validator.

## 6. Sourced generalization versus contextual application

The source-backed part is what selection is and does: GTG on régime complements (transcategorial, co-occurring with direct
object, sometimes implicit, several prepositions for some predicates, not substitutable by an atonic pronoun, distinct from
the locative argument), §36.5 on adjectives that select a preposition and on `apto para` as governed versus adjunct
`para`, §36.6k–l on `a`-selecting adjectives including `dispuesto` and `resistente`, §36.9i–j on `en` complements of domain
and on `insistir` with `en`, and DPD queísmo §1a–b on `olvidarse de que` and `olvidar que` and on `confiar en` / `insistir en`.

Applying that to a sentence is ordinary interpretation: `Confío en tus cálculos` naming trust rather than location follows
from the selected frame, and `Hablamos de los gastos en la cocina` distinguishing topic from place follows from which phrase
the verb requires. No claim was marked `inference`; none asserts more than the sourced relation plus that application.

## 7. Checks run

- Frozen `validate_submission` overlay: PASS.
- Exact 15 IDs/ES/order; 2 claim IDs; 11 linked / 4 negative: PASS.
- Literal Unicode spans and refs: PASS (validator).
- Negative links carry only `start`/`end`/`text`: PASS.
- 17 core strings vs 307 prior: PASS, zero collisions.
- Inline examples and reference pair absent from prior set: PASS.
- Supplemental examples absent from fetched sources: PASS after three replacements — two article sentences
  (`Insistió en que nos quedáramos`, `Es apto`) were verbatim source examples and were replaced with
  `Insistió en que aplazáramos la reunión` and `El local es apto`.
- Ledger copy check: longest shared run with a source is 2 words ("as pre" inside "as transcategorical"); three copied source
  frames were removed (`comprometerse a algo con alguien`, `coincidir con alguien en algo`, `Renunció a ella ~ *La renunció`,
  `apto para trabajar`). PASS.

## 8. Honest limitations

- §36.9j itself says the boundary with circumstantial complements is blurred for some predicates. The article says so rather
  than offering a detector.
- GTG states that some complements may be implicit; the article says this with the contextual qualification, not as a general
  licence to drop arguments.
- DPD queísmo is a normative note; the article uses it only for the two standard frames, not for a meaning-equivalence claim.
- Noun-governed complements, full valency inventories, and B15/B16 material are outside scope.
- The `Es apto` example was replaced because it duplicated a GTG illustration; the remaining `El local es apto` is the fixed
  case's own frame and was checked against both sources and the prior set.
