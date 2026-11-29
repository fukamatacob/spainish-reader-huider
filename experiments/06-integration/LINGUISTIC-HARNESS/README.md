# LINGUISTIC-HARNESS — JVM evaluation of the production Language Core

**Status:** R3.1 infrastructure prototype. It is independent of the Android UI,
APK 0.3.1 and the 0.3.2 patch scope. R3.1 is not independently reviewed yet.
**No gold answers are stored in the runner.**
**The sample input is development data, not an independent holdout.**

## 1. What it uses

The runner compiles the **existing production sources**; it is not a second
engine and does not copy the selector:

- `experiments/06-integration/INT0/core/src/main/kotlin/.../core/language/`
  (`DelimitedLanguagePack`, `DelimitedFormIndex`, `DelimitedExpressionIndex`,
  `SimpleContextRanker`, `ContextualSenseSelector`, `LocalLanguageCore`);
- `.../core/model/SpanishNormalizer.kt`;
- the same `LanguageCore.analyze(WordTarget)` contract used by the app.

The runner is in `:core` test sources and has a dedicated `JavaExec` task. It
does not affect the Android app or APK.

## 2. Required resources

All three are mandatory:

- English pack TSV;
- expressions TSV;
- form-index TSV.

The runner **fails** if any resource is missing, empty or has invalid headers.
There is no INT0 fixture fallback and no hidden skip. It also validates the
input target slice and UTF-16 offsets before analysis.

## 3. Command

From `experiments/06-integration/INT0`:

```bash
# Set this to the directory containing main/, worktrees/ and artifacts/.
export READER_HUIDER_ROOT="${READER_HUIDER_ROOT:?set to the ReaderHuider project root}"
export JAVA_HOME="$READER_HUIDER_ROOT/main/.cache/tools/jdk21/Contents/Home"
export GRADLE_USER_HOME="$READER_HUIDER_ROOT/main/.cache/gradle"
export ANDROID_HOME="$READER_HUIDER_ROOT/main/.cache/tools/android-sdk"

./gradlew --offline --no-daemon :core:linguisticHarness \
  -PharnessPack="$PWD/core/src/main/assets/int1-english-pack.tsv" \
  -PharnessExpressions="$PWD/core/src/main/assets/int1-english-expressions.tsv" \
  -PharnessForms="$PWD/core/src/main/assets/int1-english-forms.tsv" \
  -PharnessInput="../LINGUISTIC-HARNESS/samples/dev-100.input.jsonl" \
  -PharnessOutput="../LINGUISTIC-HARNESS/samples/dev-100.predictions.jsonl" \
  -PharnessManifest="../LINGUISTIC-HARNESS/samples/dev-100.manifest.json" \
  -PharnessEngineCommit="<commit SHA>" \
  -PharnessPackVersion="poc02-en-v0"
```

`-PharnessEngineCommit` is optional in the prototype but should always be the
commit whose Language Core produced the predictions. The output records
`commit_source=caller_supplied` and `commit_verified=false`; the scorer does not
treat it as automatically verified. Resource SHA-256 values and an input
manifest are required for a strict score. A run without `--manifest` fails.

## 4. Input JSONL

One object per line:

```json
{"case_id":"C001","dataset":"dev-en-100","sentence":"Ayer vino mi amigo.","target":"vino","token_start_utf16":5,"token_end_utf16":9,"block_id":"C001"}
```

Rules:

- `case_id` unique;
- `sentence` and `target` required;
- gold fields (`expected_*`, `acceptable_*`, `gold_*`) are rejected;
- offsets are UTF-16 code units, `0 <= start < end <= sentence.length`;
- `sentence[start:end]` must equal `target`;
- the span must not split a surrogate pair;
- **no expected lemma/gloss/POS fields are accepted or used**.

The sample input was generated from `INT1/corpus-en.tsv` with labels removed.

## 5. Output JSONL

For every case the runner writes:

- case id, dataset and target offsets;
- result (`RESOLVED` / `AMBIGUOUS` / `MISSING` / `ERROR`);
- engine version and commit;
- SHA-256/bytes for pack, expressions, form index and input;
- selected lemma/POS/gloss and source/provenance/IDs;
- alternatives with IDs/provenance;
- evidence/ranking strings where the production API exposes them;
- analysis duration;
- diagnostics from the read-only `LanguageCoreDiagnostics` trace: retrieval
  path, trace status, selected meaning ID, the real pre-ranking candidate set
  with meaning/source anchors and retrieval stage, the filtered
  `ranking_input_ids`, ranking evidence and missing/error details.

