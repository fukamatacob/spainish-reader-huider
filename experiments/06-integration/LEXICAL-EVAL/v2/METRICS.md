# Lexical evaluation metrics v2

Dataset: `lexical-eval-dev-v2`
Gold status: `UNREVIEWED` (provisional until independent review)
This is development data, not a blind holdout.

## 1. Universes and non-mixing rule

```text
all                   120
tap_only              115
given_span              5
tap_only single-word  109
tap_only MWE            6
given_span MWE          5
```

Report translation and alignment metrics separately for `tap_only` and
`given_span`. A combined 120-case number is descriptive only and must not be
used to claim that the two modes are comparable. MWE discovery is evaluated
only on the six tap-only MWE cases.

## 2. Normalization for English comparison

`normalize_en(text)`:

1. Unicode NFC;
2. Unicode casefold;
3. trim leading/trailing whitespace;
4. collapse internal whitespace to one space;
5. do not stem, translate synonyms, remove punctuation or ignore word order.

`translation_acceptable` is a set of full acceptable English strings. A candidate
matches only if `normalize_en(candidate) == normalize_en(acceptable)` for a
listed acceptable string. Partial/substring matching is not allowed.

`normalize_es_target(text)` for identity/diagnostics: NFC + lowercase; accents
and `ñ` are retained. It does not hide a different surface span.

## 3. Translation metrics

For each universe separately:

```text
top1_acceptable = OK cases whose primary translation matches any
                  translation_acceptable value / universe size
topk_coverage   = cases where primary or one of the first k-1 alternatives
                  matches / universe size
```

Record `k` and the alternative ordering policy before running. If alternatives
are unordered, report set-coverage separately and do not claim ranking.

MWE translation accuracy:

```text
tap_only_mwe_translation   = acceptable MWE translations / 6
given_span_mwe_translation = acceptable MWE translations / 5
```

MWE discovery accuracy:

```text
tap_only_mwe_discovery_exact = exact gold MWE span / 6
tap_only_mwe_discovery_partial = overlapping but not exact / 6
```

Given-span MWE discovery is `NOT_APPLICABLE_GIVEN`; it is not 0/5 and must not
be included in a discovery denominator.

Status buckets use the universe denominator:

```text
invalid_rate
no_direct_translation_rate
abstention_rate
error_rate
```

`INVALID`, `ERROR`, `ABSTAIN` and `NO_DIRECT_TRANSLATION` are distinct.
A status bucket does not shrink the headline denominator.

## 4. Alignment metrics

The three spans are separate:

1. `source_span` — the Spanish tap or given span supplied in the input.
2. `discovered_mwe_span` — the Spanish MWE span the engine reports for a
   tap-only case.
3. `target_en_span` — the corresponding English span in an MT output.

`source_status = MATCHES_INPUT` is a consistency check only. It is not evidence
of alignment quality and must not be reported as alignment accuracy.

For tap-only MWE, compare `discovered_mwe_span` with the gold `mwe_span`:
exact, partial or missing. For given-span MWE, discovery is
`NOT_APPLICABLE_GIVEN`.

For `target_en_span`, score only cases whose gold has
`target_en_status = ANNOTATED`. The current v2 gold has no annotated English
spans, so English-span alignment is `NOT_EVALUATED`; do not report 0/120.
When annotations exist, exact/partial/missing are separate from translation
correctness.

For dict-xs and the neutral dictionary baseline, interlingual alignment is
`NOT_APPLICABLE` with a reason. Do not require a fake English span. For
Bergamot, `bergamot_native` and `bergamot_html_projection` are separate methods;
they are not independent confirmations.

## 5. Latency and RAM

Per case, record `latency_ms` in the prediction schema. Report:

- median and p95 per-case latency;
- total elapsed and cold/warm protocol;
- process peak RSS (`memory.peak_rss_kb`);
- peak VM if available;
- host CPU/OS/runtime and model/config hashes;
- whether the model was loaded once or per case.

Do not report only the best run. Do not mix cold-load and warm-inference
latencies without labelling them. No physical-phone timing is part of this
development experiment.

## 6. Identity and reproducibility

Every prediction includes:

```text
input_sha256        = SHA-256 of the complete dev-input.jsonl bytes
case_sha256         = SHA-256 of the exact UTF-8 case line, without newline
model_input_sha256  = SHA-256 of the exact model-visible projection
dataset             = lexical-eval-dev-v2
model_sha256        = hash of the exact model/dictionary artifact
config_sha256       = hash of the exact runtime/config file
engine.revision     = exact build/commit/version
```

For `model_input_sha256`, build:

```json
{"given_span": null, "sentence": "...", "tap": {"end_utf16": 11, "start_utf16": 4, "surface": "embargo"}}
```

and hash `json.dumps(value, ensure_ascii=False, sort_keys=True,
separators=(",", ":")).encode("utf-8")`. For given-span input, include the exact
`given_span` object. Do not include gold, categories, checks or evaluation
targets.

## 7. Independent review requirement

The current gold is `UNREVIEWED`. Any accuracy is provisional until:

- all 120 acceptable sets are reviewed;
- the 11 MWE boundaries and the 5/6 mode assignment are reviewed;
- translation and alignment are reported separately;
- the mode-specific denominators are used;
- the reviewer confirms that no blind/independent holdout was touched.

No agent may mark this gold `verified`, create a blind holdout here, or use the
development set as a blind evaluation.
