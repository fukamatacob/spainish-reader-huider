# ALIGNER-COMPACT-01 — final report

**Status:** COMPLETE — READY FOR INDEPENDENT COMPACT ALIGNER REVIEW
**Task:** determine whether the frozen mBERT-based SimAlign aligner can be
truncated to layer 8 and converted to ONNX FP32/INT8 without unacceptable
functional change.
**Date:** 2026-11-30
**Branch:** `research/aligner-compact-01`
**Worktree:** `aligner-compact-01`
**Base:** `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb` (tree
`ad593dfd667b889d3d2865e68303533700a4cc2a`)

No training, fine-tuning, new model, new dataset, new MT, new MWE detector,
candidate-selection change, linguistic scoring, Android integration, APK or
production code change was performed. No gold, reviewer artifact or linguistic
error list was read.

## 1. Frozen inputs

The task names an `MWE02-R2` archive with SHA-256
`96187d424a55b732b4e72ab4b3841e4ab4ca49228e1abbdb1ee563231d158782`.
That archive is **not present** in this checkout: a project-wide search found no
file with that hash. The accepted underlying files named by the task are
present and were verified individually:

| Input | SHA-256 |
| --- | --- |
| Source policy manifest (300 rows) | `b1618374db9b2633732b92205ddd5a620064c0630885b7e5f74ad2be796db113` |
| Tap-only projection (100) | `8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d` |
| U-LONGEST predictions (100) | `1aadd14c569abdf674319e586c4534da470f281388bdd7b669766645e6b37b82` |
| B `mt-only.jsonl` | `597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b` |
| GENERALIZATION-01-B archive | `686ea1d727c865993dcb9a785c59b209d460e9c895e0b82ce080f0ebb3e8e2e8` |
| Constructed 100-case input bundle | `f95b602f15870436ac5995044963b34117129acc51ba5d65638dc6d5ba7b891b` |

The input bundle contains exactly 100 unique case IDs, the original tap and the
accepted U-LONGEST selected span for each. Every U-LONGEST span contains the tap
and is an exact UTF-16 slice. MT text and per-case hashes are unchanged. No
matching, candidate generation or span selection was rerun.

**Provenance caveat:** the individual accepted files match their stated hashes,
but the named archive container itself could not be verified because it was not
available. This does not change the bytes used for inference, but the reviewer
should either accept the underlying-file identity or provide the archive for a
container-hash check.

## 2. Reference identity

| Field | Value |
| --- | --- |
| SimAlign reference worktree HEAD | `993103065936721fb641ab5bf52dd601677c9b40` |
| Upstream | `https://github.com/cisnlp/simalign` |
| Upstream commit / tree | `ca1932a3655e54880f6f92b73c59100c171c31da` / `5f99f17bc68db5d525e960644f6457c21e00f14b` |
| mBERT revision | `3f076fdb1ab68d5b2880cb87a0886f315b8146f8` |
| Weights | `876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc`; 714,290,682 bytes |
| Config | `4d10c2021c6b5fbe8b70698abc6ccc6691dc28d1bae9732f7fa1087782feba7e` |
| Tokenizer | `f4a4d5bf7301717e261fafbe26e1eb967f6ba4cb3ae0ab7a29f4642ec229f386` |
| Vocabulary | `fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c` |
| Adapter / core | `a10e8423…` / `cae79b31…` |
| Protocol / model evidence | `dc13a6af…` / `368428a9…` |
| Reference requirements | `6909eebf…` |

The SimAlign worktree and upstream source are clean apart from generated
`__pycache__` files. `manifests/reference-identity.json` records the actual Git
HEAD/tree and file hashes.

## 3. Phase A — exact layer truncation

Transformers 4.44.2 `BertEncoder.forward` appends the embedding output before
the first layer and the output after every layer. Therefore:

- `hidden_states[0]` = embedding output;
- `hidden_states[i]` = output after encoder layer `i-1`;
- `hidden_states[8]` = output after encoder layer 7.

The derived model retains embeddings and encoder layers `0..7`; layers `8..11`
and the unused pooler are removed. No retained weight was changed: 133 tensors
were compared with `torch.equal` before and after save/reload, all exact.

| Item | Value |
| --- | ---: |
| Retained encoder layers | 8 |
| Removed encoder layers | 8, 9, 10, 11 |
| Retained parameters | 148,911,360 |
| Removed parameters | 28,351,488 |
| Truncated weights file | 595,660,392 bytes |
| Truncated complete bundle | 598,618,601 bytes |
| Truncated weights SHA-256 | `2f6fba92f1fc9b98fa2ebb69f3c40a241fce0d56e4d25d8f6c26f12060113b05` |
| Truncated manifest SHA-256 | `796144753171c839be382349a9319ee12c9f961eee97db0fed0b7bb5c8bd6de9` |

Parity used the same tokenization, word-to-subword mapping, padding mask,
cosine similarity, distortion 0.0, ArgMax (`inter`), IterMax and extraction
code as the accepted reference. Both `tap` and `u_longest` policies were
processed for every case.

