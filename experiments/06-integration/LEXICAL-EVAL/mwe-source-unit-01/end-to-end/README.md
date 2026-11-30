# MWE-SOURCE-UNIT-02 — end-to-end source expansion

**Status:** READY-FOR-HTML-PROBES (operational gate; no new Bergamot probe run)

- Base: `ab735b64196c907b072e165094a797dcd2b6a637` / tree
  `c841a73b2e180d918988f38534c426bd764fb875`
- Branch/worktree: `research/mwe-source-unit-01` / `mwe-source-unit-01`
- Frozen A2 input: `50b2cacd…`; tap-only projection `8652dc30…`
- MWE archive: `c20f5be…`; B predictions archive: `686ea1d…`
- Frozen MT: `59793044…`
- U-UNIQUE predictions: `29151e33…`
- U-LONGEST predictions: `1aadd14c…`

## What is frozen

`source-policy-manifest.jsonl` (local-only) maps 100 cases × 3 policies:

- baseline: original tap;
- `u_unique`: exact accepted U-UNIQUE `selected_span`;
- `u_longest`: exact accepted U-LONGEST `selected_span`.

Verified expanded cases: U-UNIQUE 21, U-LONGEST 23; unique changed
case/span combinations: 23.

## Completed without new inference

- Baseline parity: **400/400** identical primary translations, target spans,
  statuses and abstention reasons against GENERALIZATION-01-B.
- Native: 300 records, reusing frozen raw probe matrices for changed spans.
- SimAlign ArgMax/IterMax: 600 records, reusing frozen alignment pairs; no
  mBERT inference.
- HTML unchanged spans: **256** reused records.
- HTML changed spans: **23 unique probe requests**, covering 44 policy-case
  assignments; **not executed**. Preflight validates every request against the
  frozen policy manifest (case/policy/selected span/tap/UTF-8 bytes/sentence and
  MT hashes), not only the count; request file SHA-256 is `46253e013f429596ca55e404dd5e9ddd2d60403a73c352d2d45daa9fe500513b`.
- Preflight also verifies the Bergamot vocabulary and shortlist hashes against
  original reference evidence.
- Evidence origins: 1,024 `REUSED_UNCHANGED_RESULT`, 132
  `REEXTRACTED_FROM_FROZEN_ALIGNMENT`; no `NEW_HTML_PROJECTION` yet.

## Pending

New HTML projections for the 23 changed source spans require exact pinned
Bergamot probes. No probe was run. After coordinator GO and IKHOU resource
release, run:

```bash
.venv/bin/python run_html_probes.py
```

Then finalize 12 prediction files / 1,200 records and repeat/validate. The HTML
probe wrapper verifies model/config/probe hashes and requires byte-identical
plain MT before accepting projections.

## Public/local

Public: tooling, synthetic tests, documentation, aggregate counts, hashes and
reference identity. Local-only: sentence-bearing input, source policy spans,
raw evidence, candidate/prediction files and probe requests.
