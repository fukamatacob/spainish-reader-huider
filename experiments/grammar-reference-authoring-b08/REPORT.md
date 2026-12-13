# GRAMMAR-REFERENCE-AUTHORING-B08 — report

Status: READY FOR TL REVIEW. No holds; `holds.json` not created.

## Envelope

- Branch `task/grammar-reference-authoring-b08`, base `22b9fbfc37bc01b45283d6bd0313a501236778cf` (accepted B07).
- Files: `source-map.json`, `batch.json`, this report. No prior pilot or accepted batch file was modified.
- Contract: frozen `AUTHORING.md` v1, `catalog.json`, `validate.py` unchanged. The `--batch` CLI was not used; the B06/B07 overlay was rerun with `q = experiments/grammar-reference-authoring-b08`, the four B08 IDs and `batch_id = "B08"`.

## Claim ledger

- 10 supported, 2 inference, 0 unverified; 12 claims across 4 topics, 12 sources, all `access: direct`.
- Inferences: `coordination.ni / boundary`, `scope.only-even / even-negation`.
  - `coordination.ni / boundary`: §31.9p describes ni as joining coordinated elements under negation; §40.8g–i put the scalar reading with ni siquiera. Saying that ordinary paired ni asserts no defeated expectation is a contrast built from the two passages, not a sentence either contains.
  - `scope.only-even / even-negation`: §40.8b says the other elements of the scale may or may not be present, and §40.8g gives ni siquiera as no ... incluso. Extending 'may or may not be present' from the scale to a claim about each sentence is the inference.

Per topic:
- `scope.negative-concord` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `coordination.ni` — 3 claims: 2 supported, 1 inference, 0 unverified.
- `coordination.contrast` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `scope.only-even` — 3 claims: 2 supported, 1 inference, 0 unverified.

## Sources

- `ngle-48-3` — NGLE §48.3, §48.3a, §48.3b, §48.3d, §48.3e, §48.3g and §48.3k — access direct, retrieved 2026-12-14
- `ngle-48-7` — NGLE §48.7, §48.7a — access direct, retrieved 2026-12-14
- `gtg-tpn` — GTG, término de polaridad negativa — access direct, retrieved 2026-12-14
- `ngle-31-9` — NGLE §31.9, §31.9p, §31.9q and §31.9r — access direct, retrieved 2026-12-14
- `gtg-coord` — GTG, coordinación — access direct, retrieved 2026-12-14
- `ngle-31-10` — NGLE §31.10, §31.10a, §31.10c, §31.10d, §31.10ñ, §31.10p and §31.10q — access direct, retrieved 2026-12-14
- `ngle-40-6` — NGLE §40.6, §40.6j — access direct, retrieved 2026-12-14
- `dpd-sino` — DPD, sino, §2.1 — access direct, retrieved 2026-12-14
- `ngle-40-5` — NGLE §40.5, §40.5c, §40.5d, §40.5e and §40.5f — access direct, retrieved 2026-12-14
- `ngle-40-8` — NGLE §40.8, §40.8b, §40.8c, §40.8g and §40.8i — access direct, retrieved 2026-12-14
- `ngle-40-9` — NGLE §40.9, §40.9a, §40.9d and §40.9e — access direct, retrieved 2026-12-14
- `gtg-foco` — GTG, adverbio de foco — access direct, retrieved 2026-12-14

All pages were read on the official ASALE temporal mirror; live rae.es returned 403 on this route in earlier batches and was not retried here. Recorded `url` values are canonical rae.es addresses and `retrieved_url` values are the mirror pages actually fetched. Each page was accepted only after checking its JSON-LD `DefinedTerm` for the expected section number; every B08 pointer resolved on the first attempt.

`/gtg/` is used only for the three glossary entries listed; `/glosario/` was not consulted. The GTG entries are general definitions and are cited only where a general definition is the claim; the specific behaviours come from NGLE and DPD.

Two pointer notes for the record. The GO lists `§48.3q–r` as a source for ni in the negative-alternation page; on reading, §48.3q–r concern relative clauses that license negative indefinites and say nothing about ni coordination, so the ni position rule is cited from §31.9p, which states it directly. The GO lists `§31.9p` as holding the positional rule and that is confirmed. `ni siquiera` is treated in §40.8g–i rather than §40.9, so the scalar-focus claim is cited there.

