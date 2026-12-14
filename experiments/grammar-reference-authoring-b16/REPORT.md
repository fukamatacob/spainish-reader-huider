# GRAMMAR-REFERENCE-AUTHORING-B16 — REPORT (FIX-01)

Batch: B16. Topic: `preposition.location-path`. Base: `939b543bbbff867de38e0ea79151d778b2e3e6d2` (B16, changes requested).
Branch: `task/grammar-reference-authoring-b16`. Worktree: `ReaderHuider-grammar-reference-authoring-b16`.
Files changed: only `experiments/grammar-reference-authoring-b16/{batch.json,source-map.json,REPORT.md}`.
No schema or validator change, no new cases, no Codex, no paid calls, no merge, no edit to earlier accepted material.

## 0. What FIX-01 changed

1. **Material defect corrected.** C09 now carries `["destination", "route"]` and C14 carries
   `["source", "destination"]` on their existing whole-sentence links. Both stay `linked`, same topic, one span each, no
   `readings`. The claim that the schema allowed only one claim ID per link was false and has been removed.
2. **Learner-text corrections** as specified: the optional-`por` example, C02/C05/C06/C13 wording, the replacement of a
   near-copy of C08, the `al` / `del` note, and "both are documented".
3. **Ledger/report consistency**: §29.6i added as a locator, §29.6c now names `a través de`, §29.5ñ's `limit` aligned with
   what it actually says, and the destination claim now separates the source-backed relation from its application to
   constructed examples.

## 1. What the batch contains

| Item | Count |
|---|---|
| Reference entries | 1 (`preposition.location-path`) |
| Claim IDs | 4, exactly as assigned |
| Fixed cases | 18, `P16-C01`…`P16-C18`, strings and order unchanged |
| Linked / negative | 14 / 4 (C15–C18), statuses unchanged |
| Sources | 4, all `access: "direct"`, retrieved 2026-12-14 |
| Entry usage | 371 words |

The GO's 250–350 range is a guidance figure and explicitly not a hard gate. The FIX added mandated content (the optional-`por`
clause, its caveat, the `al`/`del` note, the `a` goal-or-endpoint wording, the `llegar` formulation, and the replacement
example); trimming it back to 350 would have required deleting one of those. 371 is what the mandated text needs.

## 2. Multi-claim links, multiple topics and ambiguity

These are three different things and were conflated in the first submission:

- **Several claim IDs on one link** is normal and frozen-validator-legal. `validate_submission` requires non-empty,
  duplicate-free `claim_ids` that are a subset of the topic's supported claims; it sets no length limit. B05 already uses
  this (P05-C08 `["cessation","endpoint"]`, P05-C09 `["cessation","negation"]`, P05-C11 with three IDs).
- **Several topics on one link** would require `status: "multiple"`. That is not what C09/C14 do; each has exactly one topic.
- **Ambiguity** would require a `readings` array and `status: "ambiguous"`. C09/C14 are not ambiguous: both relations are
  genuinely present at once, and neither reading excludes the other.

C09 `Caminamos hasta la verja y seguimos por otro sendero` gives a reached boundary (`hasta`, destination) and the route
followed afterwards (`por`, route). C14 `Viajaron de Sevilla a Cádiz` gives an origin (`de`, source) and a destination
(`a`, destination). Each is recorded as one linked occurrence with both claim IDs.

## 3. Reported separately

### 3.1 Identifier coverage
`entry.claim_ids` equals the four non-unverified claim IDs. Each claim cites at least one source.

### 3.2 Substantive treatment
| Claim | Where | Original example |
|---|---|---|
| `location` | ¶1 | `La bicicleta está en el cobertizo`; `Los niños juegan en el cobertizo`; `La farmacia queda por esa calle`; `Te espero a la entrada` |
| `route` | ¶2 | `Pasamos por el túnel`; `El gato pasó (por) debajo del banco` |
| `destination` | ¶3 | `Llevó la caja al almacén`; `Nos dirigíamos hacia el embarcadero, pero cambiamos de rumbo`; `Vive hacia las afueras`; `Llegó a la aldea` |
| `source` | ¶4 | `La carta llegó de Lisboa`; `Desde la terraza se ve el puerto`; `La carretera va de la costa a la frontera` |

The reference pair is `La orquesta ensaya en la plaza` vs `La orquesta desfiló por la plaza`, unchanged.

### 3.3 Case coverage
`location`: C01–C04. `route`: C05, C06, **C09**. `destination`: C07–**C10**, **C09**, **C14**. `source`: C11–C14.
C09 and C14 each count toward two claims.

## 4. Essential qualifications → actual article text

Every fragment is a literal substring of `usage` (verified), so all labels are "quote".

