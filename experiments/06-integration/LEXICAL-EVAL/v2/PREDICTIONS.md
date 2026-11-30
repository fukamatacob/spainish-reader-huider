# Shared prediction format v3

Both desktop experiments and the neutral dictionary baseline must emit one JSONL
record per frozen case using `schemas/predictions-v3.schema.json`.

Allowed experiment IDs:

```text
DICT-XS-DESKTOP-01
BERGAMOT-NATIVE-ALIGNMENT
BERGAMOT-HTML-PROJECTION
DICTIONARY-BASELINE-01
```

`BERGAMOT-DESKTOP-01` is not used because it does not distinguish native
alignment from HTML projection. The v2 prediction schema remains in
`schemas/predictions.schema.json` as historical contract; v3 is current.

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
| `schema_version` | exactly `lexical-eval-prediction-v3` |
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
| `machine_translation` | MT evidence object or null; see below |
| `extracted.primary` | `{translation, source_mwe_span, target_en_span, score}` or null |
| `extracted.alternatives` | ordered array of extracted values |
| `status` | `OK`, `ABSTAIN`, `NO_DIRECT_TRANSLATION`, `ERROR`, `INVALID` |
| `error` | `{code, message}` or null |
| `latency_ms` | non-negative per-case latency |
| `memory.peak_rss_kb` | process peak RSS in KiB |
| `memory.peak_vm_kb` | optional |
| `alignment` | prediction evidence; see below |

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

## 4. Predicted machine translation and English alignment

Absence of an English gold span does **not** mean that the predicted English
span must be null. Preserve the prediction independently.

For Bergamot, `machine_translation` is required and must contain:

```json
{
  "text": "exact machine-translated sentence",
  "sha256": "sha256 of text.encode('utf-8')",
  "source_language": "es",
  "target_language": "en",
  "coordinate_system": "utf16_code_units",
  "offset_conversion": "description of how offsets were converted",
  "raw_alignment": "<native matrix or raw alignment JSON>",
  "html_projection": "<projected HTML or null>",
  "extracted_target_spans": [
    {"surface": "woman", "start": 7, "end": 12}
  ]
}
```

Allowed `coordinate_system` values:

```text
utf16_code_units
utf8_bytes
alignment_matrix_indices
```

`raw_alignment` must be preserved for native alignment. `html_projection` must
be preserved for HTML projection. The extracted target spans use the declared
target coordinate system. `machine_translation.sha256` is SHA-256 of the exact
UTF-8 `text`, not of a JSON wrapper.

For `DICT-XS-DESKTOP-01` and `DICTIONARY-BASELINE-01`, `machine_translation` is
null and there are no English target spans. These methods must not fabricate
interlingual alignment.

The current v2 gold has no annotated English spans. Therefore English
alignment **quality** is `NOT_EVALUATED`. Predicted `target_en_span` and
`machine_translation` are still stored in full; the absence of gold is recorded
independently in `alignment.scoring.target_en_alignment` and `na_reason`.

## 5. Alignment evidence vs independent scoring

Prediction v3 records evidence only. It does not assign its own correctness.

```text
source_span             Spanish tap or given span used by the engine
discovered_mwe_span     Spanish MWE span reported for a tap-only case
target_en_span          English span in the machine translation
source_coordinate_system  utf16_code_units for source spans
target_coordinate_system  coordinate system for target spans
offset_conversion       exact conversion description
evidence_status         PRESENT / MISSING / NOT_APPLICABLE
scoring.mwe_discovery   UNSCORED / NOT_APPLICABLE_GIVEN / NOT_APPLICABLE_SINGLE_WORD
scoring.target_en_alignment  UNSCORED / NOT_EVALUATED / NOT_APPLICABLE
scoring.na_reason       required reason for N/A/NOT_EVALUATED
```

`EXACT`, `PARTIAL` and `MISSING` for MWE discovery and English alignment are
**not prediction statuses**. They belong to the independent scorer and
`schemas/scoring-v1.schema.json`. A prediction must never claim that its own
span is exact.

`source_coordinate_system` is `utf16_code_units`. For target spans, declare the
actual coordinate system and conversion; do not silently pass UTF-8 offsets as
UTF-16.

## 6. Experiment/method contract

```text
DICT-XS-DESKTOP-01          -> alignment.method = not_applicable
DICTIONARY-BASELINE-01      -> alignment.method = not_applicable
BERGAMOT-NATIVE-ALIGNMENT   -> alignment.method = bergamot_native
BERGAMOT-HTML-PROJECTION    -> alignment.method = bergamot_html_projection
```

For dict-xs and dictionary baseline:

