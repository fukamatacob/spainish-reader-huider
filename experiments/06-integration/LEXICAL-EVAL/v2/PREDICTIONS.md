# Shared prediction format v2

Both desktop experiments and the neutral dictionary baseline must emit one JSONL
record per frozen case using `schemas/predictions.schema.json`.

Allowed experiment IDs:

```text
DICT-XS-DESKTOP-01
BERGAMOT-NATIVE-ALIGNMENT
BERGAMOT-HTML-PROJECTION
DICTIONARY-BASELINE-01
```

`BERGAMOT-DESKTOP-01` is not used in v2 because it does not distinguish native
alignment from HTML projection.

## 1. Model-visible input

### tap_only

Pass only:

```json
{
  "sentence": "...",
  "tap": {"surface": "embargo", "start_utf16": 4, "end_utf16": 11}
}
```

Do not pass `given_span`, the gold MWE span, `evaluation_target`, `categories`,
`checks`, translations, or any other gold metadata. For a tap-only MWE the model
must discover the expression.

### given_span

Pass the same sentence and tap, plus the supplied expression boundary:

```json
{
  "sentence": "...",
  "tap": {"surface": "embargo", "start_utf16": 4, "end_utf16": 11},
  "given_span": {"surface": "Sin embargo", "start_utf16": 0, "end_utf16": 11}
}
```

Given-span is an oracle-span mode. A good result there does not demonstrate MWE
discovery.

## 2. Required record

| Field | Meaning |
|---|---|
| `schema_version` | exactly `lexical-eval-prediction-v2` |
| `case_id` | `LEF-0001` … `LEF-0120` |
| `experiment_id` | one of the four IDs above |
| `engine.name` | engine/model family |
| `engine.revision` | exact build, commit or model version |
| `engine.runtime` | OS/runtime/CLI/library version |
| `engine.model_sha256` | hash of the exact model/dictionary artifact |
| `engine.config_sha256` | hash of the exact runtime/config file |
| `input.dataset` | `lexical-eval-dev-v2` |
| `input.input_mode` | `tap_only` or `given_span` |
| `input.input_sha256` | full frozen input file hash |
| `input.case_sha256` | exact JSONL line hash |
| `input.model_input_sha256` | hash of the exact model-visible projection |
| `raw_output` | unmodified engine output (string/object/array/null) |
| `extracted.primary` | `{translation, source_mwe_span, target_en_span, score}` or null |
| `extracted.alternatives` | ordered array of extracted values |
| `status` | `OK`, `ABSTAIN`, `NO_DIRECT_TRANSLATION`, `ERROR`, `INVALID` |
| `error` | `{code, message}` or null |
| `latency_ms` | non-negative per-case latency |
| `memory.peak_rss_kb` | process peak RSS in KiB |
| `memory.peak_vm_kb` | optional |
| `alignment` | explicit alignment result; see below |

Frozen input SHA-256:

```text
55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725
```

`input_sha256` covers the complete `dev-input.jsonl` bytes. `case_sha256` covers
the exact UTF-8 JSONL line for that case without the trailing newline.
`model_input_sha256` covers the canonical JSON projection described below.

## 3. Model-input hash

For `tap_only`, use exactly:

```json
{"given_span": null, "sentence": "...", "tap": {"end_utf16": 11, "start_utf16": 4, "surface": "embargo"}}
```

For `given_span`, replace `given_span` with the supplied object. Hash:

```python
json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
```

Do not include `case_id`, gold fields, categories or checks in this hash.

## 4. Alignment contract

```text
source_span          supplied input tap or given span
discovered_mwe_span  engine's Spanish MWE span for tap-only discovery
target_en_span       corresponding English span in an MT output
```

Status fields:

