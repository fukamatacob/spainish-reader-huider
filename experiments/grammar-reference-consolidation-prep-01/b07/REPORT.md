# GRAMMAR-REFERENCE-AUTHORING-B07 — report

Status: READY FOR TL REVIEW after FIX-01. No holds; `holds.json` not created.

## Envelope

- Branch `task/grammar-reference-authoring-b07`, base for this revision `bd3bb9cff845e78bd78d3136e6512be7e68e46bb`.
- Files: `source-map.json`, `batch.json`, this report. No prior pilot, B05 or B06 file was modified, and the fixed case strings are unchanged.
- Contract: frozen `AUTHORING.md` v1, `catalog.json`, `validate.py` unchanged. The `--batch` CLI was not used; the batch-overlay check from the B06 GO comment was run with the B07 substitutions.

## FIX-01 changes

Only the defects named in the TL review were changed. Fixed IDs, Spanish strings, order, topic IDs and claim IDs are untouched.

1. **tense.imperfect-view.** `usage` now opens with background-at-a-reference-point (which a time expression or context may supply) instead of a bare "usually places another event inside it". The achievement sentence was replaced with the four readings §23.10c and §23.12a–b,n describe, and now says the imperfect does not by itself assert that the endpoint was reached; the topic `operational_limit` carries the same scope. The `distinction` no longer says the preterite leaves success open for every predicate: it now separates bounded presentation from lexical completion and keeps the whole-newspaper case where ordinary completion is implied. C01 says "preparation of dinner", not "phone call", and adds that English *I* is one rendering. C02 says the first person fits `mis abuelos` but is not forced, and that `de niña` supplies a feminine subject, not an identifiable person.
2. **tense.perfect-current.** `function` and the `form` claim now give the haber + invariable participle formation and contrast it with resultative `tener` + agreeing participle. `usage` states the current-period use as common in some varieties and names Mexico and several Central American and Caribbean varieties for the completed/continuing distinction, plus aoristic compound uses in areas including Bolivia without making Bolivia uniform. `uncertainty` notes that an open current interval is not a universal requirement. The `contrast` claim and `distinction` no longer assert same-speaker grammaticality or read the preterite as lacking current relevance. C05 and C06 use "current-period reading" and "bounded past event"; C07 cites `form` only, because the fixed sentence shows the frame but not the two-form contrast.
3. **adverb.endpoint.** `function` uses "at the reference point" and "an earlier relevant phase" instead of blanket "now" and unconditional recency. `usage` no longer claims a general `seguir` equivalence: todavía can often be so paraphrased, but it more strongly suggests expected change, and that difference is in §30.8i. The `cessation` claim states the accent rule by value (tonic temporal/intensive vs atonic inclusive/concessive) rather than by stress, and notes that pronunciation varies. `distinction` separates what `todavía no` and `ya no` present without the "never worked there before" reading. C10 no longer assumes a literal move.
4. **time.until.** `function` and the `endpoint` claim are scoped to the ordinary affirmative durative main situation. `usage` and the `mood` claim scope the indicative/subjunctive contrast to the past-realized vs prospective patterns, note that the reference point need not be the moment of speech, and drop the claim that the contrast holds for every temporal clause. The atelic-main-verb statement became "construed as extendable, and repetition can also create such an interpretation". The `negative` claim names main-clause negation and separates the optional expletive subtype. C15 adds that the sentence does not guarantee departure exactly at the boundary.
5. **Statuses.** §23.9j no longer appears anywhere: §23.9b and §23.9c carry atelic external delimitation and ordinary culmination, and §23.9c is cited as the boundary against denying lexical completion. §23.9g is now scoped to its own discussion of `cuando`. `mood` was reclassified from supported to inference, with the step stated: the passages establish anticipated-boundary → subjunctive, and the "not a rule for every temporal clause" half is a bounded generalization rather than a quoted sentence. The ledger now reports 10 supported and 2 inference; the earlier 11/1 count was not preserved by inertia.

## Claim ledger

