# GRAMMAR-REFERENCE-AUTHORING-B06 — REPORT

Status: READY FOR TL REVIEW

## Assignment

- Issue: #142, GO comment 7678945535.
- Base SHA: `617da00f48fc58fc7b9791725214cfcd6722219a` (B05 accepted).
- Branch: `task/grammar-reference-authoring-b06`; worktree `/Users/gregorymatasov/Open Code Projects/ReaderHuider-grammar-reference-authoring-b06`.
- Output: `experiments/grammar-reference-authoring-b06/source-map.json`, `batch.json` and this report. No frozen file (catalog, source map, batches, validator, pilot, contract, B05 content) was modified.

## Model route

Owner-configured route for this assignment: DeepSeek via Claude Code. The session alias reports Claude Sonnet 5; per the B05 TL note this label is a compatibility alias and this report does not claim which backend actually ran. No credentials were inspected. No Codex calls.

## Source access

Live `www.rae.es` returned HTTP 403 (Cloudflare) to every request. I used the official ASALE mirror `temporalweb.asale.org`; it served the DPD entries, the NGLE sections and the Nueva gramática básica (NGB) pages. All source entries in `source-map.json` record `access: direct`, the exact section anchor and the retrieved mirror URL.

Sections actually read:

- DPD: `pronombres personales átonos` (§1, §6.b), `se` (§1.a, §2.1–2.3), `leísmo` (§§1–2, §4), `el` §1, `lo` §3.
- NGLE: §16.7a–c (proclisis/enclisis), §16.12a–m (anteposition; `haber que` rejection at §16.12k), §14.9a–m (neuter `lo`), §18.2 and §18.5a–b (possessives, possession semantics).
- NGB: §11.2.2 forms, §11.2.3.2 number, §11.2.6 possession meanings, §7.6.4 elipsis del núcleo nominal.
- GTG: `elipsis`.

Failures and holds: none material. Some guessed NGLE slugs for possessives and nominal ellipsis returned a generic page rather than content; I stopped those variants and used the NGB and GTG equivalents listed above instead. No claim rests on a page I did not read.

## Evidence map

`source-map.json` has 15 sources and 8 topics with exactly the three prescribed claim IDs each:

| Topic | Claims | Statuses |
|---|---|---|
| clitic.object | roles, form, variation | supported ×3 |
| clitic.placement | finite, alternative, restriction | supported ×3 |
| clitic.cluster | replacement, roles, contrast | supported ×3 |
| se.passive | agreement, agent, boundary | supported ×3 |
| se.impersonal | subject, object, boundary | supported ×3 |
| nominal.neutral-lo | nominal, contextual, contrast | supported, supported, inference |
| possession.su | agreement, ambiguity, contrast | supported ×3 |
| ellipsis.nominal | omission, agreement, boundary | supported, inference, inference |

Totals: 21 supported, 3 inference, 0 unverified. Each inference states in its claim text what is derived and from which verified propositions. No topic was held.

## Structural check

Ran the exact overlay block from the GO from the worktree root, then the extra required assertions (exact fixed strings in order, unique examples against pilot and B05, link spans and claim backing).

Results: `B06 structural PASS 8 24`; exact 24 sentences PASS; no duplicate Spanish examples against pilot or B05; all link spans exact; all 8 topics have unambiguous positive occurrences. Statuses: linked 21, negative 2, ambiguous 1.

A structural PASS does not verify authorship, grammatical support or translation.

## Substantive self-corrections

- `P06-C09` and `P06-C24`: negative links initially carried an empty `topic` key, which the validator reads as a foreign topic. Removed the key, keeping the focus span (this matches v1, where negative links have no `topic`).
- `clitic.object` usage: the accepted masculine leísmo is masculine because the referent is a masculine person, not a blanket property of direct objects; wording corrected and the "does not establish the speaker's dialect" caveat restated.
- `P06-C02`: added that `le` marks number, not gender, and that the same form serves both genders.
- `P06-C03`: removed the risk of reading the masculine as independent evidence about the person; the gender is grammatical and comes from the referent.
- `P06-C22`: the earlier explanation claimed feminine *plural* agreement; the fixed sentence has singular `la azul` and `la blanca`. Rewritten so each refers to one of the two shirts.
- `P06-C23`: `el más corto` omits singular `libro`, not plural `libros`; explanation corrected.
- `clitic.placement` usage: added the documented rejection of anteposition with pronominal verbs that take a prepositional complement (§16.12j), so the restriction is not stated only via `haber que`.
- `nominal.neutral-lo` and `ellipsis.nominal` inference claims: rewrote so each names the verified passage it builds on and marks the added step.

## Limitations

- No `regional_scope` field was added: the packet supplies no approved regional claim; documented variation (leísmo, plural transfer with `se`, minority `haber que` anteposition) lives in `usage`.
- Translations avoid assigning gender to unknown referents (C20–C21 use "their"); C03's "him" reflects the grammatical masculine in the sentence, not a claim about a real person.
- Token count and cost: UNKNOWN (no counter exposed).
- No merge; no further batch started.
