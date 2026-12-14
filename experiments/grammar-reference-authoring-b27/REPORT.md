# GRAMMAR-REFERENCE-AUTHORING-B27 — REPORT

Batch: B27. Topic: `address.systems`. Base: `64721db1e54d7a2773df9ac79ab0daaaae9a1d0b` (B26 accepted). Parent status:
B27, first submission.
Branch: `task/grammar-reference-authoring-b27`. Worktree: `ReaderHuider-grammar-reference-authoring-b27`.
Files: `experiments/grammar-reference-authoring-b27/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`address.systems`) |
| Local claim IDs | 3 (`familiar-address`, `deferential-address`, `group-inclusion`) |
| Fixed cases | 16, `P27-C01`…`P27-C16`, exact strings and order |
| linked / negative | 12 / 4 |
| Sources | 5, **all read directly** |
| Entry usage | 346 words (limit 220–350) |

## 2. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| familiar-address | 4 |
| deferential-address | 4 |
| group-inclusion | 4 |

Each linked case carries exactly one claim ID; negative links carry none. No `ambiguous` case, no `readings` field.

## 3. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P27-C01 | linked | familiar-address | Tú conoces bien este sendero, Pablo |
| P27-C02 | linked | familiar-address | Vos tenés la última versión del plano |
| P27-C03 | linked | familiar-address | Vosotras preparáis el desayuno, chicas |
| P27-C04 | linked | familiar-address | Tú eliges la película |
| P27-C05 | linked | deferential-address | Señora Rivas, ¿usted necesita otra copia? |
| P27-C06 | linked | deferential-address | Doctor, ¿usted conoce los resultados del análisis? |
| P27-C07 | linked | deferential-address | Señores delegados, ustedes disponen de diez minutos para intervenir |
| P27-C08 | linked | deferential-address | Disculpe, ¿usted sabe dónde queda la oficina de correos? |
| P27-C09 | linked | group-inclusion | Tú y yo formamos el equipo; nosotros revisaremos las solicitudes |
| P27-C10 | linked | group-inclusion | Mi hermana y yo viajaremos el lunes; tú te quedas aquí |
| P27-C11 | linked | group-inclusion | Vosotros tres, tú y tus dos hermanos que viven fuera, sois los propietarios del terreno |
| P27-C12 | linked | group-inclusion | Ustedes tres, los dos que están aquí y Clara, que hoy no ha venido, forman el grupo de trabajo |
| P27-C13 | negative | — | Ella conoce la contraseña del ordenador |
| P27-C14 | negative | — | Los autobuses salen de esta plaza |
| P27-C15 | negative | — | Yo preparo la ensalada |
| P27-C16 | negative | — | Si tienes fiebre, conviene descansar |

C04 links the `tú` clause only; the second clause is a separate first-person statement. C09 and C10 link both clauses
because the antecedent in the first disambiguates the group. C11 and C12 link the full apposition and predicate, because the
apposition is what establishes membership. Each negative link contains only `start`, `end`, `text`.

## 4. Reference pair

| | Spanish | English |
|---|---|---|
| example | ¿Tú recuerdas el número de la reserva? | Do you remember the reservation number? |
| contrast | ¿Usted recuerda el número de la reserva? | Do you remember the reservation number? |

Both English strings are identical, as the GO requires: English *you* does not encode the contrast. The distinction names
the familiar singular form with second-person agreement versus the conventionally respectful form with third-person
agreement, states that neither guarantees an actual degree of familiarity, and that the respectful form does not by itself
prove a different social status.

## 5. Required qualifications → actual learner text

Each fragment is a literal substring of the final `usage`, verified programmatically.

| Requirement (GO) | Exact fragment |
|---|---|
| Discourse person vs verb person | "Spanish distinguishes the person being addressed from the grammatical person of the verb" |
| English *you* is underspecified | "English you may correspond to several Spanish forms" |
| Familiar singular | "Tú is a familiar singular form of address" |
| *vos* for one addressee | "vos is also used for one addressee" |
| Voseo varies, no universal model | "Voseo varies, so do not assume that every use of vos has these same endings" |
| Familiar plural | "Vosotros and vosotras address a group in varieties that use the familiar plural" |
| Third-person agreement | "takes third-person verb agreement" |
| Spain plural contrast | "In most of Spain, ustedes contrasts with the familiar plural" |
| American *ustedes* covers both | "serves for familiar and respectful plural address alike" |
| Convention, not measurement | "proves intimacy or distance" |
| *usted* in close relationships | "usted can also be used between people who are close" |
| Inclusion/exclusion | "can include or exclude the listener" |
| *contigo* reading | "the listener accompanies the group" |
| *sin ti* reading | "the listener does not" |
| Listener ordinarily outside | "the listener is ordinarily outside the group referred to by nosotros" |
| Explicit inclusion possible | "other contexts can explicitly include the listener" |
| Pronoun does not encode it | "The pronoun itself does not encode this difference" |
| Absent participant | "can also include someone absent from the exchange" |
| Coordinated subject = agreement | "The coordinated subject illustrates group agreement" |
| Pronoun alone can include absent | "the pronoun alone can likewise take in absent participants" |
| At least one addressee | "In ordinary group reference at least one member is an addressee" |
| Sociative qualification | "may not literally include the speaker" |

## 5a. Draft refinement applied

The GO's refinement is implemented rather than the original draft wording:

- The `contigo` / `sin ti` pair no longer claims the listener is not a member of `nosotros`. It says the listener
  **accompanies the group** in the first and **does not** in the second, and that in both the listener is *ordinarily
  outside* the group referred to by `nosotros`, with other contexts able to include the listener explicitly.
- The coordinated-subject examples are explicitly framed as illustrating **group agreement**, with a separate statement
  that the pronoun alone can take in absent participants, supported by §16.2q rather than by the coordinated subject.
- No absolute claim that every plural use literally includes speaker or addressee; the sociative author plural is stated as
  a qualification ("may not literally include the speaker").

## 6. Pronouns and gender

| Case | English | Spanish evidence | Verdict |
|---|---|---|---|
| P27-C13 | She | `Ella` — explicit feminine pronoun | OK |
| all others, the pair and all entry fields | none | — | no gendered English pronoun |

`vosotras` / `chicas` (C03), `señora` (C05) and `hermana` (C10) are rendered naturally without inventing identity. C11's
brothers are explicitly masculine in the Spanish. No case combines `le`/`les` with a gendered English pronoun. Nobody's
location, relationship or identity is invented.

## 7. Terminology check (B26 defect class)

B26 was accepted with a defect: the `te` of `llévate` (from *llevarse*) was described as a reflexive pronoun. B27 contains
no pronominal-verb component at all, and a dedicated check confirms **zero** occurrences of reflexivity wording
("reflexive"/"reflexivo") in the usage, function, uncertainty, pair distinction and all sixteen explanations. The checked
pronominal-form list is empty for this batch, so the check is a guard rather than a live constraint here.

## 8. Tests actually run

### 8a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 8b. Independent local source-map integrity check — reported separately

| Invariant | Actual result |
|---|---|
| Unique topic / claim IDs | 1 topic, 3 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **3/3 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **5/5** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **5 — all `direct`, no `index` records** |

All five fetched (HTTP 200) and read: NGLE §16.1 (a–b), §16.15 (a–f, q–u, v), §16.2 (n, ñ, q–u), §4.7 (a–b), and PCIC A1–A2
§7.1.1 read directly in the inventory. The PCIC regional wording is interpreted against §16.15q and §16.2q rather than
relied on alone, as the GO instructs.

### 8c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 16 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 496 prior records inside `usage` | **0** |
| 1 — full record | 18 core records vs 496 prior | **0 clashes** |
| 2 — sentence/turn | case components inside `usage` | **0** |
| 2 — sentence/turn | new units vs 600+ prior corpus (records + components + 390 prior spans) | **0** |
| 3 — annotated span | 16 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **0** |
| Learner illustrations | 8 TL illustrations present verbatim; = prior record / prior span / source | **8 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 582 source units across five pages, leading-word deletion + containment + ratio ≥0.85 | **0** |
| Structure | IDs, strings, order, 12 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner fields | canonical IDs in `uncertainty` | **0** |

Corpus totals actually used: **496** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B26 429) and **392** prior annotated spans (390 unique). These match the
GO's expected 496 records and 392 spans.

## 9. On regional wording

The learner text names "American Spanish", "Hispanic America" and "most of Spain". These are **scope** statements the GO
itself requires, not frequency or ranking claims — the batch contains no "more common", "more frequent", "most speakers",
percentage or register wording. The audit flags ranking vocabulary rather than place names for exactly this reason. Following
the B22 review note, no comparison beyond what the GO's scope requires is added.

## 10. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-16-1` | NGLE §16.1 | §16.1a, b |
| `ngle-16-15` | NGLE §16.15 | §16.15a–f, q, r, t, u, v |
| `ngle-16-2` | NGLE §16.2 | §16.2n, ñ, q, r, s, t, u |
| `ngle-4-7` | NGLE §4.7 | §4.7a, b |
| `pcic-a1` | PCIC A1–A2 §7.1.1 | subject pronoun forms and participants |

Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields.

## 11. Boundaries observed

Third-person pronoun (C13), third-person noun subject (C14) and first-person singular (C15) are not address. C16's second
singular has an ordinary generic reading in general advice, with the alternative actual-address reading acknowledged. Voseo
morphology in detail, the possessive and clitic paradigms, and a generic second-person taxonomy remain outside scope; the
existing voseo article is not duplicated.

## 12. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the five fetched pages only, so 582 units is a floor.
- The pronoun check is pattern-based over a defined trigger list; it covers every case here but is not a general Spanish
  gender analyser.
- Regional and social observations are reported as documentation, not as rules for any individual speaker, and no
  country-by-country social model is offered.