- 10 supported, 2 inference, 0 unverified; 12 claims across 4 topics, 13 sources, all `access: direct`.
- Inferences: `tense.imperfect-view / contrast`, `time.until / mood`.
  - `tense.imperfect-view / contrast`: §23.9a–b establish perfectivity and atelic external delimitation, and §23.9c states that `Arturo leyó Guerra y Paz el mes pasado` expresses a completed reading while also showing that `leyó` can fail to entail completion when a realization predicate becomes an activity. The general "bounded but not automatically successful" rule is the join of those statements, and the ledger labels it as such.
  - `time.until / mood`: §24.9s establishes the attested subjunctive/indicative pairing, including the past-viewpoint example with `terminase`; §24.9t is the future-form restriction. The complementary scope — that the subjunctive does not itself assert falsity and that the pairing is not universal — is a bounded generalization from those examples, not a sentence the section states.

Per topic:
- `tense.imperfect-view` — 3 claims: 2 supported, 1 inference, 0 unverified.
- `tense.perfect-current` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `adverb.endpoint` — 3 claims: 3 supported, 0 inference, 0 unverified.
- `time.until` — 3 claims: 2 supported, 1 inference, 0 unverified.

## Sources

- `ngle-23-1` — NGLE §23.1, §§23.1h-23.1i — access direct, retrieved 2026-12-14
- `ngle-23-7` — NGLE §23.7, §§23.7a-23.7e, §23.7o, §23.7p, §23.7q and §23.7r — access direct, retrieved 2026-12-14
- `ngle-23-8` — NGLE §23.8, §§23.8a-23.8e — access direct, retrieved 2026-12-14
- `ngle-23-9` — NGLE §23.9, §§23.9a-23.9c, §23.9g, §23.9h and §23.9i — access direct, retrieved 2026-12-14
- `ngle-23-10` — NGLE §23.10, §23.10a and §23.10c — access direct, retrieved 2026-12-14
- `ngle-23-12` — NGLE §23.12, §§23.12a-23.12b, §§23.12g-23.12i, §23.12n — access direct, retrieved 2026-12-14
- `ngle-30-8` — NGLE §30.8, §§30.8f-30.8i, §§30.8q-30.8v — access direct, retrieved 2026-12-14
- `dpd-aun` — DPD, tilde, §4 Tilde en aún/aun, §§4.1-4.2 (the aun entry redirects to this article) — access direct, retrieved 2026-12-14
- `dpd-hasta` — DPD, hasta, §§1-2 — access direct, retrieved 2026-12-14
- `ngle-24-9` — NGLE §24.9, §§24.9q-24.9t — access direct, retrieved 2026-12-14
- `ngle-48-11` — NGLE §48.11, §48.11a and §§48.11g-48.11i — access direct, retrieved 2026-12-14
- `gtg-imperfecto` — GTG, pretérito imperfecto de indicativo (entry; consult via the sub-entry the parent page redirects to) — access direct, retrieved 2026-12-14
- `gtg-perfecto` — GTG, pretérito perfecto compuesto de indicativo (entry; consult via the sub-entry the parent page redirects to) — access direct, retrieved 2026-12-14

Live `www.rae.es` returned HTTP 403 (Cloudflare interstitial) for every request, including `dle.rae.es`. Retrieval went through the official ASALE temporal mirror; recorded `url` values are canonical rae.es addresses and `retrieved_url` values are the mirror pages actually read.

Every fetched NGLE page was accepted only when its JSON-LD `DefinedTerm` named the expected section: guessed slugs answer 200 with a ~5.5 KB index shell. The perfect-compuesto section numbers came from the chapter table of contents, and the imperfect-opposition slug uses a double hyphen (`...cant%C3%A9--cantaba`).

