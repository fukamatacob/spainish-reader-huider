# GRAMMAR-REFERENCE-PILOT-REPAIR-P04 — REPORT

Status: READY FOR TL REVIEW, with **HOLD on `condition.de-inf`** and `tense.perfective-view` repaired. No claim of pilot-wide acceptance.

Task: grammar-reference-pilot-repair-P04. Base: `89987be3eed08c488f223222cee27f48cfed8e1d` (P03 accepted, TL comment 7718402085). GO: issue #142 comment 7718451041.
Branch: `task/grammar-reference-pilot-repair-p04`. Worktree: `ReaderHuider-pilot-repair-p04`.
Files (new only): `experiments/grammar-reference-pilot-repair-p04/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`.
The three JSON files are complete copies of the accepted P03 snapshot at base (`experiments/grammar-reference-pilot-repair-p03/`); cumulative P01/P02/P03 changes are preserved. PREP `aef99fa296ca3ef53185c4a49d9f390e2125a97a` was read as candidate wording only.
Scope: `tense.perfective-view` and `condition.de-inf` only. No Codex, no paid calls, no credentials, no merge, no runtime changes, no edits to historical files, other topics, catalog/queue/schema/validator.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links; all literal offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (all holds unchanged) |
| Sources | **20** (19 existing + 1 new narrowly scoped direct source `past-imperfect`, justified in §3) |

No new Spanish illustrations; no ES changes; no new word quota.

## 2. Exact changes (recursive diff against accepted P03 snapshot)

Recursive leaf diff: **2 changed leaves in `pilot-reference.json`**, **2 in `pilot-context.json`**, and in `source-map.json` 4 changed metadata fields on `past`, the added `past-imperfect` record, and 3 leaves on `tense.perfective-view` `achievement` (`claim`, added `inference_step`, `sources` from `["past"]` to `["past","past-imperfect"]`). Nothing else differs anywhere.

### `pilot-reference.json` — `tense.perfective-view` (`/entries[6]`)

| Field | Change |
|---|---|
| `usage` | Replaced with exact GO text: "Presenting a past activity as a bounded whole does not necessarily mean its goal was achieved. A search can occupy a finished period without finding anything. The imperfect can present an activity as ongoing at a past reference point without saying how it ended. A result may nevertheless be established by the lexical meaning of the verb or by other words in the sentence. Look at what the predicate describes as well as how the verb presents it." |
| `uncertainty` | Replaced with exact GO text: "Neither a bounded activity nor an activity viewed in progress tells us by itself whether an independent goal was achieved. A predicate that explicitly expresses a result can establish that result." |

Preserved: `pattern`, `function`, `example` (`es`/`en`), `contrast` (`es`/`en`, `distinction`), `claim_ids`.

### `pilot-context.json` — `C09` (`/cases[8]`)

| Field | Change |
|---|---|
| `en` | `"They practiced the solo all Saturday, but still weren't getting it right."` |
| `explanation` | `"Practicó presents Saturday's practice as a bounded episode. Todavía no le salía indicates failure to get it right at the reference time; it does not by itself establish a permanent or general lack of mastery."` |

All other cases, including `C10` and `C17`, are identical to P03; `C09` ES, ID, status, link and offsets are unchanged.

### `source-map.json` — `tense.perfective-view`

