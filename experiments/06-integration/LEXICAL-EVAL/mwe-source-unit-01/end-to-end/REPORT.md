# MWE-SOURCE-UNIT-02 — final report

**Status:** COMPLETE / PASS (local handoff)
**Task:** compare tap-only baseline vs accepted U-UNIQUE/U-LONGEST source-span
policies across Bergamot Native, Bergamot HTML and SimAlign ArgMax/IterMax.
**Date:** 2026-11-30
**Branch:** `research/mwe-source-unit-01`
**Worktree:** `mwe-source-unit-01`
**Base:** `ab735b64196c907b072e165094a797dcd2b6a637` (tree
`c841a73b2e180d918988f38534c426bd764fb875`)

No merge, acceptance or quality claim is implied by this report.

## 1. Frozen inputs

| Input | SHA-256 |
| --- | --- |
| A2 generalization input | `50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e` |
| Tap-only projection (100) | `8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d` |
| MWE-SOURCE-UNIT-01 archive | `c20f5be6c51c6144660d7f879f407c741ec3f4c0e6637c556c04f396fa1e2366` |
| GENERALIZATION-01-B predictions archive | `686ea1d727c865993dcb9a785c59b209d460e9c895e0b82ce080f0ebb3e8e2e8` |
| B `dataset/mt-only.jsonl` | `597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b` |
| U-UNIQUE predictions | `29151e335cb7643d47878e16440d9e410906f7625f3bf64df9ccbf667db63c97` |
| U-LONGEST predictions | `1aadd14c569abdf674319e586c4534da470f281388bdd7b669766645e6b37b82` |
| Source policy manifest (local-only) | `b1618374db9b2633732b92205ddd5a620064c0630885b7e5f74ad2be796db113` |

Pre-GO identity was independently rechecked before probing: Bergamot vocab
`5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad`,
shortlist `e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa`,
probe binary `f8f9cf716f93cca43ca3552b05065713319114022fa2d306f0eba5fb1f60b2b6`,
config `c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f`.

## 2. Source policies

`source-policy-manifest.jsonl` (local-only) maps 100 cases × 3 policies:
baseline tap, exact U-UNIQUE `selected_span`, exact U-LONGEST `selected_span`.
No candidate generation, selector changes or new span choices were made.

- expanded U-UNIQUE cases: **21**;
- expanded U-LONGEST cases: **23**;
- unique changed case/span combinations: **23**;
- every selected span contains the tap and passes UTF-16 slice validation.

## 3. Inference actually performed

Only the authorized HTML projections were run, sequentially:

```bash
run_html_probes.py --out-dir local-artifacts/e2e/html-probes-run1  # 23 requests, exit 0
run_html_probes.py --out-dir local-artifacts/e2e/html-probes-run2  # repeat, 23 requests, exit 0
```

Both runs used the same 23 frozen requests, pinned probe and config: 23 unique
requests, 46 probe executions total (2 × 23), run sequentially. No mBERT, new
model, dictionary extraction, R05 or other inference workload was run.
Native and SimAlign changed-span results were re-extracted only from frozen raw
probe/alignment matrices.

Plain MT identity for the new probes: **23/23 byte-identical** to the frozen
B per-case MT hashes (`html-mt-identity.json`, local-only), in both runs.

## 4. Final outputs

12 files × 100 records = **1,200 records**. Every record carries
`schema_version=mwe-e2e-prediction-v1`, task, case/method/policy, tap, selected
source span/status, source token indices, sentence and MT hashes, target span,
translation, status, abstention reason, origin and evidence hashes.

| File | SHA-256 |
| --- | --- |
| `predictions-native-baseline.jsonl` | `420d34d7acfebcd986da19e407b02ee192a9ba41f4bb4f66cd3c675307282626` |
| `predictions-native-u_unique.jsonl` | `60d5b5015132d93867ac78ca75d908aba2cd531dc1942d899076cf1a0cd66214` |
| `predictions-native-u_longest.jsonl` | `1d9ed661c4b70c85d47dac19117aa8a959100df11635c762df2534e138277a36` |
| `predictions-html-baseline.jsonl` | `1c7b2f9d6961d74ee5a68b7d4087b8edafc3ddf06e65ef7c82cb9802bd8f37e5` |
| `predictions-html-u_unique.jsonl` | `3b333d8f595142a44631b9a639f2843b6f0606622577fb7adac5815647f6ab62` |
| `predictions-html-u_longest.jsonl` | `a5a8016eedb6ef8af137cdd003642a277dd91b1cbbb8686e9c573114810c2f3e` |
| `predictions-argmax-baseline.jsonl` | `b282b517393c55ed17a33d6202e5a9c2f315e0d1d06e72bd62e99baf9395b451` |
| `predictions-argmax-u_unique.jsonl` | `b6c7e71b8c5bc91eeed08a7ce4cd80772c42fb1d5f6a6bf319a639ffd15ebc6b` |
| `predictions-argmax-u_longest.jsonl` | `9546c09960408aef2a49d11867ad522398a7273134b9ce14249bb276e7ab11c3` |
| `predictions-itermax-baseline.jsonl` | `542578d5d3d8bf4e0022d164a8c7b88053cbeb8bfe8b840036e81b32f2c90b0e` |
| `predictions-itermax-u_unique.jsonl` | `d77d7e309cf3b24201a2e8a51b91b1a43c327267b600fc00b54fac4507037adb` |
| `predictions-itermax-u_longest.jsonl` | `3ebc2936808cc005ccf82da050744f896e6e5567a0a82662631f28cf037bad6b` |

