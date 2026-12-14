# GRAMMAR-REFERENCE-AUTHORING-B33 — REPORT

Batch: B33. Topic: `se.change-state`. Base: `b107d503223cd7d6ab3101f6b3c05283a47e9652` (accepted Codex scope research, TL comment 7709444944).
Parent status: B33/FIX-01, changes requested by TL (comment 7710074110).
Branch: `task/grammar-reference-authoring-b33`. Worktree: `ReaderHuider-grammar-reference-authoring-b33`.
Files: `experiments/grammar-reference-authoring-b33/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog/queue change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`se.change-state`) |
| Local claim IDs | 2 (`agent-backgrounded`, `dispositional-middle`) |
| Fixed cases | 14, `P33-C01`…`P33-C14`, exact strings and order |
| linked / negative | 8 / 6 |
| Claim distribution | 4 / 4 |
| Sources | 5, **all read directly** |
| Entry usage | 278 words (limit 220–350) |

`agent-backgrounded` is the article's core: an entity undergoes a change, and the participant that causes it is not
realised as a subject or direct argument in the intransitive pronominal construction. `dispositional-middle` is the
explicitly marked boundary contrast with the pronominal change-of-state construction: a general property of ease of operation, which need not be a
change-of-state event and is not the same syntactic structure. The two are contextual readings, and the batch defines no
precedence and no surface classifier.

## 2. Preflight collision screen (run before authoring)

The TL had not screened the B33 strings. Before authoring, the 16 core records (14 cases + 2 reference) and the 7 learner
illustrations were screened against the accepted prior corpus — **628** records, **510** unique annotated spans and
**822** normalised components, built from pilot + B05–B32/FIX-01 with B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282`:

| Screen | Result |
|---|---|
| 14 fixed records — exact / component / span | **0** each |
| 2 reference records — exact / component / span | **0** each |
| 7 learner illustrations — exact / component / span | **0** each |
| Ratio scan ≥0.85 over ≥4 words, vs 628 records + 510 spans | **0** |
| Strict containment of any candidate (≥3 words) inside a prior record or span | **0** |
| Longest shared token n-gram with any prior record or span | **3** (`Se entrevistó a tres aspirantes.`, from B06 ledger prose) |
| Illustrations and records vs 317 `<em>` exemplar units | **0 exact, 0 at ≥0.72 ratio** (a looser screen than the 0.85 gate) |

Two preflight flags were inspected and cleared as non-collisions. The two-word tails `se entrevistó` and `se cerró` are
prior **annotated spans** (B06 `P06-C12` `Se cerró`, `P06-C13` `Se entrevistó`), not prior full records; neither
candidate is contained in any prior record or span, and both differ from the flagged span by several content words. The
same fragments also occur inside B06 learner prose, which is not part of the corpus.

The negative cases were measured individually against the prior records. In the first submission `P33-C13` reused the
impersonal frame and lexical head of B19 `P19-C15` `Se entrevistó a los aspirantes por separado` (ratio 0.667). The TL
rejected that as a trivial modification its author had to replace, and FIX-01 substitutes `Se escoltó a cuatro testigos
hasta la salida.` The replacement was preflighted against the full prior corpus and the source exemplars: no exact
record, span or component match, no containment in a longer prior string, top ratio **0.429**, longest shared token
n-gram **2** against prior material and **1** against the sources. Other negative-case similarities remain **0.6**
(`P33-C12` vs `Los dos hermanos se dibujaron`) and **0.381** (`P33-C11` vs `La actriz se maquilló a sí misma antes de la
función`); both are below the threshold and are the GO's fixed text.

No fixed or reference record required a TL replacement. The Codex scope-report candidate strings were excluded from the
corpus and are not used as cases.

The prior corpus build reported **628 records / 512 spans (510 unique)**, matching the GO's expected
601 + 27 and 487 + 25.

## 3. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| agent-backgrounded | 4 |
| dispositional-middle | 4 |

