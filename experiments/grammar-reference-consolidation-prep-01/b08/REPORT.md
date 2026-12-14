# GRAMMAR-REFERENCE-AUTHORING-B08 — report

Status: READY FOR TL REVIEW after FIX-01. No holds; `holds.json` not created.

## Envelope

- Branch `task/grammar-reference-authoring-b08`, FIX-01 base `54ec57014a0a1dec9b30b36be2f36d2a8be9b092`.
- Files: `source-map.json`, `batch.json`, this report. Fixed inputs, order and the 18 case strings are unchanged; no prior accepted batch was touched.
- Contract: frozen `AUTHORING.md` v1, `catalog.json`, `validate.py` unchanged. The B08 overlay uses `batch_id = "B08"` and the four B08 IDs.

## FIX-01 changes

1. **§48.3q–r pointer.** I previously reported that these paragraphs did not concern `ni`. That was wrong, and I have reread them. §48.3q gives the single- and double-`ni` negative patterns (`No llamará el lunes ni el martes` / `No llamará ni el lunes ni el martes`), and §48.3r states that only the repeated `ni A ni B` can be fronted, while fronting `A ni B` is rejected. Both are now in the `ngle-48-3` record and in the `position` claim. My earlier report note was the error, not the GO pointer.
2. **scope.negative-concord.** The function is scoped to declarative clauses with a licensor that may be `no` or another negative word. The false claim about `contestó` — that it is first person — is gone: `contestó` is third-person singular, also used with `usted`, and the subject here is explicitly `nadie`, so there is no person ambiguity to teach. The distinction now gives the ordinary English translation only. The `meaning` claim says "not two logically cancelling negations" rather than contrasting with English wholesale, since some English varieties have concord. The copied NGLE illustration in usage is replaced with an original sentence.
3. **coordination.ni.** Function, usage, the `alternatives` claim and the topic limit now state that negating a disjunction can share truth conditions with denying each component, that the postverbal pattern admits both the disjunction-under-negation and the two-negated-propositions reading, and that NGLE also allows an open-choice reading the named alternatives need not exhaust. The entry no longer presents "not one or the other" as a different truth value. Only the repeated form is said to allow fronting. Both `en` strings use *They*.
4. **coordination.contrast.** The entry no longer reuses NGLE's example sentences; the three copies are replaced with original ones. The reference pair is now `El abrigo es viejo, pero está limpio` / `El abrigo no es viejo, sino nuevo`, which shows two compatible descriptions against a denied-and-replaced one. The `si no` wording is "the two-word sequence `si no` is the conjunction `si` followed by negation `no`", with no claim that every `si no` is conditional. The `sino` claim and record say the replaced element is the focus of the negation, which may be a constituent or, in some analyses, a whole proposition — not that the entire clause is always false.
5. **scope.only-even.** Prosody is now named alongside position and context in the usage and the `exclusion` claim. The `incluso` and `ni siquiera` wording says other alternatives may remain implicit without claiming they failed to hold, and the `even-negation` inference step no longer derives a truth-entailment claim from non-mention. C11 and C17 are reworded to match. C12 stays `ambiguous`.

## Claim ledger

- 10 supported, 2 inference, 0 unverified; 12 claims across 4 topics, 12 sources, all `access: direct`.
- Inferences: `coordination.ni / boundary`, `scope.only-even / even-negation`.
  - `coordination.ni / boundary`: contrasts ordinary paired `ni` with scalar `ni siquiera` and elliptical uses; the "no asserted expectation" part is a bounded contrast between §31.9 and §40.8, not a quoted sentence.
  - `scope.only-even / even-negation`: restates §40.8b on scale members being optionally present and §40.8f–g on `ni siquiera` as `no ... incluso`; the step is applying "may or may not be present" to a single sentence without asserting non-occurrence.

Per topic:
- `scope.negative-concord` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `coordination.ni` — 3 claims: 2 supported, 1 inference, 0 unverified.
- `coordination.contrast` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `scope.only-even` — 3 claims: 2 supported, 1 inference, 0 unverified.

## Sources

- `ngle-48-3` — NGLE §48.3, §48.3a, §48.3b, §48.3d, §48.3e, §48.3g, §48.3k, §48.3q and §48.3r — access direct, retrieved 2026-12-14
- `ngle-48-7` — NGLE §48.7, §48.7a — access direct, retrieved 2026-12-14
- `gtg-tpn` — GTG, término de polaridad negativa — access direct, retrieved 2026-12-14
- `ngle-31-9` — NGLE §31.9, §31.9p, §31.9q and §31.9r — access direct, retrieved 2026-12-14
- `gtg-coord` — GTG, coordinación — access direct, retrieved 2026-12-14
- `ngle-31-10` — NGLE §31.10, §31.10a, §31.10c, §31.10d, §31.10ñ, §31.10p and §31.10q — access direct, retrieved 2026-12-14
- `ngle-40-6` — NGLE §40.6, §40.6a and §40.6j — access direct, retrieved 2026-12-14
- `dpd-sino` — DPD, sino, §2.1 — access direct, retrieved 2026-12-14
- `ngle-40-5` — NGLE §40.5, §40.5c, §40.5d, §40.5e and §40.5f — access direct, retrieved 2026-12-14
- `ngle-40-8` — NGLE §40.8, §40.8b, §40.8c, §40.8f, §40.8g and §40.8i — access direct, retrieved 2026-12-14
- `ngle-40-9` — NGLE §40.9, §40.9a, §40.9b, §40.9c, §40.9d and §40.9e — access direct, retrieved 2026-12-14
- `gtg-foco` — GTG, adverbio de foco — access direct, retrieved 2026-12-14

