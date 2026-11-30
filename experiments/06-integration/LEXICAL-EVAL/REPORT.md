# LEXICAL-EVAL-FREEZE-01 — report

**Status:** READY FOR INDEPENDENT LEXICAL EVAL REVIEW
**Dataset:** `lexical-eval-dev-v1`
**Baseline:** `73a17053500bc125bbfac6ef96aa7750a40a0b32` / tree
`9aea6fd2022195996212065515e573ca94dd9dd3`

## 1. Scope

Prepared one frozen development input for two independent desktop experiments:

- `DICT-XS-DESKTOP-01`
- `BERGAMOT-DESKTOP-01`

No inference, model run, training, Android integration, Language Core change,
dictionary repack or evaluation framework was created. This is data and
contract preparation.

## 2. Existing JVM runner/scorer contract — what is reusable

### `LinguisticBatchRunner`

Path:
`experiments/06-integration/INT0/core/src/test/kotlin/net/awkay/spanishreader/linguistic/LinguisticBatchRunner.kt`

Input contract (`InputReader.parse`):

```text
case_id, dataset, sentence, target,
token_start_utf16, token_end_utf16,
block_id (optional), normalized target (derived)
```

It rejects `expected_*`, `acceptable_*`, `gold_*` and known gold fields in the
runner input. It checks:

- well-formed UTF-16;
- offsets inside the sentence;
- non-empty target span;
- start/end on code-point boundaries;
- `sentence.slice(start, end) == target`;
- unique `case_id`.

The runner then uses the production `LocalLanguageCore` with the TSV pack,
expression index and form index. Its output is engine-specific:

```text
format_version, input {bytes, sha256, cases[]},
engine {version, commit, commit_verified},
resources {bytes, sha256},
case_id, dataset, target, result,
selected/alternatives/candidate_count, analysis_ms,
trace/retrieval_path/trace_status,
missing_reason/error_message/error_retryable
```

This is **not** reusable as the desktop runner for dict-xs or Bergamot: it
directly calls `LocalLanguageCore` and emits Language-Core-specific meanings and
diagnostics. Its **input field names and offset rules** are suitable to mirror.

### `LinguisticScorer`

Path:
`experiments/06-integration/INT0/core/src/test/kotlin/net/awkay/spanishreader/linguistic/LinguisticScorer.kt`

Its CLI contract is:

```text
--predictions <jsonl> --gold <tsv> --gold-manifest <json>
--manifest <input-manifest> --mode development|independent
--sense-mapping <tsv>? --adjudication <json>?
```

It verifies case IDs, input identity, sentence hashes, gold SHA/case count,
resource fingerprints, reviewer requirements, review status, optional sense
mapping/adjudication and prediction/gold case identity. It then computes
candidate, ranking, POS, lemma, sense, resolved/ambiguous/missing/error and
abstention metrics; development mode never publishes `resolved_but_wrong`.

This implementation is tied to Language Core prediction JSON fields, PoC 02
sense IDs and the TSV gold contract. It must **not** be modified or forced onto
dict-xs/Bergamot. The reusable ideas are:

- strict frozen-input identity and case-ID checks;
- strict separation of predictions and gold;
- development-vs-independent mode distinction;
- explicit denominators;
- separation of translation/display correctness from POS/lemma/sense/alignment
  diagnostics;
- no accuracy claim without independent review.

The new shared prediction schema is deliberately engine-neutral and smaller.

## 3. Source and selection

Source work:

> Pedro Antonio de Alarcón, *El sombrero de tres picos* (1874), Spanish
> Wikisource. Public-domain work (author died 1891); Wikisource transcription
> attributed under CC BY-SA 4.0.

Chapter pages, revision IDs, retrieval date and per-chapter body SHA-256 are in
`provenance.json`. Chapter headers/navigation were removed; only selected
sentence excerpts are stored.

Selection was deterministic and made **before any model inference**:

- 431 eligible source sentences;
- 31 content-word types, 110 single-word occurrences;
- 10 multiword expressions, one occurrence each;
- 120 total target occurrences;
- 97 unique sentences; a sentence may contain more than one target, and each
  target is a separate occurrence;
- no INT1 corpus, old holdout or previous regression set was used as source;
- the sample is not limited to the old regression words.

MWE types:

```text
sin embargo, por ejemplo, en fin, por supuesto, cerca de,
en cambio, de repente, sin duda, por eso, delante de
```

The source is a real public-domain literary text, not synthetic template
sentences. The selected set includes accented forms, capitalized forms,
dialogue, punctuation-adjacent targets and multiword spans.

## 4. Frozen files

