# GRAMMAR-REFERENCE-AUTHORING-B31 — REPORT

Batch: B31. Topic: `determiner.identifiability`. Base: `b8d77fe613f631cfab90d0294320458dc32ce8de` (B30/FIX-01 accepted).
Parent status: B31, first submission.
Branch: `task/grammar-reference-authoring-b31`. Worktree: `ReaderHuider-grammar-reference-authoring-b31`.
Files: `experiments/grammar-reference-authoring-b31/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`determiner.identifiability`) |
| Local claim IDs | 7 (`definite-identifiable`, `indefinite-introduction`, `stressed-a-article`, `inalienable-definite`, `contracted-definite`, `distribution`, `indefinite-associative`) |
| Fixed cases | 25, `P31-C01`…`P31-C25`, exact strings and order |
| linked / negative | 21 / 4 |
| Sources | 7, **all read directly** |
| Entry usage | 316 words (limit 220–350) |

`stressed-a-article`, `contracted-definite` and `distribution` are recognition diagnostics, as the catalog marks them, not
separate semantic readings. One target claim per case; a construction may show more than one pattern, and no precedence is
defined.

## 2. Preflight collision screen (run before authoring)

The TL had not screened the new B31 strings. Before authoring, all 27 core records (25 cases plus the 2 reference records),
the 12 learner illustrations, and the source exemplars were screened against the full prior corpus (574 records, 460
unique spans, 741 normalized components) for exact match, component match, span match, one- and two-word tail/leading
deletion, and a token-ratio scan at ≥0.85 over four or more words:

| Screen | Result |
|---|---|
| 25 fixed records — exact / component / span / near | **0** each |
| 2 reference records — exact / component / span / near | **0** each |
| 12 learner illustrations — exact / component / span / near | **0** each |
| Ratio scan ≥0.85 | **0** |
| Illustrations vs 304 source units | **0** |

No collision occurred, so no fixed case was changed and no TL replacement was needed.

## 3. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| definite-identifiable | 3 |
| indefinite-introduction | 3 |
| stressed-a-article | 3 |
| inalienable-definite | 3 |
| contracted-definite | 3 |
| distribution | 3 |
| indefinite-associative | 3 |

## 4. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P31-C01 | linked | definite-identifiable | Compré un farol. El farol tenía una grieta |
| P31-C02 | linked | definite-identifiable | ¿Dónde dejo estas cajas? —Junto a la báscula |
| P31-C03 | linked | definite-identifiable | Visitamos una imprenta. La recepción estaba vacía |
| P31-C04 | linked | indefinite-introduction | una ardilla entre los helechos |
| P31-C05 | linked | indefinite-introduction | una mesa para seis personas |
| P31-C06 | linked | indefinite-introduction | un ceramista que trabaja en Toledo |
| P31-C07 | linked | stressed-a-article | El águila herida |
| P31-C08 | linked | stressed-a-article | La enorme hacha |
| P31-C09 | linked | stressed-a-article | Las aulas nuevas |
| P31-C10 | linked | inalienable-definite | Me lastimé el tobillo |
| P31-C11 | linked | inalienable-definite | A Julia le revisaron la garganta |
| P31-C12 | linked | inalienable-definite | El niño se secó las mejillas |
| P31-C13 | linked | contracted-definite | Regresamos del muelle |
| P31-C14 | linked | contracted-definite | Llevé los planos al arquitecto |
| P31-C15 | linked | contracted-definite | La salida del túnel |
| P31-C16 | linked | distribution | La pequeña linterna |
| P31-C17 | linked | distribution | el zumbido ese |
| P31-C18 | linked | distribution | aquella butaca |
| P31-C19 | linked | indefinite-associative | En el taller había varios tornos. Un torno necesitaba ajustes |
| P31-C20 | linked | indefinite-associative | Compraron seis copas. Una copa tenía el borde roto |
| P31-C21 | linked | indefinite-associative | En la exposición había numerosos grabados. Un grabado llamó mi atención |
| P31-C22 | negative | — | equipaje |
| P31-C23 | negative | — | Él |
| P31-C24 | negative | — | Lo difícil |
| P31-C25 | negative | — | Su bicicleta |

Each span is exactly the text the GO specified, verified against the GO list. Span boundaries: C01–C03 and C19–C21 take
both sentences because the contrast spans the two; C10–C12 take the possessor phrase with the verb; C13–C15 take the
contracted phrase with its governing verb; C16–C18 take the phrase that carries the diagnostic. C22–C25 tag the focused
negative item only. No span ends with the final period, internal punctuation is preserved, and the four negative links
carry only `start`, `end` and `text`.

Five spans are under three words: `aquella butaca`, `equipaje`, `Él`, `Lo difícil`, `Su bicicleta`. Each is exactly the unit
the GO names — the prenominal demonstrative, the bare noun, the stressed pronoun, the neuter nominalisation and the
possessive — and shortening further would remove the item under test.

## 5. Reference pair

| | Spanish | English |
|---|---|---|
| example | Dejaron una maleta en el vestíbulo. | They left a suitcase in the lobby. |
| contrast | Dejaron la maleta en el vestíbulo. | They left the suitcase in the lobby. |

Only the article changes. The distinction says the indefinite presents a suitcase without assuming the listener can
identify it, the definite presents it as identifiable, the definite does not require prior mention, and the indefinite does
not mean the speaker had no particular suitcase in mind.

## 6. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Articles guide reference tracking | "Articles help you follow what a text is talking about" |
| Introduction then coreference | "Encontré una brújula. La brújula estaba oxidada" |
| Definite via association | "Alquilamos una furgoneta. El volante vibraba" |
| Article is not a guarantee | "does not guarantee that the reader knows exactly which object is meant" |
| Indefinite with a particular referent | "He invitado a una colega que conoces" |
| Indefinite from an introduced set | "Había varias macetas en el patio. Una maceta se había roto" |
| Feminine *el* | "El arma estaba descargada" |
| Adjective stays feminine | "the adjective remains feminine" |
| Intervening adjective restores *la* | "la pesada arma" |
| Plural is *las* | "The plural is las armas" |
| Form change, not gender change | "This is a change in article form, not in the noun's gender" |
| Body part with article | "Me vendé la muñeca" |
| Not universal | "Other constructions can require more context or a possessive" |
| Contraction keeps the phrase definite | "Entró al despacho" |
| Contraction changes no referent | "The contraction does not change its referent" |
| Article precedes adjective | "la estrecha escalera has the article before the adjective" |
| Postnominal demonstrative | "el ruido ese" |
| Prenominal demonstrative, no article | "ese ruido" |
| Cues, not unique meaning | "not establish a unique meaning in every context" |

The TL draft is used as written. No illustration was replaced: none collided with prior material or resembled a source
exemplar, so no change was required and none was made.

## 7. Substantive verification

Each statement was compared with the cited passage, checking the actual grammatical feature rather than the label.

| Claim in the batch | Source basis | Verdict |
|---|---|---|
| Definite = presented as identifiable, not necessarily mentioned before | §14.1a (identifiable for any of several reasons, including shared knowledge), §14.1b | correct |
| The speaker's assumption can fail | §14.1b (the presupposition may not be shared; hearers ask *which one*) | correct |
| Indefinite is the mark of first mention | §15.4a, §15.4c | correct |
| Indefinite can refer to a particular individual the speaker knows | §15.4h (first mention of someone one participant is assumed to know) | correct; the batch states it as a possibility |
| Associative definite through an anchor | §14.5b, §14.5c (anchor is not an antecedent) | correct |
| Uniqueness qualified | §14.5k (uniqueness necessary in general, then exceptions listed) | correct; the claim does not say every definite phrase is unique |
| **Feminine *el* is the feminine variant, noun stays feminine** | §14.2a (el under feminine singular), §14.2b | correct |
| Intervening adjective brings back *la* | §14.2h (*la atormentada alma*, *la misma hada*; article must be in contact) | correct |
| Plural is *las* | §14.2a | correct |
| Body part: possessor from the construction | §18.7b (article preferred), §18.7g (sympathetic dative establishes the link) | correct; the batch attributes possession to the construction, not the article |
| Not universal with body parts | §18.7c (possessive possible, sometimes preferable), §18.7f (relation can be lost) | correct |
| *al*/*del* = preposition + *el* | §14.3b | correct |
| Contraction does not establish gender | §14.3b (it is *de*/*a* plus the masculine singular *el*); the C15 explanation says the article, not the contract, gives the gender | correct |
| Proper-name exception | §14.3c | correct; stated in the claim as an exception, no taxonomy built |
| Article precedes a prenominal adjective | §14.1r | correct |
| Postnominal demonstrative with the article | **§17.5a** (demonstratives used postnominally in groups headed by definite articles), §17.5b (marked option, locating value), §17.5d (emphatic) | correct |
| Prenominal demonstrative excludes the article | §17.5c (the postnominal demonstrative keeps definiteness and is incompatible with other determiners), §17.5b | correct |
| Indefinite as one member of an introduced set | §15.4f, §15.4g | correct |

## 8. Pronoun and gender

Every gendered English pronoun is backed by the Spanish:

| Item | English | Spanish evidence |
|---|---|---|
| usage | "He invitado a una colega…" | *una colega*: feminine indefinite article |
| usage | "…without presenting her as identifiable" | *una colega*: feminine noun phrase |
| P31-C12 | "his cheeks" | *el niño*: masculine noun |
| P31-C23 | "He closed the blind" | *Él*: stressed masculine subject pronoun |

No other gendered pronoun appears in the cases, the pair, the distinction, the function or the uncertainty. C06 keeps
"a ceramicist" with no gender, C10 uses "my ankle", and C11 uses "Julia's throat" without inventing the examiner. Nobody's
identity, gender or location is invented.

## 9. Tests actually run

### 9a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 9b. Independent local source-map integrity check — reported separately

| Invariant | Actual result |
|---|---|
| Unique topic / claim IDs | 1 topic, 7 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **7/7 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **7/7** |
| Index or unavailable records supporting a claim | **0** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **7 — all `direct`** |

### 9c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 25 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 574 prior records inside `usage` | **0** |
| 1 — full record | 27 core records vs 574 prior | **0 clashes** |
| 2 — sentence | case components inside `usage` | **0** |
| 2 — sentence | new units vs prior corpus (records + 741 components + 460 prior spans) | **0** |
| 3 — annotated span | 25 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **5**, listed and justified in §4 |
| Learner illustrations | 12 draft illustrations present verbatim; = prior record / prior span / source | **12 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 304 source units (≥4 words) across seven pages, leading-word deletion + containment + ratio ≥0.85; plus a broader ratio scan at ≥0.72 | **0 at either threshold** |
| Structure | IDs, strings, order, 21 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner field | canonical topic IDs or claim slugs in learner text | **0** |
| Usage words | exact whitespace split | **316** |

Corpus totals actually used: **574** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B30 507) and **462** prior annotated spans (460 unique). These match
the GO's stated 574 records and 462 spans.

## 10. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-14-1` | NGLE §14.1 | §14.1a, §14.1b, §14.1r |
| `ngle-14-5` | NGLE §14.5 | §14.5a, §14.5b, §14.5c, §14.5k |
| `ngle-15-4` | NGLE §15.4 | §15.4a, §15.4c, §15.4f, §15.4g |
| `ngle-14-2` | NGLE §14.2 | §14.2a, b, h–v |
| `ngle-14-3` | NGLE §14.3 | §14.3b, §14.3c, §14.3g |
| `ngle-18-7` | NGLE §18.7 | §18.7a–g |
| `ngle-17-5` | NGLE §17.5 | §17.5a, §17.5b, §17.5c, §17.5d |

