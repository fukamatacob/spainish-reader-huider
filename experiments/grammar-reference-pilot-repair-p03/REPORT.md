# GRAMMAR-REFERENCE-PILOT-REPAIR-P03 — REPORT

Task: grammar-reference-pilot-repair-P03. Base: `b64cf3cb71742dfb00602c15cac8c69c96570079` (P02 accepted, TL comment 7717861298). GO: issue #142 comment 7717906013.
Branch: `task/grammar-reference-pilot-repair-p03`. Worktree: `ReaderHuider-pilot-repair-p03`.
Files (new only): `experiments/grammar-reference-pilot-repair-p03/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`.
The three JSON files are complete copies of the accepted P02 snapshot at base (`experiments/grammar-reference-pilot-repair-p02/`). All cumulative P01/P02 changes are preserved. PREP `aef99fa296ca3ef53185c4a49d9f390e2125a97a` was read only as candidate wording; it was not used as a replacement snapshot.
Scope: `relative.nonidentified` only. No Codex, no paid calls, no credentials, no merge, no runtime changes, no edits to historical files, other topics, catalog/queue/schema/validator, no publication beyond the authorized source-only branch push.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links |
| Links | 18; all literal offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (unchanged; unverified holds unchanged) |
| Sources | 19 |

No new cases; no new Spanish illustrations; no new word quota.

## 2. Exact changes (recursive diff against the accepted P02 snapshot)

Leaf-by-leaf diff: **3 changed leaves in `pilot-reference.json`**, **0 in `pilot-context.json`**, **11 in `source-map.json`**; nothing else differs anywhere.

### `pilot-reference.json` — `relative.nonidentified` (`/entries[7]`)

| Field | Change |
|---|---|
| `function` | Replaced with the exact GO text: "In a search or requirement context, a restrictive relative clause can specify the properties a suitable candidate must have, rather than report the properties of someone or something already identified in the conversation." |
| `usage` | Replaced with the normative final text: "In a search, a relative clause can describe what a suitable candidate must be able to do. In a report of a completed finding, the main clause establishes that the speaker reports finding a candidate, and the relative describes that candidate. The contrast depends on the whole sentence, not only the mood. The subjunctive can favor a reading in which the description is a requirement rather than a report about a particular referent. It does not rule out a particular or existing referent. The indicative does not by itself prove that the speaker knows a specific referent or that such a referent exists. Other contexts can affect mood choice." The provisional GO opening that repeated the reference pair was **not** used; `usage` contains no `Busco` or `encontré`. |
| `uncertainty` | Replaced with: "A requirement does not establish that a matching candidate exists or that none exists. Neither mood alone establishes whether a particular referent is known to the speaker." |

Preserved unchanged: `pattern`, `example` (`es`/`en`), `contrast` (`es`/`en` and `distinction`), `claim_ids`.

### `pilot-context.json`

Zero changed leaves. Every case, including `C10` and `C17`, is identical to P02: IDs, ES, EN, statuses, links/offsets, order, explanations, and `C17` link `role: "contrast"`.

### `source-map.json`

| Path | Field | Change |
|---|---|---|
| `topics[7]/claims[0]` (`mood`) | `claim` | Exact GO text: "In restrictive relatives, the subjunctive can favor an attributive or nonspecific interpretation of the antecedent without excluding a referential interpretation. The indicative does not by itself require a specific referent known to the speaker." Status `supported` and sources `["relative","relative-alt"]` retained. |
| `topics[7]/claims[1]` (`limit`) | `claim` | Exact GO text: "A search requirement does not establish whether a matching candidate exists. The indicative contrast in this entry reports a completed finding through its main clause; indicative morphology alone does not establish existence, specificity or speaker knowledge." Status `inference` and sources `["relative"]` retained. |
| `topics[7]/claims[1]` (`limit`) | `inference_step` | Added exact GO text: "The contrast combines relative-clause mood with the search predicate and the report of a completed finding. The latter supplies the reported finding independently of the indicative morphology in the relative. The source permits indicative with unknown or nonexistent referents and does not exclude referential readings with subjunctive." |
| `sources.relative` | `supports`, `limit`, `access_date`, `retrieved_url` | Updated to the passages actually read; `section` remained `NGLE §25.10a–l` (verified as the actual range read), `url`/`access` ("direct") kept. |
| `sources.relative-alt` | `supports`, `limit`, `access_date`, `retrieved_url` | Updated to the passage actually read; `section` remained `NGLE §15.9j` (verified), `url`/`access` ("direct") kept. |

`alternates` and `operational_limit` ("Mood not sole diagnostic for all relatives.") are unchanged. Both source records are exclusive to `relative.nonidentified`. `access_date` is `2026-12-15`; `retrieved_url` is the mirror URL already stored in `url`.

## 3. Evidence actually read