## 4. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P33-C01 | linked | agent-backgrounded | El esmalte se desprendió por la condensación |
| P33-C02 | linked | agent-backgrounded | Con las primeras heladas, se endurecieron los surcos |
| P33-C03 | linked | agent-backgrounded | La vibración del motor agrietó la carcasa. La carcasa se agrietó por la vibración |
| P33-C04 | linked | agent-backgrounded | Al calentarse, la resina se volvió pegajosa |
| P33-C05 | linked | dispositional-middle | Este panel se corta fácilmente con una sierra manual |
| P33-C06 | linked | dispositional-middle | Esa tela se cose bien incluso con una máquina antigua |
| P33-C07 | linked | dispositional-middle | Los cierres de este estuche se abren sin esfuerzo |
| P33-C08 | linked | dispositional-middle | Este barniz se elimina con agua tibia; no hace falta disolvente |
| P33-C09 | negative | — | Ayer se desmontaron las estanterías siguiendo las instrucciones del fabricante |
| P33-C10 | negative | — | En la fábrica se inspeccionan las válvulas al final de cada turno |
| P33-C11 | negative | — | Las bailarinas se peinaron a sí mismas antes del ensayo |
| P33-C12 | negative | — | Los hermanos se felicitaron mutuamente |
| P33-C13 | negative | — | Se escoltó a cuatro testigos hasta la salida |
| P33-C14 | negative | — | Nos arrepentimos de haber rechazado la invitación |

Span rules as the GO states them: C01–C08 take the full ES without its final period, preserving internal punctuation —
C03 keeps both sentences and C08 keeps its semicolon. C09–C14 also take the full ES without the final period and carry
only `start`, `end` and `text`. All 14 spans are literal Unicode slices of the unchanged ES.

## 5. Reference pair

| | Spanish | English |
|---|---|---|
| example | El revestimiento se deformó por la presión. | The lining became distorted under the pressure. |
| contrast | La presión deformó el revestimiento. | The pressure distorted the lining. |

The pair contrasts how subject and cause are realised. Neither sentence implies a voluntary agent, and the distinction
states that the pair does not claim both sentences necessarily describe one and the same real event. The pair is not
used inside `usage`.

## 6. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Change experienced by the subject | "Some Spanish verbs with se describe a change experienced by their subject" |
| Not self-action | "rather than an action that the adhesive performed on itself" |
| Both describe the same change, different structure | "Both can describe the same change; the first makes the cause the subject, while the second makes the changing object the subject" |
| Cause can still be mentioned | "A cause can still be mentioned in the second construction" |
| No automatic *itself* / *accidentally* / *by itself* | "Do not automatically translate this se as itself, accidentally or by itself" |
| Constructor does not establish cause | "The construction alone does not establish who caused it" |
| Neighbouring pattern of ease | "the sentence presents ironing the fabric as easy" |
| Not a particular event | "It need not describe any particular ironing event" |
| Particular occasion vs procedure | "which describes a particular occasion" / "which describes a procedure" |
| Routine is not a property | "A routine is not necessarily a property of the material" |
| Ambiguity admitted | "Se cerró la trampilla can describe the hatch closing or someone closing it" |
| Context decides | "The surrounding text may clarify which interpretation fits" |
| Agreement insufficient | "Verb agreement alone does not distinguish these uses" |
| What to look for | "Look for the changed entity, any expressed cause, the type of action and whether the sentence describes an event or a general characteristic" |

The learner draft is the TL's text **verbatim** — 278 words, no clarity edits were needed. The `uncertainty` field is
also the TL's exact sentence:

> A change can have an external cause even when nobody is named as its cause. A sentence with se may also have a passive or another reading. Context helps distinguish a particular change from a general property or a routine.

The seven learner illustrations were not changed: none collided with prior material or with a source exemplar.

## 7. Substantive verification

Each statement was compared with the cited passage, checking the construction rather than the label.

