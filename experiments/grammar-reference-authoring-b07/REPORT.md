# GRAMMAR-REFERENCE-AUTHORING-B07 — report

Status: READY FOR TL REVIEW. No holds; `holds.json` not created.

## Envelope

- Branch `task/grammar-reference-authoring-b07`, base `ec35936e9677c1b489bd823c80285cb7c6a9ad8a` (accepted B06).
- Files: `source-map.json`, `batch.json`, this report. No prior pilot, B05 or B06 file was modified.
- Contract: frozen `AUTHORING.md` v1, `catalog.json`, `validate.py` unchanged. The `--batch` CLI was not used; the batch-overlay check from the B06 GO comment was run with the prescribed substitutions.

## What was verified first

The claim ledger in `source-map.json` was written and read before any entry or case was drafted, as the procedure requires. All twelve prescribed claim IDs have an entry; each supported claim names the paragraph that carries it.

Sources used:
- `ngle-23-1` — NGLE §23.1, §§23.1h-23.1i — access direct, retrieved 2026-12-14
- `ngle-23-7` — NGLE §23.7, §§23.7a-23.7d and §§23.7p-23.7q — access direct, retrieved 2026-12-14
- `ngle-23-8` — NGLE §23.8, §§23.8a-23.8b — access direct, retrieved 2026-12-14
- `ngle-23-9` — NGLE §23.9, §§23.9a-23.9b, §23.9g and §23.9h — access direct, retrieved 2026-12-14
- `ngle-23-10` — NGLE §23.10, §23.10a and §23.10c — access direct, retrieved 2026-12-14
- `ngle-23-12` — NGLE §23.12, §§23.12a-23.12b, §§23.12g-23.12i, §23.12n — access direct, retrieved 2026-12-14
- `ngle-30-8` — NGLE §30.8, §§30.8f-30.8i and §§30.8s-30.8x — access direct, retrieved 2026-12-14
- `dpd-aun` — DPD, tilde, §4 Tilde en aún/aun, §§4.1-4.2 (the aun entry redirects to this article) — access direct, retrieved 2026-12-14
- `dpd-hasta` — DPD, hasta, §§1-2 — access direct, retrieved 2026-12-14
- `ngle-24-9` — NGLE §24.9, §§24.9q-24.9t — access direct, retrieved 2026-12-14
- `ngle-48-11` — NGLE §48.11, §48.11a and §§48.11g-48.11i — access direct, retrieved 2026-12-14

Live `www.rae.es` returned HTTP 403 (Cloudflare interstitial) for every request, including DLE (`dle.rae.es`). Retrieval therefore went through the official ASALE temporal mirror `https://temporalweb.asale.org/`, whose pages carry the same section text and the section identity in their JSON-LD. Recorded `url` values are the canonical rae.es addresses; `retrieved_url` values are the mirror pages actually read.

Two retrieval problems were resolved rather than papered over:

1. Guessed NGLE slugs return a generic ~5.5 KB index shell with HTTP 200. Every fetched page was checked by body size and by the `DefinedTerm` block in its JSON-LD, and pages that did not identify the expected section number were discarded. The earlier guesses for the pretérito perfecto compuesto returned only shells; the real section numbers (§23.7, §23.8, §23.9) came from the chapter table of contents, and the real imperfect-opposition slug uses a double hyphen (`...cant%C3%A9--cantaba`).
2. The Glossary of grammatical terms (GTG) is not mirrored: `/glosario/...` returns 404 on the mirror and live rae.es is blocked. The GO lists GTG only as a secondary source (`GTG pretérito imperfecto/aspecto`, `GTG adverbio temporal`, `GTG relevant entries`); NGLE and DPD carried every claim, so no claim was held and none was attributed to GTG. This is a route limitation, not an evidence gap.

`§23.13` (imperfect IV, further aspects of the canté/cantaba opposition) is also absent from the mirror. §23.12 supplies the habitual, progressive and conative readings and the perfective/imperfective statement, so the affected claim needed no hold; the report does not cite §23.13.

DPD `aun` redirects to the article `tilde`, whose §4 is the normative aún/aun rule; it is cited as `DPD, tilde, §4`. DPD has no separate `ya`, `todavía` or `aun` article reachable on this route, so the phase-adverb claims rest on NGLE §30.8 plus that DPD accent rule.

## Claim ledger

- 11 supported, 1 inference, 0 unverified; 12 claims across 4 topics, 11 sources, all `access: direct`.
- Inference: tense.imperfect-view / contrast. The sources state perfectivity and the 'reaching the final limit' reading on one side (§23.9) and external, non-culminating delimitation of atelic predicates on the other (§23.9b, §23.9j). The entry's rule that the preterite is bounded but not automatically a guarantee of the intended result is the bounded join of the two halves; the ledger names that step rather than claiming a single passage states it.

Per topic:
- `tense.imperfect-view` — 3 claims: 2 supported, 1 inference, 0 unverified.
- `tense.perfect-current` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `adverb.endpoint` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `time.until` — 3 claims: 3 supported, 0 inference, 0 unverified.

## Entries and cases

