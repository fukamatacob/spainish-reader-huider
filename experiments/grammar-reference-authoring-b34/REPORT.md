# GRAMMAR-REFERENCE-AUTHORING-B34 — REPORT

Batch: B34. Topic: `scope.clausal-negation`. Base: `65bb04f7a1f01b747a98702405873d3259a9b3d4` (B33/FIX-01 accepted, TL comment 7710287599).
Parent status: B34/FIX-01, changes requested by TL (comment 7711092232).
Branch: `task/grammar-reference-authoring-b34`. Worktree: `ReaderHuider-grammar-reference-authoring-b34`.
Files: `experiments/grammar-reference-authoring-b34/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no merge, no runtime change, no validator/schema/catalog/queue change, no edits to earlier materials.

All numbers below are generated from the final `batch.json` and `source-map.json`.

## 1. What was produced

| Item | Value |
|---|---|
| Reference entries | 1 (`scope.clausal-negation`) |
| Local claim IDs | 2 (`clausal-no`, `constituent-scope`) |
| Fixed cases | 16, `P34-C01`…`P34-C16`, exact strings and order |
| linked / negative | 12 / 4 |
| Claim distribution | 5 / 7 |
| Sources | 5, **all read directly** |
| Entry usage | 312 words (limit 220–350) |

`clausal-no` covers the neutral declarative denial and what it does not establish. `constituent-scope` covers scope,
focus, corrective continuations, background presented as given, and the necessity operators. Positive cases C01–C05 and
C06–C12 each carry one claim; the four negative cases are boundary controls.

## 2. Preflight collision screen (run before authoring)

The TL had not screened the B34 strings. Before authoring, the 18 core records (16 cases + 2 reference) and the 9 learner
illustrations were screened against the accepted prior corpus — **644** records, **524** unique annotated spans
(526 raw) and **840** normalised components, built from pilot + B05–B33/FIX-01 with B08 pinned at
`af9bef818f32afa0c130159db8f394b9f1f58282`:

| Screen | Result |
|---|---|
| 16 fixed records — exact / component / span | **0** each |
| 2 reference records — exact / component / span | **0** each |
| 9 learner illustrations — exact / component / span | **0** each |
| Ratio scan ≥0.85 over ≥4 words, vs 644 records + 524 spans | **0** |
| Source-exemplar screen: the five pages yielded 477 `<em>` runs, 451 distinct runs, and 490 distinct units after splitting at `;`/`~`; a separate runs-only extraction with the audit's boundary stripping gives 488. No candidate matched exactly or at ≥0.72 | **0** |
| Highest ratio, full fixed record vs prior record | **0.400** (`No coloqué las etiquetas en la tapa.`) |
| Highest ratio, any span vs any prior string | **0.667** (`No encontramos el recibo en todo el día` vs B26 `No guardes el recibo en el sobre`) |
| Highest similarity to a source exemplar | **0** at ≥0.72 |

The 0.667 case was inspected: B26's string is a negative **imperative** (`guardar`, second person, subjunctive), while
P34-C03 is a preterite declarative (`encontrar`, first person plural). They share the noun phrase *el recibo en* and the
word *no*; the predicate, mood and person differ. No fixed record or span is duplicated, so nothing needed a TL
replacement.

The prior corpus build reported **644 records / 526 spans (524 unique)**, matching the GO's stated counts
628 + 16 and 512 + 14.

## 3. Claim distribution (generated from batch.json)

| claim ID | positive occurrences |
|---|---|
| clausal-no | 5 |
| constituent-scope | 7 |

## 4. Case table (generated from batch.json)

| ID | Status | claim_ids | annotated span |
|---|---|---|---|
| P34-C01 | linked | clausal-no | El técnico no sustituyó el fusible |
| P34-C02 | linked | clausal-no | La alarma no sonó durante la prueba |
| P34-C03 | linked | clausal-no | No encontramos el recibo en todo el día |
| P34-C04 | linked | clausal-no | ¿Terminó Lucía el inventario? —No lo terminó |
| P34-C05 | linked | clausal-no | El mensajero no entregó el sobre a tiempo |
| P34-C06 | linked | constituent-scope | No trasladamos los cuadros al sótano, sino al desván |
| P34-C07 | linked | constituent-scope | Ramón cortó la cuerda con unas tijeras, no con un cuchillo |
| P34-C08 | linked | constituent-scope | ¿Con qué limpiaron la vitrina? —No con alcohol |
| P34-C09 | linked | constituent-scope | No era necesario encender el generador |
| P34-C10 | linked | constituent-scope | Era necesario no bloquear la salida |
| P34-C11 | linked | constituent-scope | No coloqué las etiquetas en la tapa |
| P34-C12 | linked | constituent-scope | No fijé el cartel en la puerta. Se rompió antes de que pudiera colocarlo |
| P34-C13 | negative | — | No llamó nadie |
| P34-C14 | negative | — | Ningún huésped |
| P34-C15 | negative | — | No todos los cajones |
| P34-C16 | negative | — | Clara no solo reparó la bisagra, sino que también pulió el tirador |

Span rules as the GO states them: C01–C05 take the full ES without its final period, and C04 drops the initial em dash
while keeping the internal question mark and the second dash; C06–C12 also take the full ES without the final period,
except C08, which drops the initial em dash and keeps its internal punctuation; C12 includes both sentences. C13–C15 take
the short phrases the GO specifies — `No llamó nadie`, `Ningún huésped`, `No todos los cajones` — and C16 takes the full
ES without the final period; all four carry only `start`, `end` and `text`. All 16 spans are literal Unicode slices of the
unchanged ES. FIX-01 corrected C13–C15, which the first submission had annotated as full sentences.

## 5. Reference pair

| | Spanish | English |
|---|---|---|
| example | No archivó el contrato en la oficina. | They didn't file the contract at the office. |
| contrast | Archivó el contrato en casa, no en la oficina. | They filed the contract at home, not at the office. |

The first leaves filing elsewhere open and the distinction says it does not necessarily deny the whole action. The second
asserts filing at home and rejects the office location. Neither sentence claims the two describe the same actual event.
The pair is not used inside `usage`.

## 6. Required qualifications → actual learner text

| Requirement (GO) | Exact fragment |
|---|---|
| Preverbal no denies a statement | "Spanish often places no before the verb to deny a statement" |
| Nothing about another occasion | "This does not tell us whether it worked on another occasion" |
| Open reading | "Perhaps I did not file the invoices at all, or perhaps I filed them somewhere else" |
| Not established | "The sentence alone does not establish that I filed them" |
| Correction asserts the action | "The action is established by the correction, not simply by the negative word" |
| Affirmative clause asserts the event | "the affirmative part already states that the frame was painted" |
| Negative part rejects one instrument | "The negative part rejects one instrument" |
| Question supplies background | "the exchange treats the opening as given for the purposes of the conversation" |
| Reply alone proves nothing | "The negative reply alone would not establish that the box was opened" |
| Absence of necessity | "means that handing in a copy is not required" |
| Necessity of not doing | "says that the information must not be disclosed" |
| Neither says what was done | "Neither statement tells us what anyone actually did" |
| Negative concord bridge | "This is one negative statement, not two negatives cancelling each other" |
| Look beyond position | "look beyond the position of no to see what the speaker is denying and what, if anything, the rest of the text establishes" |

The learner draft is the TL text **verbatim** — 312 words, no clarity edits were needed. The `uncertainty` field is the
TL's exact sentence. The two invoice illustrations keep their intentional internal contrast and are not reused in any
case or in the reference pair.

## 7. Substantive verification

| Claim in the batch | Source basis | Verdict |
|---|---|---|
| Preverbal no denies the affirmative proposition in the context | §48.2a, §48.2e | correct |
| The denial says nothing about another time or actor | §48.2a (the denial is of the proposition in that situation), §48.2b | correct; the batch states it as an absence of information |
| The same position can support a narrower contrast | §48.2a–c, §48.4a | correct; the batch does not treat position alone as decisive |
| Scope is a syntactic domain; focus is the rejected alternative | §48.4a, §40.6a–c | correct |
| A corrective continuation asserts a positive alternative | §48.2b, §40.6l–m | correct |
| An affirmative clause with a negated adjunct still asserts its event | §40.6a (in the focused reading the other elements in scope are described as unaffected, which characterises that reading rather than automatically asserting every positive remainder), §40.6m | correct |
| A question can present background as given without proving it | §48.2e (rejected content read as supposed or expected), C08 explanation | correct; the batch says the reply does not prove the event |
| Absence of obligation differs from obligation not to do | compositional: §28.6a–b give the radical/epistemic context only, and §28.6m illustrates a particular counterfactual use | correct, and the ledger `limit` now states that the operator-order contrast follows from composing negation with necessity, not from the radical/epistemic split |
| A negated adjunct does not guarantee the event happened | §48.2b (a focus does not force a substitute), §40.6b | correct; C05 says exactly this |
| Negative concord is one statement | §48.3a | correct; boundary only, one sentence in `usage` |

**Source evidence versus inference.** §28.6a–b are contextual evidence only: they set out the radical/epistemic split of
modal periphrases and show a negated modal with two readings, but they do not tabulate the scope of negation for every
modal. §28.6m illustrates one counterfactual reading and is not evidence about whether the batch's necessity sentences
were complied with. The `not(required(P))` versus `required(not(P))` contrast is an elementary compositional consequence
of negating an expression of necessity, and the ledger `limit` says so explicitly. No claim rests on a search snippet or a PCIC index, and no source is said
to discuss the batch's invented cases.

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
| Section markers cited in each locator present in the fetched page | **all present** |

### 8c. Uniqueness, verbatim and structure

| Level | Test | Result |
|---|---|---|
| 1 — full record | 16 fixed + 2 reference records inside `usage` | **0** |
| 1 — full record | 644 prior records inside `usage` | **0** |
| 1 — full record | 18 core records vs 644 prior records | **0 clashes** |
| 2 — sentence | case components inside `usage` | **0 / 19** |
| 2 — sentence | new units vs prior corpus (records + 840 components + 524 spans) | **0** |
| 3 — annotated span | 16 spans inside `usage` | **0** |
| 3 — annotated span | spans = prior record / prior span / prior component / source exemplar | **0 / 0 / 0 / 0** |
| 3 — short spans | spans under three words | **0** |
| Learner illustrations | 9 draft illustrations present verbatim; = prior record / prior span / source | **9 present; 0 / 0 / 0** |
| Near-verbatim | substantive units vs source units across five NGLE pages (488 by the audit's runs-only extraction), leading-word deletion + containment + ratio ≥0.85 | **0** |
| Structure | IDs, strings, order, 12 linked / 4 negative, spans, allowlist, refs, no readings | **PASS** |
| Source copy | ledger sentence level (≥6 words) vs source units | **0** |
| English | no concatenated alternatives | **PASS** |
| Learner field | canonical topic IDs or claim slugs in learner text | **0** |
| Usage words | exact whitespace split | **312** |

## 9. Source ledger (generated from source-map.json)

| source id | page | cited passages |
|---|---|---|
| `ngle-48-2` | NGLE §48.2 | §48.2a–e |
| `ngle-48-4` | NGLE §48.4 | §48.4a–c |
| `ngle-40-6` | NGLE §40.6 | §40.6a–d, l–m |
| `ngle-48-3` | NGLE §48.3 | §48.3a–b |
| `ngle-28-6` | NGLE §28.6 | §28.6a–b, m |

The first three pages anchor `clausal-no`; §40.6 and §28.6 also support `constituent-scope`; §48.3 is the negative-concord
boundary only. Supports are paraphrased and no source example sentence is reproduced in the ledger or learner fields.

## 10. Source access

| Source | URL used | Fetch result |
|---|---|---|
| NGLE §48.2, §48.4, §40.6, §48.3 | `temporalweb.asale.org/gramática/sintaxis/…` | **HTTP 200**, all four pages read |
| NGLE §28.6 | `temporalweb.asale.org/gramática/sintaxis/perífrasis-de-infinitivo-…` | **HTTP 200**; located through the §28.5h anchor on the fetched §48.3 page after the modal-necessity passage was not found in 48.2/48.4 |

The GO's fallback for modal evidence was followed: 48.2 and 48.4 do not discuss the necessity operators, so the relevant
NGLE modal passage was located via the official page anchors and read directly. No page was recorded as `index` or
`unavailable`.

## 11. Boundaries observed

C13 is negative concord; C14 has a preverbal negative expression; C15 is a universal-quantifier scope case; C16 is
additive `no solo … sino que también`, which asserts both actions. These four are pedagogical boundary controls, not
evidence that clausal negation is absent from them. The batch does not claim that C13 or C14 lack clausal negation, and it does not infer from C15 that some drawers
were full. C05 is deliberately discussed as whole-proposition denial, not as a unique constituent reading; its
explanation states that no exclusive priority is asserted. No global taxonomy, frequency, dialect or universal
focus inference appears in the batch.

C11 and C12 intentionally form a diagnostic pair. They do **not** share a component: C11 is `No coloqué las etiquetas en
la tapa` and C12 is the GO's final normative replacement `No fijé el cartel en la puerta. Se rompió antes de que pudiera
colocarlo.`, each screened independently.

English renderings are one natural reading per case, with no invented gender or identity. C08 uses the two-turn
exchange with the dash, C09 keeps the absence-of-necessity reading, C10 keeps the obligation not to block, C11 and C12
use the GO's strings.

## 12. Scope of the checks

The checks apply to clausal negation: scope versus focus, assertion versus contextual suggestion, the status of the
positive event, the order of modal operators, and English fidelity, plus the standard integrity, uniqueness, verbatim and
structure gates. No off-topic mechanical check was added.

## 13. Honest limitations

- The near-verbatim check is heuristic (containment, leading-word deletion, token ratio); it is a check, not proof of
  exhaustive originality.
- Source-exemplar extraction covers emphasis-marked runs on the five NGLE pages only. The page yielded 477 runs / 451 distinct runs, and 488 distinct units under the audit's extraction; both are floors, not an exhaustive inventory of source examples.
- The modal-operator contrast is compositional: §28.6a–b give radical/epistemic context and §28.6m a counterfactual use,
  but none of them formalizes negation scope for modals or speaks to compliance in these examples.
- C05 tests scope overlap rather than a unique label; the batch reports it as whole-proposition denial without claiming
  that this is the only possible analysis.
- The focus-placement observations in §40.6b are tendencies, not rules; the batch says no universal focus inference is
  available.