Explicitly marked unavailable:

- calibrated confidence;
- morphology features beyond the source POS/UPOS;
- internal selector score.

The trace is a view of the existing retrieval/ranking pipeline, not a second
search. `analyzeWithTrace().result` is tested for parity with `analyze()`; it
does not change candidate order, WSD or the production result. The runner does
not invent any of these values. `Resolved` is not `Correct`.

## 6. Offline scorer

The scorer takes predictions and gold as **separate** files and never invokes
the Language Core:

```bash
./gradlew --offline --no-daemon :core:linguisticScore \
  -PscorePredictions="../LINGUISTIC-HARNESS/samples/dev-100.predictions.jsonl" \
  -PscoreGold="../INT1/corpus-en.tsv" \
  -PscoreGoldManifest="../LINGUISTIC-HARNESS/samples/dev-100.gold-manifest.json" \
  -PscoreManifest="../LINGUISTIC-HARNESS/samples/dev-100.manifest.json" \
  -PscoreMode=development \
  -PscoreOutput="../LINGUISTIC-HARNESS/samples/dev-100.score.json"

# independent mode additionally supplies frozen evidence
#  -PscoreSenseMapping=/secure/sense-mapping.tsv
#  -PscoreAdjudication=/secure/adjudication.tsv
```

`--mode development` requires a `diagnostic_only` gold manifest. `--mode
independent` requires `status=verified`, `reviewed=true`, `case_count`, **two
distinct named reviewers** and reviewed gold rows. It also requires per-row
input identity: dataset, target, UTF-16 offsets and sentence SHA-256, all
checked against the frozen input manifest. A matching `case_id` alone is not
accepted. `gold_sense_id` requires a reviewed `sense_mapping` file whose SHA-256
matches the manifest and whose rows contain every gold meaning ID. Disagreements
require adjudication evidence with a verified SHA-256. Independent mode is the
only mode that publishes `resolved_but_wrong`

It reports separate metrics with numerator/denominator and
`available/not_assessable` status. Selected sense is matched by an approved
meaning ID or source sense anchors, never by English gloss wording; the
denominator does not depend on the prediction exposing a contextual gloss.
`no_selection`, `wrong` and `unmappable` are separate. `display_contract_conformity`
is only conformity to `contextual_gloss ?: gloss` (the Reader rule), not
semantic adequacy of the English wording; `semantic_adequacy` stays
`not_assessable` without separately reviewed adequacy labels. Dictionary lemma
gloss is never accepted as evidence for contextual meaning. Matching is exact normalized
token sequence; there is no partial/substring match. Legacy
`expected_context_en`/`acceptable_en` is reported only as a diagnostic string
metric, never semantic accuracy. See [GOLD-CONTRACT.md](GOLD-CONTRACT.md) and
[HOLDOUT-PROTOCOL.md](HOLDOUT-PROTOCOL.md).

### Development baselines

Historical scores are preserved:

- `samples/dev-100.score.v1.json` — pre-R1 diagnostic;
- `samples/dev-100.score.r1.json` — R1 strict diagnostic (26/62 display,
  POS 65/99, lemma 83/99). R1 still treated legacy contextual labels as a
  semantic proxy;
- `samples/dev-100.score.r2.json` — R2 strict diagnostic, before the
  diagnostics trace;
- `samples/dev-100.score.r3.json` — R3 diagnostic, before input-identity and
  before/after filtering metrics.

Current R3.1 legacy-corpus diagnostics (`dev-100.score.json`):

| Metric | Numerator | Denominator | Status |
|---|---:|---:|---|
| Resolved outcomes | 88 | 100 | measured |
| Ambiguous / missing / errors | 12 / 0 / 0 | 100 | measured |
| Surface card coverage | 100 | 100 | measured |
| Surface candidate coverage | 100 | 100 | measured via trace |
| Lemma candidate availability (retrieved) | 82 | 84 | measured via trace |
| Lemma candidate in ranking input | 82 | 84 | measured via trace |
| Lemma/POS availability (retrieved) | 73 | 84 | measured via trace |
| Lemma/POS in ranking input | 73 | 84 | measured via trace |
| Gold sense candidate availability | — | — | `not_assessable` |
| Gold sense candidate in ranking input | — | — | `not_assessable` |
| POS conditional among Resolved | 65 | 74 | measured |
| POS end-to-end | 65 | 84 | measured |
| Lemma conditional among Resolved | 72 | 74 | measured |
| Lemma end-to-end | 72 | 84 | measured |
| Selected sense correctness | — | — | `not_assessable` |
| Display-contract conformity | — | — | `not_assessable` |
| Semantic adequacy | — | — | `not_assessable` |
| Joint strict top1 | — | — | `not_assessable` |
| Legacy context string match | 24 | 84 | **diagnostic only** |
| Expression word-POS | 15 cases | — | `not_assessable` |
| Resolved but wrong | — | — | `not_assessable` |
| Abstention | 12 | 100 | measured |
| Gold status | `agent_draft_needs_english_review` | 100 | legacy |

