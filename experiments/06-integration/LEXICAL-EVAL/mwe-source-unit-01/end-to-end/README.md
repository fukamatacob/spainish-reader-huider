# MWE-SOURCE-UNIT-02 — end-to-end source expansion

**Status:** COMPLETE — local handoff ready; no merge or acceptance implied.

- Base: `ab735b64196c907b072e165094a797dcd2b6a637` / tree
  `c841a73b2e180d918988f38534c426bd764fb875`
- Branch/worktree: `research/mwe-source-unit-01` / `mwe-source-unit-01`
- Frozen A2 input: `50b2cacd…`; tap-only projection `8652dc30…`
- MWE archive: `c20f5be6…`; B predictions archive: `686ea1d7…`
- Frozen MT: `59793044…`
- U-UNIQUE predictions: `29151e33…`
- U-LONGEST predictions: `1aadd14c…`
- Policy manifest (local-only): `b1618374…`

## Result

12 prediction files × 100 records = **1,200 records**:

- methods: Native, HTML, SimAlign ArgMax, SimAlign IterMax;
- policies: baseline tap-only, U-UNIQUE, U-LONGEST;
- baseline parity against GENERALIZATION-01-B: **400/400** exact matches on
  status, primary translation, target span and abstention reason;
- evidence origins: 1,024 `REUSED_UNCHANGED_RESULT`, 132
  `REEXTRACTED_FROM_FROZEN_ALIGNMENT`, 44 `NEW_HTML_PROJECTION`;
- 23 authorized changed-span HTML probes, all with byte-identical plain MT;
  the same 23 requests were run a second time for repeat comparison
  (23 unique requests, 46 probe executions total);
- repeat comparison: **semantic IDENTICAL** for all 12 outputs and both HTML
  probe files, excluding timing/memory fields;
- final validation: **PASS**, 0 errors.

See [REPORT.md](REPORT.md) and [validation-report.json](validation-report.json).
Raw sentence-bearing predictions and probes remain local-only under
`local-artifacts/` and the review ZIP in `handoff/`.

## Tooling

- `baseline_parity.py` — reproduce the 400 B baseline results from raw evidence.
- `freeze_policies.py` — freeze 100 × 3 source policies.
- `build_e2e.py` — reuse unchanged results, re-extract changed Native/SimAlign,
  prepare HTML requests.
- `run_html_probes.py` — authorized exact HTML projections (23 requests/run).
- `finalize_e2e.py` — assemble the 12 final files.
- `compare_e2e.py` — repeat comparison excluding timing fields.
- `validate_e2e.py` — independent 1,200-record validation.
- `verify_html_mt.py` — per-probe plain-MT identity evidence.

## Public/local

Public: tooling, synthetic tests, documentation, aggregate counts, hashes and
reference identity. Local-only: sentence-bearing input, source policy spans,
raw evidence, predictions and probe outputs.
