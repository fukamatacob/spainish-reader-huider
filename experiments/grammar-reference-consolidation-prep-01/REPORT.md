# GRAMMAR-REFERENCE-CONSOLIDATION-PREP-01 — report

Status: READY FOR TL REVIEW. Targeted corrections only; no consolidation, no new topics, no catalog or contract change.

## Envelope

- Branch `task/grammar-reference-consolidation-prep-01`, base `af9bef818f32afa0c130159db8f394b9f1f58282` (accepted B08).
- New tree: `experiments/grammar-reference-consolidation-prep-01/{pilot,b06,b07,b08}`. The historical design folder and the accepted batch folders are unchanged; nothing under them was edited.
- Files copied: pilot `pilot-reference.json`, `pilot-context.json`, `source-map.json`; b06 `source-map.json`, `REPORT.md`; b07 `source-map.json`, `batch.json`, `REPORT.md`; b08 `source-map.json`, `batch.json`, `REPORT.md`.
- Unchanged fields are byte-equivalent at parsed-field level; a full recursive diff of every copy against its original is the record below.

## Validation (actual output)

Frozen `validate_catalog` + `validate_submission` were run from the design folder against the corrected copies, with the original `catalog.json` and `batches.json`:

```
PILOT PASS 12 17 {'linked': 13, 'multiple': 1, 'ambiguous': 1, 'negative': 2}
B06 PASS 8 24 {'linked': 21, 'negative': 2, 'ambiguous': 1}
B07 PASS 4 16 {'linked': 12, 'negative': 4}
B08 PASS 4 18 {'linked': 14, 'multiple': 1, 'ambiguous': 1, 'negative': 2}
```

Status distributions and all entry/case counts are unchanged from the accepted versions. B06's `batch.json` was not copied, so its overlay uses the original file unchanged.

Cross-batch uniqueness: 152 Spanish reference/example/case strings across pilot + B05–B08, computed from the actual files, with 0 duplicates. The supplemental `aunque` pair (`Aunque el ascensor está averiado…` / `Aunque el ascensor esté averiado…`) does not collide with any of them.

## Source pointers verified

