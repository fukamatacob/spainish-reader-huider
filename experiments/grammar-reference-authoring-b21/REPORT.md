# GRAMMAR-REFERENCE-AUTHORING-B21 — REPORT

Batch: B21. Topic: `tense.present-frames`. Base: `8831b4c6bf81639c99dc6dd8cead95eecd74ac53` (B20 FIX-01 accepted).
Branch: `task/grammar-reference-authoring-b21`. Worktree: `ReaderHuider-grammar-reference-authoring-b21`.
Files: `experiments/grammar-reference-authoring-b21/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema change, no edits to earlier content.

All numbers below are generated from the final `batch.json` / `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`tense.present-frames`) |
| Claim IDs | 4 local (`current`, `habitual`, `scheduled`, `historical`) |
| Fixed cases | 18, `P21-C01`…`P21-C18`, exact strings and order |
| linked / ambiguous / negative | 13 / 1 / 4 |
| Sources | 3 |
| Entry usage | 326 words (TL draft used verbatim) |

**Canonical equivalence (per GO).** The catalog maps `tense.present-frames.scheduled` to
`tense.future-time.futurate-present`. The local claim ID `scheduled` is used throughout; this is not a fifth variant, and the
future-time article will cross-reference the shared reading rather than double-count it. The catalog was not edited.

## 2. Claim distribution (generated from batch.json)

| claim ID | unambiguous positive | including ambiguous C14 |
|---|---|---|
| current | 4 | 5 |
| habitual | 3 | 4 |
| scheduled | 3 | 3 |
| historical | 3 | 3 |

Every linked case carries one claim ID. C14 is the only `ambiguous` case: one link with `["current","habitual"]` and two
readings.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P21-C01 | linked | current | En este momento oigo un zumbido |
| P21-C02 | linked | current | Mientras hablamos, la grúa levanta el contenedor |
| P21-C03 | linked | current | Este mes vivo en casa de mi hermana |
| P21-C04 | linked | current | Ahora necesito una contraseña |
| P21-C05 | linked | habitual | Cada jueves, el panadero reparte los pedidos |
| P21-C06 | linked | habitual | Cuando llueve, mi abuelo guarda las macetas |
| P21-C07 | linked | habitual | Normalmente reviso las facturas |
| P21-C08 | linked | scheduled | la primera charla comienza a las nueve |
| P21-C09 | linked | scheduled | El próximo miércoles firmamos el contrato |
| P21-C10 | linked | scheduled | El mes que viene nos mudamos |
| P21-C11 | linked | historical | En 1924, la cooperativa abre su primera tienda y dos años después inaugura un almacén |
| P21-C12 | linked | historical | En 1987, la investigadora presenta el prototipo |
| P21-C13 | linked | historical | de pronto se apagan las luces |
| P21-C14 | ambiguous | current, habitual | Riego las plantas |
| P21-C15 | negative | — | revisé |
| P21-C16 | negative | — | abrirán |
| P21-C17 | negative | — | encuentres |
| P21-C18 | negative | — | estoy ordenando los recibos |

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | En este instante, el técnico ajusta el microscopio. | At this moment, the technician is adjusting the microscope. |
| contrast | Mañana a esta hora, el técnico ajusta el microscopio. | Tomorrow at this time, the technician will adjust the microscope. |

Same subject, predicate and present morphology; only the temporal anchor differs. The second is prospective and carries no
guarantee. The grammatical masculine in `el técnico` is not extended to any claim about the person.

## 5. Essential qualifications → actual text

Each fragment is a literal substring of the final `usage` (checked programmatically).

| Requirement | Exact fragment | Kind |
|---|---|---|
| Present is not always "now" | "does not always describe something happening at this exact instant" | quote |
| Current event | "A current reading may report an event as it happens" | quote |
| Extended present | "a state or situation that extends over the present period" | quote |
| Not working now | "The person need not be working at the moment of speaking" | quote |
| Not permanent | "A present state need not be permanent" | quote |
| Simple vs progressive | "English may use a simple present or a progressive depending on the meaning" | quote |
| Not interchangeable | "the two constructions are not interchangeable everywhere" | quote |
| Habitual | "describes a recurring practice, not one particular occurrence" | quote |
| Frequency optional | "an explicit frequency expression is not required" | quote |
| Routine not now | "A routine need not be occurring right now" | quote |
| Property neighbouring | "is another use of the present and is not literally a repeated action" | quote |
| Prospective anchor | "A future time expression or an established plan" | quote |
| No guarantee | "this does not guarantee that the event will take place" | quote |
| Historical | "the present can refer to an earlier time" | quote |
| Date or discourse anchor | "A date or a preceding passage can establish the past viewpoint" | quote |
| Narrative shift | "a narrative may switch between past and present forms" | quote |
| English may keep it | "English may retain the historical present or use the past" | quote |
| Morphology unchanged | "Neither reading changes the Spanish verb into past morphology" | quote |
| Open bare form | "A bare present form can leave the distinction open" | quote |
| Directive outside | "including commands expressed with the indicative, are outside this article's four-way contrast" | quote |

## 6. Tests actually run

Parsed final JSON; normalization is NFC, casefold, whitespace collapse and final-punctuation removal. Components split at
sentence and turn boundaries with inverted marks stripped.

| Level | Test | Result |
|---|---|---|
| 1 — full record | 18 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 378 prior records inside `usage` | **0** |
| 1 — full record | 20 core records vs 378 prior | **0 clashes** |
| 2 — sentence/turn | 18 case components inside `usage` | **0** |
| 2 — sentence/turn | new units vs 403-unit prior component corpus | **0** |
| 3 — annotated span | 18 spans (15 substantive, 3 short: `revisé`, `abrirán`, `encuentres`) | **0 in usage / prior / source** |
| Near-verbatim | substantive learner units vs 88 source units, with 1–3 leading words dropped and ratio ≥0.85 | **0** |
| Inline examples | six usage illustrations vs prior/current/spans/source | **0 / 0 / 0 / 0** |
| Overlay | `validate_submission` | PASS |
| Structure | IDs/ES/order; 13/1/4; C14 two IDs + two readings; other cases no readings | PASS |
| Source copy | ledger sentences copied | **0** |
| English | no concatenated alternatives or pipe/plus strings in `en` | PASS |

The six inline usage illustrations (`Te escucho desde el pasillo`, `Durante esta temporada trabajo en el puerto`,
`Los martes practico con el coro`, `El vidrio deja pasar la luz`, `El próximo lunes comienza la mudanza`,
`En 1932, el taller cambia de dueño`) were each checked individually against prior records, current records, annotated spans
and source exemplars: zero matches. The usage matches the TL draft verbatim after whitespace collapse.

## 7. Source ledger (generated from source-map.json)

| source id | page | cited sections |
|---|---|---|
| `ngle-23-5` | NGLE §23.5 | §23.5a, d–k |
| `ngle-23-6` | NGLE §23.6 | §23.6a–d, l, n, o |
| `gtg-presente` | GTG `presente de indicativo` | definition and complementary information |

All three fetched this turn from the ASALE mirror (HTTP 200) and read. The prospective claim states the general need for a
future anchor while recording the sources' rare exceptions; nothing claims an explicit adverb is always required.

## 8. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers italicised runs in the three fetched pages only.
- C16's synthetic future is prospective in meaning but excluded because its morphology is future; C18's `estoy` is present
  indicative inside the progressive periphrasis, so the case is excluded topic-relatively, not called ungrammatical.
- Generic properties and directive uses are neighbouring distinctions, not additional claims.
- No frequency or dialect claim.
