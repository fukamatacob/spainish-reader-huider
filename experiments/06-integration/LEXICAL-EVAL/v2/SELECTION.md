# Selection record — lexical-eval-dev-v2

v2 preserves the 120 source occurrences selected for v1. It changes their
representation, not the underlying text selection.

## 1. Source pool

Pedro Antonio de Alarcón, *El sombrero de tres picos* (1874), Spanish Wikisource;
public-domain work, transcription attributed under CC BY-SA 4.0. Exact pages,
revision IDs and extracted-body hashes are in [`provenance.json`](provenance.json).

The v1 source pool and sentence rule are documented in
[`../v1/SELECTION.md`](../v1/SELECTION.md). v2 keeps the same 97 unique
sentences and 431 eligible-sentence pool.

## 2. v2 counts

| Dimension | Count |
|---|---:|
| Cases | 120 |
| Single-word | 109 |
| MWE | 11 |
| `tap_only` | 115 |
| `given_span` | 5 |
| `tap_only` single-word | 109 |
| `tap_only` MWE | 6 |
| `given_span` MWE | 5 |

The single-word/MWE total changed from v1 because `LEF-0114` was reclassified
from single-word `mundo` to MWE `Todo el mundo`.

## 3. MWE mode assignment

Tap-only cases test discovery from a clicked component:

```text
LEF-0004  delante de   tap delante
LEF-0008  cerca de     tap cerca
LEF-0016  En cambio    tap cambio
LEF-0032  por eso      tap eso
LEF-0049  por ejemplo  tap ejemplo
LEF-0114  Todo el mundo tap mundo
```

Given-span cases supply the expression boundary and test translation with an
oracle span:

```text
LEF-0005  por supuesto  tap supuesto
LEF-0011  Sin embargo   tap embargo
LEF-0015  en fin        tap fin
LEF-0079  sin duda      tap duda
LEF-0118  De repente    tap repente
```

The assignment separates opaque/fixed discourse markers (oracle-span translation
subset) from transparent/compositional expressions where discovery is a
meaningful part of the tap UX. The assignment is an experiment design choice,
not a linguistic claim that one set is objectively harder.

## 4. What is model-visible

- `tap_only`: sentence and tap span only.
- `given_span`: sentence, tap span and given expression span.
- Gold MWE span, evaluation target, categories, checks and translations are not
  model-visible.

## 5. Limitations

- One literary source; not representative of modern Spanish.
- 97 unique sentences; repeated contexts are disclosed.
- 109 single-word cases, mostly nouns; no balanced POS/sense sample.
- 11 MWE cases are a development probe, not a benchmark of MWE detection.
- The gold draft is `UNREVIEWED` and is not a blind holdout.