| File | Content |
|---|---|
| `dev-input.jsonl` | 120 target occurrences; no gold fields |
| `dev-gold-draft.jsonl` | separate draft gold; all `UNREVIEWED` |
| `provenance.json` | source work, pages, revisions, licences, body hashes |
| `SELECTION.md` | deterministic selection record and per-target counts |
| `dev-input.manifest.json` | freeze manifest and hashes |
| `schemas/dev-input.schema.json` | input JSON Schema v1 |
| `schemas/dev-gold-draft.schema.json` | draft gold JSON Schema v1 |
| `schemas/predictions.schema.json` | shared result JSON Schema v1 |
| `tools/validate_dev_set.py` | minimal offset/schema/gold validator |

Hashes are in `README.md` and `dev-input.manifest.json`.

## 5. Offset validation

`python3 tools/validate_dev_set.py --selftest` passes:

```text
OK
input=... cases=120 single=110 mwe=10
input_sha256=d6af69dd9ecb7d201142583f3c2169c6e64056007969bfb31424511d7000f320
gold_sha256=cd30259983e77fd3082ff7d7dc4e76f56424a0cded867f86e2a8c6b42f8a0ded
manifest_sha256=7d16cf82d7e7eb6a492a1ed18295db902422dd87065166894fe20a80b1e31c46
offset_selftest=PASS
```

The validator checks:

- exactly 120 cases, 110 single-word, 10 MWE;
- exact `LEF-0001`…`LEF-0120` ID set; unique target spans;
- gold IDs exactly match input IDs;
- UTF-16 code-unit offsets and exact target slice;
- no split surrogate pair;
- no target starting with a combining mark;
- well-formed UTF-16, no NUL/newline edges;
- source object and licence URL;
- `UNREVIEWED` gold/alignment status;
- manifest hashes for input, gold, schemas, provenance and validator.

Self-tests cover accented text, decomposed combining mark, emoji, half-surrogate
slices, wrong target and a leading combining mark.

## 6. Gold draft status

`dev-gold-draft.jsonl` is a **development gold draft**:

- every record has `review_status: UNREVIEWED`;
- acceptable sets are context-specific where the source occurrence is
  polysemous (for example `mundo` = “everyone” in LEF-0114, `mujer` =
  “wife” vs “woman”, `Historia` = “history” vs `historia` = “story”);
- every alignment has `review_status: UNREVIEWED`;
- `translation_acceptable` provides one or more context-specific acceptable English equivalents (several where the occurrence is polysemous);
- alignment expected surface/offsets are copied from the frozen input;
- no `verified` status is claimed.

Any accuracy computed with this file is **provisional**. Independent review of
all 120 translations/acceptable sets and MWE boundaries is required before
calling a metric final. The draft is not a blind holdout and must not be used as
one.

## 7. Metrics and prediction contract

Definitions: [METRICS.md](METRICS.md).
Shared result format: [PREDICTIONS.md](PREDICTIONS.md) and
`schemas/predictions.schema.json`.

The schema requires, per case:

- `case_id`, `experiment_id`;
- engine name, revision, runtime, model hash, config hash;
- input dataset/hash and case hash;
- raw output;
- extracted primary/alternatives (translation + span + score);
- status (`OK`, `ABSTAIN`, `NO_DIRECT_TRANSLATION`, `ERROR`, `INVALID`);
- error detail;
- latency and peak RSS;
- alignment method/status.

Translation correctness and alignment correctness are separate: translation is
matched against `translation_acceptable`; alignment compares the extracted span
with the frozen target span. A correct translation with a wrong span, or a
correct span with a wrong translation, must not be reported as both correct.

## 8. What requires independent review before accuracy is final

1. All 120 English translations and acceptable-alternative sets.
2. MWE boundaries/interpretations for the 10 multiword cases.
3. Whether each acceptable set is broad enough without accepting wrong senses.
4. Alignment convention: exact span is frozen; any overlap metric is a separate
   diagnostic, not a substitute.
5. The source-text licence/provenance statement and attribution.
6. The final metric output after both desktop experiments.

The review checklist and open questions are in [REVIEW.md](REVIEW.md).

## 9. Limitations

- 120 target occurrences, 97 unique sentences; repeated contexts are disclosed.
- 31 single-word types and 10 MWE types; this is a development set, not a
  balanced corpus or a representative sample of Spanish.
- Gold is an agent draft and `UNREVIEWED`.
- No dict-xs/Bergamot outputs exist yet; no engine quality is claimed.
- No blind/independent holdout is created or published here.
- No Android/device linguistic evaluation is involved.
- The existing JVM runner/scorer were studied but not modified; no universal
  framework was added.

## 10. Freeze rule

`lexical-eval-dev-v1` is frozen by this commit and the hashes in
`dev-input.manifest.json`. Any change to cases, offsets, source selection or
gold requires a new version ID (for example `lexical-eval-dev-v2`) and a
separate decision. Do not silently mutate v1.
