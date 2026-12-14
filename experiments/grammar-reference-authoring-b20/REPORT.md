# GRAMMAR-REFERENCE-AUTHORING-B20 — REPORT

Batch: B20. Topic: `se.reciprocal-reflexive`. Base: `31c1dd624404b4cdc58201e26f8e347da61a1cdb` (B20 accepted;
this round is FIX-01). Branch: `task/grammar-reference-authoring-b20`.
Files: `experiments/grammar-reference-authoring-b20/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema change, no edits to earlier content.

All numbers below are generated from the final `batch.json` / `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`se.reciprocal-reflexive`) |
| Claim IDs | 2 (`reflexive`, `reciprocal`) |
| Fixed cases | 17, `P20-C01`…`P20-C17`, exact strings and order |
| linked / ambiguous / negative | 10 / 1 / 6 |
| Sources | 5 |
| Entry usage | 325 words |

## 2. Claim distribution (generated from batch.json)

| claim ID | unambiguous positive | including ambiguous C09 |
|---|---|---|
| reflexive | 5 | 6 |
| reciprocal | 5 | 6 |

Both claims have unambiguous positive coverage. C09 keeps one link with both IDs and its two readings.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P20-C01 | linked | reflexive | se fotografió a sí misma |
| P20-C02 | linked | reflexive | Me corté las uñas |
| P20-C03 | linked | reflexive | se aplicó una pomada |
| P20-C04 | linked | reflexive | se asignó a sí mismo |
| P20-C05 | linked | reciprocal | se felicitaron la una a la otra |
| P20-C06 | linked | reciprocal | Nos enviamos las facturas unos a otros |
| P20-C07 | linked | reciprocal | se hacen preguntas entre sí |
| P20-C08 | linked | reciprocal | se culparon mutuamente |
| P20-C09 | ambiguous | reflexive, reciprocal | Los dos hermanos se dibujaron |
| P20-C10 | linked | reflexive | se dibujaron a sí mismos |
| P20-C11 | linked | reciprocal | se dibujaron el uno al otro |
| P20-C12 | negative | — | se pelearon por el alquiler |
| P20-C13 | negative | — | Se imprimieron cien invitaciones |
| P20-C14 | negative | — | Se llamó a los finalistas |
| P20-C15 | negative | — | La cremallera se atascó |
| P20-C16 | negative | — | se tomó todo el café |
| P20-C17 | negative | — | me retrató |

## 4. Reference pair (FIX-01)

| | Spanish | English |
|---|---|---|
| example | Los dos ilustradores se retrataron a sí mismos con lápiz. | The two illustrators drew portraits of themselves in pencil. |
| contrast | Los dos ilustradores se retrataron el uno al otro con lápiz. | The two illustrators drew portraits of each other in pencil. |

Same subject, same verb, same setting; only the explicit cue differs. `se` is a direct-object clitic of `retratar` in both.
No medium beyond pencil is assumed. The earlier `saludarse` pair is removed.

## 5. FIX-01 changes

- Usage replaced by the TL-authored text verbatim (whitespace-normalized equality checked); "means she put on the coat",
  no ownership or intentional self-performance claim. 325 words.
- Reference pair replaced as above.
- C01 "the person photographed"; C02 "On the ordinary reading, the nails are the speaker's."; C04 EN "gave themselves a
  score"; C06 notes `enviamos` present or preterite; C10 "both the person doing the drawing and the person depicted";
  C16 scopes completeness to `todo el café` in this affirmative sentence.
- Ledger reflexive claim: body-part pattern now states the noun is direct object and the clitic indirect object; tonic
  reinforcement conditioned on the subject actually performing the action; optional reinforcement of the clitic separated
  from optional `mismo` in tonic doubling; person/number/gender agreement of `a mí/ti/sí` forms stated.
- Ledger reciprocal claim: `entre`+pronoun matches person/number while `uno/otro` matches number and appropriate gender;
  adverbs invariable; no universal `a`; non-exhaustive-pair and non-simultaneity framed as interpretation limits.
- NGLE §16.5 note corrected: the second pattern agrees in number and gender, not person.

## 6. Essential qualifications → actual text

Each fragment is a literal substring of a final field.