| Path | Field | Change |
|---|---|---|
| `topics[6]/claims[1]` (`achievement`) | `claim` | Exact GO text: "Presenting a search or practice interval as a bounded whole does not by itself establish finding the object or mastering the material." |
| `topics[6]/claims[1]` (`achievement`) | `inference_step` | Added exact GO text: "The perfective viewpoint presents the past situation as a whole; the lexical predicates buscar and practicar describe activities whose independent goals need not be achieved. The absence of a particular result in these examples comes from the predicate and surrounding text, not from an assertion of failure by the preterite itself." |
| `topics[6]/claims[1]` (`achievement`) | `sources` | Extended from `["past"]` to `["past","past-imperfect"]`; status stays `inference`. |
| `topics[6]/claims[0]` (`viewpoint`) | — | Claim, status `supported` and sources `["past"]` unchanged. |
| `sources.past` | `supports`, `limit`, `access_date`, `retrieved_url` | Updated to the passages actually read; `section` remained `NGLE §23.2ñ, p–t` (verified precise), `url`/`access` ("direct") preserved. |
| `sources.past-imperfect` | new source record | `section` `NGLE §23.10a, c`; `access` `direct`; `url`/`retrieved_url` the temporalweb mirror page actually read; `access_date` `2026-12-15`; supports/limit quote below. |

`alternates` and `operational_limit` ("Scope limited to ordinary narrative viewpoint.") are unchanged.

Exact final source-record text:

- `past.supports`: "§23.2p states that the perfective aspect focuses situations as a whole, from beginning to end, and presents them as complete or finished, whether they denote a punctual event or a state maintained over a long period. §23.2ñ, q, s and t distinguish grammatical viewpoint from lexical aspect: iterativity and habituality are not supplied by the perfective tense itself, and duration and telicity are independent lexical parameters compatible with both perfective and imperfective forms."
- `past.limit`: "Consult only §23.2ñ and §23.2p–t. The passages define aspectual viewpoint and lexical aspect; they do not discuss the specific predicates buscar or practicar, give frequency or dialect data, or validate our examples. They do not state whether the imperfect implies completion (see the separate NGLE §23.10 record)."
- `past-imperfect.supports`: "§23.10a states that the imperfect presents situations in their course, focusing their internal development without referring to their beginning or their end; an example of the butler coming down the stairs does not imply that he finished his descent, and the form requires linking its temporal denotation to another past situation or a temporal adjunct. §23.10c qualifies the formulation: states and properties have no internal course, and achievement predicates in the imperfect receive habitual, iterative or narrative readings rather than internal duration."
- `past-imperfect.limit`: "Consult only §23.10a and §23.10c. The passage describes the imperfect's aspectual and deictic properties; it does not give frequency or dialect data, does not cover every predicate type under 'situation in progress', and does not validate our examples."

### `condition.de-inf`: HOLD, unchanged from P03

No field of `condition.de-inf` was changed: entry (`function`, `usage`, `uncertainty`, pattern, reference pair), `C12` (including `en`, `explanation`, status, link, offsets), topic claims (`conditional`, `time`, statuses, sources), `alternates`, `operational_limit`, and source records `conditional` and `conditional-alt` are all identical to P03. The reason is in §4.

## 3. Evidence actually read (`tense.perfective-view`)

| Source | Record | Read | Verified against the record |
|---|---|---|---|
| NGLE **§23.2ñ–t** | `past` | Fetched `temporalweb.asale.org/gramática/sintaxis/el-aspecto-verbal-sus-clases`, HTTP 200; read §23.2ñ through §23.2t (including §23.2o on the same page) | §23.2ñ: imperfecto can present repeated or habitual situations and properties with imprecise limits, versus perfective repeated actions; §23.2o: imperfective continua focuses a situation included in an interval and holds over a concluded period; §23.2p: perfective aspect focuses situations as a whole, from beginning to end, presenting them as complete or finished; a punctual event or a state held over a long period; §23.2q: perfective tenses are compatible with iterative interpretation but do not supply it; §23.2s: lexical aspect and grammatical aspect are distinct parameters, verbs of duration admit both perfective and imperfective forms, grammatical aspect can alter lexical characteristics; §23.2t: duration and limit are lexical vs morphological and telicity tests apply to both imperfective and perfective tenses. |
| NGLE **§23.10a, c** | `past-imperfect` | Fetched `temporalweb.asale.org/gramática/sintaxis/el-pretérito-imperfecto-cantaba-i-información-deíctica-e-información-aspectual`, HTTP 200; read §23.10a–c (relevant a and c) | §23.10a: the imperfect presents situations in their course, focusing internal development "sin aludir a su comienzo ni a su final"; the butler example does not imply that he finished his descent; also links temporal denotation to another past situation or time adjunct. §23.10c: states/properties have no internal course; achievement predicates in imperfect get cyclic/habitual/iterative or narrative readings rather than internal duration. |

