# GRAMMAR-REFERENCE-AUTHORING-B19 — REPORT

Batch: B19. Topic: `se.lexical`. Base: `5fe336882e402faf92f81b13a640edb16df55e43` (B19 accepted; this round is FIX-01).
Branch: `task/grammar-reference-authoring-b19`. Worktree: `ReaderHuider-grammar-reference-authoring-b19`.
Files: `experiments/grammar-reference-authoring-b19/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema change, no edits to earlier content.

All numbers below are generated from the final `batch.json` / `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`se.lexical`) |
| Claim IDs | 2 (`lexically-required`, `meaning-alternation`) |
| Fixed cases | 15, `P19-C01`…`P19-C15`, exact strings and order |
| linked / negative | 11 / 4 |
| Sources | 3 |
| Entry usage | 348 words |

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| meaning-alternation | 6 |
| lexically-required | 5 |

Every positive link carries one claim ID (11 of 11); negative links carry none. Each link has one topic.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span (`links[0].text`) |
|---|---|---|---|
| P19-C01 | linked | lexically-required | Me arrepiento de haber vendido aquel violín |
| P19-C02 | linked | lexically-required | ¿Te atreves a cruzar ese puente? |
| P19-C03 | linked | lexically-required | Se jactaban de conocer a todos los músicos del festival |
| P19-C04 | linked | lexically-required | Preferimos abstenernos de votar en esa reunión |
| P19-C05 | linked | lexically-required | Los huéspedes se quejaron del ascensor averiado |
| P19-C06 | linked | meaning-alternation | Los representantes acordaron aplazar la votación |
| P19-C07 | linked | meaning-alternation | Me acordé del nombre de la calle al ver el mapa |
| P19-C08 | linked | meaning-alternation | La empresa despidió a un empleado por incumplir el contrato |
| P19-C09 | linked | meaning-alternation | Se despidió de sus compañeros antes de subir al tren |
| P19-C10 | linked | meaning-alternation | Olvidé el código de la taquilla |
| P19-C11 | linked | meaning-alternation | Me olvidé del código de la taquilla |
| P19-C12 | negative | — | se maquilló a sí misma |
| P19-C13 | negative | — | se enviaron regalos el uno al otro |
| P19-C14 | negative | — | Se repararon las persianas |
| P19-C15 | negative | — | Se entrevistó a los aspirantes |

## 4. FIX-01 changes

- **Final usage paragraph** replaced by the TL's verbatim text (five independent contrasts: reflexive `se retrató a sí mismo`,
  reciprocal `se prestaron … la una a la otra`, passive `Se instalaron tres cámaras`, impersonal `Se atendió a los clientes`,
  change of state `El barniz se agrietó`, aspectual `Pablo se bebió toda la limonada`). It states the narrow-scope boundary and
  that middle/aspectual uses can also involve nonargumental clitics, without claiming they fall outside pronominal verbs as a
  class.
- **Paragraph 1**: "a separate participant who receives the action"; explicit person/number agreement; "select a preposition,
  with alternatives" (atreverse a or con).
- **Inherent paragraph**: exclusivity scoped to the ordinary lexical sense; archaic transitive `atrever` and very rare `quejar`.
- **Alternation paragraph**: `despedir` also means seeing someone off; "Agreeing on a future action does not establish it was
  carried out"; goodbye and ordinary forgetting need not be permanent; `acordar` scoped to the direct-object frame.
- **Cases**: C02 "not a separate object"; C03 past tense is one reading of the imperfect; C04 `preferimos` present or preterite;
  C07 `al ver` is temporal context, not proof of cause; C09 goodbye may suggest but not establish boarding, no gender or
  permanence claim; C10 "forgetting oneself"; C11 frame-scoped `de`, no permanent loss; C13 reciprocal indirect object with
  `regalos` as direct object; C15 unspecified interviewer(s).
- **Ledger**: transitive `olvidarse` locator corrected to §41.13ñ; §41.13l now says transitive `resentir` (not `resentirse`);
  §41.13m records atreverse alternatives and rare `quejar`; §41.13ñ records the aspectual-dative debate.

## 5. Essential qualifications → actual text

Each fragment is a literal substring of a final field (checked programmatically).

