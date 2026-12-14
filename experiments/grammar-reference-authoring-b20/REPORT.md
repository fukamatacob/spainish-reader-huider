# GRAMMAR-REFERENCE-AUTHORING-B20 — REPORT

Batch: B20. Topic: `se.reciprocal-reflexive`. Base: `488a5a1ed87c88d8570e41b129107359035dd45c` (B19 FIX-01 accepted).
Branch: `task/grammar-reference-authoring-b20`. Worktree: `ReaderHuider-grammar-reference-authoring-b20`.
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
| Entry usage | 333 words |

## 2. Claim distribution (generated from batch.json)

| claim ID | unambiguous positive | including ambiguous C09 |
|---|---|---|
| reflexive | 5 | 6 |
| reciprocal | 5 | 6 |

Both claims have unambiguous positive coverage. Every linked case carries exactly one claim ID. C09 is the single
`ambiguous` case: one link with both claim IDs and two `readings`.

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

C09 readings: "each brother drew the other (reciprocal)" / "each brother drew himself (reflexive)". Its `en` gives one
natural reading and its explanation names the other; no preference is forced by the supplied sentence.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | Los primos se saludaron a sí mismos en el vídeo. | The cousins greeted themselves in the video. |
| contrast | Los primos se saludaron el uno al otro en la estación. | The cousins greeted each other at the station. |

Same predicate (`saludarse`) and same plural subject, distinguished only by the explicit cue; it does not reuse the fixed
brothers pair.

## 5. Essential qualifications → actual text

Each fragment is a literal substring of a final field (checked programmatically).

| Requirement | Exact fragment (field) | Kind |
|---|---|---|
| Reflexive core | "A reflexive clitic says subject and affected participant are the same" (usage) | quote |
| Direct vs indirect object | "body part as direct object and the affected person as indirect object" (usage) | quote |
| English omits the reflexive | "English often omits myself or himself" (usage) | quote |
| Spelling does not decide | "The spelling me, te, se, nos, os does not decide" (usage) | quote |
| `me` can be nonreflexive | "but not in Ella me peinó" (usage) | quote |
| `se` both numbers, `usted` | "Se covers both third-person numbers; usted or ustedes takes it with third-person agreement" (usage) | quote |
| Unexpressed subject | "the subject can be unexpressed" (usage) | quote |
| `a sí mismo` optional | "can make reflexivity explicit but is optional" (usage) | quote |
| Emphatic `él mismo` distinct | "Emphatic él mismo (he in person) is a different use, not a reflexive object" (usage) | quote |
| Action at subject's request | "done at the subject's request, so personal execution is not implied" (usage) | quote |
| Reciprocal core | "two or more participants act on one another" (usage) | quote |
| Plural/coordinated subject | "The subject is normally plural or coordinated" (usage) | quote |
| Collective singular | "a singular collective can allow the reading" (usage) | quote |
| No exclusive reciprocal forms | "Nos, os and se are not special reciprocal forms" (usage) | quote |
| Cues listed | "el uno al otro, unos a otros, entre sí and mutuamente" (usage) | quote |
| Cue matches person | "match the subject's person" (usage) | quote |
| Cue not required; `se` insufficient | "plural se alone does not prove reciprocity" (usage) | quote |
| Lexical verb boundary | "Pelearse describes mutual conflict, but its se belongs to the verb" (usage) | quote |
| Passive boundary | "Passive se (Se vendieron dos bicicletas)" (usage) | quote |
| Impersonal boundary | "impersonal se (Se avisó a los bomberos)" (usage) | quote |
| Change-of-state boundary | "change-of-state like La puerta se abrió" (usage) | quote |
| Aspectual boundary | "Lexical and aspectual se also differ" (usage) | quote |

## 6. Tests actually run (three levels)

Parsed final JSON; normalization is NFC, casefold, whitespace collapse and final-punctuation removal. Components split at
sentence and dialogue-turn boundaries, stripping boundary punctuation including inverted marks.

| Level | Test | Result |
|---|---|---|
| 1 — full record | 17 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 359 prior records inside `usage` | **0** |
| 1 — full record | 19 core records vs 359 prior | **0 clashes** |
| 2 — sentence/turn | 17 case components (≥3 words) inside `usage` | **0** |
| 2 — sentence/turn | new units vs 384-unit prior component corpus | **0** |
| 3 — annotated span | 16 substantive `links[].text` spans inside `usage` | **0** |
| 3 — annotated span | spans equal to a prior record / component | **0 / 0** |
| 3 — annotated span | spans equal to a source exemplar | **0** |
| Overlay | `validate_submission` | PASS |
| Structure | 17 IDs/ES/order; 10 linked, 1 ambiguous, 6 negative; spans; negative allowlist; refs | PASS |
| Ambiguity | C09 two claim IDs on one link, two distinct readings; other cases no `readings` | PASS |
| Source copy | final exemplars vs 151 extracted source exemplars | **0** |
| Source copy | ledger sentences copied | **0** |

The first audit run caught eight reused spans in my own draft article (C02, C03, C06, C09, C11, C13, C14, C15). Those
were replaced with independent examples (`El cocinero se quemó la mano`, `Marta se puso el abrigo`, `Ella me peinó`,
`Las dos vecinas se prestaron un paraguas`, `Se vendieron dos bicicletas`, `Se avisó a los bomberos`, `La puerta se abrió`),
each pre-checked against cases, spans and prior records before use. The rerun is clean.

## 7. Source ledger (generated from source-map.json)

| source id | page | cited sections |
|---|---|---|
| `dpd-se` | DPD `se` | §1a–d, §2.1a–b |
| `gtg-reflexivo` | GTG `pronombre reflexivo` | definition and complementary information |
| `gtg-reciproco` | GTG `pronombre recíproco` | definition and complementary information (incl. `pelearse`) |
| `ngle-16-5` | NGLE §16.5 | §16.5a–h |
| `ngle-16-4` | NGLE §16.4 | §16.4b, c, n, o, p, q |

All five were fetched this turn from the ASALE mirror (HTTP 200) and read; ledger prose is original paraphrase.

## 8. Honest limitations

- The source-exemplar check compares italicised `<em>`/`<i>` runs extracted from five pages; that extraction is not
  exhaustive, so it is an exemplar check, not proof of zero overlap with all source prose.
- C13–C16 give one reading each; the aspectual use in C16 is not presented as settled, and no universal analysis is claimed.
- The article is a focused treatment of argumental reflexive and reciprocal clitics, not a full account of `se`.
- No frequency or dialect claim is made.