**Why the new source was necessary.** The existing `past` record (`NGLE §23.2ñ, p–t`) defines the perfective whole and distinguishes viewpoint, duration and telicity from lexical aspect, but it does not state that the imperfect presents a situation in its course without reference to its beginning or end, nor that the imperfect does not imply completion of the descent. §23.2o (outside the cited range but on the same page, read and noted) describes imperfective continua focusing an interval but does not make the no-endpoint implication explicit. The exact GO wording "The imperfect can present an activity as ongoing at a past reference point without saying how it ended." and the uncertainty's "activity viewed in progress" therefore needed the direct §23.10a/c passage. The record comes from the existing B07 `ngle-23-10` evidence (read directly before citing), is narrowly scoped to §23.10a and §23.10c, and is cited alongside `past` on the `achievement` inference that carries the bounded/in-progress uncertainty. Actual source count: **20** (19 existing + 1 added).

## 4. HOLD: `condition.de-inf`

I read the requested sources directly:

- **NGLE §26.11a** (`temporalweb.asale.org/gramática/sintaxis/el-infinitivo-en-las-oraciones-sustantivas`, HTTP 200): says the prepositional use of `de` with conditional value (`de haberlo sabido yo`) is considered conjunctive and is analyzed in §47.11l; otherwise §26.11a is a classification of substantival infinitive clauses, not a discussion of compound infinitives or counterfactuality.
- **NGLE §47.11l** (`temporalweb.asale.org/gramática/sintaxis/otras-construcciones-de-sentido-condicional`, HTTP 200): states that "Forman prótasis condicionales antepuestas a sus apódosis" the patterns `de + infinitivo`, `para + infinitivo` and `a + infinitivo`; gives examples with simple infinitive (`De venir, vendría a las cinco`) and compound infinitive (`De haberlo sabido, te habría avisado`, plus other `De haber + participle` examples with conditional-perfect or pluperfect-subjunctive apodoses). It links `de + infinitivo` to §26.13ñ. It supports conditional interpretation and the existence of compound-infinitive examples, but does not itself state a rule about anteriority versus counterfactuality.
- **GTG "conjunción condicional"** (`temporalweb.asale.org/gtg/conjunción-condicional`, HTTP 200): states that "No hay duda de que la construcción < de + infinitivo> posee significado condicional en oraciones como De venir Juan, vendrá el lunes", notes the controversy over whether `de` is a preposition or conjunction, and includes conditionals with simple and other forms; it does not discuss `de haber + participle` or anteriority.
- **NGLE §26.13ñ** (followed the actual cross-reference link from §47.11l to `temporalweb.asale.org/gramática/sintaxis/el-infinitivo-y-las-partículas`, HTTP 200): this is the direct compound-infinitive passage. It says the temporal interpretation of the infinitive depends on the main clause and can be prospective (`De enterarme, te avisaré`) or retrospective (`De seguir allí, nos habrían matado`), but then states: "Cuando de se construye con infinitivo compuesto" … "adquiere la interpretación irreal propia de las construcciones llamadas contrafácticas o contrafactuales" … "presuponen el estado de cosas contrario al que se expresa en ellas" (with the gloss that `si lo hubiera sabido` implies `No lo sabía`).

