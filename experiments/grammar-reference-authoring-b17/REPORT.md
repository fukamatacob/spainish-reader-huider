# GRAMMAR-REFERENCE-AUTHORING-B17 — REPORT (FIX-01)

Batch: B17. Topic: `argument.governed-prep`. Base: `83b93344792381fee7bd37bb0c0c5c2bdd045793` (B17, changes requested).
Branch: `task/grammar-reference-authoring-b17`. Worktree: `ReaderHuider-grammar-reference-authoring-b17`.
Files changed: only `experiments/grammar-reference-authoring-b17/{batch.json,source-map.json,REPORT.md}`.
No validator or schema change, no new cases, no Codex, no paid calls, no merge.

## 0. What was wrong, and what FIX-01 changed

The TL was right on every count. My previous "inline examples independent" check compared the whole `usage` string against
the whole case string, and the case strings carry a trailing full stop, so five fixed sentences sitting inside `usage` went
undetected. That check was not a real test and the report's claim was false.

- **Five case sentences removed from `usage`**, replaced exactly as instructed: `Confío en tus cálculos` →
  `Confío en tu criterio`; `Hablamos de los gastos en la cocina` → `Hablamos de la mudanza durante el almuerzo`;
  `Se olvidó de que tenía una cita` / `Olvidó que tenía una cita` → `Se olvidó de que el museo cerraba los martes` /
  `Olvidó que el museo cerraba los martes`; `El local es apto para la venta de alimentos` → `La sala es apta para reuniones`;
  `El local es apto` → `La sala es apta`.
- **Reference pair rebuilt on one verb**: `El equipo habló de la avería` / `El equipo habló en el almacén`. The previous pair
  changed the main predicate (`insistir` → `repetir`), which the earlier report wrongly described as "same predicate".
- **Ledger quotes removed**: `No te empeñes` and `Es apto` are gone from `gtg-cdr.supports`, replaced by pointer plus
  paraphrase. No Spanish source example sentence now appears as an anchor anywhere in the ledger.
- **GTG locative distinction added to the article**: a residence verb plus a city can be answered with a bare place adverb,
  whereas a trust verb plus a person keeps its preposition when pronominalised. The article says this is a contrast, not a
  universal diagnostic, and that some cases are borderline.
- Other fixes: `function` reworded from "requires" to a selected relation that need not be overt; C04 English rewritten as
  "In the kitchen, we talked about the expenses", C07 as "what everything depends on"; C08 and C10 name the contractions;
  C09 reports feminine agreement without inferring identity; C11 scoped to suitability; C12 marked as the paired standard
  frame, not an error.

## 1. What the batch contains

| Item | Count |
|---|---|
| Reference entries | 1 (`argument.governed-prep`) |
| Claim IDs | 2, exactly as assigned |
| Fixed cases | 15, `P17-C01`…`P17-C15`, strings and order unchanged |
| Linked / negative | 11 / 4 (C12–C15), statuses unchanged |
| Sources | 5, all `access: "direct"`, retrieved 2026-12-14 |
| Entry usage | 345 words |

## 2. Status vocabulary, stated precisely

- **linked**: exactly one distinct topic across the case's links.
- **multiple**: more than one distinct topic across the case's links.
- **ambiguous**: at least two `readings` entries; topic refs required.
- **negative**: no topic on any link.

`claim_ids` is a separate list on each *positive* link and may hold several unique IDs; the count of claim IDs never decides
`status`. **Every positive link in this batch carries both claim IDs**; negative links carry neither `topic` nor `claim_ids`,
and their links contain only `start`, `end`, `text`.

## 3. Reported separately

### 3.1 Identifier coverage
`entry.claim_ids` equals the two supported IDs; every positive link carries both; each claim cites at least one source.

### 3.2 Substantive treatment
| Claim | Where | Original example |
|---|---|---|
| `verb-governed` | ¶1–2 | `Confío en tu criterio`; `Ya no insistas`; `Hablamos de la mudanza durante el almuerzo`; `Insistió en que aplazáramos la reunión`; `Se olvidó de que el museo cerraba los martes` / `Olvidó que el museo cerraba los martes`; `Reside en Córdoba` / `Reside allí`; `Confía en el médico` / `Confía en él` |
| `adjective-governed` | ¶3 | `La sala es apta para reuniones`; `La sala es apta`; `Dependiente selects de`, `dispuesto a`, `resistente a`, `apto para` |

Reference pair: `El equipo habló de la avería` / `El equipo habló en el almacén` — same main predicate `hablar`, topic vs
location.

### 3.3 Case coverage
`verb-governed`: C01–C07. `adjective-governed`: C08–C11.

