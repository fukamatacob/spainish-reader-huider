# Lexical evaluation metrics v1

Dataset: `lexical-eval-dev-v1`
Gold status: `UNREVIEWED` (provisional until independent review)
This is development data, not a blind holdout.

## 1. Normalization for English comparison

`normalize_en(text)`:

1. Unicode NFC;
2. Unicode casefold;
3. trim leading/trailing whitespace;
4. collapse internal whitespace to one space;
5. do not stem, translate synonyms, remove punctuation or ignore word order.

`translation_acceptable` is a set of full acceptable English strings. A candidate
translation matches if `normalize_en(candidate) == normalize_en(acceptable)` for
any listed acceptable string. Partial/substring matching is not acceptable.

`normalize_es_target(text)` for identity/diagnostics: NFC + lowercase; accents
and `ñ` are retained. This is not used to hide a different surface span.

## 2. Case universe

All headline rates use all 120 frozen cases as the denominator unless explicitly
stated otherwise.

```text
all        = 120
single     = 110
mwe        =  10
```

A case with `INVALID`, `ERROR`, `ABSTAIN`, `NO_DIRECT_TRANSLATION`, null primary
or missing span is counted in the denominator as not top-1 correct. It is also
reported in its own status bucket. Do not shrink the denominator to successful
outputs for the headline rates.

## 3. Translation metrics

### Top-1 acceptable lexical accuracy

```text
numerator   = cases with status OK and primary.translation matching any
              translation_acceptable value
denominator = all 120
```

This measures the primary English value for the target word/phrase, not sentence
translation quality and not alignment quality.

### Top-k coverage

For a pre-declared `k` (record `k` in the result metadata; do not tune `k` on
these cases):

```text
numerator   = cases where primary or any of the first k-1 alternatives matches
              any translation_acceptable value
denominator = all 120
```

If primary is null, alternatives may still count for coverage. Report k and the
alternative ordering policy with the result. Top-k coverage is not top-1
accuracy.

### MWE lexical accuracy

```text
subset      = span_kind == mwe (10 cases)
numerator   = MWE cases with status OK and primary.translation acceptable
denominator = 10
```

Report the MWE count and any MWE-specific failures. A multiword phrase is one
case; do not split it into component-word credit for this metric.

### Status buckets

```text
invalid_rate              = status INVALID / 120
no_direct_translation     = status NO_DIRECT_TRANSLATION / 120
abstention                = status ABSTAIN / 120
error_rate                = status ERROR / 120
```

`INVALID` means schema/offset/output invalid or unusable; `ERROR` means the
engine failed; `ABSTAIN` means explicit no-answer; `NO_DIRECT_TRANSLATION` means
the engine/path has no direct translation for the target. These are not
interchangeable.

## 4. Alignment metrics (separate from translation)

The frozen input target span is the expected alignment.

```text
alignment_exact_all       = exact (start_utf16, end_utf16) matches / 120
alignment_exact_answered  = exact matches / cases with a non-null extracted span
alignment_missing         = cases with null/absent span / 120
```

Report both all-case and answered-case denominators. A translation can be
acceptable while alignment is wrong, and vice versa. Do not combine them into a
single "correct" denominator without also reporting both separately.

For Bergamot, the future task must fix one alignment-matrix-to-target-span
method before running. It may not be adapted per word or per observed error. The
same method must be used for every case. For dict-xs, the direct span is the
engine's extracted span.

Optional overlap metrics (for diagnostics only):

```text
span_overlap_chars / target_chars
exact_boundary_match
```

They do not replace `alignment_exact_all`.

## 5. Latency and RAM

Per case, record `latency_ms` in `schemas/predictions.schema.json`. Report:

- median and p95 per-case latency;
- total elapsed and number of cold/warm runs;
- process peak RSS (`memory.peak_rss_kb`);
- peak VM if available;
- whether the engine/model was loaded once or per case;
- host CPU/OS/runtime and model/config hashes.

Do not report only the best run. Do not mix cold-load and warm-inference
latencies without labelling them. No physical-phone timing is part of this
development experiment.

## 6. Identity and reproducibility fields

Every prediction includes:

```text
input_sha256       = d6af69dd9ecb7d201142583f3c2169c6e64056007969bfb31424511d7000f320
dataset            = lexical-eval-dev-v1
model_sha256       = hash of the exact model/dictionary artifact
config_sha256      = hash of the exact runtime/config file
case_sha256        = SHA-256 of the exact UTF-8 case line, without trailing newline
engine.revision    = exact build/commit/version
```

A result with a different input hash or missing model/config hash is not
comparable to the frozen baseline. `input_sha256` covers the whole
`dev-input.jsonl`; `case_sha256` covers the exact UTF-8 bytes of that case's
JSONL line without the newline.

## 7. Independent review requirement

The current gold file is `UNREVIEWED`. Any accuracy computed against it is a
draft/provisional number. Before a final comparison:

- all 120 translations/acceptable sets must be reviewed;
- the 10 MWE boundaries/interpretations must be reviewed;
- translation and alignment metrics must be computed with the definitions
  above;
- the reviewer must confirm that no blind/independent holdout was touched.

No agent may mark this gold `verified`, create a blind holdout in this
environment, or use the development set as a blind evaluation.
