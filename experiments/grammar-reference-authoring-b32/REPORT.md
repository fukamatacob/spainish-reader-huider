# GRAMMAR-REFERENCE-AUTHORING-B32 — REPORT

Batch: B32. Topic: `tense.epistemic`. Base: `27a0a6cdfe77d9c97784d101740fc7c9e609584c` (B31/FIX-01 accepted).
Parent status: B32/FIX-01, changes requested by TL (comment 7702355321).
Branch: `task/grammar-reference-authoring-b32`. Worktree: `ReaderHuider-grammar-reference-authoring-b32`.
Files: `experiments/grammar-reference-authoring-b32/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`tense.epistemic`) |
| Local claim IDs | 7 (`present-conjecture`, `prior-conjecture`, `conditional-report`, `concessive-stance`, `attenuated-assertion`, `apprehensive-question`, `emphatic-stance`) |
| Fixed cases | 25, `P32-C01`…`P32-C25`, exact strings and order |
| linked / negative | 21 / 4 |
| Sources | 3, **all read directly**; source set unchanged by FIX-01 |
| Entry usage | 279 words (limit 220–350) |

The seven labels are contextual reading distinctions, not mutually exclusive morphological categories. One target claim
per case; no precedence is defined, and the same form can support more than one reading in different contexts.

## 2. Preflight collision screen (run before authoring)

The TL had not screened the new B32 strings. Before authoring, the 27 core records, the 9 learner illustrations, and the
source exemplars were screened against the full prior corpus (601 records, 485 unique spans, 780 normalized components)
for exact match, component match, span match, one- and two-word tail/leading deletion, and a token-ratio scan at ≥0.85:

| Screen | Result |
|---|---|
| 25 fixed records — exact / component / span / near | **0** each |
| 2 reference records — exact / component / span / near | **0** each |
| 9 learner illustrations — exact / component / span / near | **0** each |
| Ratio scan ≥0.85 | **0** |
| Illustrations vs 373 source units (≥3 words) | **0** |

## 3. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| present-conjecture | 3 |
| prior-conjecture | 3 |
| conditional-report | 3 |
| concessive-stance | 3 |
| attenuated-assertion | 3 |
| apprehensive-question | 3 |
| emphatic-stance | 3 |

## 4. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P32-C01 | linked | present-conjecture | No abre la tienda. Estará desayunando |
| P32-C02 | linked | present-conjecture | La pantalla no enciende. Tendrá la batería agotada |
| P32-C03 | linked | present-conjecture | No veo a Marta en su puesto. Estará en el archivo |
| P32-C04 | linked | prior-conjecture | Cuando salimos del cine, serían casi las once y media |
| P32-C05 | linked | prior-conjecture | En aquella época, el alquiler costaría unos cuatrocientos euros |
| P32-C06 | linked | prior-conjecture | No aparece mi abono. Lo habré dejado en la chaqueta |
| P32-C07 | linked | conditional-report | Según fuentes del ayuntamiento, el proyecto estaría paralizado |
| P32-C08 | linked | conditional-report | Según la prensa local, habrían hallado los documentos desaparecidos |
| P32-C09 | linked | conditional-report | De acuerdo con testimonios aún sin verificar, la empresa habría cambiado de propietario |
| P32-C10 | linked | concessive-stance | Será elegante, pero resulta incómodo |
| P32-C11 | linked | concessive-stance | Tendrá experiencia, pero no conoce este procedimiento |
| P32-C12 | linked | concessive-stance | Sería barato entonces, pero el mantenimiento salía carísimo |
| P32-C13 | linked | attenuated-assertion | Yo diría que falta una página |
| P32-C14 | linked | attenuated-assertion | Convendría revisar el presupuesto antes de aprobarlo |
| P32-C15 | linked | attenuated-assertion | Yo calificaría ese plazo de excesivo |
| P32-C16 | linked | apprehensive-question | El perro no vuelve y estoy preocupado. ¿Se habrá perdido? |
| P32-C17 | linked | apprehensive-question | Hace horas que no responde. Me inquieta. ¿Estará sin cobertura? |
| P32-C18 | linked | apprehensive-question | Huele a quemado y me asusta. ¿Habrá fallado el cableado? |
| P32-C19 | linked | emphatic-stance | Ese cliente dice que conoce mejor que nadie el oficio. —¿Qué sabrá de hornos si nunca ha trabajado en una panadería? |
| P32-C20 | linked | emphatic-stance | Insiste en que nunca te avisé. —¿Cuántas veces te habré repetido la contraseña? |
| P32-C21 | linked | emphatic-stance | Dicen que este arreglo es trivial. —¿Quién resolverá semejante desastre en cinco minutos? |
| P32-C22 | negative | — | recogeremos los muebles |
| P32-C23 | negative | — | enviaría los resultados al día siguiente |
| P32-C24 | negative | — | transportaría el armario |
| P32-C25 | negative | — | Tal vez la farmacia esté cerrada |

Span rules as the GO states them: C01–C15 take the full record without its final period; C16–C18 include the final
question mark; C19–C21 take the whole dialogue, dropping only the initial em dash (`start = 1`, `end` = Unicode
code-point length), keeping the internal second em dash and the final question mark. FIX-01 corrected C19–C21: the first
submission linked only the second turn, which the TL rejected because these readings depend on the preceding claim. C22–C25 tag the focused negative item only. All 25 spans are literal Unicode slices of the unchanged ES, internal
punctuation preserved, none ending in a period, and the four negative links carry only `start`, `end` and `text`.

## 5. Reference pair

| | Spanish | English |
|---|---|---|
| example | Ahora estará en el invernadero. | They're probably in the greenhouse now. |
| contrast | Mañana estará en el invernadero. | They will be in the greenhouse tomorrow. |

Singular *they* for the unspecified person. The temporal adverb anchors the contrast: the first is a conjecture about the
present, the second an ordinary prospective reading. The distinction states that the adverb does not by itself prove
either reading and that the second could still carry uncertainty.

## 6. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Ending does not fix time | "A future or conditional ending does not always tell you when something happens" |
| Present conjecture | "No contesta al timbre. Estará en la terraza" |
| Same form, later time | "Mañana estará en la terraza" |
| Context decides | "Context helps you choose" |
| Past estimate | "Cuando abrimos el local, serían las siete y cuarto" |
| Compound conjecture | "No encuentro el recibo. Lo habré tirado" |
| Cautious report | "Según fuentes del museo, habrían recuperado el cuadro" |
| Report is not false | "The conditional does not mean the report is false" |
| Concession | "Será resistente, pero pesa demasiado" |
| Softened assessment | "Yo consideraría excesiva esa comisión" |
| Worried question | "¿Se habrá escapado?" |
| Concern comes from context | "The concern comes from the situation as well as the question" |
| Challenging question | "¿Qué sabrá ese desconocido de nuestro barrio?" |
| Challenge, not request | "can challenge someone's knowledge rather than genuinely request information" |
| No fixed certainty | "Do not assign a fixed degree of certainty to the ending" |

The GO's embedded edit was applied: the *¿Cómo voy a firmar eso?* illustration and the words introducing that contrast
are gone, replaced by the required sentence. `usage`, the reference pair and `uncertainty` are unchanged from the first
submission. **One illustration was changed for source similarity** — see §11. No
illustration collided with prior material.

## 7. Substantive verification

Each statement was compared with the cited passage, checking the contextual cue rather than the label.

| Claim in the batch | Source basis | Verdict |
|---|---|---|
| Simple future conjectures about the present; also has a temporal reading | §23.14h, §23.14k (modal and temporal readings coexist; the hearer chooses) | correct |
| No fixed probability and no required evidence | §23.14h (paraphrases with probability/doubt adverbs), §23.14i (future not exactly equivalent to the modal paraphrase) | correct; the batch states no percentages |
| Conditional conjectures about the past; compound future about a possible earlier event offered as an explanation | §23.15j (past conjecture), §23.16r (compound conjecture) | correct; FIX-01 stopped presupposing the hypothesised event is true |
| The estimate does not guarantee correctness | §23.15j, §23.16r present these as suppositions, not assertions | correct |
| Cautious report is a variant of conjecture, used in journalistic reporting | §23.15m (conditional of rumour, cautious presentation of insufficiently checked news), §23.16x (simple and compound coincide) | correct; FIX-01 removed the frequency claim *usual in journalism* — the source describes the use, not how common it is |
| Report is not necessarily false and not necessarily future | §23.15m (style guides avoid it because a rumour is not news, not because it is ungrammatical) | correct |
| Concessive reading grants then counters | §23.14l (adversative continuation, concessive paraphrase; "futuro concesivo" is a contextual variant), §23.15l (extends to conditional) | correct |
| The granted point is not thereby certain | §23.14l (`paráfrasis concesivas` plus the conjecture paraphrase) | correct; the batch does not claim both clauses are uncertain |
| Attenuation softens a present assessment | §23.15n (conditional of attenuation, equivalent to the present, modal component less marked) | correct |
| Not a hypothetical result and not a politeness request | §23.15n distinguishes it from §23.15ñ (modesty/politeness) | correct; the politeness use is excluded from scope |
| Interrogative conjecture is grammatical; the cited passage concerns the future, not the conditional | §23.14m (probability adverbs clash with interrogatives, but the conjecture future appears in contexts equivalent to *poder*/*deber*) | correct; FIX-01 removed the generalisation to future and conditional, which §23.14m does not make |
| Anxiety is not encoded by the ending | §23.14m supports only interrogative possibility; the GO states the concern is contextual | correct, and the claim separates the two explicitly |
| Rhetorical interrogatives admit the possibility paraphrase | §23.14m ("Otras interrogativas directas retóricas legitiman paráfrasis similares") | correct |
| Emphatic challenge is pragmatic, not a separate tense | §23.14m plus the GO's stated application; the batch says the challenge is a use of the context | correct, and the claim separates support from application |

**Source support versus pragmatic application.** For `apprehensive-question` and `emphatic-stance` the source supports
that an interrogative sentence can carry the conjecture form and that rhetorical direct interrogatives admit the same
possibility paraphrase. The specific force — worry in C16–C18, challenge in C19–C21 — is the TL's contextual application
to those examples, and both claims say so in their own words rather than presenting the attitude as encoded. No claim is
marked supported on evidence the source does not give.

## 8. Pronoun and gender

Three initial renderings invented a gender the Spanish does not mark, and were corrected before submission:

| Case | First draft | Final | Reason |
|---|---|---|---|
| P32-C11 | *He may have experience*, with a masculine pronoun | "They may have experience, but they don't know this procedure." | no subject is named in the Spanish |
| P32-C17 | *since he answered*, with a masculine pronoun | "They haven't answered for hours. I'm uneasy. Could they be out of signal range?" | no gender is marked |
| P32-C20 | *He insists*, with a masculine pronoun | "They insist that I never warned you. How many times have I told you the password?" | the objector's gender is unmarked |

FIX-01 also corrected C17's English for meaning, not gender: the earlier *It's been hours since they answered* presupposes
that an answer came, which the Spanish does not. The final sentence states that no answer has come.

Gendered renderings that remain are grounded: C03 uses *She* for **Marta**, C23 uses *she* for **Ana**, both feminine
names; C19 uses *he* for **Ese cliente**, a masculine noun phrase. C06's English was changed to *My pass is missing*
and *must* expresses inference, not obligation; no ownership of the jacket is inferred. C01 uses *Someone* because the subject of `estará` is
unspecified, exactly as the GO directs. C12 and C21 name no gender. The reference pair uses singular *they*.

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
| Every cited source complete (url/section/supports/limit/date) | **3/3** |
| Index or unavailable records supporting a claim | **0** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| **Actual source count** | **3 — all `direct`** |

### 9c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 25 fixed records inside `usage` | **0** |
| 1 — full record | 2 reference records inside `usage` | **0** |
| 1 — full record | 601 prior records inside `usage` | **0** |
| 1 — full record | 27 core records vs 601 prior | **0 clashes** |
| 2 — sentence | case components inside `usage` | **0** |
| 2 — sentence | new units vs prior corpus (records + 780 components + 485 prior spans) | **0** |
| 3 — annotated span | 25 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **0** |
| Learner illustrations | 9 draft illustrations present verbatim; = prior record / prior span / source | **9 present; 0 / 0 / 0** |
| FIX-01 — changed spans | C19–C21 whole-dialogue spans vs prior records and prior annotated spans | **0 / 0 each** |
| FIX-01 — changed EN | C06, C16, C17, C20 vs prior English corpus, verbatim | **0** |
| FIX-01 — literal offsets | all 25 links, `es[start:end] == text` | **25/25 PASS** |
| Near-verbatim | substantive units vs 268 source units (≥4 words) across three pages, leading-word deletion + containment + ratio ≥0.85; plus a broader scan at ≥0.72 | **0 at either threshold** |
| Structure | IDs, strings, order, 21 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level (≥6 words) vs source units | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner field | canonical topic IDs or claim slugs in learner text | **0** |
| Usage words | exact whitespace split | **279** |

FIX-01 scope: only the three C19–C21 links, four English strings, one explanation (C20), two closing clauses (C03, C12),
one C01 explanation, two claim sentences and the entry `function` sentence changed. The whole-corpus screens above were run
on the first submission; per the TL's instruction they were not repeated this round — only the changed spans and changed
English were re-screened against the prior corpus.

Corpus totals actually used: **601** prior full records (pilot-reference 24 + pilot-context 17 + B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282` 26 + B05–B31 534) and **487** prior annotated spans (485 unique). These match
the GO's stated 601 records and 487 spans.

