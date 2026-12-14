# GRAMMAR-REFERENCE-AUTHORING-B30 — REPORT

Batch: B30. Topic: `agreement.nominal`. Base: `7b02f1df299312f1772a923fbacf5fab5d02b0fb` (B29/FIX-01 accepted).
Parent status: B30, first submission.
Branch: `task/grammar-reference-authoring-b30`. Worktree: `ReaderHuider-grammar-reference-authoring-b30`.
Files: `experiments/grammar-reference-authoring-b30/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`agreement.nominal`) |
| Local claim IDs | 5 (`noun-adjective-agreement`, `referent-disambiguation`, `subject-verb`, `person-reference`, `coordinated-agreement`) |
| Fixed cases | 19, `P30-C01`…`P30-C19`, exact strings and order |
| linked / negative | 15 / 4 |
| Sources | 3, **all read directly** |
| Entry usage | 330 words (limit 220–350) |

`subject-verb` and `coordinated-agreement` are recognition diagnostics, as the catalog marks them, not independent readings;
the other three are pedagogical reading contrasts. One target claim per case; a construction may show more than one pattern
and no precedence is defined.

## 2. Preflight collision screen (run before authoring)

The TL had not screened the new B30 strings. Before writing anything, all 21 core records, the 8 learner illustrations and
the 2 reference records were checked against the full prior corpus (553 records, 441 unique spans, 710 normalized
components) for exact match, component match, span match, one- and two-word tail/leading deletion, and a token-ratio scan
at ≥0.85 over four or more words:

| Screen | Result |
|---|---|
| 19 fixed records — exact/component/span/near | **0** each |
| 2 reference records — exact/component/span/near | **0** each |
| 8 learner illustrations — exact/component/span/near | **0** each |
| Ratio scan ≥0.85 | **0** |

No collision occurred, so no fixed case was changed and no TL replacement was needed.

## 3. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| noun-adjective-agreement | 3 |
| referent-disambiguation | 3 |
| subject-verb | 3 |
| person-reference | 3 |
| coordinated-agreement | 3 |

## 4. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P30-C01 | linked | noun-adjective-agreement | las mantas secas |
| P30-C02 | linked | noun-adjective-agreement | El mapa estaba doblado |
| P30-C03 | linked | noun-adjective-agreement | dos sillones cómodos |
| P30-C04 | linked | referent-disambiguation | el catálogo de las esculturas que estaban dañadas |
| P30-C05 | linked | referent-disambiguation | la funda del violín que estaba rota |
| P30-C06 | linked | referent-disambiguation | el registro de las parcelas que figuraban a nombre de Inés |
| P30-C07 | linked | subject-verb | La llave de los cajones desapareció |
| P30-C08 | linked | subject-verb | esperaban tres excursionistas |
| P30-C09 | linked | subject-verb | Los cables de la lámpara quedaron sueltos |
| P30-C10 | linked | person-reference | Usted necesita |
| P30-C11 | linked | person-reference | Los músicos ensayamos |
| P30-C12 | linked | person-reference | Eva y yo reservaremos |
| P30-C13 | linked | coordinated-agreement | La mochila y el saco estaban mojados |
| P30-C14 | linked | coordinated-agreement | una bandeja y una jarra agrietadas |
| P30-C15 | linked | coordinated-agreement | La conservación y restauración del mosaico requiere paciencia |
| P30-C16 | negative | — | clima |
| P30-C17 | negative | — | la fotografía de la estatua que estaba junto al estanque |
| P30-C18 | negative | — | rápidamente |
| P30-C19 | negative | — | Quizá |

Spans carry the governing words the GO specified. C01–C03 keep their noun and adjective; C04–C06 keep the whole competing
group plus the relative; C07–C09 keep subject head and finite verb; C10–C12 keep the subject form and verb; C13–C15 keep
the full coordination and predicate. C16 tags `clima` only, so the article agreement elsewhere in the phrase is not
recorded as a negative. C18 and C19 tag the invariable adverb only.

Four spans are under three words: `Usted necesita`, `clima`, `rápidamente`, `Quizá`. Each is exactly the unit the case is
about — the address form with its verb, the gender-bearing lexical noun, and two invariant adverbs — and the GO names
these focused spans explicitly. All other spans are three words or longer. No case has `readings`, and the four negative
links carry only `start`, `end` and `text`.

## 5. Reference pair

| | Spanish | English |
|---|---|---|
| example | Compró una alfombra y una cortina estampadas. | Someone bought a patterned rug and a patterned curtain. |
| contrast | Compró una alfombra y una cortina estampada. | Someone bought a rug and a patterned curtain. |

The GO rejected the earlier `La chaqueta y el chaleco` records with the words "NO: these would not contrast agreement";
only the two normative records above are used. The subject is unexpressed and has no gender. The distinction says the plural
describes both distinct items, the singular normally attaches to the nearest noun in this concrete context, and the
singular does not establish that the rug was plain. No categorical rule is drawn for every coordination.

## 6. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Agreement as a connector | "Agreement helps a reader connect words that belong together" |
| Feminine plural illustration | "Compré unas bufandas gruesas" |
| Grammatical gender, not word shape | "El problema parece complicado" / "despite its ending in a" |
| Adjectives with one form | "has the same singular form for masculine and feminine nouns" |
| Ordinary agreement, not a unique-referent test | "not a test that fixes a unique referent" |
| Agreement identifies a referent | "Encontré el estuche de las gafas que estaban sucias" |
| Identical features stay ambiguous | "agreement alone cannot settle the connection" |
| Subject head, not nearer complement | "El motor de las lanchas falló" |
| Subject after the verb | "Llegaron dos paquetes" / "Position alone does not identify it" |
| *usted* = third-person form | "Usted conoce el camino" |
| First plural includes speaker | "Los vecinos organizamos una colecta" |
| Hearer membership unresolved | "It does not tell us whether the listener belongs to the group" |
| Shared plural adjective | "En el almacén había una caja y un barril vacíos" |
| Masculine plural is grammatical | "does not describe the containers as male" |
| Singular may modify only the last | "A singular adjective after the second noun can instead describe that noun alone" |
| Conceptual unit | "coordinated expressions form a conceptual unit" |
| Structure before treating a match as proof | "Read the structure before treating a matching ending as proof of the intended referent" |

The draft is used as written. The only additions are the explicit qualifier that this is ordinary agreement rather than a
unique-referent test, and the sentence noting that the mixed-gender masculine is grammatical rather than a description of
people, which the GO's C13 note requires. No illustration was replaced, because none collided or resembled a source
exemplar.

## 7. Substantive verification

Each statement was compared directly with the cited passage.

| Claim in the batch | Source basis | Verdict |
|---|---|---|
| Nominal agreement is gender and number; verbal is person and number | DPD §1a, §1b | correct |
| Adjective follows grammatical gender, not sex | DPD §1a; the batch states it as grammatical gender and never maps it to people | correct |
| Some adjectives have one form for both genders | DPD §1a lists agreement with adjectives without a gender contrast; the learner example *útil* is a standard invariant adjective | correct |
| A mismatch rules out a candidate | NGLE §44.8s (predicative and relative inflection discard a noun) | correct |
| Identical features leave ambiguity; proximity is not decisive | NGLE §44.8t ("depende de criterios discursivos o pragmáticos cuando los demás factores no proporcionan una única respuesta"; nearest is frequent but not decisive) | correct; the batch says nearest "often but not always" |
| Verb agrees in person and number, not gender | §33.6a (number and person), DPD §1b | correct |
| Agreement target is the subject head, not a nearer complement | §33.6a (features of the subject) with DPD §1b; the C07, C09 examples test the head against the complement | correct |
| Subject may follow the verb | §33.6a and the word-order material; C08 is the standard postverbal subject | correct |
| *usted* = third person grammatically, second in discourse | §33.6b ("segunda persona del discurso … tercera de las personas gramaticales") | correct |
| First plural includes speaker, not necessarily hearer | §33.6b and the human-plural first-person agreement it describes | correct |
| Human plural nominal can take first/second agreement | §33.6b ("Los estudiantes no estábamos de acuerdo") | correct |
| Distinct conjuncts → plural; mixed gender → masculine | DPD §2a, §2b, §3.4a | correct |
| Postposed singular may modify only the last conjunct | DPD §3.4a ("solo es blanca la mantilla") | correct |
| Nearest agreement licensed for a conceptual unit | DPD §3.1 (nouns conceived as a unit), §4.1a (verb may be singular if elements are a unity) | correct; the batch says the plural is not impossible |
| Two descriptions of one entity take singular | DPD §3.4b ("el adjetivo solo puede ir en singular") | correct |

The batch never claims agreement proves one referent, and the learner uncertainty states the limit directly.

## 8. Pronoun and gender

No gendered English pronoun appears in any case, the pair, the distinction, the usage or the entry fields; the pronoun
check reports none. C08 uses *hikers* for `excursionistas`, whose gender the Spanish does not mark. C10 uses *you* for
`Usted`, which addresses the hearer. C14 uses *someone* because the buyer's gender is unexpressed. C11 and C12 use first
plural *we* / *I* exactly as the Spanish verb requires. Nobody's identity, gender or location is invented, and C13's
masculine plural is described as grammatical rather than as a statement about the objects or people.

## 9. Tests actually run

### 9a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 9b. Independent local source-map integrity check — reported separately

| Invariant | Actual result |
|---|---|
| Unique topic / claim IDs | 1 topic, 5 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **5/5 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **3/3** |
| Index or unavailable records supporting a claim | **0** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **3 — all `direct`** |

This check is separate from the overlay, per B23/FIX-01, and imports nothing from the validator.

### 9c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 19 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 553 prior records inside `usage` | **0** |
| 1 — full record | 21 core records vs 553 prior | **0 clashes** |
| 2 — sentence | case components inside `usage` | **0** |
| 2 — sentence | new units vs prior corpus (records + 710 components + 441 prior spans) | **0** |
| 3 — annotated span | 19 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **4**, listed and justified in §4 |
| Learner illustrations | 8 draft illustrations present verbatim; = prior record / prior span / source | **8 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 172 source units (≥4 words) across three pages, leading-word deletion + containment + ratio ≥0.85; plus a broader ratio scan at ≥0.72 | **0 at either threshold** |
| Structure | IDs, strings, order, 15 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner field | canonical topic IDs or claim slugs in learner text | **0** |
| Usage words | exact whitespace split | **330** |

Corpus totals actually used: **553** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B29 486) and **443** prior annotated spans (441 unique). These match
the GO's stated 553 records and 443 spans.

## 10. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `dpd-concordancia` | DPD 2nd ed., *concordancia* | §1a, §1b, §2a, §2b, §2c, §3.1, §3.4a, §3.4b, §4.1a, §4.1b |
| `ngle-33-6` | NGLE §33.6 | §33.6a, §33.6b |
| `ngle-44-8` | NGLE §44.8 | §44.8s, §44.8t |

Three records, one per page. The DPD mirror is recorded inside the single `dpd-concordancia` record as `retrieved_url`, not
as a duplicate record. Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields, and no
source exemplar is used as a learner example.

## 11. Source access — actual gaps

| Source | URL used | Fetch result |
|---|---|---|
| DPD *concordancia* | `https://www.rae.es/dpd/concordancia` | **HTTP 403** to the fetcher |
| DPD *concordancia* | `https://temporalweb.asale.org/dpd/concordancia` | **HTTP 200**, full entry read (9,391 words extracted) |
| NGLE §33.6 | `temporalweb.asale.org/…la-concordancia-sujetoverbo…` | **HTTP 200**, full text read |
| NGLE §44.8 | `temporalweb.asale.org/…el-antecedente-de-las-relativas` | **HTTP 200**, full text read |