| Requirement | Exact fragment | Kind |
|---|---|---|
| Predicate + preposition, not preposition alone | "predicate plus preposition, not the preposition alone" | quote |
| En locates | "En normally locates something at or in a place" | quote |
| Not universal 'inside' | "it is not 'inside' everywhere" | quote |
| Activity within area, not endpoint | "an activity can occur within an area that is not a destination" | quote |
| Por approximate location | "Por can also locate approximately, without transit" | quote |
| Locative a | "Some a phrases are locative" | quote |
| Relative position | "junto a or detrás de give relative position" | quote |
| En not stationary | "En is not only stationary" | quote |
| En endpoint with entrar | "entrar en la sala marks an endpoint" | quote |
| Both entrar forms documented | "both entrar en and entrar a are documented" | quote |
| No regional absolute | "neither owns arrival" | quote |
| al / del recognised | "al is a + el and del is de + el" | quote |
| Por = path | "Por marks the area, path or way used" | quote |
| a través de / por entre | "A través de and por entre mark traversal too" | quote |
| Optional por after pasar | "El gato pasó (por) debajo del banco" | quote |
| Not optional before ordinary place | "does not make por optional before an ordinary place noun" | quote |
| por entre usually kept | "por entre is usually kept" | quote |
| No whole-path entailment | "por does not itself establish that the whole tunnel was traversed" | quote |
| Natural through reading | "though that reading is natural" | quote |
| A goal or reached endpoint | "A marks a goal or a reached endpoint, depending on the construction" | quote |
| Hacia direction + approximation | "Hacia marks direction or orientation, and also spatial approximation" | quote |
| Replacement for near-copy C08 | "Nos dirigíamos hacia el embarcadero, pero cambiamos de rumbo" | quote |
| Approximation illustration | "Vive hacia las afueras" | quote |
| Para intended destination | "Para names an intended destination" | quote |
| Hasta spatial limit | "hasta marks a spatial limit, not necessarily the end of a journey" | quote |
| Llegar + ordinary preterite | "With llegar, the ordinary affirmative preterite reports arrival" | quote |
| Planned/interrupted journey | "A planned or interrupted journey need not" | quote |
| De/desde not interchangeable | "not freely interchangeable" | quote |
| De provenance (scoped) | "De can mark provenance" | quote |
| Desde vantage point | "the point from which something is seen, with no movement at all" | quote |
| Origin ≠ destination | "Origin does not state a final destination" | quote |
| Span without journey | "without any journey being involved" | quote |

## 5. The fixed cases

| ID | Status | Claims | Note |
|---|---|---|---|
| P16-C01 | linked | location | rest predicate |
| P16-C02 | linked | location | "locates it rather than identifying a goal" |
| P16-C03 | linked | location | approximate location, no transit |
| P16-C04 | linked | location | locative a |
| P16-C05 | linked | route | "does not establish the whole tunnel; through reading natural" |
| P16-C06 | linked | route | `entre las sillas` path with pasar; `por entre` possible |
| P16-C07 | linked | destination | affirmative preterite, `al` = a + el |
| P16-C08 | linked | destination | direction + interrupted |
| P16-C09 | linked | **destination, route** | boundary + subsequent route |
| P16-C10 | linked | destination | `entrar en` endpoint; `entrar a` noted |
| P16-C11 | linked | source | removal; `del` = de + el |
| P16-C12 | linked | source | departure |
| P16-C13 | linked | source | vantage; "no movement is asserted" |
| P16-C14 | linked | **source, destination** | de…a span |
| P16-C15 | negative | — | temporal a |
| P16-C16 | negative | — | means en |
| P16-C17 | negative | — | material de |
| P16-C18 | negative | — | temporal por |

## 6. Support versus bounded inference

The four claims are `supported`, and the ledger now states what that covers. The source-backed part is the relation each
marker contributes: `a` as endpoint with predicates that take it (§29.6h, §29.7b), `hasta` as limit (§29.6h, §29.6i),
`hacia` as direction and as approximation (§29.8g), `por` as path and as approximate location (§29.8o), `en` as location
and as endpoint with `entrar` (§29.8a), `de`/`desde` as origin and vantage (§29.6e–f, §29.7o), `a través de` as traversal
(§29.6c).

Applying that relation to a particular constructed sentence is ordinary lexical and contextual interpretation, not a second
source claim. `Llegó a la aldea` asserting arrival, and `íbamos hacia el refugio` not doing so, follow from the verb meaning
and the affirmative preterite. The article says this in plain words ("With llegar, the ordinary affirmative preterite
reports arrival… A planned or interrupted journey need not"), so the learner is not told the preposition alone decides.

No claim was reclassified as `inference`, because no claim asserts more than the sourced relation plus that ordinary
application. If the TL prefers the example-level application to be marked `inference` regardless, that is a one-field
change to `source-map.json` and the entry's `uncertainty`, and it would not touch the cases.

## 7. Checks run

- Frozen `validate_submission` overlay: PASS.
- **Explicit** `C09 == ["destination","route"]` and `C14 == ["source","destination"]`, both `linked`, one link each: PASS.
- No "recorded in the link" phrasing remains: PASS.
- Statuses unchanged, 14 linked / 4 negative; 18 IDs/ES/order unchanged: PASS.
- Literal Unicode spans and refs: PASS (validator).
- Negative links carry only `start`/`end`/`text`: PASS.
- 20 core strings vs 287 prior: PASS, zero collisions.
- New supplemental examples (`El gato pasó (por) debajo del banco`, `Nos dirigíamos hacia el embarcadero, pero cambiamos de
  rumbo`, `Vive hacia las afueras`): absent from prior set and from the fetched sources: PASS.
- Ledger copy check: longest shared run with a source is 3 words ("a través de"); no source sentence reproduced: PASS.
- 31 report quote fragments: all literal substrings of `usage`: PASS.

## 8. Remaining limitations

- §29.7's full page was fetched and its §29.7b and §29.7o passages read; the rest of the page was not read this turn.
- `El gato pasó (por) debajo del banco` illustrates a locative group after `pasar`. It does not generalise to `por` before a
  plain place noun, and the article says so.
- Temporal and figurative uses remain outside scope; B15's por/para contrasts are not reauthored.
- Word count is 371, above the guidance range, because the FIX mandates additions; this is stated rather than hidden.