- 4 entries, one per topic, each carrying its exact three prescribed claim IDs. Original Spanish example/contrast pair per entry; no `regional_scope` field (none prescribed, and the `variation` claim is not a metadata assertion).
- 16 cases: 12 linked, 4 negative, 0 multiple, 0 ambiguous. All 16 fixed strings appear verbatim and in order.
- Every case carries at least one positive occurrence of its topic; negative cases are P07-C04 (simple preterite), P07-C06 (simple preterite in a `hoy` frame), P07-C12 (unstressed `aun` = 'even') and P07-C16 (no B07 form present).
- Regional variation is stated in the `tense.perfect-current` usage only, as overlapping systems from §23.7b–c, with the explicit warning that one sentence does not identify the speaker's region. No case says a speaker is from a particular place, and P07-C06 explains its own grammaticality without assigning a dialect.
- No case cites `tense.perfect-current / variation`: an isolated sentence cannot display a variety contrast. The claim is explained in the entry and stays in the ledger; the cases cite the framing claims (`form`, `contrast`) that they can actually show.

## Structural check (actual output)

The B06 overlay was reused with `q = experiments/grammar-reference-authoring-b07`, the expected set `{tense.imperfect-view, tense.perfect-current, adverb.endpoint, time.until}`, `len(s['topics']) == 4`, `batch_id == "B07"`, and the three-claim-per-topic and direct-access assertions unchanged. Result:

```
B07 structural PASS 4 16
```

Additional assertions run outside the frozen validator, with computed offsets (`str.find`), never estimated:

- All 16 case IDs and Spanish strings equal the GO list, in order.
- Prescribed claim-ID sets equal exactly, in the ledger and in each entry.
- Every link span satisfies `es[start:end] == text`; every link claim ID exists in that topic's ledger.
- No entry example/contrast or case string duplicates another, nor any of the 85 Spanish strings from the pilot and B05/B06 (NFCfold, whitespace-collapsed, trailing punctuation dropped).
- No negative link carries a `topic` or `claim_ids` key.

A structural pass is not linguistic approval; the semantic pass below is separate.

## Self-review corrections before freeze

Read back from the written JSON, not from the draft text:
1. The `tense.perfect-current` example originally used the same proposition as fixed cases C05/C06. Replaced with a meal at a relative's house, and the `distinction` was then rewritten because it still described the discarded `ver` example. The new distinction names the actual forms (`hemos comido` / `comimos`).
2. The imperfect `distinction` said the preterite "does not say whether the goal of reading was reached", which overstates: the preterite presents a bounded whole, and the result of reading comes from the verb and object. Reworded.
3. P07-C02 cited `internal` as well as `habitual`. Habit is the operative reading, and `internal` (situation in progress) is not what a repeated-event imperfect shows; `internal` removed from that link.
4. P07-C05 and P07-C07 each cited `contrast` from a single-sentence link. Re-reading §23.7a and §23.8a showed that counting arrivals inside `Este mes` does display the current-period framing that the contrast claim describes, so P07-C07 keeps `form` and `contrast`; P07-C05, which only shows the compound form in a `hoy` frame, now cites `form` alone.
5. P07-C15's link covered only the subordinate clause, but its `negative` claim is about **main-clause** negation. The span now runs from `No saldré` to the end of the clause, so the cited evidence contains the main negator.
6. Gender: P07-C04 and P07-C10 had English `he`/`she` for an unstated referent, and the adverb entry's examples had `He`. All now use neutral English; the cases that do mark gender say why (`médica` in C05).
7. C08 said `ya` reports no surprise without qualification; a sentence alone cannot rule out a surprised speaker. Reworded to say the sentence does not itself report surprise.
8. Two source records were rewritten to match what the passages actually say. For §23.9, the sentence about perfective tenses and 'reaching the final limit of an event' occurs in §23.9g as a remark about the relative adverb cuando, not as a general statement about canté; the support now quotes §23.9a–b and §23.9h, cites §23.9g in its own context, and points the 'no limit on the event' contrast to §23.9i. For §24.9, the record now pairs the subjunctive with anticipated boundaries (§24.9r–s examples), the indicative with attested realized past events, and the future-rejection remark with §24.9t, where it appears.

## Limits a reviewer should check

- `time.until / negative` distinguishes main-clause negation from the optional expletive `no` inside the subordinate (§48.11a, §48.11g–i, DPD `hasta` §1). The expletive subtype and the regional suppression of preverbal `no` are named as boundaries only, per the GO.
- `adverb.endpoint` covers temporal phase use only. Non-temporal `aun` ('even'), concessive `aun`, and `ya` as agreement or 'immediately' are outside it; P07-C12 is the negative control.
- The imperfect entry excludes courtesy and hedging uses; P07-C03 is the state reading that §23.10c requires, not an 'in progress' reading.

## Cost and route

Executor route: DeepSeek via Claude Code, as assigned. The session's model label is a compatibility alias and is not evidence about the backend; actual provider identity and usage counters were not available in this session, so token usage is **UNKNOWN**. No Codex call, no paid API call, no credential inspection, no catalog/validator/contract change, no push to any branch other than the designated one, no Android or production change.
