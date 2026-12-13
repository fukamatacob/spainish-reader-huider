# GRAMMAR-REFERENCE-AUTHORING-B06 — REPORT

Status: READY FOR TL REVIEW (after FIX-01)

## Assignment

- Issue: #142; GO comment 7678945535, review comment 7680333806 (FIX-01).
- Base SHA for the original batch: `617da00f48fc58fc7b9791725214cfcd6722219a`.
- Base SHA for FIX-01: `0425c21487ab128a71964437bbf31e97b05ced35`.
- Branch: `task/grammar-reference-authoring-b06`; same worktree.
- Output: `experiments/grammar-reference-authoring-b06/source-map.json`, `batch.json`, this report. No frozen file modified.

## Model route

Owner-configured route: DeepSeek via Claude Code. The session alias reports Claude Sonnet 5; per the B05 TL note this label is a compatibility alias, not backend evidence. No credentials inspected. No Codex calls.

## Source access

Live `www.rae.es` returns 403; all sources were opened on the official ASALE mirror `temporalweb.asale.org`. Every source record carries `access: direct`, the section anchor, the canonical `url`, the `retrieved_url` (mirror) and `access_date`.

Sources read for the original batch (access date 2026-12-13): DPD *pronombres personales átonos* (§1, §6b), *se* (§1a, §2.1–2.3), *leísmo* (§1–2, §4g), *el* §1, *lo* §3; NGLE §16.7a–c, §16.12a–m, §14.9a–m, §18.2, §18.5a–b; NGB §11.2.2, §11.2.3.2, §11.2.6, §7.6.4; GTG *elipsis*.

Sources read for FIX-01 (access date 2026-12-14):

- NGLE §15.7 (elipsis y anáfora), §15.7a–b, d–e, g.
- NGLE §3.1f–g (número, concordancia, number of tacit nucleus).
- NGLE §34.6a–b (alternancia causativa), via the design source-map pointer.
- DPD *leísmo* §2 and §4g re-read for the exact boundaries.

`source-map.json` has 18 source records. One of them, `dpd-lo`, is retained only as a boundary note for the regional *lo de* + personal-name place use; it is not cited as evidence for ordinary contextual `lo de`, and no claim references it.

## Evidence map

Eight topics, three prescribed claim IDs each. Counts read from the JSON after FIX-01:

| Status | Count |
|---|---|
| supported | 21 |
| inference | 3 |
| unverified | 0 |

Changes in the map under FIX-01:

- `clitic.object` roles/variation rewritten: standard case-distinguishing pattern, neuter lo included, grammatical gender separated from human sex; leísmo described as masculine-person (more often singular) plus courtesy leísmo with usted, not a categorical plural ban.
- `clitic.cluster` replacement/roles rewritten: se does not distinguish le from les; first clitic described as indirect object/recipient; §6b plural transfer recorded.
- `se.passive` agent claim reclassified to **inference** (absence of an overt agent does not entail absence of a cause or an accident). Boundary claim now cites NGLE §34.6 for the anticausative reading.
- `ellipsis.nominal` agreement and boundary claims raised to **supported** on the direct NGLE §15.7g and §3.1f–g passages (elided noun may change number but not gender; competing pronoun-like analysis of `el`).
- `nominal.neutral-lo` contextual claim relies on NGLE §14.9 only; `dpd-lo` removed from its evidence.

## Structural check

Ran the exact B06 overlay block from the GO, plus the exact fixed-sentence, ordering and uniqueness assertions.

Result: `B06 structural PASS 8 24`; exact 24 sentences and IDs PASS; example uniqueness against pilot and B05 PASS. Statuses: linked 21, negative 2, ambiguous 1. Claim statuses: 21 supported, 3 inference. A structural PASS does not verify authorship, grammatical support or translation.

## Substantive self-corrections (FIX-01)

- C03: English now "I saw him/her/you (formal) yesterday"; explanation presents masculine-person leísmo as one reading, courtesy leísmo and other accepted uses as possible, and infers no gender or dialect.
- C01/C18: English keeps an ordinary translation, and the explanations flag the alternative referents (feminine thing, formal usted for C01; C18 states "it" is a natural reading, not a rule that lo denotes a thing).
- C08: no longer claims `las` proves several direct objects; ordinary reading stated, plural-transfer alternative given, and the object count left open.
- C12: removed "by itself"; both readings restated as (i) suppressed agent and (ii) change of state with no causer named and no claim that none existed.
- `possession.su` example/contrast: both now say "Hablo de Elena…" so the possessor is explicitly the same; distinction states su/sus mark the number of cars, not of possessors.
- C19–C21: acknowledge María, Ana, a formal addressee or another salient person; "their"/"her" flagged as one rendering, and formal *your* noted for C20–C21.
- `ellipsis.nominal`: function scoped to anaphoric examples with a note that situational omission exists; distinction corrected to plural `abrigos` → singular `abrigo` (number may change, gender may not); C22 uses singular `camisa`.
- `clitic.placement`: usage scoped to contemporary standard and to placement of the infinitive's clitic before `haber`, not the availability of the construction; the unnecessary claims about interposed `no` and pronominal prepositional complements were removed from the entry text.
- `nominal.neutral-lo`: pattern narrowed; ordinary `lo de` + NP/adverb distinguished from `lo de que` + finite clause; C17 changed to "that business about yesterday".

## Limitations

- No `regional_scope`: no approved regional claim; documented variation stays in `usage`.
- Three inference claims remain; each names the verified passage and the added step.
- Token count and cost: UNKNOWN.
- No merge, no next batch, no Codex.