## 10. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-23-14` | NGLE §23.14 | §23.14h, i, j, k, l, m, n |
| `ngle-23-15` | NGLE §23.15 | §23.15j, k, l, m, n, p |
| `ngle-23-16` | NGLE §23.16 | §23.16r, s, x |

Three records, one per page. Supports are paraphrased; no source sentence is reproduced in the ledger or learner fields,
and no source exemplar is used as a learner example.

## 11. Source access, and one illustration decision

| Source | URL used | Fetch result |
|---|---|---|
| NGLE §23.14, §23.15, §23.16 | `temporalweb.asale.org/gramática/sintaxis/…` | **HTTP 200**, all three pages read |

**Illustration decision — reported as the GO requires.** The TL-directed replacement illustration
`¿Qué sabrá ese desconocido de nuestro barrio?` shares the rhetorical frame `¿Qué sabrá…?` with one source example in
§23.14m. I measured the overlap: token-sequence ratio 0.364 against that example, 0.5 at most against any closely
related example (`¿Cuántas veces te habré repetido la contraseña?` against its source counterpart), and the only shared
tokens are the fixed frame itself. This is the template-sharing the TL ruled non-colliding in B30 ("share the grammatical
template with source examples, not evidence of copying by themselves"), and it falls well below the ≥0.85 near-verbatim
threshold. **I kept the GO text unchanged and report the measurement here** rather than substituting an illustration the
TL did not author.

## 12. Boundaries observed

C22 `recogeremos los muebles` is an ordinary prospective future with a future time expression; C23 `enviaría … al día
siguiente` is future-in-the-past anchored in the announcement; C24 `transportaría el armario` is the consequent of an
explicit protasis; C25 gains its uncertainty from the adverb plus subjunctive, not from the target forms. All four are
grammatical and outside the selected readings. No frequency or regional ranking, no full tense paradigm, no ordinary
posteriority treatment, no protasis analysis, and no politeness taxonomy appears in the batch.

## 13. Scope of the checks

No off-topic mechanical check is included. The checks are the ones that apply to epistemic tense use — the contextual
cue, the time anchor, the modality and the scope of the claim — plus the standard integrity, uniqueness, verbatim and
pronoun gates.

## 14. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio at two thresholds); it is a check,
  not proof of exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the three fetched pages only, so 268 substantive units is a
  floor.
- The pronoun check is pattern-based over a defined trigger list; it caught three invented genders this round only after I
  extended it to proper names, so it is not a general Spanish gender analyser.
- For `apprehensive-question` and `emphatic-stance` the source supports interrogative conjecture and the rhetorical
  possibility paraphrase; the particular worry or challenge belongs to the context of each example, and the claims say so.
- The seven labels are pedagogical. A sentence can illustrate more than one, and the batch defines no precedence.
- C19–C21 are annotated as whole dialogues because the challenge depends on the preceding claim; the spans therefore carry
  the second turn's internal em dash. The Spanish is unchanged from the first submission.