Evidence origins:

| Origin | Records |
| --- | ---: |
| `REUSED_UNCHANGED_RESULT` | 1,024 |
| `REEXTRACTED_FROM_FROZEN_ALIGNMENT` | 132 |
| `NEW_HTML_PROJECTION` | 44 |

## 5. OK / ABSTAIN counts

| Method | Policy | OK | ABSTAIN |
| --- | --- | ---: | ---: |
| Native | baseline | 84 | 16 |
| Native | U-UNIQUE | 93 | 7 |
| Native | U-LONGEST | 93 | 7 |
| HTML | baseline | 83 | 17 |
| HTML | U-UNIQUE | 92 | 8 |
| HTML | U-LONGEST | 92 | 8 |
| ArgMax | baseline | 80 | 20 |
| ArgMax | U-UNIQUE | 89 | 11 |
| ArgMax | U-LONGEST | 90 | 10 |
| IterMax | baseline | 89 | 11 |
| IterMax | U-UNIQUE | 93 | 7 |
| IterMax | U-LONGEST | 94 | 6 |

## 6. Validation

`validate_e2e.py` independently checked all 1,200 records against the frozen
archives, U predictions, policy manifest, B predictions, raw probe/alignment
matrices and the 23 probe results:

- 12 files × 100 records, exact case order and method/policy labels;
- selected spans exactly equal the frozen policy manifest; tap containment;
- source/native token indices recomputed;
- MT text/hash equals frozen B MT for every record;
- target span valid UTF-16 slice of MT; primary equals target surface;
- OK/ABSTAIN invariants and non-empty abstention reasons;
- changed Native/SimAlign results recomputed from frozen evidence and matched;
- changed HTML results matched the corresponding probe result and evidence hash;
- evidence-origin rules and archive/input/policy hashes;
- baseline parity against B: **400/400**.

Result: `validation-report.json` — **PASS**, 0 errors.

## 7. Repeat comparison

`compare_e2e.py` compared the two independent probe runs and their finalized
sets after excluding timing/memory/probe-latency fields:

- 12/12 prediction files semantically identical, including raw file hashes in
  the semantic comparison;
- `html-probe-results.jsonl` and `raw-probe.jsonl` semantically identical;
- status: `IDENTICAL`, 0 differences;
- raw probe wall times differed (1,099 ms vs 967 ms) as expected; no semantic
  difference.

## 8. What this does not establish

- No semantic correctness or quality judgment: no English references, reviewer
  metadata, scores or IKHOU data were read.
- Only the 100 tap-only development cases; no independent holdout.
- No physical-phone/D-test, product-latency, or memory acceptance.
- HTML projections are span-addressed Bergamot probes for changed source spans;
  unchanged HTML results are reused from B.
- Counts and hashes describe this frozen development evidence only.

## 9. Reproduction

```bash
cd experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/end-to-end
../.venv/bin/python baseline_parity.py      # 400/400
../.venv/bin/python freeze_policies.py      # 21/23 expanded, 23 changed
../.venv/bin/python build_e2e.py            # reuse/re-extract, 23 HTML requests
../.venv/bin/python run_html_probes.py --out-dir local-artifacts/e2e/html-probes-run1
../.venv/bin/python finalize_e2e.py --html-probes local-artifacts/e2e/html-probes-run1 \
  --out-dir local-artifacts/e2e/final-run1
../.venv/bin/python compare_e2e.py --run1 ... --run2 ... --html-probes1 ... --html-probes2 ...
../.venv/bin/python validate_e2e.py         # PASS, 1,200 records
../.venv/bin/python verify_html_mt.py       # 23/23 byte-identical
```

Exit codes: baseline parity 0, policy freeze 0, build 0, both probe runs 0,
finalization 0, comparison 0, validation 0, MT identity 0. Unit tests:
`test_e2e` 3/3 PASS; `test_mwe_source` 15/15 PASS.

## 10. Publication boundary

Public in Git: tooling, synthetic tests, documentation, aggregate counts,
hashes and reference identity. Local-only: input projection, policy manifest,
sentence-bearing predictions, raw probes/alignments and review ZIP. No secrets,
models, external dictionaries or user data are included.
