# Independent holdout protocol — LINGUISTIC-HARNESS

**Status:** procedure only. No independent/blinded holdout exists in this
repository yet. The checked-in `dev-100.input.jsonl` is development data.

## 1. Roles and access

- **Executor** receives development and regression inputs only (sentences,
  target tokens and offsets). It does not receive gold labels or the independent
  holdout.
- **Owner/independent reviewer** holds the gold labels and the holdout inputs
  until the evaluated engine version is frozen.
- The runner never imports, reads or contains gold labels. Input JSONL with
  `expected_*`, `acceptable_*` or `gold_*` fields is rejected.
- Predictions and gold are joined only by the offline scorer, after the
  prediction file is immutable.
- The scorer rejects duplicate prediction IDs, extra/missing IDs, target/offset
  or input-SHA mismatches, and inconsistent engine/resource fingerprints.

## 2. Freeze before evaluation

Before the holdout is opened:

1. Record the exact Git commit of the production Language Core and harness.
2. Record SHA-256 and byte sizes of pack, expressions and form index.
3. Record the input JSONL SHA-256 and case count.
4. Freeze reviewed gold: gold TSV SHA-256, input identity for every row
   (`case_id`, dataset, target, UTF-16 offsets, sentence SHA-256), gold manifest
   with `status=verified`, `reviewed=true`, `case_count`, two distinct named
   reviewers, the pre-registered source-anchor → `gold_sense_id` mapping file
   SHA, and adjudication evidence if disagreements occurred.
5. Confirm the test command and dependency set; the scorer verifies the gold
   manifest, identity fields, mapping file hash and adjudication file hash.
6. Tag/checkpoint the frozen code; no code changes after this point are allowed
   to influence that run.

If any resource or code changes, the freeze is invalid and a new run is needed.

## 3. Blind run

The executor runs the frozen harness against the holdout **inputs only**:

```bash
./gradlew --offline --no-daemon :core:linguisticHarness \
  -PharnessPack=... -PharnessExpressions=... -PharnessForms=... \
  -PharnessInput=/secure/holdout.input.jsonl \
  -PharnessOutput=/secure/holdout.predictions.jsonl \
  -PharnessManifest=/secure/holdout.manifest.json \
  -PharnessEngineCommit=<frozen SHA>
```

Requirements:

- no tuning or rule changes on the holdout;
- no manual edits to predictions;
- SHA-256 of predictions is recorded immediately;
- reviewer receives the predictions and the frozen code/resource hashes, not a
  revised engine.

## 4. Scoring and disclosure

The independent reviewer:

1. verifies the prediction SHA, commit and resource fingerprints;
2. runs the scorer in `--mode independent` with the frozen sense-mapping and
   adjudication paths; the scorer refuses gold that is not `verified`, not
   reviewed, has fewer than two distinct reviewers, lacks `case_count`, has
   agent-draft rows, lacks per-row input identity, or has a mapping/adjudication
   hash mismatch;
3. joins predictions with independently reviewed gold using `case_id` and
   validates dataset, target, UTF-16 offsets, sentence SHA-256 and gold SHA;
4. reviews a sample of disagreements against the sentence, not only aggregate
   metrics;
5. reports numerator/denominator per metric, including `Ambiguous`, `Missing`
   and `Error`.

After results are disclosed, the holdout becomes a **regression set**. It must
not be reused as a blind holdout for the same or a tuned engine.

## 5. Labels and claims

- Agent-drafted or source-visible labels are not independent gold.
- LLM-generated labels are not gold without human review.
- `Resolved` is not `Correct`.
- Do not publish an accuracy number without a denominator and label-review
  status.
- Report ordinary and challenge subsets separately; do not merge them into one
  headline score.

## 6. Metrics

The scorer reports separately, each with numerator, denominator and
`available/not_assessable` status:

- surface card coverage (Resolved or Ambiguous outcome);
- POS correctness, conditional among Resolved and end-to-end;
- lemma correctness, conditional among Resolved and end-to-end;
- selected contextual-sense correctness, based on an approved meaning ID or
  source sense anchors, not on equality of English gloss wording. The
  denominator is driven by gold sense presence, not by whether the prediction
  exposes a contextual gloss. `no_selection`, `wrong` and `unmappable` are
  reported separately;
- display-contract conformity using `contextual_gloss ?: gloss`, exactly the
  Reader rule, against a pre-registered `gold_display_gloss`. This is not
  semantic adequacy of the English formulation;
- `semantic_adequacy` separately; it stays `not_assessable` until a reviewed
  adequacy label exists and is never inferred from a display match;
- joint `strict_top1` correctness (POS + lemma + selected sense + display);
- `resolved_but_wrong`, using only Resolved cases with approved display gold;
  its denominator is reported separately from all Resolved cases;
- outcomes: resolved / ambiguous / missing / error, kept separate;
- abstention;
- expression cases: word-POS is `not_assessable` until an MWE contract exists;
- gold status counts.

The read-only `LanguageCoreDiagnostics.analyzeWithTrace` trace supplies the
pre-ranking candidate set and the filtered ranking input, so these are
measurable when the runner emits it:

- full surface candidate coverage;
- correct lemma/POS candidate availability in `retrievedCandidates` before
  filtering;
- correct lemma/POS candidate availability in `rankingInputIds` after
  filtering;
- gold-sense candidate availability before and after filtering.

The before/after split distinguishes retrieval, filtering and ranking. These
remain `not_assessable` for predictions without a trace. Displayed alternatives
are still not a full candidate pool. Selector confidence and internal scores
remain unavailable.

Legacy `expected_context_en`/`acceptable_en` is only a diagnostic string match
and must never be published as semantic accuracy. Displayed alternatives are
not a full candidate pool.

Matching is exact after explicit NFC/case/punctuation normalization against
`gold_display_gloss`; there is no post-hoc `acceptable_en` and no partial
token/substring match. All rates are numerator/denominator, not
“confidence”. No confidence or morphology value is invented when the production
API does not expose it.

## 7. Known lexical counterexamples

`La guagua duerme en su cama.` (current `bus`, expected `baby`) and
`Como siempre, compré pan.` (current `comer / to eat`, expected `como / as`)
remain open P1 evidence. They must stay out of the independent holdout if they
are used to tune or discuss the current selector; keep them in the PoC 07
known-error set. They are not evidence that the runner or scorer is wrong.