| Claim in the batch | Source basis | Verdict |
|---|---|---|
| A se verb can describe a change the subject undergoes with the cause not realised as subject | §41.13c, §41.13f (the pronominal morph is not an argument), §41.13n | correct |
| A transitive counterpart can realise that cause as subject | §41.14a–b (type-2 pairs: `cortar ~ cortarse`, `agrietar ~ agrietarse`) | correct; the batch does not promise a counterpart for every verb |
| No automatic self-action, accident or absence of cause | §41.13g (middle vs reflexive decided by context), §41.13h–i, DPD §1d | correct; the batch states the construction does not imply these |
| Dispositional reading: property of ease, not a particular event | §41.11o–q (mediopassive as generic pasiva refleja), DPD §2.2 | correct |
| Mediopassives are a subclass of generic pasivas reflejas, distinguished from the pronominal change construction rather than from all agreeing passives | §41.11o (explicit classification), §41.11d | correct after FIX-01; the earlier wording wrongly separated the dispositional reading from the passive altogether |
| Generality of the reading is not guaranteed by one cue | §41.11p (modifiers help create generic contexts) | correct; the batch says each cue is insufficient alone |
| Property vs episode vs procedure | §41.11q (class-denoting subjects), §41.11o (properties, not events) | correct |
| Negative controls: passive event, routine, reflexive, reciprocal, impersonal, lexical | §41.11d, §41.10a–b, DPD §1b–d, §2.1a–b | correct; each case names the contrasting structure |
| Ambiguous se admits several readings; agreement alone does not decide | §41.11d, DPD §2.1a–b | correct; the batch's `uncertainty` says so |

**Boundary honesty.** The batch does not reduce the readings to a morphology-only test, does not assert spontaneity or
self-action, and does not claim that every lexically pronominal verb lacks a change meaning — C14 states explicitly that
lexical pronominality and change-of-state meanings can overlap. `se.affected` and `se.lexical` are not introduced as new IDs; the dative and lexical
overlaps are noted in the ledger's operational limit only.

## 8. Tests actually run

### 8a. Submission overlay (frozen `validate_submission`) — reported separately

| Test | Result |
|---|---|
| `validate_submission` overlay | **PASS** |

### 8b. Independent local source-map integrity check — reported separately

| Invariant | Actual result |
|---|---|
| Unique topic / claim IDs | 1 topic, 2 claims, no duplicates |
| Unresolved source refs | **0** |
| Supported claims with nonempty refs, all `access == "direct"` | **2/2 resolvable** |
| Every cited source complete (url/section/supports/limit/date) | **5/5** |
| Index or unavailable records supporting a claim | **0** |
| Entry claims == ledger; links match topic and backed claims | PASS |
| Quoted ledger fragments present in the cited page | **all present** |

### 8c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 14 fixed + 2 reference records inside `usage` | **0** |
| 1 — full record | 628 prior records inside `usage` | **0** |
| 1 — full record | 16 core records vs 628 prior records | **0 clashes** |
| 2 — sentence | case components inside `usage` | **0 / 16** |
| 2 — sentence | new units vs prior corpus (records + 822 components + 510 spans) | **0** |
| 3 — annotated span | 14 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **0** |
| Learner illustrations | 7 draft illustrations present verbatim; = prior record / prior span / source | **7 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs 346 source units across four NGLE pages, leading-word deletion + containment + ratio ≥0.85 | **0** |
| Near-verbatim (audit scope) | 346 units come from splitting the 317 `<em>` runs at `;` and `~`, so the two figures are different extraction scopes, not a discrepancy | — |
| Structure | IDs, strings, order, 8 linked / 6 negative, spans, allowlist, refs, no readings | **PASS** |
| FIX-01 — C13 replacement | preflight vs 628 records / 510 spans / sources: top ratio 0.429, max shared n-gram 2 | **0 collisions** |
| FIX-01 — literal spans | all 14 links, `es[start:end] == text` | **14/14 PASS** |
| FIX-01 — changed EN | C12, C14 and the C13 replacement vs prior English corpus, verbatim | **0** |
| Source copy | ledger sentence level (≥6 words) vs source units | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner field | canonical topic IDs or claim slugs in learner text | **0** |
| Usage words | exact whitespace split | **278** |

