# LEXICAL-CANDIDATE-FREEZE-01 — Phase 0 report

**Status:** P1-FIX-01 COMPLETE — READY FOR FIX REVIEW; Phase 1 smoke remains blocked pending acceptance.
**Date:** 2026-11-30
**Branch:** `research/lexical-candidate-freeze-01`
**Worktree:** `lexical-candidate-freeze-01`
**Base HEAD:** `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`
**Base parent:** `70dbf630d9b7a1bfe2843a45280c898815fe3061`
**Base tree:** `d89b9b8f3b21c427233b43342f39e37ce08b0819`

No neural inference, training, quantization, model change, dictionary change,
gold/blind access, Android work or production change was performed.

## 1. Scope

Phase 0 delivers a minimal reusable runner for the frozen candidate roster:

- **Candidate A:** Bergamot Native + U-LONGEST.
- **Candidate B:** Bergamot + U-LONGEST + SimAlign ArgMax with the accepted
  eight-layer ONNX dynamic INT8 model.
- FP32 is a parity reference, not a contestant.

The runner removes the old restrictions on precomputed MT, supplied oracle
spans, preselected source spans, exactly 100 cases and known case IDs.

## 2. Input contract

The external input is JSONL with exactly three fields per record:

```json
{"case_id":"...","sentence":"...","tap":{"surface":"...","start_utf16":0,"end_utf16":0}}
```

Validation is fail-closed before any model call:

- non-empty UTF-8 JSONL with a final newline;
- object records with exactly `case_id`, `sentence`, `tap`;
- non-empty unique case IDs and non-empty sentences;
- `tap` with exactly `surface`, `start_utf16`, `end_utf16`;
- exact UTF-16 slice equality;
- valid ranges, no split surrogate pairs, no combining-mark edge violations;
- arbitrary record count and arbitrary IDs, with no fixed denominator.

Malformed lines, duplicate IDs and invalid UTF-16 ranges raise `InputError`.

## 3. Orchestration

`candidate_runner.py` performs one deterministic pass:

1. load and validate input; record file/line hashes;
2. load the freeze spec and verify every asset hash before any model call;
3. select one source span per case with the accepted frozen U inventory and
   U-LONGEST policy (`TAP_ONLY` / `EXPRESSION_SELECTED` / `AMBIGUOUS`,
   candidate status and count preserved);
4. verify the selected span contains the tap;
5. generate exactly one Bergamot translation per case;
6. run Candidate A native extraction and Candidate B INT8 SimAlign ArgMax
   extraction against that one translation and the one selected span;
7. validate both candidate results, target UTF-16 slices, primary strings,
   ABSTAIN reasons and ERROR records;
8. write predictions, raw evidence and a run manifest.

The shared MT is created once and passed to both candidates. Every candidate
record carries the MT hash; a candidate evidence hash that differs from the
case MT is converted to `SHARED_MT_MISMATCH` (case `ERROR`).

### Result statuses

- `OK`: both candidates returned valid target spans;
- `ABSTAIN`: at least one candidate abstained and neither errored;
- `ERROR`: selection, translation, extraction or result validation failed.

Every case record always contains both candidate entries. `ERROR` records
preserve `code` and `message`; ABSTAIN records preserve a non-empty reason.

## 4. Freeze manifest and bundle inventory

The local freeze spec contains explicit paths. The public hash-only manifest is
`manifests/freeze-identities.json` (SHA-256
`05e0d3523ce15db7a307c7c9206af92dfe8d626dcb3ea5e02c4667389567a05e`).
Preflight verified 13 assets and a bundle of **567,113,573 bytes**.

| Role | Bytes | SHA-256 |
|---|---:|---|
| `bergamot_model` | 31,561,787 | `4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033` |
| `bergamot_vocab` | 816,054 | `5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad` |
| `bergamot_shortlist` | 4,636,248 | `e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa` |
| `bergamot_config` | 492 | `c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f` |
| `bergamot_probe` | 9,568,944 | `f8f9cf716f93cca43ca3552b05065713319114022fa2d306f0eba5fb1f60b2b6` |
| `u_inventory` | 91,212,903 | `89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae` |
| `simalign_onnx` | 426,358,088 | `41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c` |
| `simalign_tokenizer` | 1,961,828 | `f4a4d5bf7301717e261fafbe26e1eb967f6ba4cb3ae0ab7a29f4642ec229f386` |
| `simalign_tokenizer_config` | 49 | `0f6d13e6f4da6f9e24f22ada6bc3be571123d858d7c0c05a8a7cd55a9c23c2e8` |
| `simalign_vocab` | 995,526 | `fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c` |
| `simalign_config` | 806 | `7b14bb66c07f3687ef74047470a52c5e7460f568b8bc3cf044b9a682c6e69e85` |
| `bergamot_requirements` | 133 | `d369a31d6612734edb4fd87c8ad12610429e2086cf43305a6d3a1c47848dae2b` |
| `simalign_requirements` | 715 | `807df9e32e9d88d45d76e5823b794c908acb2021135dad0e2a7d0c02a95d0c72` |