```json
"machine_translation": null,
"alignment": {
  "method": "not_applicable",
  "source_kind": "tap",
  "source_span": {"surface": "mujer", "start": 89, "end": 94},
  "discovered_mwe_span": null,
  "target_en_span": null,
  "source_coordinate_system": "utf16_code_units",
  "target_coordinate_system": null,
  "offset_conversion": null,
  "evidence_status": "NOT_APPLICABLE",
  "scoring": {
    "mwe_discovery": "NOT_APPLICABLE_SINGLE_WORD",
    "target_en_alignment": "NOT_APPLICABLE",
    "na_reason": "lexical translation has no sentence-level interlingual alignment"
  }
}
```

For Bergamot native alignment, use `method: "bergamot_native"` and preserve
`raw_alignment`. For HTML projection, use
`method: "bergamot_html_projection"` and preserve `html_projection`. They are
separate predictions, not one mixed metric.

## 7. Semantic validation

`tools/validate_predictions.py` adds checks that JSON Schema cannot express:

- experiment ID ↔ alignment method;
- `input_mode` ↔ `source_kind`;
- `OK` requires a non-empty `primary`;
- offset order and bounds;
- source span equals the input tap/given span;
- target span bounds in the declared MT coordinate system;
- `machine_translation.sha256` matches the exact text;
- `extracted.primary` spans match alignment spans;
- target span is present in `extracted_target_spans`;
- `na_reason` is present for N/A/NOT_EVALUATED;
- dict-xs/dictionary baseline have no machine translation or English spans;
- Bergamot native/HTML preserve the required raw alignment/HTML evidence.

Frozen input/gold hashes are checked by the dataset validator and the new
contract manifest. Predictions are never allowed to define their own
correctness.

## 8. Example — dict-xs, no interlingual alignment

Illustrative, not a result:

```json
{
  "schema_version": "lexical-eval-prediction-v3",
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
  "machine_translation": null,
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
    "source_span": {"surface": "mujer", "start": 89, "end": 94},
    "discovered_mwe_span": null,
    "target_en_span": null,
    "source_coordinate_system": "utf16_code_units",
    "target_coordinate_system": null,
    "offset_conversion": null,
    "evidence_status": "NOT_APPLICABLE",
    "scoring": {
      "mwe_discovery": "NOT_APPLICABLE_SINGLE_WORD",
      "target_en_alignment": "NOT_APPLICABLE",
      "na_reason": "lexical translation has no sentence-level interlingual alignment"
    }
  }
}
```

## 9. Example — Bergamot native, predicted English span preserved

The text and offsets are illustrative. The target span is stored even though the
current gold has no English annotation; its quality remains `NOT_EVALUATED`.

```json
{
  "schema_version": "lexical-eval-prediction-v3",
  "case_id": "LEF-0001",
  "experiment_id": "BERGAMOT-NATIVE-ALIGNMENT",
  "engine": {
    "name": "bergamot",
    "revision": "build-or-model-revision",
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
  "raw_output": "<actual engine output including alignment>",
  "machine_translation": {
    "text": "A good woman.",
    "sha256": "f154a1f2069027ce455f0e4d0753bda49078b4c65ddd7ca5e6c5ff8daf10925b",
    "source_language": "es",
    "target_language": "en",
    "coordinate_system": "utf16_code_units",
    "offset_conversion": "UTF-16 code units; no conversion",
    "raw_alignment": {"matrix": [[0.9]]},
    "html_projection": null,
    "extracted_target_spans": [
      {"surface": "woman", "start": 7, "end": 12}
    ]
  },
  "extracted": {
    "primary": {
      "translation": "woman",
      "source_mwe_span": null,
      "target_en_span": {"surface": "woman", "start": 7, "end": 12},
      "score": 0.9
    },
    "alternatives": []
  },
  "status": "OK",
  "error": null,
  "latency_ms": 12.5,
  "memory": {"peak_rss_kb": 234567},
  "alignment": {
    "method": "bergamot_native",
    "source_kind": "tap",
    "source_span": {"surface": "mujer", "start": 89, "end": 94},
    "discovered_mwe_span": null,
    "target_en_span": {"surface": "woman", "start": 7, "end": 12},
    "source_coordinate_system": "utf16_code_units",
    "target_coordinate_system": "utf16_code_units",
    "offset_conversion": "UTF-16 code units; no conversion",
    "evidence_status": "PRESENT",
    "scoring": {
      "mwe_discovery": "NOT_APPLICABLE_SINGLE_WORD",
      "target_en_alignment": "NOT_EVALUATED",
      "na_reason": "english_gold_not_annotated"
    }
  }
}
```

## 10. Run-level metadata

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
- any invalid/missing records;
- for Bergamot: exact MT text/hash, raw alignment, HTML projection and offset
  conversion.

Do not edit or reorder `dev-input.jsonl`. If a case cannot be processed, emit a
record with `ERROR` or `INVALID` and the reason.