All 100 predictions carry the R3 pre-ranking trace. R3.1 additionally reports
candidate presence before filtering (`retrieved_candidates`) and after filtering
(`ranking_input_ids`), separating retrieval from filtering/ranking. Semantic
metrics remain unavailable because `corpus-en.tsv` has no approved sense
IDs/source anchors or explicit display gold. The trace does not expose selector
confidence or internal scores.

Why this differs from earlier figures:

- v1 `88/0/12`, POS `0.739`, lemma `0.943` used lenient/lemma-assisted/partial
  matching; R2/R3 do not;
- R1 `26/62` display was still legacy-context string matching, not reviewed
  semantic gold;
- R3 excludes the 15 expression rows from word-level metrics; the legacy
  context diagnostic therefore changes from 26/99 to 24/84. This is a scope
  correction, not an accuracy improvement or regression;
- POS/lemma are split into conditional and end-to-end values;
- selected sense requires a meaning ID or source sense anchors, but the legacy
  corpus provides neither;
- `display_contract_conformity` is not semantic adequacy;
- `resolved_but_wrong` stays unpublished without approved display gold.

All figures are development diagnostics on agent-draft legacy labels, not blind
accuracy and not a translator-quality claim.

## 7. Tests

```bash
./gradlew --offline --no-daemon :core:testDebugUnitTest \
  --tests '*Linguistic*' --tests '*LanguageCoreDiagnosticsTest*'
```

Current tests cover UTF-16/target validation, duplicate IDs, surrogate splits,
runner-to-production binding, missing form index check, JSONL output, the
diagnostics trace and `analyze()` parity on exact/form-index/expression/
Resolved/Ambiguous/Missing/Error paths, no duplicate retrieval, scorer
arithmetic, gold-manifest gates, sense-anchor matching, independent input
identity, two-reviewer and case-count gates, mapping/adjudication evidence,
before/after filtering availability and all R3.1 negative paths.

## 8. JVM and Android SDK

The runner is a JVM tool and does not require an Android emulator. It does run
through the Android `:core` Gradle module, so the build environment still needs
the Android SDK (as configured for the project).

## 9. Limits

- The English Pack/expressions/form index are license-unresolved ignored assets;
  they are not in Git and are not redistributed.
- There is no independent human-reviewed gold or blinded holdout yet. The
  current sample is development data.
- R3.1 keeps the read-only `LanguageCoreDiagnostics` trace unchanged. Candidate
  availability is measurable only when the prediction contains that trace;
  selector scores and confidence remain `not_assessable`. Metadata in the gold
  manifest is an attestation, not proof of human review. See
  [GOLD-CONTRACT.md](GOLD-CONTRACT.md).
- `635 Resolved / 257 Ambiguous / 3 Missing` is only an outcome count.
- The runner is not part of the 0.3.1 APK; APK 0.3.1 remains unchanged.
- No WSD rules, lexical exceptions, PoC 07 or product UI are changed here.

## 10. Files

- `samples/dev-100.input.jsonl` — 100 development cases without labels.
- `samples/dev-100.manifest.json` — input identity, target offsets, resource
  hashes and caller-supplied engine identity.
- `samples/dev-100.predictions.jsonl` — current actual runner output.
- `samples/dev-100.score.json` — current strict scorer output.
- `samples/dev-100.predictions.v1.jsonl` / `dev-100.score.v1.json` — historical
  pre-R1 development run, preserved but not current.
- `samples/dev-100.score.r1.json` — historical R1 strict diagnostic.
- `samples/dev-100.score.r2.json` — historical R2 strict diagnostic.
- `samples/dev-100.score.r3.json` — historical R3 strict diagnostic.
- `samples/dev-100.gold-manifest.json` — gold status/SHA/reviewer manifest;
  currently `diagnostic_only`.
- `GOLD-CONTRACT.md` — proposed layer/display/sense-identity/annotation
  contract.
- `HOLDOUT-PROTOCOL.md` — blind evaluation procedure.
- `GITHUB-SYNC-PLAN.md` — current public-repository workflow (supersedes the
  historical private synchronization plan).