## Entries and cases

- 4 entries, each with its exact three prescribed claim IDs and an original Spanish example/contrast pair; no `regional_scope` field.
- 18 cases: 14 linked, 1 multiple, 1 ambiguous, 2 negative. All 18 fixed strings appear verbatim and in order.
- Every completed topic has at least one unambiguous positive occurrence: `scope.negative-concord` in C01–C04, `coordination.ni` in C05–C08, `coordination.contrast` in C13–C15, `scope.only-even` in C09–C12 and C17.
- P08-C08 is `multiple` because nunca both supplies the negation (negative concord) and licenses the postverbal ni group; both topics are substantive there.
- P08-C12 is `ambiguous` with two readings: excluding other actions of Clara, or excluding other objects she reviewed. §40.5c–e and §40.9d leave more than one focus possible in a written position, so the sentence alone does not settle it.
- Negatives: P08-C16 (`si no` is the conditional particle plus negation, not `sino`) and P08-C18 (plain affirmative, no B08 form).

## Structural check (actual output)

```
B08 structural PASS 4 18
```

Independent assertions, offsets computed by `str.find`:

- All 18 case IDs and Spanish strings equal the GO list, in order.
- Prescribed claim-ID sets equal exactly, in the ledger and in each entry.
- Every link satisfies `es[start:end] == text`; every link claim ID exists in its topic's ledger.
- Both negative links carry no `topic` and no `claim_ids`.
- Uniqueness was run against **126** prior Spanish strings — 24 from `pilot-reference.json`, 17 from `pilot-context.json`, 21 from B05, 40 from B06 and 24 from B07 — plus the 18 fixed cases and the 8 new entry example/contrast strings (26 new strings in total). Normalization is NFC, casefold, whitespace collapse and trailing-punctuation removal. Collisions: 0; internal duplicates: 0.

A structural pass is not linguistic approval.

## Self-corrections before freeze

Read back from the written JSON, not the draft:

1. The `coordination.ni` rule first said the ordinary pattern gives "neither rather than not both". That overstates: §31.9p and §31.9r allow the postverbal group an open-choice reading as well. The entry, the `alternatives` claim and C05–C07 now present both readings and note that only the preverbal ni...ni pattern excludes the inclusive one.
2. The `incluso` claim first described it as adding its focus to a set, like también. §40.8b makes it a scalar adverb that places its focus at one end of an implicit scale. Reworded, and C11 no longer implies that other people acted.
3. The `pero` wording said both presented propositions can hold without qualification. With `pero sí` the two conjuncts can be contradictory, so the entry now says the contrast is with an inferred expectation and that the second part qualifies rather than duplicates the first.
4. The negative-concord example pair used `contestó`, which English renders with an ambiguous subject. Both the distinction and C03 now state that the subject is not marked for gender or person.
5. C07 said "the repeated ni" of `No trajeron ni pan ni fruta`, where no preverbal element follows **two** postverbal alternatives. Corrected to describe the second ni as continuing the coordination.
6. C10 cited `inclusion` as well as `exclusion` for a sentence with no inclusion marker. Now cites `exclusion` only. C17 keeps `inclusion` because incluso/ni siquiera are classified as inclusion adverbs in §40.5f.
7. The `preverbal` claim first implied that no variety in contact with another language keeps a preverbal no. §48.3b records exactly that, so the claim and entry now name the exception rather than ruling it out.

## Limits a reviewer should check

- `scope.negative-concord` covers negative indefinites and adverbs. Plain no, sin, interrogatives and metalinguistic repetition are outside it.
- `coordination.ni` covers verb and noun coordination; subject-verb agreement across coordinated subjects is outside it, matching the catalog boundary.
- `coordination.contrast` covers ordinary pero and corrective sino. Additive no solo ... sino también and reformulation are named as boundaries only.
- `scope.only-even` deliberately leaves C12's focus unresolved, because the written sentence does not decide it.

## Cost and route

Executor route: DeepSeek via Claude Code, as assigned. The session model label is a compatibility alias and is not evidence about the backend; provider identity and usage counters were unavailable, so token usage is **UNKNOWN**. No Codex call, no paid API request, no credential inspection, no catalog/validator/contract edit, no merge, no branch other than the designated one.