Glossary (GTG) route, stated precisely. These attempts failed: `/glosario/pret%C3%A9rito-imperfecto`, `/glosario/pret%C3%A9rito-perfecto-compuesto`, `/glosario/adverbio-de-aspecto` and `/glosario/hasta-que` returned 404 on the mirror, and `temporalweb.asale.org/glosario` (with and without a trailing slash) also returned 404, which led to a first report that the GTG was not mirrored. That was wrong, and FIX-01 corrects it. The working path is `/gtg/<term>`, as B06's `gtg-acusativo` record already showed. `/gtg/pret%C3%A9rito-imperfecto` and `/gtg/pret%C3%A9rito-perfecto-compuesto` return 200 but are navigation-only pages that point to their sub-entries; the substantive entries are `/gtg/pret%C3%A9rito-imperfecto-de-indicativo` and `/gtg/pret%C3%A9rito-perfecto-compuesto-de-indicativo`, and those two are now cited. `/gtg/adverbio-de-aspecto` is substantive but general, so it is not cited: NGLE §30.8 carries the phase-adverb claims.

NGLE §23.13 is absent from the mirror. §23.12 supplies the habitual, progressive and conative readings, so no claim was held on that account. DPD `aun` redirects to the `tilde` article, whose §4 is the accent rule cited here.

## Entries and cases

- 4 entries, each with its exact three prescribed claim IDs and an original Spanish example/contrast pair; no `regional_scope` field.
- 16 cases: 12 linked, 4 negative, 0 multiple, 0 ambiguous. All 16 fixed strings appear verbatim and in order.
- Every completed topic has at least one unambiguous positive occurrence: `tense.imperfect-view` in C01–C03, `tense.perfect-current` in C05 and C07, `adverb.endpoint` in C08–C11, `time.until` in C13–C15. This replaces the earlier report's stronger phrasing "Every case carries at least one positive occurrence of its topic", which was false for the four negative cases.
- Negative cases: P07-C04 (simple preterite), P07-C06 (simple preterite in a `hoy` frame), P07-C12 (unstressed `aun` = 'even') and P07-C16 (no B07 form present).
- `tense.perfect-current / variation` has no case occurrence: an isolated fixed sentence cannot display a variety contrast, and no dialect is inferred from one tense.

## Structural check (actual output)

The B06 overlay was rerun with `q = experiments/grammar-reference-authoring-b07`, the expected four-topic set, `len(s['topics']) == 4` and `batch_id == "B07"`, using the frozen validator unchanged:

```
B07 structural PASS 4 16
```

Additional assertions outside the validator, with offsets computed by `str.find`:

- All 16 case IDs and Spanish strings equal the GO list, in order.
- Prescribed claim-ID sets equal exactly, in the ledger and in each entry.
- Every span satisfies `es[start:end] == text`; every link claim ID exists in its topic's ledger.
- No negative link carries `topic` or `claim_ids`.
- Uniqueness was re-run against **102** earlier Spanish strings — 24 from `pilot-reference.json`, 17 from `pilot-context.json`, 21 from B05 and 40 from B06 (48 reference examples/contrasts and 54 cases in total) — plus the 16 fixed cases; normalization is NFC, casefold, whitespace collapse and trailing-punctuation removal. Collisions: 0. The earlier report said 85 because it omitted `pilot-context.json`; that figure was wrong.
- 24 new strings in this batch (8 entry examples/contrasts and 16 cases) were checked internally as well.

A structural pass is not linguistic approval.

## Limits a reviewer should check

- `time.until / negative` separates main-clause negation from the optional expletive `no` (§48.11a, §48.11g–i, DPD `hasta` §1). The expletive subtype and the regional suppression of preverbal `no` are boundaries only.
- `adverb.endpoint` is temporal phase use only; P07-C12 is the non-temporal `aun` control.
- The imperfect entry excludes courtesy and hedging uses; P07-C03 is the state reading §23.10c requires, not an in-progress reading.
- No claim is made about individual speakers. The regional sentences are the NGLE lists, and the entry says a single sentence cannot identify a region.

## Cost and route

Executor route: DeepSeek via Claude Code, as assigned. The session's model label is a compatibility alias and is not evidence about the backend; provider identity and usage counters were not available, so token usage is **UNKNOWN**. No Codex call, no paid API call, no credential inspection, no catalog/validator/contract edit, no merge, no branch other than the designated one.