| Requirement | Exact fragment (field) | Kind |
|---|---|---|
| Reflexive core | "A reflexive clitic refers back to the subject" (usage) | quote |
| Direct object | "me is the direct object" (usage) | quote |
| Body part vs clitic role | "the hand is the direct object and se is the indirect object" (usage) | quote |
| English omission, no ownership | "Marta se puso el abrigo means she put on the coat" (usage) | quote |
| Spelling not decisive | "do not decide the reading by themselves" (usage) | quote |
| Nonreflexive `me` | "so me is not reflexive" (usage) | quote |
| `se` both numbers | "Se serves both third-person numbers" (usage) | quote |
| `usted/ustedes` | "including usted and ustedes with third-person agreement" (usage) | quote |
| Unexpressed subject | "The subject can be unexpressed" (usage) | quote |
| Reinforcement optional | "are not generally required" (usage) | quote |
| Reinforcement conditioned | "appropriate when the subject actually performs the action" (usage) | quote |
| Emphatic `él mismo` | "is not a reflexive object" (usage) | quote |
| Reciprocal core | "link participants who act on one another" (usage) | quote |
| Direct/indirect roles | "ayuda as direct object and se as indirect object" (usage) | quote |
| Collective | "a singular collective can also allow reciprocity" (usage) | quote |
| Non-exhaustive, non-simultaneous | "need not involve every possible pair or happen simultaneously" (usage) | quote |
| Same forms can be reflexive | "The same clitic forms can be reflexive" (usage) | quote |
| Cues | "mutually (mutuamente), uno/otro expressions and entre phrases" (usage) | quote |
| Cue agreement | "Mutuamente is invariable; uno/otro expressions agree in number and, where appropriate, gender" (usage) | quote |
| Person agreement for `entre` | "Use entre nosotros for first-person plural and entre sí for third-person" (usage) | quote |
| Context may leave it open | "Context can resolve the reading or leave it open" (usage) | quote |
| `pelearse` | "can convey mutual conflict without a reciprocal-object clitic" (usage) | quote |
| Other uses | "Passive, impersonal, change-of-state and aspectual se are other uses" (usage) | quote |

## 7. Tests actually run (three levels + near-verbatim source check)

| Level | Test | Result |
|---|---|---|
| 1 — full record | 17 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 359 prior records inside `usage` | **0** |
| 1 — full record | 19 core records vs 359 prior | **0 clashes** |
| 2 — sentence/turn | 17 case components inside `usage` | **0** |
| 2 — sentence/turn | new units vs 384-unit prior component corpus | **0** |
| 3 — annotated span | 16 substantive `links[].text` spans inside `usage` | **0** |
| 3 — annotated span | spans equal to a prior record/component | **0 / 0** |
| 3 — annotated span | spans equal to a source exemplar | **0** |
| Near-verbatim | substantive learner units vs 142 source units, exact/containment/word-dropped/ratio ≥0.85 | **0** |
| Overlay | `validate_submission` | PASS |
| Structure | IDs/ES/order; statuses; spans; negative allowlist; refs; C09 two IDs and two readings | PASS |
| Source copy | ledger sentences copied | **0** |

The near-verbatim pass checks each learner unit and its variants with 1–3 leading words dropped, which is the pattern that
exposed the earlier `Me miro en el espejo` copy (source `Yo me miro en el espejo`). That string is now absent. Units that are
only cue labels (`el uno al otro`, `la una a la otra`) legitimately match source labels and are excluded from the substantive
count; a raw run reports 35 such cue-only matches, listed as method limitation rather than defect.

## 8. Source ledger (generated from source-map.json)

| source id | page | cited sections |
|---|---|---|
| `dpd-se` | DPD `se` | §1a–d, §2.1a–b |
| `gtg-reflexivo` | GTG `pronombre reflexivo` | definition and complementary information |
| `gtg-reciproco` | GTG `pronombre recíproco` | definition and complementary information (incl. `pelearse`) |
| `ngle-16-5` | NGLE §16.5 | §16.5a–h |
| `ngle-16-4` | NGLE §16.4 | §16.4b, c, n, o, p, q |

All five fetched this turn from the ASALE mirror (HTTP 200) and read; ledger prose is original paraphrase.

## 9. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it cannot prove absence of every
  paraphrase and is reported as a check, not a guarantee.
- Source-exemplar extraction covers italicised runs in the five fetched pages only.
- C13–C16 give one reading each; the aspectual use in C16 is not treated as settled.
- The prefix `se` alone is not treated as proof of a lexical pronominal verb (e.g. `retratarse` in the reference pair is not
  classified as lexical merely from notation).
- No frequency or dialect claim.
