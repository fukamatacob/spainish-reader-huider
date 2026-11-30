# SIMALIGN-DESKTOP-01 — frozen MT alignment report

**Status:** READY FOR INDEPENDENT DESKTOP REVIEW

**Base:** `0fb5b289960ed2b9a7792ce4523491af9a8844c9`
**Branch:** `research/simalign-desktop-01`
**Experiment:** `experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/`

## 1. Objective and scope

Test whether an existing pretrained cross-lingual word aligner, SimAlign with
the original mBERT checkpoint, changes lexical extraction from frozen Bergamot
translations. Machine translation was not regenerated and remains byte-identical.

This experiment does not measure linguistic accuracy, does not compare against
gold or previous extracted spans, and does not make a product or mobile claim.
Gold was not read during inference or adapter development.

## 2. Frozen inputs

| Input | SHA-256 | Records |
|---|---|---:|
| `v2/dev-input.jsonl` | `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725` | 120 |
| `bergamot-desktop-01/predictions-html.jsonl` | `39f497c489add2e1a5f2eb174aa408069f025a1e464df8c848949de9a7a1f2c3` | 120 |
| `alignment-input.jsonl` (materialized) | `8f69d2588934a03b043baca6bde476a091917f3d8391b8db3ad0a921a411c49a` | 120 |

The preparation step read only `case_id`, `machine_translation.text` and
`machine_translation.sha256` from the Bergamot file. It verified the full-file
hash and every individual MT text hash. The adapter read only the gold-free
alignment input and its case metadata; it did not read Bergamot statuses,
extracted spans, alignment matrices or gold.

The alignment input contains exactly the seven allowed fields. The full file SHA
covers all 120 exact sentences and selected source spans. Per-case hashes exist
for the original input line, the canonical v3 source projection, and the
alignment-input line.

## 3. Pinned implementation

| Field | Value |
|---|---|
| Upstream | `https://github.com/cisnlp/simalign` |
| Commit / tree | `ca1932a3655e54880f6f92b73c59100c171c31da` / `5f99f17bc68db5d525e960644f6457c21e00f14b` |
| Package | `simalign @ git+https://github.com/cisnlp/simalign.git@ca1932a3655e54880f6f92b73c59100c171c31da` |
| Licence | MIT; `licenses/SIMALIGN-MIT.txt` |
| Model | `google-bert/bert-base-multilingual-cased` |
| Model revision | `3f076fdb1ab68d5b2880cb87a0886f315b8146f8` |
| Weights | `model.safetensors`; `876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc`; 714,290,682 bytes |
| Model licence | `apache-2.0` on the model card; no separate LICENSE file |
| Runtime | Python 3.11.14, PyTorch 2.2.2 CPU float32, transformers 4.44.2, regex 2024.9.11, NumPy 1.26.4, SciPy 1.13.1, scikit-learn 1.5.2 |
| Loading | local snapshot through upstream `AutoConfig` / `AutoModel` / `AutoTokenizer`; `layer=8`, `bpe`, `ai`, distortion 0.0, CPU, eval mode, no gradients, 8 Torch threads |
| Compatibility patches | none |

The loading path and model identity are recorded in `model-evidence.json`.
Full dependency pins are in `requirements.lock`. The model, cache, source clone
and venv are local and ignored; they are not committed.

## 4. Protocol

- Frozen tokenizer for both languages:
  `[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*|[^\s]`.
- No lowercasing or normalization before tokenization. Original accents and
  combining marks are preserved. Punctuation is separate except internal
  apostrophes. Every token is verified against its exact text slice.
- Code-point offsets are converted to UTF-16 half-open ranges. Target spans are
  sliced from the exact English MT and verified again.
- One `get_word_aligns` call per case with `matching_methods="ai"`. It returns
  ArgMax (`inter`) and IterMax (`itermax`) from one joint forward pass. The
  methods were not selected per case and no other matching method was used.
- Model input is checked against the 512-token limit before inference. No
  truncated sentence was aligned.
- The lexical extraction rule is identical for both methods and for all words:
  exact frozen tap or given span, source-token overlap, linked target indices,
  edge-punctuation trim, no-aligned-target abstention, discontiguous-lexical
  abstention, exact contiguous MT substring. No expansion, guessing, repair,
  thresholds, lemmas, alternatives, MWE discovery or word-specific rules.
- A single synthetic sentence pair was used once as an alignment warmup; it is
  discarded and is not part of the benchmark. This separates cold model loading
  from warm per-case latency and is recorded in the summary.

## 5. Smoke

Five cases, both methods, before the full run:

```text
LEF-0001, LEF-0004, LEF-0005, LEF-0011, LEF-0114
```

Result: 5/5 emitted and 5 OK for both methods; 0 ABSTAIN / ERROR / INVALID.
The local schema validator passed, model input/output hashes were unchanged and
the alignment evidence contained valid indices and UTF-16 target spans. The
smoke was a technical check only; no linguistic tuning was performed. The final
smoke artifacts are in `smoke/`.

## 6. Full run

