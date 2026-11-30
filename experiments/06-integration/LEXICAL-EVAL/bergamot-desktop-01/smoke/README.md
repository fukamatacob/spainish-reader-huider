# Technical smoke — Bergamot desktop experiment

Five cases run before the full 120-case pass, using the same frozen input:

```text
LEF-0001  mujer          tap_only single-word
LEF-0004  delante de     tap_only MWE
LEF-0005  por supuesto   given_span MWE
LEF-0011  Sin embargo    given_span MWE
LEF-0114  Todo el mundo  tap_only MWE
```

Result: 5/5 emitted, 5 OK for both methods, 0 ABSTAIN/ERROR/INVALID.
The first smoke caught an adapter offset bug (source text was sliced instead of
the translation); it was fixed before this final smoke. No model, prompt,
matrix or HTML behaviour changed. The full run followed immediately.