```text
status                   SCORED / PARTIALLY_SCORED / NOT_APPLICABLE / UNSCORED
source_status            MATCHES_INPUT / MISMATCH / MISSING / NOT_APPLICABLE / UNSCORED
mwe_discovery_status     EXACT / PARTIAL / MISSING /
                         NOT_APPLICABLE_GIVEN / NOT_APPLICABLE_SINGLE_WORD / UNSCORED
target_en_status         EXACT / PARTIAL / MISSING /
                         NOT_ANNOTATED / NOT_APPLICABLE / UNSCORED
na_reason                explicit reason or null
```

`source_status = MATCHES_INPUT` is only a consistency check; it is not alignment
quality. Do not report it as 100% alignment accuracy.

For `DICT-XS-DESKTOP-01` and `DICTIONARY-BASELINE-01`:

```json
"alignment": {
  "method": "not_applicable",
  "source_kind": "tap",
  "source_span": {"start_utf16": 4, "end_utf16": 11},
  "discovered_mwe_span": null,
  "target_en_span": null,
  "status": "NOT_APPLICABLE",
  "source_status": "MATCHES_INPUT",
  "mwe_discovery_status": "NOT_APPLICABLE_SINGLE_WORD",
  "target_en_status": "NOT_APPLICABLE",
  "na_reason": "lexical translation has no sentence-level interlingual alignment"
}
```

For Bergamot native alignment, use `method: "bergamot_native"` and the
experiment ID `BERGAMOT-NATIVE-ALIGNMENT`. For HTML projection, use
`method: "bergamot_html_projection"` and `BERGAMOT-HTML-PROJECTION`. They must
be stored as separate predictions, not mixed into one metric.

If gold has no English span (`target_en_status: NOT_ANNOTATED` in gold), set the
prediction `target_en_status` to `NOT_ANNOTATED` and `target_en_span` to null;
report English-span alignment as `NOT_EVALUATED`, not 0%.

## 5. Example record

The following is illustrative, not a result. It uses a dict-xs tap-only case
with no interlingual alignment.

```json
{
  "schema_version": "lexical-eval-prediction-v2",
  "case_id": "LEF-0001",
  "experiment_id": "DICT-XS-DESKTOP-01",
  "engine": {
    "name": "dict-xs",
    "revision": "build-or-commit",
    "runtime": "desktop-runtime",
    "model_sha256": "0000000000000000000000000000000000000000000000000000000000000000",
    "config_sha256": "1111111111111111111111111111111111111111111111111111111111111111"
  },
  "input": {
    "dataset": "lexical-eval-dev-v2",
    "input_mode": "tap_only",
    "input_sha256": "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725",
    "case_sha256": "2222222222222222222222222222222222222222222222222222222222222222",
    "model_input_sha256": "3333333333333333333333333333333333333333333333333333333333333333"
  },
  "raw_output": "<actual engine output>",
  "extracted": {
    "primary": {
      "translation": "woman",
      "source_mwe_span": null,
      "target_en_span": null,
      "score": null
    },
    "alternatives": []
  },
  "status": "OK",
  "error": null,
  "latency_ms": 1.25,
  "memory": {"peak_rss_kb": 123456},
  "alignment": {
    "method": "not_applicable",
    "source_kind": "tap",
    "source_span": {"start_utf16": 89, "end_utf16": 94},
    "discovered_mwe_span": null,
    "target_en_span": null,
    "status": "NOT_APPLICABLE",
    "source_status": "MATCHES_INPUT",
    "mwe_discovery_status": "NOT_APPLICABLE_SINGLE_WORD",
    "target_en_status": "NOT_APPLICABLE",
    "na_reason": "lexical translation has no sentence-level interlingual alignment"
  }
}
```

## 6. Run-level metadata

The run manifest must record:

- experiment ID and command line;
- Git commit and tree of the runner/config;
- input SHA-256;
- model/dictionary SHA-256;
- config SHA-256;
- host/runtime versions;
- start/end timestamps;
- cold vs warm protocol;
- number of records attempted/emitted;
- any invalid/missing records.

Do not edit or reorder `dev-input.jsonl`. If a case cannot be processed, emit a
record with `ERROR` or `INVALID` and the reason.