Public code identities in the freeze manifest:

| File | SHA-256 |
|---|---|
| `candidate_contracts.py` | `0efc26217995dd3c9f3d7d17cf2030a4171f00d1ed8997786ea81f5538e7f46e` |
| `candidate_cli.py` | `0bd4ace971bbf0c1f8435df5f0849077f650fa532cae8d64d579444da90ff46d` |
| `candidate_runner.py` | `8c07087d8d3fbdaed49db7c9870a524b5ac0960edd98ff33ee96839e321cb765` |
| `adapters.py` | `a999e7a97345be8ec05b64f746d8f5003f48a3700efeb276f8b288f07e173bb1` |
| `model_guards.py` | `18e5af03799cdceb78faca21db1138ce49abdef26ef841d17181472b8a61d0d7` |
| `compact_aligner.py` | `5d4661784e39f62d0b72db16b44b07d1663e7d55e36f8d1c96f1eb430ca5b972` |
| `compact_common.py` | `0a3e4c3b7ce73f5fd8d2d1b779dc7bb0763d97a7a541b3f11a8d190e8d9df229` |
| `run_bergamot.py` | `15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1` |
| `mwe_core.py` | `aea27ce7a3e492edda2b3e5acc17a45ae9135f9440c8aed2a391f2e13c4fe002` |
| `simalign_core.py` | `cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080` |

The preflight environment was Python 3.11.14, NumPy 1.26.4, PyTorch 2.2.2,
transformers 4.44.2, ONNX 1.16.2, ONNX Runtime 1.19.2, regex 2024.9.11.
The dependency locks are part of the verified bundle.

## 5. Synthetic tests and preflight

Tests (no neural imports, no model calls):

```bash
"$ANALYSIS_PYTHON" -m unittest test_candidate_runner.py -v
```

Result: **32/32 PASS** in the accepted analysis environment (`aligner-compact-01/.venv-onnx`). Coverage:

- arbitrary counts and arbitrary case IDs;
- UTF-16 offsets, combining marks and surrogate boundaries;
- duplicate and malformed JSONL;
- missing and mismatched assets, missing/unknown asset roles;
- tap containment failure;
- complete A/B result records;
- OK, ABSTAIN and ERROR paths;
- shared MT identity and shared-MT mismatch;
- preflight without any backend.

Preflight command and result:

```bash
python3 candidate_cli.py preflight \
  --input local-artifacts/synthetic-input.jsonl \
  --freeze-spec local-artifacts/freeze-spec.json \
  --out local-artifacts/p1fix/preflight
```

Exit code 0; 4 synthetic cases; input SHA-256
`0c7b689bedaf0aed74ed9db200d825405aea3eda0b3c42979bca31fa6faf5787`;
freeze bundle 567,113,573 bytes; local freeze spec SHA-256
`8e2f55ede876fd74b1d2580dd5ce5ff13501ffebe27e6ef3a17d4d20014d2266`;
local freeze manifest SHA-256
`df9fb5669e49863942963465db3c4f2b5b19047fa160260184a1886cd6138cde`.

No `run` command was executed. No Bergamot, SimAlign, ONNX, mBERT, U-inventory
selection or model loading occurred.

## 6. Reproducible commands

```bash
cd experiments/06-integration/LEXICAL-EVAL/lexical-candidate-freeze-01
"$ANALYSIS_PYTHON" -m unittest test_candidate_runner.py -v
python3 candidate_cli.py preflight --input /external/input.jsonl \
  --freeze-spec /external/freeze-spec.json --out /external/preflight
```

Phase 1 only (not executed here):

```bash
python3 candidate_cli.py run --input /external/input.jsonl \
  --freeze-spec /external/freeze-spec.json --out /external/run
```

## 7. R1 corrections

- **F01:** trusted, reviewed hashes now live only in
  `manifests/freeze-identities.json`; the local v2 freeze spec contains paths
  only. A changed asset plus changed local hash/bytes is rejected before any
  backend factory is called.
