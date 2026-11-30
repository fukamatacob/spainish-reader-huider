# Shared prediction format v1

Both desktop experiments must emit one JSONL record per frozen case, using
`schemas/predictions.schema.json`.

```text
DICT-XS-DESKTOP-01
BERGAMOT-DESKTOP-01
```

The schema is deliberately engine-neutral. It does not reuse the
Language-Core-specific `selected`/`candidates` structure of the existing JVM
harness.

## Required record fields

| Field | Meaning |
|---|---|
| `schema_version` | exactly `lexical-eval-prediction-v1` |
| `case_id` | `LEF-0001` … `LEF-0120`, matching `dev-input.jsonl` |
| `experiment_id` | `DICT-XS-DESKTOP-01` or `BERGAMOT-DESKTOP-01` |
| `engine.name` | engine/model family |
| `engine.revision` | exact build, commit or model version |
| `engine.runtime` | OS/runtime/CLI/library version |
| `engine.model_sha256` | SHA-256 of the exact model/dictionary artifact |
| `engine.config_sha256` | SHA-256 of the exact runtime/config file |
| `input.dataset` | `lexical-eval-dev-v1` |
| `input.input_sha256` | frozen input hash (below) |
| `input.case_sha256` | SHA-256 of the exact UTF-8 JSONL line for this case, excluding the trailing newline |
| `raw_output` | unmodified engine output: string, object, array or null |
| `extracted.primary` | `{translation, span, score}` or null |
| `extracted.alternatives` | ordered array of the same extracted shape |
| `status` | `OK`, `ABSTAIN`, `NO_DIRECT_TRANSLATION`, `ERROR`, `INVALID` |
| `error` | `{code, message}` or null |
| `latency_ms` | non-negative per-case latency |
| `memory.peak_rss_kb` | process peak RSS in KiB |
| `memory.peak_vm_kb` | optional |
| `alignment.method` | fixed method identifier |
| `alignment.status` | `EXACT`, `PARTIAL`, `MISSING`, `NOT_APPLICABLE`, `UNSCORED` |

Frozen input SHA-256:

```text
d6af69dd9ecb7d201142583f3c2169c6e64056007969bfb31424511d7000f320
```

`input_sha256` is SHA-256 over the complete `dev-input.jsonl` file bytes.
`case_sha256` is SHA-256 over the exact UTF-8 bytes of that case's JSONL line,
without the trailing `\n`. Do not re-serialize the object, sort keys or use a
canonical-JSON form for this hash.

## Extracted values

```json
{
  "translation": "mill",
  "span": {"start_utf16": 161, "end_utf16": 167},
  "score": 0.91
}
```

`span` may be null when the engine gives a translation but no usable alignment.
`score` may be null when the engine does not expose a calibrated score. Preserve
the engine's ordering; do not reorder alternatives to match gold.

`raw_output` is the audit trail. Store the actual engine response, including
failure text, and do not replace it with a normalized answer only. If the raw
output is very large, store the exact relevant response object/string; do not
omit the error/abstention path.

## Status semantics

```text
OK                     usable answer
ABSTAIN                explicit no-answer decision
NO_DIRECT_TRANSLATION  engine/path has no direct translation
ERROR                  runtime/model/engine failure
INVALID                schema, offset or output-contract failure
```

`INVALID` is not the same as `ABSTAIN`. Do not count an error as a valid
translation or shrink the denominator in headline metrics.

## Alignment separation

`extracted.primary.span` is the translation engine's/alignment method's predicted
target span. `alignment.status` is a separate field:

- `EXACT` — exactly equals the frozen input target span;
- `PARTIAL` — overlaps but is not exact (diagnostic only);
- `MISSING` — no span;
- `NOT_APPLICABLE` — engine deliberately has no alignment;
- `UNSCORED` — scorer not yet run.

Translation correctness is evaluated from `translation` against
`translation_acceptable`; alignment correctness is evaluated from `span`
against the frozen input target span. Never let a correct translation hide a
wrong span or vice versa.

## Run-level metadata

The experiment's run manifest must record:

- experiment ID and command line;
- Git commit and tree of the runner/config;
- input SHA-256;
- model/dictionary SHA-256;
- config SHA-256;
- host/runtime versions;
- start/end timestamps;
- cold vs warm protocol;
- number of cases attempted and records emitted;
- any invalid/missing records.

Do not edit or reorder `dev-input.jsonl`. If a case cannot be processed, emit a
record with `ERROR`/`INVALID` and the reason.

## Example (illustrative values only)

```json
{
  "schema_version": "lexical-eval-prediction-v1",
  "case_id": "LEF-0002",
  "experiment_id": "DICT-XS-DESKTOP-01",
  "engine": {
    "name": "dict-xs",
    "revision": "build-or-commit",
    "runtime": "desktop-runtime",
    "model_sha256": "0000000000000000000000000000000000000000000000000000000000000000",
    "config_sha256": "1111111111111111111111111111111111111111111111111111111111111111"
  },
  "input": {
    "dataset": "lexical-eval-dev-v1",
    "input_sha256": "d6af69dd9ecb7d201142583f3c2169c6e64056007969bfb31424511d7000f320",
    "case_sha256": "2222222222222222222222222222222222222222222222222222222222222222"
  },
  "raw_output": "<actual engine output>",
  "extracted": {
    "primary": {
      "translation": "mill",
      "span": {"start_utf16": 161, "end_utf16": 167},
      "score": null
    },
    "alternatives": []
  },
  "status": "OK",
  "error": null,
  "latency_ms": 1.25,
  "memory": {"peak_rss_kb": 123456},
  "alignment": {"method": "dict-xs-direct-span-v1", "status": "UNSCORED"}
}
```

The example is not a result record. Both experiments must use their real
engine/model/config hashes and actual outputs.
