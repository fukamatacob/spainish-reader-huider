# GRAMMAR-REFERENCE-AUTHORING-B06 — REPORT

Status: READY FOR TL REVIEW (after FIX-02)

## Assignment

- Issue: #142; GO 7678945535, B06/FIX-01 review 7680333806, B06/FIX-02 GO 7680606302.
- Base for this revision: `9516847d3e487bef6fa72ef78218820152955226`.
- Branch: `task/grammar-reference-authoring-b06`; same worktree.
- Output: `source-map.json`, `batch.json`, this report. No frozen file modified.

## Model route

Owner-configured route: DeepSeek via Claude Code. The session alias reports Claude Sonnet 5; the alias is not backend evidence. No credentials inspected. No Codex calls.

## Source access

Live `www.rae.es` returns 403; sources were read on the official ASALE mirror `temporalweb.asale.org`. Records carry `access` (`direct` only where I actually opened the passage), `section`, canonical `url`, `retrieved_url` and `access_date`.

Read for this revision (access date 2026-12-14): GTG `acusativo`; NGLE §15.7g and §3.1f–g; NGLE §34.6a–b and §34.6e; DPD `leísmo` §2, §4g; DPD `lo` entries. Previous verification (2026-12-13) is unchanged.

`source-map.json` now has 19 source records. Counts read from the JSON: **20 supported, 4 inference, 0 unverified**.

## Changes applied under FIX-02

1. `clitic.object` function: replaced "Neuter lo also serves direct objects and nominalized qualities" with the TL wording — `lo` may be masculine singular or neuter as a direct-object pronoun, neuter `lo` can refer to a previously expressed proposition, and the neutral article `lo` in `lo importante` is a different use. Usage scoped: masculine/feminine accusatives vary in gender and number; neuter `lo` does not. `roles` claim given the equivalent wording and now cites `gtg-acusativo` (new record, actually opened: neuter `lo` is direct object or predicate complement) plus `dpd-lo`, whose record now separates the article/pronoun distinction from the place-name boundary.
2. C18 explanation replaced exactly as instructed; C08 "several feminine things" → "several grammatically feminine referents".
3. `clitic.placement` function now opens "In contemporary standard Spanish,".
4. `ellipsis.nominal` usage: "an elided noun may change number to match the antecedent but not gender" → "the understood noun may differ in number from its antecedent; in these anaphoric examples it retains the antecedent's grammatical gender". Same correction in the `agreement` claim and in `ngle-num.supports`. Contrast distinction replaced with the TL wording (singular `abrigo` implied by plural `abrigos`; singular article/adjective point to one coat). `ngle-15-7` supports/limit scoped: gender normally retained, §15.7g partitive/inclusive exceptions noted as outside this entry's examples. C22 now says the earlier mention of `camisas` makes `camisa` recoverable.
5. `se.passive/boundary` status changed to **inference**, citing `change-state` with §34.6e added; support/limit text says the transitive ~ `se`-intransitive alternation supports the reading but does not categorize every singular `se`. `agent` claim unchanged.
6. Report asserts recomputed counts and the targeted checks below.

`ellipsis.nominal/boundary` remains **inference** (its full scope is not directly stated in one passage); `agreement` and `omission` are supported.

## Structural check

Ran the exact B06 overlay block, the exact fixed-sentence/order assertions, and the cross-batch uniqueness check.

- `B06 structural PASS 8 24`
- Exact 24 sentences and IDs PASS; uniqueness vs pilot/B05 PASS.
- Case statuses: linked 21, negative 2, ambiguous 1.
- Claim statuses: supported 20, inference 4.
- Targeted assertions PASS: no "match the antecedent" in `ellipsis.nominal`; no "nominalized qualities" in `clitic.object`; C18 starts "Lo is a direct-object pronoun here."; `clitic.placement` opens "In contemporary standard Spanish,"; `se.passive/boundary` is inference.

A structural PASS does not verify authorship, grammatical support or translation.

## Limitations

- Four inference claims remain, listed programmatically from the JSON: `se.passive/agent`, `se.passive/boundary`, `nominal.neutral-lo/contrast`, `ellipsis.nominal/boundary`. Each names the verified passage and the added step.
- No `regional_scope`; documented variation stays in `usage`.
- Token count and cost: UNKNOWN.
- No merge, no next batch.