- **DPD `soler` §1** (https://www.rae.es/dpd/soler, via `https://temporalweb.asale.org/dpd/soler`): states that present and imperfect, indicative and subjunctive, are the most used forms, that compound tenses are very rare with the present perfect the most used, and that soler is not used in the future, conditional or imperative. TL's correction is confirmed against the page.
- **DPD `lo`** (https://www.rae.es/dpd/lo): §1 neuter article, §2 weak pronoun, §3 `lo de` + personal name. The B06 record now names §§1-3.
- **DPD `sino`** (https://www.rae.es/dpd/sino): §2.1 corrective substitution and `sino que` before a finite verb, §2.4 additive `no solo … sino`, §3 the `si no` distinction. The B08 record now cites §§2.1, 2.4 and 3.
- **NGLE §25.10** (relatives in the subjunctive): read for the `relative.nonidentified/limit` step. The section states that indicative relatives do not require speaker knowledge and can denote nonexistent things, and that the subjunctive favours the attributive reading without excluding the referential one. This confirms the A4 wording rather than contradicting it.
- **NGLE §48.3r**: fronting is possible only for the repeated `[Ni A ni B] V`; the single form `[A ni B] V` is possible preverbally only when A and B are negative indefinites. This is what the B08 fronting qualification states.

All three DPD pages and the NGLE page were fetched and their article identity checked before use. No source access is claimed that was not performed.

## Replacements

Every entry is `original path` -> `replacement path`, followed by the fields that changed. Fields not listed are identical to the accepted version.

### pilot/ (from `experiments/grammar-reference-design-01/`)

- `pilot-reference.json` → `pilot/pilot-reference.json` — `aspect.continue.function`
- `pilot-reference.json` → `pilot/pilot-reference.json` — `aspect.habit.usage`
- `pilot-reference.json` → `pilot/pilot-reference.json` — `concession.aunque.usage`
- `pilot-reference.json` → `pilot/pilot-reference.json` — `relative.nonidentified.function`
- `pilot-reference.json` → `pilot/pilot-reference.json` — `relative.nonidentified.usage`
- `pilot-context.json` → `pilot/pilot-context.json` — `C01.explanation`
- `pilot-context.json` → `pilot/pilot-context.json` — `C03.explanation`
- `pilot-context.json` → `pilot/pilot-context.json` — `C06.explanation`
- `pilot-context.json` → `pilot/pilot-context.json` — `C07.explanation`
- `pilot-context.json` → `pilot/pilot-context.json` — `C09.en`
- `pilot-context.json` → `pilot/pilot-context.json` — `C09.explanation`
- `source-map.json` → `pilot/source-map.json` — `sources.soler.supports`
- `source-map.json` → `pilot/source-map.json` — `sources.aunque.section`
- `source-map.json` → `pilot/source-map.json` — `topics.aspect.habit/forms.claim`
- `source-map.json` → `pilot/source-map.json` — `topics.concession.aunque/background.claim`
- `source-map.json` → `pilot/source-map.json` — `topics.relative.nonidentified/limit.claim`

Pilot before/after for the substantive fields:

- **aspect.continue.function**
  - before: The gerund describes a situation that held before and still holds at the reference time. With sin, what persists is the absence of the action.
  - after: Seguir + gerund presents a situation as holding before and continuing at the reference point. Seguir sin + infinitive presents the absence of an action as continuing.
- **aspect.habit.usage**
  - before: The present and imperfect are the ordinary forms, in both indicative and subjunctive. Present perfect is documented but uncommon; do not generate or teach the full paradigm from this pattern.
  - after: The present and imperfect are the ordinary forms, in both indicative and subjunctive. Present perfect is documented but uncommon; do not generate or teach the full paradigm from this pattern. DPD specifies that soler is not used in the future, conditional or imperative.
- **concession.aunque.usage**
  - before: Factual concessions allow either mood. Context can establish the fact independently of the subjunctive. Do not select even if from mood alone.
  - after: Factual concessions allow either mood. Context can establish the fact independently of the subjunctive. Do not select even if from mood alone. Compare Aunque el ascensor está averiado, podemos subir a pie with Aunque el ascensor esté averiado, podemos subir a pie in a context where both speakers already know it is broken. The indicative can present the obstacle as information; the subjunctive can treat the same fact as granted background. This is a discourse distinction, not a mechanical truth test.
- **relative.nonidentified.function**
  - before: A relative can specify the properties a candidate needs rather than tell us about an already identified candidate.
  - after: In the search or requirement pattern illustrated here, the relative can specify the properties a candidate needs rather than report the properties of a candidate the speaker identifies.
- **relative.nonidentified.usage**
  - before: For this contrast, an indefinite nominal in a search context supports a requirement reading. Other relative clauses have other mood triggers.
  - after: For this contrast, an indefinite nominal in a search context supports a requirement reading. Other relative clauses have other mood triggers. Indicative in a relative does not by itself prove the referent is known or specific; this contrast relies on the search context and the report of a completed finding.
- **C01.explanation**
  - before: Suela still describes a routine. Suela is a present subjunctive form; the habitual meaning remains.
  - after: Suela abrir presents opening on Sundays as a routine. Espero que supplies the context for the present subjunctive suela; the subjunctive does not remove the habitual meaning.
- **C03.explanation**
  - before: Sin contestar specifies what has not happened by the present reference point.
  - after: Sigue supplies the persistence; sin contestar identifies the action that has not occurred in the relevant period up to the present reference point.
- **C06.explanation**
  - before: The speaker may know she is exhausted or be allowing for that possibility. Esté cannot decide between those readings on its own. Agotada refers to a feminine subject.
  - after: The speaker may grant the exhaustion as a fact or allow for it as a possibility. Esté alone does not settle that contrast. Agotada marks a feminine subject (which could be ella or usted in this form); terminará may refer to that person or another, depending on context. The English uses she for one natural reading.
- **C07.explanation**
  - before: The surprise concerns how narrow they were. Estrechas agrees with escaleras; lo is unchanged. The translation expresses prior expectation, not inability to imagine.
  - after: The degree of narrowness is what the narrator had not imagined. Estrechas agrees with escaleras; lo is unchanged. The sentence expresses a prior expectation and does not by itself establish an emotional reaction.
- **C09.en**
  - before: They practiced the solo all Saturday, but still couldn't get it right.
  - after: They practiced the solo all Saturday, but still weren't getting it right.
- **C09.explanation**
  - before: Practicó makes Saturday's practice a bounded episode. The second clause explicitly withholds mastery.
  - after: Practicó presents Saturday's practice as a bounded episode. Todavía no le salía indicates failure to get it right at the reference time; it does not by itself establish a permanent or general lack of mastery.
- **sources.soler.supports**
  - before: Lists customary meaning, tense and mood distribution, and rare present perfect.
  - after: Lists the customary meaning; states that present and imperfect, indicative and subjunctive, are the most used forms, that compound tenses are very rare with the present perfect the most used, and that soler is not used in the future, conditional or imperative.
- **sources.aunque.section**
  - before: NGLE §47.13b–d
  - after: NGLE §47.13a–d
- **topics.aspect.habit/forms.claim**
  - before: Present and imperfect in indicative and subjunctive predominate; present perfect is documented but rare.
  - after: Present and imperfect in indicative and subjunctive predominate; present perfect is documented but rare. DPD states that soler is not used in the future, conditional or imperative.
- **topics.concession.aunque/background.claim**
  - before: Subjunctive can background already-granted information, or occur in a nonfactual concession.
  - after: Indicative can present the obstacle as information and subjunctive can treat the same fact as granted background; subjunctive can also occur in a nonfactual concession.
- **topics.relative.nonidentified/limit.claim**
  - before: A requirement does not assert an existing matching candidate; an indicative contrast may present a known match.
  - after: A requirement does not assert an existing matching candidate, but indicative in a relative does not by itself prove the referent is known or specific; this contrast relies on the search context and a report of completed finding.

The `concession.aunque` example/contrast pair is preserved exactly; the new indicative/subjunctive comparison was appended to `usage`, as instructed. No pilot case ID, Spanish string, span or status changed; only case explanations and C09's English changed (items A1–A5). One inference step was added: `relative.nonidentified/limit`, whose wording A4 broadened, now records the step from NGLE §25.10 (indicative does not require knowledge of the referent; subjunctive only favours the attributive reading). The pilot's other seven inference claims were not touched and were not given new steps.

### b06/ (from `experiments/grammar-reference-authoring-b06/`)

- `source-map.json` → `b06/source-map.json` — `sources.dpd-lo.section` changed from `DPD, lo, §3 (lo de + nombre de persona)` to `DPD, lo, §§1-3`.
- `REPORT.md` → `b06/REPORT.md` — the Limitations sentence that named the inference claims now lists them programmatically: `se.passive/agent`, `se.passive/boundary`, `nominal.neutral-lo/contrast`, `ellipsis.nominal/boundary`.
- No claim, count, entry or case changed.

### b07/ (from `experiments/grammar-reference-authoring-b07/`)

- `source-map.json` → `b07/source-map.json` — `time.until/mood.inference_step`: the malformed `§24.9s-m` is replaced with `§24.9s`, and the past-viewpoint `terminase` example is attributed to §24.9s. §24.9t is now described only as the future-form restriction. Status and scope unchanged.
- `batch.json` → `b07/batch.json` — `tense.perfect-current.usage`: "The compounds vary substantially" → "The use of these two forms varies substantially".
- `REPORT.md` → `b07/REPORT.md` — the mood line now splits §24.9s (pairing, including `terminase`) from §24.9t (future restriction). No other report text changed.

### b08/ (from `experiments/grammar-reference-authoring-b08/`)

- `source-map.json` → `b08/source-map.json` — `sources.dpd-sino` section/supports/limit now cover §§2.1, 2.4 and 3, with the additive use and the `si no` distinction summarised without copied examples. `sources.ngle-48-3` records the §48.3r fronting restriction and sets the metalinguistic repetition apart from the ordinary pattern. `coordination.ni/position.claim` and the topic limit carry the qualified fronting. `scope.negative-concord/preverbal.claim` drops the metalinguistic case and keeps the regional/contact exceptions.
- `batch.json` → `b08/batch.json` — `coordination.ni.usage`: preverbal repetition now says "the ordinary pattern repeats ni on each nonnegative alternative", and fronting is qualified as in the GO. `scope.negative-concord.usage` no longer mentions metalinguistic repetition. C11's explanation drops the duplicated sentence and keeps the scoped one. No case ID, Spanish string, span or status changed.
- `REPORT.md` → `b08/REPORT.md` — the case claim-ID summary is regenerated from the JSON and now shows both links of C08.

## Limits

- This prepares corrected inputs for a later TL-approved consolidation; it does not assemble a final catalog and makes no acceptance claim.
- B05 was inspected only to confirm C13 already carries the first-person plural wording. It was not copied and not modified.
- No Codex call, no paid request, no credential inspection, no merge, no Android change. INVENTORY-02 was not touched. Token usage is UNKNOWN — no counter available in this session.
