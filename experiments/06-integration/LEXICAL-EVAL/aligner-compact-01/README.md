# ALIGNER-COMPACT-01 — layer-8 compression feasibility

**Status:** COMPLETE — READY FOR INDEPENDENT COMPACT ALIGNER REVIEW
**Task:** layer-8 export and quantization feasibility for the frozen mBERT/SimAlign aligner.

- Base: `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb` / tree
  `ad593dfd667b889d3d2865e68303533700a4cc2a`
- Branch/worktree: `research/aligner-compact-01` / `aligner-compact-01`
- Input: 100 accepted tap-only cases, original tap and accepted U-LONGEST span
- Frozen MT: `597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b`
- Input bundle: `f95b602f15870436ac5995044963b34117129acc51ba5d65638dc6d5ba7b891b`

## Result

| Configuration | Bundle bytes | FP32 pair parity | FP32 extraction parity |
| --- | ---: | ---: | ---: |
| Full mBERT FP32 | 717,256,259 | 200/200 | 400/400 |
| Truncated 8-layer PyTorch FP32 | 598,618,601 | 200/200 | 400/400 |
| Truncated ONNX FP32 | 598,778,644 | 200/200 | 400/400 |
| Truncated ONNX dynamic INT8 | 429,316,297 | n/a | 5/400 differences recorded |

- Phase A: exact 8-layer truncation, **100/100 tensor-exact cases**, 200/200 ArgMax/IterMax pair parity, 400/400 extraction parity.
- Phase B: ONNX opset 17, checker PASS, **200/200 pair parity**, **400/400 extraction parity**; FP32 tensor max abs diff `1.52587890625e-05`.
- Phase C: exactly one QInt8 per-channel MatMul dynamic candidate; 50/200 pair differences and 5/400 extraction differences versus ONNX FP32; no linguistic labels.
- Repeat runs: **IDENTICAL** for all four configurations.
- Validation: **PASS**, 1,600 prediction records, 0 errors; tests 8/8.

**Important:** the task-supplied `MWE02-R2` archive hash
`96187d424a55b732b4e72ab4b3841e4ab4ca49228e1abbdb1ee563231d158782`
was not present in this checkout. Input identity was verified from the
explicitly specified accepted files: policy manifest `b1618374…`, U-LONGEST
`1aadd14c…`, MT-only `59793044…`, projection `8652dc30…` and B archive
`686ea1d7…`. See [REPORT.md](REPORT.md) for the provenance caveat.

## Evidence

- [REPORT.md](REPORT.md) — full method, hashes, parity, INT8 differences,
  resources and limitations.
- [phase-a-parity.json](phase-a-parity.json)
- [phase-b-parity.json](phase-b-parity.json)
- [int8-differences.json](int8-differences.json)
- [repeat-comparison.json](repeat-comparison.json)
- [resource-measurements.json](resource-measurements.json)
- [validation-report.json](validation-report.json)
- [manifests/](manifests/) — sanitized model/input/reference identities.
- [SHA256SUMS](SHA256SUMS) — public files.

Sentence-bearing inputs, predictions, raw tensors, derived weights and the
complete review ZIP are local-only under `local-artifacts/` and `handoff/`.
No Android integration, APK, production code change, retraining, new model,
new dataset, new MT or new MWE detector was attempted.