The DPD record is `access: "direct"` because the full text was retrieved and read from the RAE-ASALE mirror, and that URL
is stored in `retrieved_url`; the 403 on the primary host is stated in the record's `limit`. No record is marked `index`,
no evidence was held, and nothing was fabricated. No PCIC record is present and no PCIC verification is claimed.

## 12. Boundaries observed

C16 tags the lexical noun `clima` alone: its gender is lexical and this focused span contains no agreeing adjective or
finite verb, so it is outside the contrast; the article agreement exists elsewhere in the phrase and is deliberately not
tagged as a negative. C17 tags the full phrase: `fotografía` and `estatua` are both feminine singular, so the relative
verb gives no decisive cue and both readings remain possible — a negative for successful referent disambiguation, not for
grammatical agreement. C18 is an invariable adverb and C19 an epistemic adverb; neither carries agreement. C15's singular
verb is compatible with a conceptual unity; the batch does not claim the plural is impossible or that the two activities
are identical. No comprehensive gender lexicon, no quantified-head agreement, no full pronoun or relative paradigm, no
address-system ranking, no adjective-position taxonomy, and no frequency or dialect-wide conclusions.

## 13. Scope of the checks (TL note from B27)

There is no off-topic mechanical check in this batch. The checks are the ones that apply to agreement — noun and
adjective forms, subject head, person, coordination and competing antecedents — plus the standard integrity, uniqueness,
verbatim and pronoun gates.

## 14. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio at two thresholds); it is a check,
  not proof of exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the three fetched pages only, so 172 substantive units is a floor.
- The pronoun check is pattern-based over a defined trigger list; it covers every case here but is not a general Spanish
  gender analyser.
- The DPD entry was read through the ASALE mirror because the primary host blocks automated fetches; the text is the same
  entry, and this is stated rather than glossed over.
- The five labels are pedagogical. A sentence can illustrate more than one, and the batch defines no precedence.
