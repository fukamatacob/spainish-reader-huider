# Gold contract — linguistic evaluation (R3.1)

**Status:** proposed contract for independent review. It is **not** approved
independent gold. `INT1/corpus-en.tsv` remains a legacy development corpus and
is labelled `diagnostic_only`.

R3.1 does not change the Reader popover, WSD, English Pack, expressions, forms,
UI or APK 0.3.1. This document fixes how evaluation labels are structured; the
existing product display rule is only described, not modified. Metadata in the
gold manifest is an attestation, not proof that a human review happened.

## 1. Separate layers

A gloss string is not a sense identity. The contract keeps these layers apart:

| Layer | Example (`comió`) | Example (`vino`) |
|---|---|---|
| Surface/morphology | `comió`, VERB, preterite | `vino`, form of `venir` or noun `vino` |
| Lexical sense | the “eat / consume food” sense | either the beverage sense or the “came” sense |
| Lemma + POS | `comer` / VERB | `vino` / NOUN or `venir` / VERB |
| Lemma gloss | `to eat` | `wine` or `to come` |
| Form translation | `ate` | `wine` or `came` |
| Popover display | exact primary string after the product rule | same |

- `comió` = `ate` and lemma gloss `to eat` are **one lexical sense**. The
  grammatical form differs; the sense does not.
- `vino` = `wine` and `vino` = `came` are **different lemmas and different
  lexical interpretations**. They must not be merged.
- A form translation is not a new sense. A lemma gloss is not a contextual
  translation. Neither is automatically the popover display.

## 2. Sense identity rule

For independent benchmark, selected-sense correctness is decided by a
**meaning identity**, never by equality of English gloss wording.

A gold sense may be recorded in either of two ways:

1. **Canonical production meaning ID** after a pre-registered source mapping
   (`gold_sense_id`); or
2. **Source anchors** independent of English wording:

```text
gold_sense_source_id
gold_sense_source_version
gold_sense_lexeme_uid
gold_sense_index
gold_sense_lemma
gold_sense_pos
```

The effective identity is the source lexeme plus source sense index, optionally
narrowed by source version, lemma and POS. The scorer compares these anchors
with the selected candidate’s `source_id`, `source_version`, `lexeme_uid`,
`sense_index`, `lemma` and `pos`.

The mapping from a reviewed source sense to `gold_sense_id` is prepared from the
pack/source **before predictions are opened**, frozen with the gold SHA and
reviewer identities, and may not be edited after seeing a prediction. A
`gold_sense_id` copied from the engine’s selected output is not independent
gold.

`gold_context_sense` is a human-readable description for review and audit. It
is **not** the identity key and must not be used as strict evidence of sense
equality.

## 3. Display contract (existing behaviour)

The current Reader rule is:

```text
display = contextualTranslation ?: translation
```

The gold layer records the exact expected primary popover string in
`gold_display_gloss`. If a source-backed contextual form exists, that is the
expected display; otherwise the lemma gloss is expected. The evaluation must not
invent an English inflection and must not change the popover rule.

`display_contract_conformity` measures only whether the engine string equals the
expected popover string after the rule above. It is **not** semantic adequacy of
the English formulation. Semantic adequacy requires a separate, independently
reviewed label; until such labels exist the scorer reports
`semantic_adequacy=not_assessable`. A passing display match must never be
published as “translation is correct”.

`gold_display_gloss` may contain a `|`-separated set of exact strings that were
**frozen before** the engine run. Adding an acceptable string after seeing the
prediction is forbidden. Dictionary lemma gloss alone never rescues a wrong
contextual display.

Example:

| Form | Lemma / POS | Lemma gloss | Form translation | Display |
|---|---|---|---|---|
| `comió` | `comer` / VERB | `to eat` | `ate` | `ate` when source-backed contextual data exists; otherwise `to eat` |
| `abrió` | `abrir` / VERB | `to open` | `opened` | `opened` when source-backed; otherwise `to open` |
| `niños` | `niño` / NOUN | `child` | `children` | `children` when source-backed; otherwise `child` |
| expression | EXPR | expression gloss | — | expression gloss; component POS separately |

`POS=EXPR` is an MWE contract boundary, not evidence that word POS failed.
Expression POS is reported as `not_assessable` until the MWE contract is
approved.

## 4. Gold fields

```text
id
category
dataset                  # input identity
target                   # input identity
token_start_utf16        # input identity
token_end_utf16          # input identity
sentence_sha256          # input identity; or `sentence` from which it is computed
expected_lemma
expected_pos
expected_outcome
english_review_status
gold_sense_id
gold_sense_source_id
gold_sense_source_version
gold_sense_lexeme_uid
gold_sense_index
gold_sense_lemma
gold_sense_pos
gold_context_sense          # description only, not identity
gold_display_gloss
gold_lemma_gloss
gold_form_translation
gold_expression
```

Rules:

- In independent mode all five input-identity fields are required for every
  gold row. They are compared with the frozen input manifest for that
  `case_id`: dataset, target, UTF-16 offsets and sentence SHA-256. A matching
  `case_id` alone is not sufficient.
- Development diagnostics may omit input-identity fields for legacy corpora;
  missing identity is an error in independent mode, never a skip.
- `selected_sense` uses `gold_sense_id` or the source anchors above.
- `display_contract_conformity` uses only `gold_display_gloss` after the display
  rule.
- `gold_lemma_gloss` and `gold_form_translation` are recorded for the product
  contract; they do not rescue a wrong display or sense.