FIX-01 scope: the `dispositional-middle` claim, the C13 ES/EN/span/explanation, the C06/C08/C12/C14 explanations, the
C12 and C14 English, the `ngle-41-13` locator, the DPD `limit`, and one sentence added to the operational limit. The
whole-corpus screens above were run on the first submission; per the TL's instruction they were not repeated this round
— only the replacement string and the changed English were re-screened.

## 9. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-41-13` | NGLE §41.13 | §41.13a, c, f–i, n, p |
| `ngle-41-14` | NGLE §41.14 | §41.14a–c |
| `ngle-41-11` | NGLE §41.11 | §41.11d, o–q |
| `ngle-41-10` | NGLE §41.10 | §41.10a–b |
| `dpd-se` | DPD *se* | §1b–d, §2.1a–b, §2.2 |

Supports are paraphrased, and no source example sentence is reproduced in the ledger or in learner fields. The first
three pages anchor the two positive claims; §41.10 and DPD §2.1/§2.2 support the boundary contrasts only.

## 10. Source access

| Source | URL used | Fetch result |
|---|---|---|
| NGLE §41.13, §41.14, §41.11, §41.10 | `temporalweb.asale.org/gramática/sintaxis/…` | **HTTP 200**, all four pages read |
| DPD *se* | official `www.rae.es/dpd/se` returned **403**; read from `temporalweb.asale.org/dpd/se` | **HTTP 200**, whole entry read |

The DPD `retrieved_url` records the mirror actually used. `access` is `direct` for all five records because each entry
was read in full. No source was cited without being read, and no page was recorded as `index` or `unavailable`.

## 11. Boundaries observed

C09 is a particular passive event; C10 a recurring inspection procedure; C11 reflexive (`a sí mismas`); C12 reciprocal
(`mutuamente`, whose masculine plural need not mean all are male); C13 impersonal with a personal direct object
(`a cuatro testigos`) and a singular verb; C14 the lexically pronominal `arrepentirse`, where the focus is regret about
a prior action. All six are grammatical and outside the two selected readings. No global taxonomy
of *se*, no frequency or dialect ranking, no morphology-only classifier and no full paradigm appear in the batch.

English renderings are one natural reading per case. C11 names the dancers as female, as the GO requires. C12 uses
*siblings*, because the masculine plural can cover a mixed group. C13's passive English reflects the impersonal Spanish
construction and is not a defect. C14 uses a past rendering although the Spanish present and preterite are the same form
here; the explanation says the tense is not uniquely fixed. No gender or agent is invented elsewhere: C01 keeps the
enamel as the affected entity, C05–C07 describe the object, and C09–C10 name no actor.

## 12. Scope of the checks

The checks apply to change-of-state *se*: cause versus agent, property versus episode versus procedure, lexical
overlap and the boundary with the passive and impersonal constructions, plus the standard integrity, uniqueness,
verbatim and structure gates. No off-topic mechanical check was added.

## 13. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the four NGLE pages only: 317 `<em>` runs, split at `;` and
  `~` into 346 substantive units. Both figures are floors; the DPD entry was compared by reading, not by automated
  extraction. The DPD official page returned HTTP 403, which is recorded in the ledger `limit`.
- The dispositional/anticausative boundary is described, not decided by any formal test; the batch states that no such
  test is available.
- The two-word preflight flags are prior annotated spans in B06, and the highest negative-case similarity is 0.667; both are reported rather than hidden, and neither is an exact match.
- The seven labels of the wider *se* system are not modelled here; reflexive, reciprocal, passive, impersonal and
  lexical readings appear as six negative controls, not as a taxonomy.
