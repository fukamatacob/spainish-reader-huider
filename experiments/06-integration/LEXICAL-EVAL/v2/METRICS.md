# Lexical evaluation metrics v2 (prediction contract v3)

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

MWE discovery accuracy is computed by the independent scorer, not by the
prediction. Prediction records only carry `UNSCORED` or an explicit
not-applicable status. The scorer uses `schemas/scoring-v1.schema.json`:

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

## 4. Predicted evidence and independent scoring

Predictions preserve the predicted evidence:

1. `source_span` — the Spanish tap or given span used by the engine.
2. `discovered_mwe_span` — the Spanish MWE span reported for a tap-only case.
3. `target_en_span` — the corresponding English span in the machine translation.
4. `machine_translation` — exact MT text, text SHA-256, raw alignment/HTML,
   extracted target spans, coordinate system and offset conversion.

For Bergamot, predicted English spans are stored even though the current v2 gold
has no English annotation. The absence of English gold is a **gold/scoring**
property, not a reason to null the prediction. Prediction records use:

```text
alignment.scoring.target_en_alignment = NOT_EVALUATED
alignment.scoring.na_reason = english_gold_not_annotated
```

when gold is absent. They may still contain `target_en_span` and
`machine_translation.extracted_target_spans`.

The independent scorer, using `schemas/scoring-v1.schema.json`, computes:

```text
mwe_discovery        EXACT / PARTIAL / MISSING / NOT_APPLICABLE_*
target_en_alignment  EXACT / PARTIAL / MISSING / NOT_EVALUATED / NOT_APPLICABLE
source_consistency   MATCHES_INPUT / MISMATCH / MISSING
```

`EXACT`/`PARTIAL`/`MISSING` must never appear as self-assigned prediction
statuses. A prediction with `status = OK` must have a non-null primary; an
`EXACT` scorer status requires a non-null span in the scoring record.

For tap-only MWE, the scorer compares `discovered_mwe_span` with the gold
`mwe_span`. For given-span MWE, discovery is `NOT_APPLICABLE_GIVEN`.

For dict-xs and the neutral dictionary baseline, interlingual alignment is
`NOT_APPLICABLE` with a reason; there is no machine translation and no fabricated
English span. For Bergamot, `bergamot_native` and `bergamot_html_projection` are
separate methods; they are related views, not independent confirmations.

`source_consistency` is a consistency check only; it is not alignment quality.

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
machine_translation.sha256 = SHA-256 of the exact UTF-8 MT text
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
development set as a blind evaluation. The prediction/scoring contract is
versioned separately from the frozen input/gold; see
`prediction-contract-v3.manifest.json`.