**Contradiction with the exact TL wording.** The GO wording says: "The compound form marks anteriority; it does not alone establish that the condition was false." The time claim says: "The compound infinitive places the conditional situation before its reference point; neither de alone nor compound infinitive morphology alone fixes counterfactuality." The inference step says main-clause tense and context help determine whether the condition is open or counterfactual. NGLE §26.13ñ instead asserts that `de` combined with the compound infinitive acquires the counterfactual/irreal interpretation and presupposes the contrary state of affairs; the main clause is not presented there as the deciding factor for that counterfactuality. This is a substantive conflict between the exact TL text and the primary compound-infinitive passage, not a gap that can be filled by rephrasing or by selecting only §26.11a/§47.11l/GTG. Per the GO ("Если источник противоречит точному тексту TL … — HOLD затронутой темы и сообщить; не перепроектировать и молча не расширять область"), I held `condition.de-inf` unchanged for TL decision rather than redesigning the claim, editing the TL wording, or concealing the contrary passage. No source record for `conditional`/`conditional-alt` was modified.

## 5. Comparisons with accepted B07, B12 and B11 (no rewriting of those articles)

- **B07** (`tense.imperfect-view` etc.): B07 separates the imperfect's internal-course/background viewpoint and habitual readings from the preterite's bounded whole, and its `contrast` inference already states that bounded presentation is not the same as lexical completion and that ordinary completion can be implied for some predicates (its `ngle-23-9`/`ngle-23-10`/`ngle-23-12` records explain predicates and exceptions). P04's `tense.perfective-view` repair aligns with those distinctions: perfective viewpoint vs lexical endpoint vs a separate goal; no B07 field is modified.
- **B12** (`aspect.progressive`): `estar + gerundio` presents an event in its internal course; "A bounded interval is not an achieved goal"; the preterite `estuve + gerundio` does not by itself establish completion/non-completion. B12 keeps viewpoint, lexical endpoint, completion of an episode and accomplishment of a separate goal separate. P04 keeps the same separation for `tense.perfective-view` (bounded whole vs goal achieved; explicit result may come from lexical predicate or sentence material), without modifying B12.
- **B11** (`condition.si`, accepted at `129a33aabc58b22479b723e6a729c1e60b3daba6`): finite `si` conditions distinguish condition from consequence and polarity from actuality; its `operational_limit` explicitly places `de + infinitive` conditions outside that topic. P04's `condition.de-inf` was the separate infinitive topic; it is now held unchanged, and no finite-`si` mood rule was imported.

## 6. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` pilot overlay (maps/topics from copied source map, `expected = set(topics)`) | **PASS** (returned None) |
| Separate local source-map integrity: unique topic/claim IDs, source refs resolvable and `direct`, `unverified` holds, required source fields and https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 20 sources; 20 supported / 8 inference / 2 unverified) |
| Recursive leaf diff vs accepted P03 snapshot | Only the leaves listed in §2; `condition.de-inf` and `C12` and `conditional`/`conditional-alt` identical to P03 |
| Literal offsets: `es[start:end] == text` for all 18 links | **PASS** |
| Preserved entry fields and all other cases (`C10`, `C17` etc.) | **PASS** |
| Case statuses 13 linked / 1 multiple / 1 ambiguous / 2 negative; claim statuses unchanged | **PASS** |
| Entry/case/topic/claim counts: 12 / 17 / 12 topics / 30 claims; sources 20 | **PASS** |
| REPORT quotes verified as literal substrings of final JSON and source extracts | **PASS** |
| Global uniqueness audit of unchanged ES / new Spanish illustrations | not rerun (per GO; ES unchanged, no new illustrations) |

## 7. Gaps and notes for TL

- `condition.de-inf` is HOLD: needs TL decision on the §26.13ñ contradiction with the exact wording; no changes were delivered for it, and its source records remain P03.
- `tense.perfective-view` adds one direct source (`past-imperfect`, §23.10a, c) beyond the existing 19; actual count is 20, with the justification in §3.
- No independent reviewer read the passages beyond the executor; exact ranges read are listed in §3 and §4.
- No P05 was started. Progress remains 54/60 and 54/139 pending TL acceptance. No claim of pilot-wide acceptance is made.
