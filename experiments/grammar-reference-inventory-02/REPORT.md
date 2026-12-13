# SEMANTIC-FINAL-01 — partial review handoff

The revised planning catalog contains **134 article candidates and 340 distinct candidate variants** in 343 article–variant associations. Three additional IDs are navigation-only handles. These totals follow the boundary decisions below and can still change after semantic review. Of the 134 candidates, 59 are launch, 60 core, and 15 extension. The priorities explicitly changed in this revision are in [priorities.tsv](priorities.tsv); the others inherit the provisional baseline. There is no measured reading-coverage figure.

## What was reviewed

The three unchanged raw snapshots were reprocessed using the pinned original extractor and the generated JSON matched the earlier stored indexes in full. The 3,052 structural records still include 219 headings and 2,833 body units. A body with descendants counts once for its direct text; descendants are separate units. Structural equality and unit tests address reproducibility only.

| Semantic status | Mapped | Held | Excluded | Conditional dictionary | Total |
|---|---:|---:|---:|---:|---:|
| Individually reviewed | 76 | 23 | 71 | 2 | 172 |
| Reviewed closed groups | 0 | 0 | 516 | 0 | 516 |
| Earlier disposition carried forward | 1,665 | 460 | 16 | 4 | 2,145 |

The two closed groups are literal scope labels and entire blocks consisting only of a bracketed cross-reference. The grouping predicate matches the complete direct text and never classifies descendants. Separately, individual review revisited 91 previously held units, 52 previously routed units, 22 exclusions and seven conditional dictionary suggestions. Some groups within the individual review share reasons where the same contrast was verified across their concrete locators. The review was targeted, not an independent accuracy sample.

The [decision evidence](decision-evidence.json) records work at locator level, including wrong dictionary routing for family-name article use and a property construal incorrectly under verbal periphrasis. The 23 explicitly held records identify a competing topic or a missing boundary and why no count or level claim follows from that decision. Two have inconsistent PCIC level headers and stay unassigned. The remaining 460 carried-forward holds still need individual or narrower group review, as do the 1,665 legacy candidate routes, 16 exclusions and four dictionary suggestions. Per-level and per-section residuals are in [counts](counts.json). This is a substantial remaining semantic gap and blocks a final freeze.

Reviewed variants with any linked PCIC evidence cumulate to 24 for A1–A2, 42 for A1–B2 and 49 for A1–C2. Where a variant is mentioned only in an illustrative frame, the evidence record says so. These figures are distinct from the earlier article-level candidate links and do not assign levels to unreviewed siblings.

## Boundaries and provenance

- `mood.stance` and `clause.cause-purpose` are indexes preserving the original handles. Follow the articles for distinct mechanisms such as assertion, factual evaluation and possibility, or cause versus intended outcome. `discourse.additive-focus` redirects to emphatic coordination and scalar focus. Preserve the separation from corrective replacement.
- Share the planned prospective, future anterior and subjectless-obligation variants across their applicable articles. The agreeing and invariable participle contrast remains a recognition diagnostic. Weather, generic actors and optative utterances retain a separate reading. [Contrasts and decisions](boundaries.tsv)
- Lexical plurality and productive mass-to-count recategorization remain separate. The entity-denoting free relative, neuter nominal property and exclamative degree readings likewise remain distinct.
- A2 article and B2 gender locators document the article alternation before stressed initial a. Treat it as a targeted recognition extension to an existing article and keep feminine agreement explicit. [NGLE §11.1c](https://www.rae.es/sites/default/files/sala_prensa_dosier_gramatica_2009.pdf#page=13)
- A2 §9.1.6 illustrates phase markers inside a perfect-tense example. The phase semantics come from the B07 source map, which separates cessation from pending change. The same source map substantiates current-period, regional continuative and closed-period perfect readings. A text about present relevance alone cannot establish that the situation continues. [B07 source map](../grammar-reference-authoring-b07/source-map.json)
- PCIC routes, reviewed locators, and academic claims are tracked separately. The academic crosswalk remains partial. It reuses the already inspected NGLE sections, GTG/DPD references and accepted evidence from B06/B07; any additional gaps still require adjudication rather than counting a chapter pointer as proof of a reading. The prior sixteen accepted articles remain accepted at the frozen snapshot, independently of whether a proposed variant has accepted coverage.

The queue contains 102 proposed new article assignments. The frozen base also contains 16 accepted, 12 draft and four B08-reserved article IDs. Preserve accepted material and use the explicit consolidation notes for any later work. No new batch is authorized by this handoff. [Production plan](PRODUCTION.md)