- `gold_context_sense` is not scored as a sense identity.
- Expression rows are excluded from word-POS accuracy.
- A missing layer is recorded as missing, not guessed or filled from the
  engine.

## 5. Gold manifest and benchmark mode

Every score run requires a gold manifest:

```json
{
  "schema_version": "gold-manifest-v1",
  "status": "diagnostic_only",
  "reviewed": false,
  "gold_sha256": "<sha256 of the gold TSV>",
  "case_count": 100,
  "reviewers": [],
  "sense_mapping": {
    "uri": "reviewed-mapping.tsv",
    "sha256": "<sha256>",
    "reviewed": true,
    "reviewers": ["reviewer-1", "reviewer-2"]
  },
  "disagreements": false,
  "adjudication": {
    "reviewer": "adjudicator-1",
    "uri": "adjudication.tsv",
    "sha256": "<sha256>"
  },
  "notes": "legacy development corpus; not independent semantic gold"
}
```

- `case_count` is mandatory in every mode.
- `--mode development` requires `status=diagnostic_only`. Its output is marked
  `diagnostic_only=true`; `resolved_but_wrong` is not published.
- `--mode independent` requires `status=verified`, `reviewed=true`, **two
  distinct named reviewers**, and every gold row with an approved review status.
  Missing or duplicate reviewer identities fail the run.
- If `gold_sense_id` is used, the manifest must reference a reviewed
  `sense_mapping` with SHA-256 and URI. The scorer requires the mapping file,
  verifies its hash and its TSV header (`source_id`, `lexeme_uid`,
  `sense_index`, `meaning_id`), and requires every `gold_sense_id` to appear in
  it. A mapping reference without a verifiable file/hash fails.
- If the manifest declares `disagreements=true`, adjudication evidence with a
  reviewer, URI and SHA-256 is mandatory and the adjudication file hash is
  verified.
- The scorer verifies the gold file SHA-256 and `case_count` against the
  manifest before scoring.
- These fields are attestations only. They do not prove that a human performed
  the review; independent review of the artifacts remains required.
- `resolved_but_wrong` uses only `Resolved` cases with approved display gold;
  its denominator is reported separately from all `Resolved` cases.
- `denominator=0` is `not_assessable` with null numerator/denominator/value,
  never `0.0`.

## 6. Independent annotation procedure

1. Annotators receive sentence, target, offsets and layer definitions, but no
   engine predictions, no ranking and no selected candidate.
2. Two independent passes; disagreements go to a third adjudicator.
3. Lemma, POS, lemma gloss, sense anchors, form translation, MWE and display
   are recorded separately. The annotator records the source sense anchor from
   the dictionary/source, not by copying an engine `meaning_id`.
4. If a production meaning ID is required, a separate mapping from the frozen
   source anchors to pack meaning IDs is produced and reviewed without
   predictions.
5. Display alternatives are registered before the run, then frozen.
6. Freeze the gold file, gold SHA-256, input-identity fields, two reviewer
   identities, mapping SHA and adjudication evidence (if any) before the engine
   run.
7. A label file without reviewer status or input identity is development data,
   not independent gold.

## 7. Implemented read-only diagnostic hook (R3)

`LocalLanguageCore` now also implements:

```kotlin
interface LanguageCoreDiagnostics {
    suspend fun analyzeWithTrace(target: WordTarget): DiagnosticAnalysis
}
```

`DiagnosticAnalysis` contains:

- `result` — exactly the same `WordAnalysis` as `analyze()`;
- `retrievalPath` — expression, exact form, form-index fallback or none;
- `retrievedCandidates` — the real candidates retrieved before ranking,
  including candidates filtered out for having no translation;
- `rankingInputIds` — the filtered candidates actually passed to the ranker;
- `selectedMeaningId`;
- `traceStatus`.

Each `DiagnosticCandidate` carries meaning ID, form, lemma, POS/UPOS, source
gloss, source/version/license, lexeme UID, sense index and retrieval stage.

This is a trace of the existing pipeline, not a second retrieval or ranking
implementation. No gold label enters the engine; ordering and WSD are
unchanged. `analyzeWithTrace().result` is tested for parity with `analyze()` on
exact, form-index, expression, Resolved, Ambiguous, Missing and Error paths.

The runner emits this trace in `predictions.jsonl` under `diagnostics`. The
scorer uses it for surface candidate coverage, lemma/POS availability and gold
sense availability. It reports the gold candidate separately in:

- `*_candidate_availability` — before filtering, in `retrievedCandidates`;
- `*_candidate_ranking_input` — after filtering, in `rankingInputIds`.

This separates retrieval, filtering and ranking without changing the engine.
The trace does not expose selector scores or confidence; those remain
`not_assessable`.

## 8. Current corpus status

`INT1/corpus-en.tsv` is still a legacy development diagnostic:

- it has no approved `gold_sense_id` / source-anchor labels;
- it has no explicit `gold_display_gloss` / `gold_form_translation` /
  `gold_expression` contract;
- legacy `expected_context_en` / `acceptable_en` are diagnostic strings, not
  semantic gold;
- its gold manifest remains `diagnostic_only`, with no independent reviewers;
- no blind holdout is created by the executor.

Independent benchmark is blocked until a reviewed gold manifest with input
identity, two reviewer attestations, a verified sense mapping, adjudication
evidence where needed, and a blind holdout exist, and R3.1 is independently
reviewed.
