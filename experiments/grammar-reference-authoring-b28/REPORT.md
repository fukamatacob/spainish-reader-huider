# GRAMMAR-REFERENCE-AUTHORING-B28 — REPORT

Batch: B28. Topic: `relative.restrictive`. Base: `4e22607832c4bc466f30725a018840f905073c6d` (B27 accepted). Parent
status: B28, first submission.
Branch: `task/grammar-reference-authoring-b28`. Worktree: `ReaderHuider-grammar-reference-authoring-b28`.
Files: `experiments/grammar-reference-authoring-b28/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`relative.restrictive`) |
| Local claim IDs | 5 (`restrictive`, `supplementary`, `relative-agreement`, `coordination-attachment`, `clausal-antecedent`) |
| Fixed cases | 19, `P28-C01`…`P28-C19`, exact strings and order |
| linked / negative | 15 / 4 |
| Sources | 7, **all read directly** |
| Entry usage | 347 words (limit 220–350) |

Per the catalog, `relative-agreement` and `coordination-attachment` are **recognition diagnostics**, not independent
semantic readings, and the usage says so explicitly. One target claim per case, chosen by pedagogical contrast; no
classifier precedence is claimed.

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| restrictive | 3 |
| supplementary | 3 |
| relative-agreement | 3 |
| coordination-attachment | 3 |
| clausal-antecedent | 3 |

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P28-C01 | linked | restrictive | Los paquetes que llevan una etiqueta azul |
| P28-C02 | linked | restrictive | las llaves que estaban en el mostrador |
| P28-C03 | linked | restrictive | El sendero que bordea el lago |
| P28-C04 | linked | supplementary | La biblioteca municipal, que abrió hace un mes |
| P28-C05 | linked | supplementary | Mis dos primas, que viven en Toledo |
| P28-C06 | linked | supplementary | El faro, que data del siglo XIX |
| P28-C07 | linked | relative-agreement | el museo de la ciudad, el cual cerrará durante el invierno |
| P28-C08 | linked | relative-agreement | la fachada de los edificios que estaban cubiertos de andamios |
| P28-C09 | linked | relative-agreement | Tú, que conoces las normas del torneo |
| P28-C10 | linked | coordination-attachment | La persona que llamó y reservó la sala |
| P28-C11 | linked | coordination-attachment | La persona que diseñó el folleto y que lo envió a imprenta |
| P28-C12 | linked | coordination-attachment | La que compró las entradas y la que reservó el alojamiento son dos personas distintas |
| P28-C13 | linked | clausal-antecedent | Cancelaron la visita al acuario, lo cual nos sorprendió |
| P28-C14 | linked | clausal-antecedent | Se estropeó la calefacción, lo que obligó a cerrar el aula |
| P28-C15 | linked | clausal-antecedent | No recibimos respuesta a tiempo, por lo cual aplazamos la reunión |
| P28-C16 | negative | — | que la piscina estaba cerrada |
| P28-C17 | negative | — | Quién ha dejado las botas junto a la puerta |
| P28-C18 | negative | — | Quien llegue primero recibirá una tarjeta |
| P28-C19 | negative | — | Lo que necesito es una pausa |

Spans include the antecedent and the relative together, with intervening commas kept as literal contiguous text. C07
includes the museum-of-the-city phrase, C08 the facade-of-the-buildings phrase, C09 `tú` and its relative, C12 the explicit
distinctness predicate, and C13–C15 the full preceding clause plus the relative.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | Los vecinos que tenían garaje recibieron un aviso. | The neighbours who had a garage received a notice. |
| contrast | Los vecinos, que tenían garaje, recibieron un aviso. | The neighbours, who had a garage, received a notice. |

Same lexemes; the comma placement drives the attachment and reference. The distinction states the first restricts the
relevant neighbours to those with a garage without entailing that other neighbours exist or that they did not receive
notices, and the second adds information about all the neighbours in the already identified group — not all neighbours
everywhere. Neither verifies that a notice was received.

## 5. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Relative helps identify | "Sometimes it helps identify the people or things being discussed" |
| No count of other entities | "does not tell us how many other boxes there are" |
| Not an imperative | "not an imperative form" |
| Supplementary: independently identified | "already identified independently" |
| Supplementary: removal keeps reference | "Removing it leaves the reference of mi bicicleta unchanged" |
| Dashes or parentheses | "sometimes by dashes or parentheses" |
| Punctuation read with structure | "Read punctuation with the structure and meaning" |
| Agreement identifies antecedent | "refers to the owner rather than the masculine local" |
| *que* has no gender/number | "Que itself has no gender or number endings" |
| Person agreement | "first-person plural trabajamos matches nosotros" |
| Agreement not always decisive | "without always settling the reference" |
| One relative, two predicates | "a single relative pronoun is the subject of both coordinated predicates" |
| Repeated *que*, same noun | "both relative clauses modify the same noun despite the repeated que" |
| Two article+que groups | "the coordinated groups refer to two people" |
| Repetition is not a count | "not merely how often que appears" |
| Clausal antecedent | "The cancellation is what annoyed him" |
| Not the nearest noun | "not the noun ensayo alone" |
| *lo que* not always clausal | "without a preceding clausal antecedent" |

## 6. Substantive verification (TL item 7)

The TL flagged that B27 had substantive errors in the inclusive/exclusive plural and the voseo description. For B28 I
checked each additional explanation against the actual passages rather than only running mechanics:

| Claim in the batch | Source basis | Verdict |
|---|---|---|
| Restrictive narrows but no competing entity required | §44.5b (denotation) + §44.5d (not all specificatives restrict; some assess) | correct as stated, and §44.5d's limitation is honoured in the claim text |
| Removing a supplement preserves reference | §44.5a (truth conditions unaffected), §44.5f (antecedent can be pronominalised) | correct |
| Commas, dashes, parentheses | §44.4f | correct; no punctuation-only rule |
| `la cual` selects *dueña* over *local* | §44.8s (gender features block ambiguity), §22.4ñ | correct |
| Plural `estaban`/`cubiertos` selects *edificios* | §44.8s (verbal inflection and predicative agreement) | correct |
| `trabajamos` with `nosotros` | §33.6n (first plural required, third-person variant not available in that apposition) | correct |
| Agreement can rule out but not always settle | §44.8t (discourse needed when grammar gives no single answer) | correct |
| One relative, two predicates | §31.5g | correct |
| Repeated `que`, same antecedent | §31.5g (repetition induced by attachment needs) | correct |
| Two article+`que` groups = two people | §31.5g/i contrast with coordinated relatives | correct |
| Clausal antecedent via `lo cual`/`lo que` | §44.5o, §44.8l | correct |
| `lo que` without clausal antecedent | §22.4n (expressed antecedent required for *el cual*, unlike *lo que*), §44.5o | correct |

Each diagnostic case also states explicitly that the agreement cue coexists with the structural reading (C07 supplementary,
C08 restrictive), matching the catalog's "diagnostics, not independent readings" treatment.

## 7. Pronoun and gender

Only one gendered English pronoun appears: **"him"** in the usage, referring to `al director`, which the GO explicitly
says supports a masculine referent. No other gendered pronoun in any case, the pair or entry fields. C13's `lo cual` takes
a clausal antecedent, so no person is referred to. Nobody's identity, gender or location is invented.

## 8. Tests actually run

### 8a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 8b. Independent local source-map integrity check — reported separately

| Invariant | Actual result |
|---|---|
| Unique topic / claim IDs | 1 topic, 5 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **5/5 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **7/7** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **7 — all `direct`, no `index` records** |

All seven fetched (HTTP 200) and read: NGLE §44.5 (a–f, o), §44.4 (a–c, f), §44.8 (l, m, n, s, t), §22.4 (m–ñ), §33.6 (n, o),
§31.5 (g–i), and PCIC C1 §15.2 read directly.

### 8c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 19 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 514 prior records inside `usage` | **0** |
| 1 — full record | 21 core records vs 514 prior | **0 clashes** |
| 2 — sentence | case components inside `usage` | **0** |
| 2 — sentence | new units vs prior corpus (records + components + 406 prior spans) | **0** |
| 3 — annotated span | 19 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **0** |
| Learner illustrations | 8 TL illustrations present verbatim; = prior record / prior span / source | **8 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 1,164 source units across seven pages, leading-word deletion + containment + ratio ≥0.85 | **0** |
| Structure | IDs, strings, order, 15 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner field | canonical topic IDs or claim slugs in `uncertainty` | **0** |

Corpus totals actually used: **514** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B27 447) and **408** prior annotated spans (406 unique). These match the
GO's expected 514 records and 408 spans.

## 9. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-44-5` | NGLE §44.5 | §44.5a, b, c, d, e, f, o |
| `ngle-44-4` | NGLE §44.4 | §44.4a, b, c, f |
| `ngle-44-8` | NGLE §44.8 | §44.8l, m, n, s, t |
| `ngle-22-4` | NGLE §22.4 | §22.4m, n, ñ |
| `ngle-33-6` | NGLE §33.6 | §33.6n, o |
| `ngle-31-5` | NGLE §31.5 | §31.5g, h, i |
| `pcic-c1` | PCIC C1 §15.2 | relative pronouns and antecedents |

Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields. Source exemplars from the pages
are not used as learner examples.

## 10. Boundaries observed

C16 is a complementizer `que`, C17 an accented interrogative, C18 a free relative with no expressed nominal antecedent, and
C19 a relative with no preceding clausal antecedent — all grammatical, outside the selected contrasts. No full relative
paradigm, no mood/indefiniteness analysis, no exhaustive free-relative treatment, no frequency or regional claims.

## 11. Scope of the checks (TL note on B27)

Following the note, there is no off-topic mechanical check in this batch: nothing about reflexivity or other unrelated
keywords is tested for here. The checks are the ones that apply to relatives — antecedent spans, punctuation-inclusive
spans, diagnostic coherence — plus the standard integrity, uniqueness, verbatim and pronoun gates.

## 12. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the seven fetched pages only, so 1,164 units is a floor.
- Antecedent resolution is described as often underdetermined (§44.8t); the batch does not offer a nearest-noun rule or a
  complete disambiguation algorithm.
- The pronoun check is pattern-based over a defined trigger list; it covers every case here but is not a general Spanish
  gender analyser.