| Check | Result |
| --- | ---: |
| Cases processed | 100/100 |
| Model-input identity full vs truncated | 100/100 |
| ArgMax + IterMax pair parity full vs truncated | 200/200 |
| Pair parity vs accepted reference | 200/200 |
| Extraction parity full vs truncated | 400/400 |
| Extraction parity vs accepted reference | 400/400 |
| Silent tokenizer truncation | 0 |
| Tensor-exact cases | 100/100 |
| Max absolute tensor difference | 0.0 |

Status: **PASS**. Full evidence: `phase-a-parity.json`,
`local-artifacts/phase-a-tensor-differences.jsonl`.

## 4. Phase B — ONNX FP32

A separate environment was created at `.venv-onnx` with Python 3.11.14,
PyTorch 2.2.2, transformers 4.44.2, onnx 1.16.2, onnxruntime 1.19.2, NumPy
1.26.4, regex 2024.9.11, SciPy 1.13.1 and scikit-learn 1.5.2. The reference
environment was not modified. Full pins are in `requirements-onnx.lock`.

- Export: ONNX opset 17, dynamic batch and sequence axes, CPU execution.
- Inputs: `input_ids`, `attention_mask`, `token_type_ids`.
- Output: `hidden_state_8` with shape `[batch, sequence, 768]`.
- `onnx.checker`: **PASS**.
- Graph: 850 nodes, 133 FP32 initializers, 595,820,435-byte model.
- ONNX SHA-256:
  `21dac1f68fb5792c6767c9dbefe0a8443680b53451c61fa5e5b1c2241a3453f7`.

| Check | Result |
| --- | ---: |
| Cases | 100/100 |
| Pair parity ONNX vs truncated PyTorch | 200/200 |
| Pair parity vs accepted reference | 200/200 |
| Extraction parity ONNX vs truncated | 400/400 |
| Extraction parity vs accepted reference | 400/400 |
| Max absolute tensor difference | `1.52587890625e-05` |
| Tensor-exact cases | 0/100 |

The FP32 numerical difference is reported separately and did not change any
alignment pair or extraction. Status: **PASS**. Evidence:
`phase-b-parity.json`, `manifests/onnx-fp32.json`.

## 5. Phase C — one dynamic INT8 candidate

Exactly one candidate was created from the FP32 ONNX model:

- `onnxruntime.quantization.quantize_dynamic`;
- weight type `QInt8`;
- per-channel quantization;
- only constant-weight `MatMul` operations;
- no calibration dataset;
- no layer exclusions;
- no alternative configuration tried.

| Item | Value |
| --- | --- |
| INT8 model | 426,358,088 bytes |
| INT8 SHA-256 | `41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c` |
| Percent of ONNX FP32 | 71.699% |
| Reduction vs ONNX FP32 | 28.301% |
| Percent of full mBERT bundle | 59.855% |
| Fourfold compression claimed | **No** |

Operator inventory: 48 `MatMulInteger`, 32 `DynamicQuantizeLinear`; 16
activation-by-activation `MatMul` operations remain FP32. Initializers:

- FP32 model: 133 FLOAT initializers, 595,645,440 bytes.
- INT8 model: 133 FLOAT initializers, 369,153,024 bytes; 96 INT8 initializers,
  56,623,104 bytes; total 425,776,128 bytes.
- Word embeddings remain FP32: 119,547 × 768, 367,248,384 bytes.
- Position and token-type embeddings and embedding LayerNorm also remain FP32.

All 100 cases and 400 predictions were produced under the unchanged extraction
algorithm. Differences from ONNX FP32 are descriptive, with no linguistic
correctness labels:

| Measure | Count |
| --- | ---: |
| Cases with any difference | 40/100 |
| Pair differences | 50/200 |
| Extraction differences | 5/400 |
| Predicted status changes | 5 |
| Target span / primary changes | 5 |
| Abstention reason changes | 5 |

INT8 status counts shifted from FP32 (ArgMax tap 20→18 ABSTAIN; ArgMax
U-LONGEST 10→9; IterMax tap 11→12; IterMax U-LONGEST 6→7). These are
differences, not quality judgments. Evidence: `int8-differences.json`,
`manifests/onnx-int8.json`; sentence-bearing details are local-only.

## 6. Resource measurements

All runs were serial, in separate processes, with no competing inference.
PyTorch used 8 threads and 1 interop thread; ONNX Runtime used 8 intra-op and 1
inter-op thread. Model bundle bytes exclude the runtime environment; dependency
footprint is reported separately. These are macOS arm64 desktop measurements,
**not Android latency**.

| Configuration | Bundle bytes | Model file bytes | Cold init, ms | Model load, ms | Warm alignment p50, ms | Warm case p50, ms | Peak RSS, KiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Full mBERT FP32 | 717,256,259 | 714,290,682 | 1,886–2,242 | 547–575 | 140.6–159.0 | 144.9–162.2 | 740,288–765,264 |
| Truncated PyTorch FP32 | 598,618,601 | 595,660,392 | 1,781–1,873 | 408–543 | 104.1–109.7 | 108.7–113.9 | 603,552–641,008 |
| Truncated ONNX FP32 | 598,778,644 | 595,820,435 | 2,236–2,716 | 904–1,367 | 208.4–214.2 | 212.8–217.6 | 1,514,656–1,616,016 |
| Truncated ONNX INT8 | 429,316,297 | 426,358,088 | 1,997–2,388 | 694–1,021 | 169.0–172.9 | 171.1–179.7 | 1,251,040–1,526,192 |