- **F02:** accepted source files, external SimAlign upstream modules, and code
  origins are verified against the trusted code map; runtime locks are checked
  for exact installed versions; tokenizer files must share one directory,
  match trusted hashes and contain no unverified tokenizer-affecting extras.
- **F03:** compact-aligner guards cover non-empty BPE, 512-token length, no
  silent truncation, lexical overlap, input/mask dimensions and BPE-to-input
  correspondence. Actual inputs, masks, BPE mappings and raw pairs are retained
  in candidate evidence.
- **F04:** boolean offsets are rejected; a boundary after a completed combining
  sequence is accepted; empty/bool/out-of-range target spans become per-candidate
  errors without aborting the case; selection statuses and tap containment are
  checked; control/reserved case IDs are rejected; output paths cannot overlap
  input/assets; Bergamot config rendering is verified to change only authorized
  asset path lines.

No MWE selection, inventory data, model weights/config or alignment/extraction
algorithm was changed. All original tests still pass, and the new negative
tests reproduce each corrected failure.

## 8. R2 corrections

- **R2-01:** shared result/exception types now live in `candidate_contracts.py`;
  the documented `candidate_cli.py` imports the library module and passes a
  subprocess synthetic-adapter smoke test producing valid CandidateResult
  records, not `INVALID_CANDIDATE_RESULT`.
- **R2-02:** `validate_selection` accepts `EXPRESSION_SELECTED` with either
  `UNIQUE` or `MULTIPLE` candidate status, because `select_longest` can select
  one unique longest span while multiple shorter spans exist. Tests call the
  accepted `mwe_core.select_longest` directly for all four states.
- **R2-03:** restored `compact_aligner.load_tokenizer` and its casing guard;
  verified the actual model config path/hash and origins of all frozen imports,
  including `simalign.utils`.
- **R2-04:** a verified ONNX embedding loader validates token IDs, attention
  masks, token types, BPE correspondence and no-truncation before
  `session.run`; the synthetic session spy proves the session is not called on
  a contract violation.
- **R2-05:** output must be a new directory and cannot overlap input, freeze
  spec, identities or assets. Existing output with a symlink to an asset is
  rejected before writing; asset bytes remain unchanged.
- **R2-06:** public identities no longer contain `freeze_spec_sha256`; the
  local freeze manifest still records the actual local spec hash.

All original tests remain, 32/32 pass in the target analysis environment, and
the new negative tests reproduce the reported R2 defects. No inference or
model loading was performed.

## 9. P1-FIX-01

The accepted sibling worktree
`worktrees/simalign-desktop-01/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/simalign_core.py`
is now the single normative `simalign_core.py` origin. `adapters.CODE_PATHS`
and `candidate_runner.enrich_freeze_manifest` use that same path. The strict
origin guard still accepts only that path and rejects an arbitrary copy with
the same SHA-256. The accepted file hash remains
`cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080`.
No model was loaded and no inference was run. The regression test exercises
normative origin, same-hash arbitrary origin and changed-hash rejection.

Local preflight manifest:
`df9fb5669e49863942963465db3c4f2b5b19047fa160260184a1886cd6138cde`.
Public identities:
`05e0d3523ce15db7a307c7c9206af92dfe8d626dcb3ea5e02c4667389567a05e`.
All 13 frozen assets remain unchanged. Phase 1 limited smoke must wait for
independent fix acceptance.

## 10. Known limitations

- Phase 0 did not execute the neural path; Candidate A/B adapters are wired but
  end-to-end parity is deferred to the coordinator's Phase 1 GO.
- The local freeze manifest contains absolute asset paths and is local-only.
  The public manifest is hash-only; the example spec uses placeholders.
- The runner treats assets as read-only (opens them for reading only) but does
  not change filesystem permissions.
- The runner derives a Bergamot config with explicit asset paths from the
  accepted config; only the authorized model/vocab/shortlist path lines may
  change. The accepted config hash and the derived config hash are recorded.
- INT8 SimAlign is the accepted candidate model; no FP32 runtime comparison is
  part of this runner.
- No blind inputs, gold, scoring thresholds or evaluator isolation are
  included. Those are technical-lead/reviewer decisions.
- The synthetic fixture and preflight outputs are local-only and not committed.

## 11. Publication scan

Public: orchestration code, synthetic tests, README/REPORT, hash-only freeze
identities and placeholder freeze spec. Local-only: real asset paths, U
inventory, model weights, synthetic sentence fixture, preflight manifests and
logs. No model weights, dictionary inventory, sentence-bearing dataset,
reviewer artifacts, APK or production data are in Git.