Run window: `2026-11-30T07:42Z` (UTC). One model load, one warmup, all 120 cases.

| Metric | ArgMax | IterMax |
|---|---:|---:|
| Attempted | 120 | 120 |
| Emitted | 120 | 120 |
| OK | 109 | 113 |
| ABSTAIN | 11 | 7 |
| ERROR | 0 | 0 |
| INVALID | 0 | 0 |

ArgMax abstentions: 11 × `NO_ALIGNED_TARGET_TOKEN`:
`LEF-0020`, `LEF-0026`, `LEF-0029`, `LEF-0036`, `LEF-0054`, `LEF-0062`,
`LEF-0069`, `LEF-0077`, `LEF-0079`, `LEF-0107`, `LEF-0115`.

IterMax abstentions: 6 × `NO_ALIGNED_TARGET_TOKEN`:
`LEF-0020`, `LEF-0026`, `LEF-0036`, `LEF-0077`, `LEF-0079`, `LEF-0107`;
plus 1 × `DISCONTIGUOUS_TARGET_ALIGNMENT`: `LEF-0029`.

Method relation (descriptive, not accuracy):

| Relation | Count |
|---|---:|
| Identical OK target span | 107 |
| Both ABSTAIN | 7 |
| ArgMax ABSTAIN / IterMax OK | 4 |
| Different OK target span | 2 |

The two different spans are `LEF-0013` (`world` / `the world`) and `LEF-0111`
(`Miller` / `the Miller`). The four IterMax-only spans are `LEF-0054`
(`Miller`), `LEF-0062` (`else`), `LEF-0069` (`door`) and `LEF-0115`
(`undisplayable`). These differences are preserved; no span was repaired or
selected for quality.

### Timing and resources

Full run:

| Metric | Value |
|---|---:|
| Cold init (process start to model loaded) | 1,242.163 ms |
| Model load | 196.678 ms |
| Warmup | 555.677 ms |
| Total measured run | 23,921.272 ms |
| Peak process RSS | 741,696 KiB (~724.3 MiB) |
| Weights | 714,290,682 bytes |
| Total model bundle | 717,256,259 bytes |

Per-case warm latency (shared joint alignment; the two method totals differ only
by extraction and record handling):

| Metric | ArgMax | IterMax |
|---|---:|---:|
| p50 | 167.586 ms | 167.763 ms |
| p95 | 299.083 ms | 299.590 ms |
| min | 37.290 ms | 37.403 ms |
| max | 335.941 ms | 336.227 ms |
| mean | 182.921 ms | 183.299 ms |

Component latency (same joint call for both methods):

| Component | p50 | p95 | min | max | mean |
|---|---:|---:|---:|---:|---:|
| Preprocessing + tokenization | 2.438 ms | 9.931 ms | 0.530 ms | 18.096 ms | 3.656 ms |
| Joint SimAlign alignment | 165.486 ms | 294.719 ms | 36.363 ms | 332.524 ms | 179.096 ms |
| ArgMax extraction | 0.075 ms | 0.178 ms | 0.007 ms | 2.586 ms | 0.113 ms |
| IterMax extraction | 0.054 ms | 0.186 ms | 0.004 ms | 12.765 ms | 0.173 ms |

`alignment_joint_ms` is one forward pass and one alignment computation shared by
both methods. It is not two independent inference times.

## 7. Repeat run

A second full run used identical inputs, model, tokenizer, extraction code and
settings. Semantic outputs were compared after excluding latency, memory and
run timestamps. Result: **IDENTICAL**, zero semantic differences.

| File | Semantic SHA-256 (both runs) |
|---|---|
| `predictions-argmax.jsonl` | `b5ac6ef329aa2471d412460b32fdd685d9dfda62ad4ba6dc2162ad65bf3b3cba` |
| `predictions-itermax.jsonl` | `b6e0daa05176b7b9f784fd2770932f8b65e0b6db535b29d015950a0713cbe2e4` |
| `raw-alignments.jsonl` | `1aacba1b8c7c2ccc1e32624f15d0885c98599dbf3c1528c528494f8c9ed814c3` |
| `model-inputs.jsonl` | `344cd78a0a8757e19bd77adc031d7bfadeed8cb748f94ba7b49a172ed234941e` |

The repeat run's p50/p95 per-case latency was 184.503 / 298.127 ms; peak RSS was
730,576 KiB. The repeat artifacts and `repeat-comparison.json` are committed.

## 8. Validation and tests

```bash
.venv/bin/python prepare_alignment_input.py
# OK: 120 records; frozen input and per-MT hashes verified

.venv/bin/python validate_predictions.py --dir . --expected-count 120
# OK: schema and semantic validation passed for 120 records per method

.venv/bin/python validate_predictions.py --dir repeat --expected-count 120
# OK

.venv/bin/python -m unittest test_simalign.py -v
# 19 tests, OK
```

The validator checks the local schema, experiment/method mapping, frozen input
and case hashes, canonical source projection, unchanged MT text/hash, source-span
identity, raw alignment indices, source/target token tables, re-extracted status
and span, exact UTF-16 MT slice, abstention reasons, scoring labels, and all
sidecar files. The shared v3 schema, validator, dataset and manifests were not
modified.