| Source | Record | Read | Verified against the record |
|---|---|---|---|
| NGLE **§25.10a–l** | `relative` | Fetched `temporalweb.asale.org/gramática/sintaxis/el-modo-en-las-subordinadas-relativas-ii-interpretación-de-los-grupos-nominales-que-las-contienen`, HTTP 200; read a–l in full | §25.10a: indicative traditionally favors the specific reading of an indefinite nominal, subjunctive introduces the nonspecific one. §25.10b: definiteness and nonspecificity are not antithetical; an entity can be particular and unknown to speaker/hearer. §25.10c: syntax has other resources besides mood; context (for example a prospective one) matters. §25.10d: familiarity is not a necessary condition for indicative relatives in definite nominals; indicative relatives can refer to nonexistent entities; conversely, indefinite nominals with subjunctive relatives can designate real or existing things. §25.10e: the relation of specificity to existence of the referent and to knowledge of the person or thing is only indirect. §25.10g: the attributive interpretation depends on the internal structure of the nominal and its relation to the main predicate; indicative is not excluded. §25.10i: subjunctive favors the attributive interpretation, while indicative is compatible with it and also with the referential reading. §25.10j: the relation between the indicative–subjunctive pair and the referential–attributive opposition is not direct. §25.10k–l: generic and habitual contexts are included in the consulted range. |
| NGLE **§15.9j** | `relative-alt` | Fetched `temporalweb.asale.org/gramática/sintaxis/especificidad-e-inespecificidad-i-factores-internos--al-grupo-nominal`, HTTP 200; read §15.9j in full with adjacent context | §15.9j: nominal expressions containing a restrictive relative with subjunctive receive the nonspecific interpretation; identity may not yet be established even if existence is assumed; the indicative is compatible with both a specific and a nonspecific situation. For free relatives, subjunctive yields only the nonspecific reading; that narrower free-relative statement is not extended to noun-headed restrictive relatives in this entry. |

No contradiction with the exact TL wording was found; no item was held. Both passages were consulted only in the stated ranges; no wider rule, frequency or dialect claim is made. The `limit` fields record that the passages do not give frequency data or validate our examples, and that `relative-alt` does not claim that mood mechanically determines existence, definiteness or speaker knowledge.

Exact final source-record text:

- `relative.supports`: "Describes the mood alternation in relative clauses: the indicative is compatible with an attributive reading and also with a referential one, the subjunctive favors the attributive or nonspecific reading, and the relationship between specificity, existence and speaker knowledge is only indirect, while the link between relative mood and the referential/attributive opposition is not direct (§25.10a–e, i–j). Indicative relatives can refer to unknown or nonexistent entities (§25.10d–e), and the attributive interpretation depends on the structure of the nominal and its relation to the main predicate (§25.10g)."
- `relative.limit`: "Consult only §25.10a–l. The passages describe relative-clause mood alternation, including generic and habitual contexts (§25.10k–l); they do not cover later subsections, give frequency data or validate our examples."
- `relative-alt.supports`: "States that nominal expressions containing a restrictive relative in the subjunctive receive a nonspecific interpretation, that the identity of the referent may not yet be established even if its existence is assumed, and that the indicative is compatible with both a specific and a nonspecific situation (§15.9j)."
- `relative-alt.limit`: "Consult only §15.9j. The passage describes restrictive relatives in subjunctive; it does not claim that mood mechanically determines existence, definiteness or speaker knowledge, give frequency data or validate our examples."

## 4. Substantive distinction with B28 `relative.restrictive`

B28 (`49297298d0f6839eaab2954e47c7696f1c2350e5`) covers **integrated/restrictive versus supplementary relative clauses** and recognition diagnostics (relative agreement, coordination attachment, clausal antecedent, punctuation). That is a structural and attachment distinction, independent of verb mood: a restrictive relative can appear in indicative or subjunctive, and neither mood decides whether a clause is restrictive or supplementary. B28's own operational limit explicitly leaves mood and indefiniteness in relatives out of its scope. P03 `relative.nonidentified` covers **mood choice inside restrictive relatives** and the interpretation of the antecedent (requirement/nonspecific versus reported finding), not the restrictive/supplementary boundary. The two topics correspond to a catalog `contrast` edge, not to a negative control: in `C17` the link is an intentional `role: "contrast"` counterpart to `C10`, and the reported finding is what the main clause says the speaker found (`encontré`), not an independently verified existence fact.

## 5. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` pilot overlay (maps/topics from copied source map, `expected = set(topics)`) | **PASS** (returned None) |
| Separate local source-map integrity: unique topic/claim IDs, all source refs resolvable, `supported`/`inference` refs all `direct`, `unverified` has no refs and a `hold_reason`, required source fields and https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 19 sources; 20 supported / 8 inference / 2 unverified) |
| Recursive leaf diff vs accepted P02 snapshot | 3 + 0 + 11 changed leaves, all listed in §2; no other leaves |
| Literal offsets: `es[start:end] == text` for all 18 links | **PASS** |
| All cases identical to P02; C17 `role: "contrast"` retained; C10/C17 explanations unchanged | **PASS** |
| Preserved entry fields (`pattern`, `example`, `contrast`, `claim_ids`) | **PASS** |
| Entry IDs/order, case IDs/order, statuses (13 linked / 1 multiple / 1 ambiguous / 2 negative), 12 entries / 17 cases / 30 claims / 19 sources | **PASS** |
| Source IDs, original `url`/`access` provenance, and sections (`NGLE §25.10a–l`, `NGLE §15.9j`) | **PASS** |
| Global uniqueness audit of unchanged ES / new Spanish illustrations | not rerun (per GO; ES unchanged, no new illustrations) |

## 6. Gaps and notes for TL

- No independent reviewer verified the two source passages beyond the executor's direct reading; the exact passages read are listed in §3.
- §15.9j's statement that subjunctive alone yields the nonspecific reading concerns free relatives (`quien te haya dicho eso`); the topic's `mood` claim is limited to restrictive relatives with a noun antecedent and uses "can favor" and "without excluding", supported by §25.10d and §25.10j.
- `inference_step` is new on the existing `limit` claim with status `inference`; reviewer validation of that inference is still required by contract.
- Generic and habitual contexts (§25.10k–l) were read and are noted in the `relative` limit, but the entry's claims do not generalize to all relative clauses; `operational_limit` is unchanged.
- No P04 was started. Progress remains 53/60 and 53/139 pending TL acceptance.
