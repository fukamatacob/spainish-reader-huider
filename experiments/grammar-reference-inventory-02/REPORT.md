# PCIC grammar inventory and scope estimate

**PARTIAL — READY FOR TL REVIEW.** All source units are indexed and classified by disposition. The remaining review debt is semantic, including 551 held blocks and candidate links or exclusions still awaiting individual judgment.

Three [PCIC grammar inventories](https://cvc.cervantes.es/ensenanza/biblioteca_ele/plan_curricular/indice.htm) were processed across all 15 chapters. The pinned inputs contain 155 tables, 298 cells and 3,052 indexed units. An independent ordered-tree walk reconciled all three pages with zero unowned nonblank text fragments in the cells. Six page-navigation entries were outside the grammatical inventory. The source's organization was interpreted using the [PCIC grammar introduction](https://cvc.cervantes.es/ensenanza/biblioteca_ele/plan_curricular/niveles/02_gramatica_introduccion.htm).

Of the indexed units, 219 are headings and 2,833 are body units. Body units include 1,767 leaves and 1,066 parents with their own text. The counts measure source structure. A body can contain several readings or examples, and several bodies can support the same construction. Table counts and unit counts therefore cannot estimate article counts directly.

| PCIC level | Body units | Candidate routes | Held | Excluded or other | Articles linked at that level | Cumulative linked articles |
|---|---:|---:|---:|---:|---:|---:|
| A1 | 279 | 138 | 74 | 67 | 48 | 48 |
| A2 | 405 | 229 | 88 | 88 | 70 | 87 |
| B1 | 460 | 279 | 73 | 108 | 78 | 104 |
| B2 | 603 | 395 | 104 | 104 | 80 | 117 |
| C1 | 582 | 388 | 101 | 93 | 84 | 120 |
| C2 | 496 | 288 | 109 | 99 | 64 | 123 |

The eight remaining bodies have no assigned level. Two cells in B1–B2 adjectival position have visible labels inconsistent with the source header IDs. The other six are unlabelled organizational or reference entries. The totals are 1,717 routed, 551 held, 554 excluded and 11 assigned conditionally to dictionary lookup. A routed block can support more than one topic. Cumulative figures count first observed links in the snapshots and do not measure text comprehension or prescribe a study order.

## Article estimate

| Stage | Article candidates | Article–variant associations |
|---|---:|---:|
| Launch | 51 | 117 |
| Core | 67 | 173 |
| Extension | 19 | 45 |
| Total | 137 | 335 |

There are **334 distinct proposed variants**. The future perfect temporal/anterior reading has a shared ID where it is accessed through both articles. These counts describe the current scope after consolidation. Held material can add distinctions, and source review can collapse or remove candidate distinctions. No supported extrapolation can yet turn 137 into a final article count. Of 137 candidates, 123 have a PCIC locator at table granularity. For the other 14, the catalog distinguishes academic leads from candidate scope without a located match. Neither group makes a claim about a construction's absence from PCIC.

All 50 prior stable topic IDs have a one-to-one crosswalk. The inventory adds 87 new candidates. Within the original 50, 16 are accepted research entries, 12 are drafts, four remain reserved for B08 at this snapshot and 18 were unassigned. The prior files remain untouched.

## Classification decisions

Implicit subject and topic dislocation retain distinct purposes. Relative mood, complement mood and concessive mood retain separate decision rules. Shared labels such as `se` and `haber` are insufficient to establish identity. The catalog separates argument structure, passive and impersonal readings, and distinguishes existential `haber` from its auxiliary use. Surface inflection paradigms without an explanatory contrast do not count as separate articles. Inflection with a distinct reading stays in scope. [Cases](cases.json) include actionable decisions and unresolved boundaries.

For each body, the most specific applicable routing cue is used. Table or subsection routing indicates a candidate even where the paragraph itself lacks a decisive cue. Organizational labels and bare cross-references have separate exclusion reasons. Ambiguous forms and mixed headings remain held when a decision requires contextual interpretation. The largest held groups are pronouns (100), verbs (65), complex clauses (60), quantifiers (58), and articles (56). The [counts](counts.json) give the backlog by exact table for a second pass.

A stratified manual calibration sampled 30 source blocks, four routed and one held per level from the initial run. It informed rules for attributive structures, complement clauses as objects, neuter demonstratives, impersonal and periphrastic readings, dislocation, rare subjunctive tenses and imperative-shaped exclamation. A lexicalized `para` frame was excluded from inference of purposive meaning. Standalone organizational labels were also separated. This calibration guided rule changes and is not an independent accuracy sample.

## Academic and product boundaries

The [NGLE chapter index](https://temporalweb.asale.org/sites/default/files/Indice_contenidos_gramatica.pdf) supports navigation across morphology, nominal syntax, reference, predication, modality, clause linkage, focus and negation. [Academic coverage](academic-coverage.tsv) gives the systematic chapter crosswalk. [Evidence](academic.tsv) distinguishes direct passages from prior research and preserves exact section anchors where available. Verifying a claim for a particular reading remains separate from finding its chapter. This is a partial institutional crosswalk and does not claim that every NGLE construction was inventoried.

Read-only comparison with product checkpoint `db848fd9bb558927f28e0aff1bb8372397d4b33a` limits the 11 lookup dispositions to lemma/gloss cases when the lexical entry is actually present. `DictionaryLookup.kt` returns lexical details but does not establish a complete inflection inventory. Morphology is optional in `LexicalLookup.kt` and absent on the Anchored adapter paths inspected. The adapter's phrase/span information likewise gives no proof of grammar-reference coverage. Meaningful contrasts, gaps in lexical coverage and grammatical uses of fixed frames remain reviewable. The existing AI grammar presentation is not scored as a curated reference entry.

Before freezing the catalog, adjudicate held and broad table routes, then review the academic-only or unresolved topics and the exclusion sample. No percentage of coverage of real reading is established here.

Launch emphasizes contrasts that can change who did what, whether it happened, and how the sentence links to its context. This includes reference and clitics, everyday predication, core tense and mood, negation, and basic clause relations. Core adds alternate frames, productive argument patterns and discourse contrasts that build on those distinctions. Extension retains advanced, restricted or regional distinctions where they matter to recognition or interpretation. A source level does not place an item in a stage by itself. Reading frequencies remain unknown.