| Requirement | Exact fragment (field) | Kind |
|---|---|---|
| Clitic in the verb's frame | "belongs to the verb's lexical frame" (usage) | quote |
| Not a separate receiver | "a separate participant who receives the action" (usage) | quote |
| Not an independent object | "an independent object, and is not 'oneself'" (usage) | quote |
| Agreement | "agreeing with the subject in person and number" (usage) | quote |
| Selected preposition + alternatives | "select a preposition, with alternatives: arrepentirse de, atreverse a or con" (usage) | quote |
| Attached form | "abstenerse de (abstenernos)" (usage) | quote |
| Inherent, scoped | "no ordinary modern form without the pronoun in their usual sense" (usage) | quote |
| Not all inherent | "Not all pronominal verbs are inherent" (usage) | quote |
| Archaic/rare counterparts | "an old transitive atrever, and plain quejar is now rare" (usage) | quote |
| `acordar`/`acordarse` | "Acordar algo is to agree or decide something; acordarse de algo is to remember it" (usage) | quote |
| `despedir` other meanings | "but also to see someone off" (usage) | quote |
| `olvidar`/`olvidarse` frame | "the pronoun changes the frame, not the meaning" (usage) | quote |
| Transitive `olvidarse` | "olvidarse can take a direct object" (usage) | quote |
| Contrast partner, not lexical se | "Nonpronominal members are contrast partners, not lexical se" (usage) | quote |
| No inferred completion | "Agreeing on a future action does not establish it was carried out" (usage) | quote |
| No inferred permanence | "saying goodbye need not mean permanent separation, nor need forgetting" (usage) | quote |
| Reflexive contrast | "El fotógrafo se retrató a sí mismo" (usage) | quote |
| Reciprocal contrast | "se prestaron herramientas la una a la otra" (usage) | quote |
| Passive contrast | "Se instalaron tres cámaras has a passive reading" (usage) | quote |
| Impersonal contrast | "Se atendió a los clientes por orden de llegada is impersonal" (usage) | quote |
| Middle/change of state | "El barniz se agrietó illustrates a change of state" (usage) | quote |
| Aspectual | "Pablo se bebió toda la limonada illustrates an aspectual use" (usage) | quote |
| Scope vs broader class | "though they can also involve nonargumental clitics" (usage) | quote |
| Context decides | "Form alone does not distinguish the readings; context and the verb frame matter" (usage) | quote |
| Function | "carry an unstressed pronoun as part of their lexical frame" (function) | quote |

## 6. Tests actually run (three levels)

The audit parses the final JSON, normalizes with NFC, casefold, whitespace collapse and final-punctuation removal; the
component test splits at sentence and dialogue-turn boundaries and strips boundary punctuation including inverted marks.

| Level | Test | Result |
|---|---|---|
| Full record | Fixed records (15) inside `usage` | **0** |
| Full record | Reference records (2) inside `usage` | **0** |
| Full record | 342 prior records inside `usage` | **0** |
| Full record | 17 core records vs 342 prior | **0 clashes** |
| Sentence/turn component | 15 case components (≥3 words) vs `usage` | **0 collisions** |
| Sentence/turn component | New content units vs 367-unit prior component corpus | **0** |
| Sentence/turn component | Short components (<3 words) in `usage`, manual | 0 |
| **Annotated span** | 15 substantive `links[].text` spans inside `usage` | **0** |
| **Annotated span** | spans equal to a prior record or prior component | **0** |
| **Annotated span** | spans equal to a source exemplar | **0** |
| **Annotated span** | flagged spans C12/C14/C15 reuse in `usage` | **0 / 0 / 0** |
| Frozen overlay | `validate_submission` | PASS |
| Structure | 15 IDs/ES/order; 11 linked / 4 negative; 11 single-claim; spans; negative allowlist; refs | PASS |
| Source copy | Final Spanish exemplars vs 60 extracted source exemplars | **0** |
| Source copy | Ledger sentences copied from source exemplars | **0** |

A negative control confirmed the span test can fire: inserting `se maquilló a sí misma` into a probe string was detected.

## 7. Source ledger (generated from source-map.json)

| source id | page | cited sections |
|---|---|---|
| `ngle-41-13` | NGLE §41.13 (ASALE mirror) | §41.13a, f, g, j, k, l, m, n, ñ |
| `gtg-verbo-pronominal` | GTG `verbo pronominal` | definition and información complementaria |
| `dpd-queismo` | DPD `queísmo` | §1a, §3 |

**DEM not added.** The TL asked for a `Diccionario del español de México` record only if the actual page was read. From this
machine `dem.colmex.mx` does not resolve (DNS failure, same class as the earlier DLE 403), so no DEM record is claimed as
accessed. The employment sense in C08 still rests on the controlled example plus the NGLE/DPD frame contrast; no dictionary
quotation is used.

## 8. Honest limitations

- The source-exemplar check compares italicised `<em>`/`<i>` runs extracted from three fetched pages; that extraction is not
  exhaustive, so it is an exemplar check, not proof of zero overlap with all source prose.
- `El barniz se agrietó` and `Pablo se bebió toda la limonada` are marked outside the article's narrow scope; their analysis is
  not presented as settled, per §41.13ñ.
- C12's "herself" in its English reflects explicit `la actriz` and `a sí misma` in the fixed Spanish, not an invented gender.
- Dialect distribution, the full paradigm and clitic placement are outside scope; no universal self-test for lexical `se`.