## 4. Essential qualifications → actual article text

Every fragment is a literal substring of the final `usage` (verified by substring test on the file as committed).

| Requirement | Exact fragment | Kind |
|---|---|---|
| Pairing belongs to the sense | "belongs to that sense, not to a rule for every verb" | quote |
| Not spatial | "need not keep its spatial meaning" | quote |
| Can be omitted | "can stay unsaid when context supplies it" | quote |
| Not every PP governed | "Not every prepositional phrase is governed" | quote |
| Topic vs non-selected circumstance | "de la mudanza names what we talked about, while durante el almuerzo only says when" | quote |
| Co-occurring direct object | "convencer a alguien de algo" | quote |
| Noun / infinitive / que-clause | "a noun, an infinitive or a que-clause can fill it" | quote |
| Preposition stays before clause | "with the preposition staying before the clause" | quote |
| `olvidarse de que` vs `olvidar que` | "both are standard in their own frames" | quote |
| Pronoun hint, not test | "a hint, not a test" | quote |
| GTG adverb substitution | "Reside en Córdoba can be replaced by Reside allí" | quote |
| Régime keeps preposition | "Confía en el médico keeps en in Confía en él" | quote |
| Not a universal diagnostic | "not a universal diagnostic" | quote |
| Borderline cases | "some cases are borderline" | quote |
| Alternative prepositions | "hablar de or sobre un asunto" | quote |
| Adjective selects | "the choice belongs to the adjective, not the copula or English" | quote |
| Suitability only | "does not say a meeting took place or that permission was given" | quote |
| Omission not always | "recoverable, not always" | quote |
| Adjectives differ | "Different adjectives choose different prepositions" | quote |
| Noun-governed out of scope | "Noun-governed complements belong elsewhere" | quote |

## 5. The fixed cases

| ID | Status | Claim | Note |
|---|---|---|---|
| P17-C01 | linked | verb-governed | `en` = object of trust, not location |
| P17-C02 | linked | verb-governed | infinitival complement; no claim review done |
| P17-C03 | linked | verb-governed | `de` retained before `que` |
| P17-C04 | linked | verb-governed | whole-sentence span: topic + location |
| P17-C05 | linked | verb-governed | `sobre` topic; `de` possible in this sense |
| P17-C06 | linked | verb-governed | `a` selected by renunciar, not motion or recipient |
| P17-C07 | linked | verb-governed | dependence relation |
| P17-C08 | linked | adjective-governed | `del` = de + el; no share claimed |
| P17-C09 | linked | adjective-governed | willingness; agreement noted, identity not guessed |
| P17-C10 | linked | adjective-governed | `al` = a + el; not indestructibility |
| P17-C11 | linked | adjective-governed | suitability, not licence or actual sales |
| P17-C12 | negative | — | non-pronominal `olvidar` + direct clause; standard, outside |
| P17-C13 | negative | — | locative adjunct |
| P17-C14 | negative | — | personal `a` object + locative adjunct |
| P17-C15 | negative | — | material predicate |

## 6. Strict audit actually run (not asserted)

Executed against the final `batch.json` after writing it. Normalization: NFC, casefold, whitespace collapse, trailing
`!?.` stripped.

| Check | Method | Result |
|---|---|---|
| Fixed case sentences inside `usage` | substring of each normalized case string in normalized `usage` | **0 of 15** |
| Reference strings inside `usage` | same | **0 of 2** |
| Usage sentences vs 307-string prior set | per-sentence substring both directions, 17 sentences inspected | **0 hits** |
| 17 core strings vs 307 prior | exact normalized membership | **17 unique, 0 clashes** |
| Reference pair same predicate | both contain `habló de` / `habló en` | **PASS** |
| Usage sentences found verbatim in fetched sources | per-sentence substring | **0** |
| Ledger sentences found verbatim in sources | per-sentence substring | **0** |
| Quoted Spanish exemplars left in ledger | quote extraction | **0** |
| `validate_submission` overlay | frozen module | **PASS** |
| 15 IDs / order / statuses, 2 claim IDs, spans, negative key allowlist | explicit asserts | **PASS** |

## 7. Honest limitations

- The adverb-substitution contrast (`Reside allí` vs `Confía en él`) is GTG's distinction between the locative argument and
  the régime complement. The article presents it as one contrast with borderline cases, not as a detector.
- The article says selection belongs to the sense and does not claim that any verb takes exactly one preposition.
- DPD queísmo is used only for the two standard frames, not as a claim about every non-pronominal use.
- Noun-governed complements, full valency inventories and the B15/B16 material remain outside scope.