Tests cover accent and combining-mark offsets, supplementary Unicode, repeated
words at different positions, source-span overlap, one-to-one, one-to-many,
many-to-one, discontiguous target, empty alignment, punctuation-only, invalid
indices, duplicate case IDs, changed MT text/hash, model-input truncation, and
loading/inference failures.

## 9. Limitations

- No English gold is annotated for v2; English alignment quality is
  `NOT_EVALUATED`, not a score. No accuracy was computed.
- One aligner, one mBERT revision, one macOS arm64 host, one CPU configuration.
  No layer, threshold, tokenizer or model search was performed.
- SimAlign aligns the English MT back to the Spanish source. Alignment quality
  is not validated here; the output is evidence for an independent review.
- `ABSTAIN` is not an error and does not shrink the denominator. It is a method
  outcome.
- No MWE discovery, alternatives, dictionary candidate generation, Android,
  JNI, ONNX, quantization or production integration was attempted.
- The model card is the only licence statement in the HF snapshot; it is
  recorded as evidence, not as a legal conclusion.
- The local prediction schema is an experiment-specific extension of the v3
  layout. It is not presented as passing the unmodified shared v3 schema.
- Model weights, the HF cache, the SimAlign source clone and the venv are not
  committed.

### Deviations / notes

- One synthetic Spanish/English sentence pair, not from the benchmark, was used
  once as an alignment warmup and discarded. It only separates cold loading from
  warm per-case timing; the benchmark records and settings are unchanged.
- No compatibility patch was needed. The pinned upstream API accepted the local
  mBERT snapshot directly.
- SimAlign has no separate release version for this commit; the exact Git commit
  is the package pin. The HF revision is pinned separately.
- The model bundle size includes the snapshot's `.gitattributes` file; the
  weights hash is only for `model.safetensors`.
- The frozen `LEF-0004` input taps `delante`, not the longer `delante de`; the
  frozen tap was used unchanged.
- The local schema is an experiment-specific v1 extension. It is not the shared
  v3 schema and no shared v3 test or manifest was modified.

## 10. Artifact hashes

| Artifact | SHA-256 |
|---|---|
| `protocol.json` | `dc13a6af27edc212dc70a31235f10732634fae6fbef5ce39782b21427def774c` |
| `requirements.lock` | `6909eebfeb098155ccf8e23803b4603a4274ff6ddcc167e61ed1a7f4bc76defe` |
| `alignment-input.jsonl` | `8f69d2588934a03b043baca6bde476a091917f3d8391b8db3ad0a921a411c49a` |
| `simalign-predictions-v1.schema.json` | `4811017cbfcf05285883ff92b081f74481fb9a6b823ca07f9d33f8b9e63fbecd` |
| `simalign_core.py` | `cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080` |
| `simalign_adapter.py` | `a10e84234ead87e09cee6a2d879d1149e9bc3f3f7a407690b01324cd721e5603` |
| `validate_predictions.py` | `eab146ea9a15b2600d017972f8f9a180c1b62b25e725b5b903b361954edab0bc` |
| `test_simalign.py` | `fd1fa38ecb2fcc96a7098788b3a3a170ab6a5341176ac91d9c67c4193de2212b` |
| `model-evidence.json` | `368428a98d07787bd736a8fc490ceba27eace038c01699cc86acb4685641f684` |
| `mt-verification.json` | `6bdf87db502803659b93101b8ef8d3387077edf07e73be0d6b0df89268336be5` |
| `predictions-argmax.jsonl` | `6409dad0dce3e044efa72abdb9e5c709f61578cd7a4a38391a97d7be1c993c2b` |
| `predictions-itermax.jsonl` | `b0240344818225f152bd2855ed376a513259bc54043f706fc7a6337c6197843f` |
| `raw-alignments.jsonl` | `c0464ae839b1a7754d2e0c85a4471a65ad74033cdd216c1a69e9827eef9327cd` |
| `model-inputs.jsonl` | `ac4759e01e13a09fdd3f6eb684dea41d9fe5dda7f9e6fd79267ffb17efcbc8bf` |
| `run-manifest.json` | `e76a4546d7928486fa9fa392e7388a0bfa48a729988f48c3a6744f7a7be05b14` |
| `summary.json` | `7d499cc5e15c5499ec19048d524b836324e30d83f8ce5328917926fc7e64bc3e` |
| `repeat-comparison.json` | `c8f654b4f91fe5304e9d268f1daf7a1f96bada8a4f31716ae79aa3ba5342d723` |

`run-manifest.json` contains the exact command, host/runtime, all hashes,
attempted/emitted counts, validation status, repeat status and artifact hashes.

## 11. Decision requested

Independent desktop review of the frozen-input handling, pinned SimAlign/mBERT
identity, tokenizer/offset protocol, extraction rule, full 120-case evidence,
repeat determinism and the local schema. No merge to `main` is requested.
