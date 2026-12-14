# GRAMMAR-REFERENCE-AUTHORING-B16 — REPORT

Batch: B16. Topic: `preposition.location-path`. Base: `885a8f270ed64e91e7126430f68291fb2ea21787` (B15 accepted).
Branch: `task/grammar-reference-authoring-b16`. Worktree: `ReaderHuider-grammar-reference-authoring-b16`.
Files added: `experiments/grammar-reference-authoring-b16/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no credentials inspected, no merge, no runtime change, no edit to earlier accepted material,
the frozen contracts or the validator.

## 1. What was produced

| Item | Count |
|---|---|
| Reference entries | 1 (`preposition.location-path`) |
| Claim IDs | 4, exactly as assigned |
| Fixed contextual cases | 18, `P16-C01`…`P16-C18`, exact strings and order |
| Linked / negative | 14 / 4 (C15–C18) |
| Sources in the ledger | 4, all `access: "direct"`, retrieved 2026-12-14 |
| Entry usage length | 344 words |

All four claims are `supported`, each directly by the source packet.

## 2. Reported separately

### 2.1 Identifier coverage
`entry.claim_ids` equals the four non-unverified claim IDs; each claim cites at least one source.

### 2.2 Substantive treatment
| Claim | Where | Original example |
|---|---|---|
| `location` | ¶1 | `La bicicleta está en el cobertizo`; `Los niños juegan en el cobertizo`; `La farmacia queda por esa calle`; `Te espero a la entrada` |
| `route` | ¶2 | `Pasamos por el túnel`; `La moneda rodó entre los libros` |
| `destination` | ¶3 | `Llevó la caja al almacén`; `Íbamos hacia el refugio, pero volvimos`; `Llegó a la aldea` |
| `source` | ¶4 | `La carta llegó de Lisboa`; `Desde la terraza se ve el puerto`; `La carretera va de la costa a la frontera` |

The reference pair is `La orquesta ensaya en la plaza` vs `La orquesta desfiló por la plaza` — the same place noun with
different predicates, location vs path. Neither is a fixed case. The article also carries short stand-alone route and
source contrasts (`Pasamos por el túnel`, `Desde la terraza se ve el puerto`), both original.

### 2.3 Case coverage
`location`: C01–C04. `route`: C05–C06. `destination`: C07–C10. `source`: C11–C14. Every claim is exercised.

## 3. Essential qualifications → actual article text

Every fragment is a literal substring of the learner `usage` (verified by substring test), so all labels are "quote".

| Requirement | Exact fragment in `usage` | Kind |
|---|---|---|
| Meaning from predicate + preposition, not preposition alone | "predicate plus preposition, not the preposition alone" | quote |
| En locates | "En normally locates something at or within a place" | quote |
| Not a universal 'inside' | "not 'inside' everywhere" | quote |
| Activity within an area, not endpoint | "without that area being a destination" | quote |
| Por approximate location, no transit | "Por can also locate approximately without asserting transit" | quote |
| Some a phrases are locative | "Some a phrases are locative" | quote |
| Relative-position expressions | "junto a or detrás de give relative position" | quote |
| En is not stationary | "En is not only stationary" | quote |
| En endpoint with entrar | "entrar en la sala marks an endpoint" | quote |
| Entrar a also documented | "entrar a la sala is also documented" | quote |
| No regional absolute | "neither preposition owns arrival" | quote |
| Por = area/path/way | "Por marks the area, path or way used" | quote |
| a través de / por entre | "A través de and por entre also mark traversal" | quote |
| Traversal without por | "often left out with pasar" | quote |
| No whole-area or destination inference | "Nothing follows about crossing the whole area or reaching a destination" | quote |
| Context decides for por + place | "por plus a place may equally be approximate location, so context decides" | quote |
| A = endpoint with suitable predicate | "A can mark an intended endpoint with suitable movement predicates" | quote |
| Hacia direction, not arrival, plus approximation | "Hacia marks direction or orientation, not necessarily arrival, and it also marks approximation" | quote |
| Para = intended destination | "Para names an intended destination" | quote |
| Hasta = spatial limit | "hasta marks a spatial limit, not necessarily the end of a journey" | quote |
| Arrival depends on predicate/tense/context | "Arrival depends on predicate, tense and context" | quote |
| Llegó a asserts arrival | "Llegó a la aldea asserts reaching it" | quote |
| Iba hacia does not | "iba hacia la aldea, a planned trip or an interrupted process do not assert arrival" | quote |
| De/desde not interchangeable | "not freely interchangeable" | quote |
| De = provenance | "De states provenance" | quote |
| Desde = vantage point, no movement | "Desde can also fix the point from which something is seen, with no movement at all" | quote |
| Origin does not state destination | "Origin does not state a final destination" | quote |
| Span limits without journey | "without any journey being involved" | quote |

The learner fields contain none of: "ledger", "review", "claim", "batch", "TL", "this article", "B15".

## 4. The fixed cases

| ID | Status | Claim | Note |
|---|---|---|---|
| P16-C01 | linked | location | rest predicate; no path claim |
| P16-C02 | linked | location | activity within area, not endpoint |
| P16-C03 | linked | location | por approximate location, no transit |
| P16-C04 | linked | location | locative a, not entry |
| P16-C05 | linked | route | path; no whole-tunnel or arrival claim |
| P16-C06 | linked | route | traversal without por via entre |
| P16-C07 | linked | destination | affirmative preterite; arrival from predicate/tense, not a alone |
| P16-C08 | linked | destination | direction + interrupted movement |
| P16-C09 | linked | destination | hasta boundary reached, walk continues; route explained, link primary destination |
| P16-C10 | linked | destination | en endpoint with entrar; entrar a noted |
| P16-C11 | linked | source | removal from yard |
| P16-C12 | linked | source | departure point |
| P16-C13 | linked | source | vantage point, no movement |
| P16-C14 | linked | source | de source named; destination a explained, link primary source |
| P16-C15 | negative | — | temporal a |
| P16-C16 | negative | — | means en |
| P16-C17 | negative | — | material de |
| P16-C18 | negative | — | temporal por |

The frozen v1 schema allows one `topic` and one `claim_ids` list per link. Where two relations co-occur (C09, C14) the link
covers the whole relevant sentence and records the primary claim, and the explanation states the second relation. This is
not treated as ambiguity: the relations co-occur, they do not compete. Negative links carry only `start`, `end`, `text`.

## 5. Uniqueness

20 core strings (18 cases + 2 reference strings) checked against 287 prior pilot+B05–B15 strings (B08 via
`git show af9bef818f32afa0c130159db8f394b9f1f58282`). Result: 20 unique and mutually distinct. The 17 inline article
examples and the reference pair show no literal match against the prior set or the fetched sources. The article's
`La moneda rodó entre los libros` replaced a first draft that duplicated fixed case C06.

## 6. Checks run

- `validate_submission` overlay with v2 topic map: PASS.
- Entry claim set equals the four supported IDs; every claim exercised: PASS.
- Negative links have no `topic` and no `claim_ids`: PASS.
- Span equality for all 18 cases; IDs and order exact; 14/4 counts: PASS.
- Source integrity (4 sources, all fields, all cited): PASS.
- 20 core strings unique vs 287 prior: PASS.
- Inline examples independent of cases, prior material and sources: PASS.
- Ledger copy check: longest shared run with a source is 3 words ("a partir de"), a prepositional locution; no source
  sentence reproduced. PASS.
- Qualification audit (section 3): all present.
- Word count: 344.

## 7. Honest limitations

- The arrival/direction distinction is a bounded inference from §29.6h and §29.7b plus predicate meaning, not a quotable
  rule that "a never means arrival". The article states the predicate/tense/context dependence explicitly.
- §29.5j's cross-reference to §29.8o was read through §29.8o and the §29.5 page; both were fetched directly.
- The article names temporal and figurative uses as outside scope; it does not inventory locative idioms or reauthor the
  por/para cause, purpose and recipient contrasts from B15.
- C09 and C14 each involve two spatial relations; only the primary claim is recorded per the frozen schema, with the second
  explained in prose. A schema with multiple claim IDs per link would record both, but the schema was not changed.