Seven records, one per page; no duplicate record for a mirror. Supports are paraphrased; no source sentence is reproduced
in the ledger or learner fields, and no source exemplar is used as a learner example.

## 11. Source access — actual gaps and one locator correction

| Source | URL used | Fetch result |
|---|---|---|
| NGLE §14.1, §14.5, §15.4, §14.2, §14.3, §18.7, §17.5 | `temporalweb.asale.org/gramática/sintaxis/…` | **HTTP 200**, all seven pages read |

**Locator correction.** The GO directed me to read the demonstrative distribution in **NGLE §17.4**, found through the
official index, and said the TL had verified only the index locator. I fetched §17.4
(`el-demostrativo-y-el-artículo-definido-similitudes-y-diferencias`) and read it in full. It compares the semantics of
article and demonstrative (definiteness, deixis, associative and endophoric uses, genericity) and contains material on
demonstratives in positions that exclude or admit the article, but **the position facts this batch needs are stated in
§17.5**, which I found through the same official index and then fetched and read. The evidence for `distribution` therefore
cites §17.5a–d, with §14.1r for the article's first position. §17.4 was read but backs no claim. This is not a fallback
for an unavailable page; it is a correction of which section contains the evidence.

## 12. Boundaries observed

C22 tags the bare noun `equipaje`, outside the article contrast; C23 tags `Él`, a stressed pronoun, not the article *el*;
C24 tags `Lo difícil`, the neuter article in a nominalisation, a separate topic; C25 tags `Su bicicleta`, a possessive. All
four are grammatical, and negative status refers to the focused cue, not the sentence. No exhaustive determiner ordering,
no genericity study, no deixis taxonomy, no bare-nominal licensing, no possessive-ambiguity analysis, and no frequency or
dialect-wide conclusion appears in the batch.

## 13. Scope of the checks (TL note from B27)

No off-topic mechanical check is included. The checks are the ones that apply to the article: form (feminine *el*,
contraction), position, identifiability and associativity, plus the standard integrity, uniqueness, verbatim and pronoun
gates.

## 14. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio at two thresholds); it is a check,
  not proof of exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the seven fetched pages only, so 304 substantive units is a floor.
- The pronoun check is pattern-based over a defined trigger list; it needed three new nouns and the stressed pronoun added
  this round, so it is not a general Spanish gender analyser.
- The §17.4/§17.5 correction above means one GO locator was wrong; the evidence it was meant to support was found and read,
  and no claim rests on an unread passage.
- The seven labels are pedagogical. A sentence can illustrate more than one, and the batch defines no precedence.