All pages were read on the ASALE temporal mirror; `url` values are canonical rae.es addresses and `retrieved_url` values are the mirror pages fetched. Each page was accepted only after its JSON-LD `DefinedTerm` matched the expected section. The source records summarize what each passage establishes; learner-facing prose and examples in the entries are original.

Pointer notes: `/gtg/` is used only for the three glossary entries; `/glosario/` was not consulted. `ni siquiera` is treated in §40.8f–i, which is what the `ngle-40-8` record cites. `§40.6a` is cited for the general notion of negation focus and `§40.6j` for the licensing restriction, which is what those paragraphs contain.

## Entries and cases

- 4 entries, each with its exact three prescribed claim IDs and an original Spanish example/contrast pair; no `regional_scope` field.
- 18 cases: 14 linked, 1 multiple, 1 ambiguous, 2 negative. All 18 fixed strings appear verbatim and in order.
- Every completed topic has at least one unambiguous positive occurrence: `scope.negative-concord` in C01–C04, `coordination.ni` in C05–C08, `coordination.contrast` in C13–C15, `scope.only-even` in C09–C12 and C17.
- P08-C08 is `multiple`: the `ni` link spans the whole clause, so it contains the `nunca` the `position` claim depends on, and `nunca` is separately linked to `preverbal`.
- P08-C12 is `ambiguous` with two readings (other actions of Clara; other objects she reviewed), supported by §40.5c–e and §40.9d.
- Negatives: P08-C16 (`si no` = conditional particle plus negation) and P08-C18 (plain affirmative).

Actual case claim IDs, generated from the JSON and listing every link: P08-C01 → scope.negative-concord ['preverbal']; P08-C02 → scope.negative-concord ['postverbal']; P08-C03 → scope.negative-concord ['preverbal', 'postverbal', 'meaning']; P08-C04 → scope.negative-concord ['postverbal']; P08-C05 → coordination.ni ['alternatives', 'position']; P08-C06 → coordination.ni ['alternatives', 'position']; P08-C07 → coordination.ni ['alternatives', 'position']; P08-C08 → coordination.ni ['alternatives', 'position']; scope.negative-concord ['preverbal']; P08-C09 → scope.only-even ['exclusion']; P08-C10 → scope.only-even ['exclusion']; P08-C11 → scope.only-even ['inclusion']; P08-C12 → scope.only-even ['exclusion']; P08-C13 → coordination.contrast ['pero']; P08-C14 → coordination.contrast ['sino']; P08-C15 → coordination.contrast ['sino', 'finite']; P08-C17 → scope.only-even ['even-negation'].

## Structural check (actual output)

```
B08 structural PASS 4 18
```

Independent assertions:

- All 18 IDs and Spanish strings equal the GO list, in order.
- Prescribed claim-ID sets equal exactly, in the ledger and in each entry.
- Every span satisfies `es[start:end] == text`; every link claim ID exists in its topic's ledger; both negative links have no `topic` and no `claim_ids`.
- No case object carries a case-level `claim_ids` key (the stray one on C05 is removed).
- Uniqueness against **126** prior strings (24 pilot-reference, 17 pilot-context, 21 B05, 40 B06, 24 B07) plus the 18 fixed cases and 8 new entry strings: 0 collisions, 0 internal duplicates, after the reference-pair replacement.

A structural pass is not linguistic approval.

## Limits a reviewer should check

- `scope.negative-concord` covers negative indefinites and adverbs; plain `no`, `sin`, interrogatives and metalinguistic repetition are outside it.
- `coordination.ni` covers verb and noun coordination in ordinary patterns; subject-verb agreement across coordinated subjects and elliptical standalone uses are outside it.
- `coordination.contrast` covers ordinary `pero` and corrective `sino`; additive `no solo ... sino también` and reformulation are boundaries only.
- `scope.only-even` leaves C12 unresolved because the written sentence does not decide the focus.

## Cost and route

Executor route: DeepSeek via Claude Code, as assigned. The session model label is a compatibility alias, not evidence about the backend; provider identity and usage counters were unavailable, so token usage is **UNKNOWN**. No Codex call, no paid API request, no credential inspection, no catalog/validator/contract edit, no merge, no branch other than the designated one. INVENTORY-02 on its own branch was not touched.