`Warm alignment` is the shared model forward + alignment computation. `Warm
case` adds preprocessing, extraction and vector-evidence writing. The two
ranges are the two repeat runs. Preprocessing p50 was 1.48–1.66 ms (full),
1.63–1.71 ms (truncated), 1.56–1.58 ms (ONNX FP32) and 1.39–1.49 ms (INT8);
lexical extraction p50 was 0.058–0.060 ms in all configurations. Complete
p50/p95/min/max/mean values, per-run wall times and peak RSS are in
`resource-measurements.json`.

Actual runner dependency footprint: 852,640 KiB for the ONNX environment,
including PyTorch 281,241,563 bytes, transformers 89,352,121, SciPy
116,051,493, ONNX Runtime 65,593,615, ONNX 39,968,356 and scikit-learn
50,334,559 bytes. The frozen reference environment is 742,249 KiB. Dependency
footprint is separate from model bundle bytes.

**Outcome:** truncation is smaller and faster in PyTorch. ONNX FP32 is
functional but slower and has much higher RSS on this host. INT8 is 28.3%
smaller than ONNX FP32 but still slower than truncated PyTorch; embeddings
dominate and remain FP32, so fourfold compression is not achieved. A larger or
slower candidate is reported as a legitimate result, not optimized away.

## 7. Repeat comparison

Each configuration was run twice. After excluding timing, memory and run-label
fields, all 16 prediction files, the raw-alignment and model-input files, and
all per-case output vectors are **IDENTICAL** across repeats for all four
configurations. `repeat-comparison.json`: `IDENTICAL`, 0 differences.

## 8. Validation and tests

`validate_compact.py` checked:

- 100 unique frozen cases and exact input-bundle hash;
- 4 configurations × 4 files × 100 = 1,600 prediction records;
- exact selected source spans, tap containment and UTF-16 slices;
- OK/ABSTAIN invariants and exact target slices;
- accepted-reference parity for all three FP32 configurations;
- model manifests, layer mapping, ONNX opset/checker/output shape and INT8
  configuration/embedding dtype;
- Phase A/B parity, INT8 difference counts, repeats and resource coverage.

Result: **PASS**, 0 errors, 1,600 records. `test_compact.py`: **8/8 PASS**.

## 9. Limitations and interpretation

- This is a technical compression feasibility experiment on 100 development
  cases; it does not measure linguistic quality or translation correctness.
- INT8 differences are preserved without labels; independent linguistic
  evaluation is required.
- No mobile/Android latency, memory or APK result is claimed. Mac desktop
  measurements cannot be transferred to Android.
- ONNX Runtime 1.19.2 on this macOS arm64 host is slower and uses more RSS than
  truncated PyTorch. No alternative runtime or graph optimization was tried
  beyond the standard ORT `ORT_ENABLE_ALL` session setting.
- Only one layer truncation and one INT8 configuration were evaluated. No
  further quantization or layer search is authorized.
- The `MWE02-R2` archive container hash could not be checked; the underlying
  accepted input files were verified byte-for-byte.
- Encoder layer 8 terminology follows `hidden_states[8]`: eight transformer
  layers retained, layer index 7 last. This is stated explicitly in
  `manifests/truncated-model.json`.

## 10. Reproduction

```bash
cd experiments/06-integration/LEXICAL-EVAL/aligner-compact-01
.venv-onnx/bin/python prepare_inputs.py
.venv-onnx/bin/python build_truncated.py
.venv-onnx/bin/python run_config.py --config full --out-dir local-artifacts/runs/full
.venv-onnx/bin/python run_config.py --config truncated --out-dir local-artifacts/runs/truncated
.venv-onnx/bin/python compare_phase_a.py
.venv-onnx/bin/python export_onnx.py
.venv-onnx/bin/python run_config.py --config onnx_fp32 --out-dir local-artifacts/runs/onnx_fp32
.venv-onnx/bin/python compare_phase_b.py
.venv-onnx/bin/python quantize_int8.py
.venv-onnx/bin/python run_config.py --config onnx_int8 --out-dir local-artifacts/runs/onnx_int8
.venv-onnx/bin/python compare_int8.py
.venv-onnx/bin/python compare_repeat.py
.venv-onnx/bin/python resource_report.py
.venv-onnx/bin/python validate_compact.py
.venv-onnx/bin/python -m unittest test_compact.py -v
```

Exit codes: all phase runs 0; Phase A parity 0; Phase B parity 0; INT8
comparison 0; repeat comparison 0; validation 0; tests 0.

## 11. Publication boundary

Public: tooling, synthetic tests, documentation, aggregate counts, hashes,
sanitized model/input/reference manifests. Local-only: sentence-bearing inputs,
predictions, raw alignments/tensors, derived weights, logs and complete review
ZIP. No secrets, APK, Android integration or production data are included.
