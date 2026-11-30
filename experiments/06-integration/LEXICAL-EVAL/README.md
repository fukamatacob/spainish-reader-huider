# LEXICAL-EVAL — development input versions

Current development input: [`v2/`](v2/) — `lexical-eval-dev-v2`.

| Version | Status | Location |
|---|---|---|
| v1 | **HISTORICAL — CHANGES REQUESTED** | [`v1/`](v1/) |
| v2 | **READY FOR INDEPENDENT LEXICAL EVAL R1 REVIEW** | [`v2/`](v2/) |

v1 is preserved unchanged for audit. v2 keeps the same 120 source occurrences
but separates `tap_only` from `given_span`, moves MWE spans to gold, separates
source/discovered/target alignment, and adds explicit experiment IDs and
validation tests.

Current counts:

```text
cases                 120
single-word           109
MWE                    11
tap_only              115
given_span              5
tap_only single-word  109
tap_only MWE            6
given_span MWE          5
```

No dict-xs, Bergamot, dictionary baseline or other model was run. No Android,
Language Core, User DB or WSD code was changed. Gold is `UNREVIEWED` and this is
not a blind holdout.

Start with [`v2/README.md`](v2/README.md). The accepted plan is
[`docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md`](../../../docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md).
