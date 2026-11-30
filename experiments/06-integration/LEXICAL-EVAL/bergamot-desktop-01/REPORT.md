# BERGAMOT-DESKTOP-01 — reference desktop report

**Status:** READY FOR INDEPENDENT DESKTOP REVIEW
**Umbrella task:** `BERGAMOT-DESKTOP-01`
**Contract experiments:**
- `BERGAMOT-NATIVE-ALIGNMENT` — `predictions-native.jsonl`
- `BERGAMOT-HTML-PROJECTION` — `predictions-html.jsonl`

**Dataset:** `lexical-eval-dev-v2`
**Input SHA-256:** `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725`
**Base:** `daf9b2b7e34b357b6c679514012f121025a2b23b`
**Branch:** `research/bergamot-desktop-01`
**Checkpoint commit:** `685887d9277e436981f7eb95a9cee70823ca034c` / tree `e2c3b305ac44bdf43f2ba975eb0996c6626646f7`

## 1. Scope

Reference desktop inference for Mozilla's `es-en` / `base-memory` / `Release`
Bergamot model on all 120 frozen development occurrences. The adapter reads only
`v2/dev-input.jsonl`; gold and evaluation metadata are not passed to the engine
or the adapter. No accuracy, model-selection, Android, quantization or
production claim is made.

The frozen v3 contract deliberately splits the old umbrella ID into two
experiments because native alignment and HTML projection are different views:

| File | Experiment ID | Alignment method |
|---|---|---|
| `predictions-native.jsonl` | `BERGAMOT-NATIVE-ALIGNMENT` | `bergamot_native` |
| `predictions-html.jsonl` | `BERGAMOT-HTML-PROJECTION` | `bergamot_html_projection` |

They are not independent confirmations. Both use the same machine translation
and the same native soft-alignment matrix; the difference is how the English
span is derived.

## 2. Model, runtime and licence evidence

| Field | Value |
|---|---|
| Engine | `browsermt/bergamot-translator` |
| Upstream commit | `9271618ebbdc5d21ac4dc4df9e72beb7ce644774` |
| Upstream tree | `757253e4759aa0fa64d789e53afcf43c88a1f7ee` |
| Version | `v1.9.56 2781d73 2024-05-12 09:38:56 +0100` |
| Engine licence | MPL-2.0 |
| Model registry | Mozilla `db/models.json` snapshot (`registry.snapshot.json`) |
| Model | `es-en`, `base-memory`, `Release` |
| Model path | `models/es-en/retrain_hr_HbNjJ60BTwmVTbhfFxuduA/exported/model.esen.intgemm.alphas.bin.gz` |
| Model weights | `4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033` |
| Model size | 31,561,787 bytes uncompressed; 23,288,494 bytes compressed |
| Vocab | `vocab.esen.spm`, 816,054 bytes, `5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad` |
| Lexical shortlist | `lex.50.50.esen.s2t.bin`, 4,636,248 bytes, `e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa` |
| Runtime config | `config.yml`, `c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f` |
| Probe source | `bergamot_probe.cpp`, `97508f7a97f1ae04571f76cce4a4db6bbc7b7551d802a60e0dd22ea44f31564f` |
| Probe binary | `f8f9cf716f93cca43ca3552b05065713319114022fa2d306f0eba5fb1f60b2b6` |

The model hash matches the registry `uncompressedHash`. The registry snapshot
SHA-256 is `aec1cd53c1995e83a20f27704a42da3d38554b7a1095f2c711e1a63af1b0e3f7`
and is committed as `registry.snapshot.json`. The registry has no per-model
licence field; the Mozilla model repository licence is MPL-2.0, recorded in
`model-evidence.json`. The engine is MPL-2.0; the licence text is preserved in
`licenses/MPL-2.0.txt`. Model weights and the upstream source tree remain in
ignored local directories and are not committed.

## 3. Build and actual upstream API

`build_probe.sh` clones the pinned upstream commit, initialises submodules and
builds only `bergamot_probe`:

```bash
cmake -S .bergamot-src -B .bergamot-src/build-native \
  -DCMAKE_BUILD_TYPE=Release \
  -DCOMPILE_TESTS=OFF \
  -DCOMPILE_PYTHON=OFF \
  -DUSE_STATIC_LIBS=ON \
  -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
  -DBERGAMOT_PROBE_SOURCE=.../bergamot_probe.cpp
cmake --build .bergamot-src/build-native --target bergamot_probe
```

The probe uses the upstream `AsyncService`, `TranslationModel`, `Response`,
`ResponseOptions` and `HTML::restore` directly. It does not reimplement
translation alignment or HTML projection. The HTML method calls the upstream
class; the native method reads the upstream soft matrix
`P[target_token][source_token] = p(source_token | target_token)`.

Three local build-compatibility patches are recorded in `patches/`:

- `0001-add-probe-target.patch` adds the probe target to upstream
  `app/CMakeLists.txt`.
- `0002-marian-build-compat.patch` stops zlib from shadowing macOS `fdopen`
  and makes two stack-trace buffer sizes `constexpr` for clang.
- `0003-sentencepiece-build-compat.patch` replaces an out-of-range
  `ScriptType(-1)` sentinel with `255` in sentencepiece training code.

The sentencepiece change is in trainer validation, not inference. None of the
patches changes translation, the alignment matrix or HTML projection. The
build used `-march=native` (`BUILD_ARCH=native`) on arm64; no AVX paths are
reported on this host.

Build/load status: **not blocked**. The native binary loads the model and
translates; smoke and full runs completed.

## 4. Fixed protocol

- Plain translation input is the exact frozen sentence. There is no prompt.
- Runtime: CPU `int8shiftAlphaAll`, `beam-size: 1`, `cpu-threads: 1`,
  `alignment: soft`, `normalize: 1.0`, `word-penalty: 0`,
  `max-length-break: 128`, `mini-batch-words: 1024`, `workspace: 128`,
  `max-length-factor: 2.0`, `skip-cost: true`.
- One model load per run; one warmup translation is discarded before the
  measured 120 cases.
- The adapter reads only `v2/dev-input.jsonl`.

### Native alignment rule

1. The frozen source span (tap or given span) is converted from UTF-16 offsets
   to UTF-8 bytes and matched to source subword tokens by byte overlap.
2. For each target subword in that sentence, the argmax source subword is read
   from the native soft matrix.
3. Target subwords whose argmax source subword is in the selected source set
   are kept.
4. The predicted English span is the minimal contiguous byte range covering
   those target subwords, trimmed of leading/trailing ASCII whitespace and
   converted to UTF-16 code units.

`raw_alignment` is preserved as `bergamot-soft-alignment-v1` with the matrix
orientation, source/target token surfaces and the raw probabilities for every
sentence.

### HTML projection rule

1. Wrap the exact source span in `<em>...</em>`.
2. Translate the plain sentence once, then call upstream `HTML::restore` with
   `substituteInlineTagsWithSpaces=false`.
3. Extract the text between the single `<em>` and `</em>` from
   `response.target.text`.
4. Strip the tag bytes, verify the tag-free projection equals the plain
   translation, and convert the inner byte range to UTF-16 code units. If the
   tags are empty or the offset mapping is ambiguous, the case is `ABSTAIN`.

`html_projection` is preserved verbatim in `machine_translation.html_projection`.
The projection contains only the `<em>` method tag because quality-score
metadata was disabled.

### Shared rules

- No custom MWE detector. `discovered_mwe_span` is always `null`, including
  MWE cases.
- No gold is read during extraction. Gold is used only by the independent
  shared validator and `check_gold_aware.py`.
- Target spans are declared in `utf16_code_units`; `offset_conversion` is
  recorded in both `machine_translation` and `alignment`.
- One experiment ID per prediction file.
- The extraction rules were fixed before the final smoke; the final smoke and
  full run used adapter SHA-256
  `15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1`.

## 5. Smoke

Five cases before the full run, using the same five as the dict-xs smoke:

```text
LEF-0001  mujer          tap_only single-word
LEF-0004  delante de     tap_only MWE
LEF-0005  por supuesto   given_span MWE
LEF-0011  Sin embargo    given_span MWE
LEF-0114  Todo el mundo  tap_only MWE
```

Result: 5/5 emitted, 5 OK for both methods, 0 ABSTAIN/ERROR/INVALID.

| Method | p50 | p95 | min | max |
|---|---:|---:|---:|---:|
| Native | 57.372 ms | 124.815 ms | 21.194 ms | 124.815 ms |
| HTML | 57.299 ms | 124.565 ms | 21.202 ms | 124.565 ms |

The first smoke exposed an adapter bug: native spans were sliced from the
source sentence instead of the translated target. It was fixed before the
final smoke; no model, matrix, HTML or prompt behaviour changed. The committed
`smoke/` evidence is the final technical smoke that preceded the full run.

## 6. Full run

Run window: `2026-11-30T02:19:57Z` – `2026-11-30T02:20:02Z`.
Model load in the probe process: **75.132 ms** (OS page cache warm; not claimed
as a cold-cache number). Warmup: 116.934 ms translate / 116.967 ms total.
Probe wall time for the 120-case batch: 5,630.933 ms.

| Metric | Native | HTML |
|---|---:|---:|
| Attempted | 120 | 120 |
| Emitted | 120 | 120 |
| OK | 113 | 110 |
| ABSTAIN | 7 | 10 |
| ERROR | 0 | 0 |
| INVALID | 0 | 0 |
| Latency p50 | 37.758 ms | 37.742 ms |
| Latency p95 | 100.434 ms | 100.269 ms |
| Latency min/max | 12.479 / 120.990 ms | 12.497 / 120.738 ms |
| Latency mean | 44.679 ms | 44.645 ms |
| Peak process RSS | 357,040 KiB (~348.7 MiB) | same process |

The 120 cases are all development occurrences; no case was skipped. `ABSTAIN`
is a method result, not an error: no English span was fabricated.

### Native vs HTML agreement

| Relation | Count |
|---|---:|
| Identical target span | 95 |
| Different target span | 15 |
| Both ABSTAIN | 7 |
| Native OK / HTML ABSTAIN | 3 |
| HTML OK / native ABSTAIN | 0 |

The methods agree on most spans. Differences are preserved in
`summary.json`; examples:

| Case | Native | HTML |
|---|---|---|
| `LEF-0026` | `ha` | `hat` |
| `LEF-0039` | `’s` | `world’s` |
| `LEF-0065` | `s mill` | `Lucas's mill` |
| `LEF-0072` | `ly` | `timely` |
| `LEF-0109` | `door of the mill` | `door` |

The native rule is subword-level: it can select a SentencePiece fragment when
only one subword's argmax falls on the source span. The HTML projector uses
upstream hard-alignment/word heuristics and more often returns a whole word or
a longer phrase. This is a method difference, not an accuracy score. It is a
known limitation of the native extraction rule and is preserved, not hidden.

### ABSTAIN cases

Native `NO_ALIGNED_TARGET_TOKEN` (7): `LEF-0035`, `LEF-0046`, `LEF-0088`,
`LEF-0106`, `LEF-0108`, `LEF-0113`, `LEF-0115`.

HTML `EMPTY_TARGET_SPAN` (10): the seven above plus `LEF-0045`, `LEF-0090`,
`LEF-0098`. In these cases upstream `HTML::restore` produced an empty
`<em></em>` projection or no tagged target token.

No error or invalid record was emitted. `raw-probe.jsonl` preserves the full
probe output, including the warmup line and all 120 case payloads.

The translations themselves contain upstream model artifacts (for example
`requiberated` and `gollil` in some cases). They are preserved exactly; no
correction or quality judgement was applied.

## 7. Validation

```bash
../../../../.venv/bin/python validate_adapter.py \
  predictions-native.jsonl predictions-html.jsonl
# OK: gold-free adapter validation passed

../../../../.venv/bin/python -m unittest test_adapter.py -v
# 9 tests, OK

cd ../v2 && ../../../../.venv/bin/python -m unittest discover -s tools -p 'test_*.py' -v
# 32 tests, OK
```

Every record passes JSON Schema and the shared semantic checks when the shared
validator is called with `gold_record=None`: experiment/method mapping,
input-mode/source-kind, OK-primary, offset order and bounds, source-span
identity, target-span slices, MT SHA-256, evidence status, N/A reasons, and
native/HTML raw evidence.

### Gold-aware exception

The shared gold-aware validator reports exactly **109** errors per file, all of
one kind:

```text
mwe_discovery must be NOT_APPLICABLE_SINGLE_WORD for single_word/tap_only
```

The adapter is gold-free and cannot know whether a tap-only input is a single
word or an MWE, so it records `UNSCORED` for every tap-only case. The 11 MWE
cases and 5 given-span cases do not trigger it. There are no other validator
errors. The full list and the exact expected set are in
`gold-aware-validation-exceptions.json`, generated by `check_gold_aware.py`.
The frozen contract was not changed. The independent scorer owns the final
MWE classification.

## 8. Determinism and negative scenarios

A second full 120-case run in a separate temporary directory produced **zero
semantic differences** in status, MT text, raw alignment, HTML projection,
target span and extracted values. Only latency/timing differs. The stable
payload hashes are in `determinism.json`:

- Native: `57aa61a5a2ba5b2d6a34bf6bec3aafd81036fb7cabe22da7e771f67598a2bd11`
- HTML: `44f66d14a7287652fa9f3927f1a41fa6c37d996b52ffa4b109ca5afd1a7be2a0`

Controlled negative scenarios are recorded in `negative-scenarios.json`:

| Scenario | Result |
|---|---|
| Missing config file | exit 134; `ConfigValidator` SIGABRT; no prediction |
| Missing model file | exit 134; config-validation SIGABRT; no prediction |
| One vocab entry instead of two | exit 134; `getVocabsMemoryFromConfig` SIGABRT; shared es-en vocab is listed twice |
| Span outside sentence | probe returns an explicit error object; adapter stops rather than guessing |
| Empty sentence | empty translation/`<em></em>`; adapter validator rejects it |
| Empty `<em></em>` projection | 10 real cases recorded as `ABSTAIN`, not fabricated |

Build/load status is **not BLOCKED**. The native build, model load, smoke and
full 120-case runs all completed; the negative cases are deliberate failure
injections and method-level abstentions.

## 9. Artifacts and hashes

| Artifact | SHA-256 |
|---|---|
| `predictions-native.jsonl` | `568a6ac09703d3202878c6f3fbb97a0d1e24fea95075686baad561dbd41b1477` |
| `predictions-html.jsonl` | `39f497c489add2e1a5f2eb174aa408069f025a1e464df8c848949de9a7a1f2c3` |
| `model-inputs.jsonl` | `7a58b13ad4c5ecdaf215f09972b8a4097913ff654de65a182ff4fb806f8a163b` |
| `raw-probe.jsonl` | `47e263021a714019263b712e08dc7e224954c5e2186d537e9d2a29fa6f18730b` |
| `run-manifest-native.json` | `5682896a8cd37562ce53fe52e9f2881c96628c538ea63f093a0d0778bab3e03f` |
| `run-manifest-html.json` | `1175a353a9b53f9d76b463c7d8c035d35dcfb22ff3943e5d5128bf1f2909f2b7` |
| `model-evidence.json` | `ddc5b6a585442c70d3912b91135c325b3a63a17806a4718c6837a3f39b3dd4b5` |
| `registry.snapshot.json` | `aec1cd53c1995e83a20f27704a42da3d38554b7a1095f2c711e1a63af1b0e3f7` |
| `gold-aware-validation-exceptions.json` | `7008a2be6429db55156a37642a31b0976e9ada46a7967e9d012ce5a780171588` |
| `negative-scenarios.json` | `12f91e7589519668b5aa610aa670b9e07ae7e1b5240977f00a9a473068642868` |
| `determinism.json` | `304014cf520bc2f53355f63907e3b8f5c5923313ea836c2865d1bbeecce96b4e` |
| `summary.json` | `e0686aad0d50534ba4ef0bfa6f1aa0a658f1f57a82c70e690278af0d788860e0` |
| `config.yml` | `c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f` |
| `bergamot_probe.cpp` | `97508f7a97f1ae04571f76cce4a4db6bbc7b7551d802a60e0dd22ea44f31564f` |
| `run_bergamot.py` | `15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1` |

The two prediction files preserve full evidence, so they are larger than a
minimal result table: native is about 2.6 MiB (raw matrices plus token
surfaces), HTML about 334 KiB (HTML projections). No weights, model binaries,
virtual environments or upstream source are committed.

## 10. Limitations

- No linguistic accuracy, model selection or architecture choice was made.
- Gold remains `UNREVIEWED`; the current v2 gold has no annotated English
  spans, so `alignment.scoring.target_en_alignment` is `NOT_EVALUATED` with
  `na_reason = english_gold_not_annotated`.
- Native target spans are subword-derived and can be fragments or overly long
  contiguous spans. HTML projection can return empty tags for some cases.
  These are preserved method limitations, not corrected by heuristics.
- One model revision, one macOS arm64 host, one CPU configuration. No
  quantization, mobile runtime, Android, performance optimization, cold-cache
  latency or multi-device comparison is included.
- The model registry has no per-model licence field; the model-repository
  MPL-2.0 licence is recorded as evidence, not as a legal conclusion.
- Build-compatibility patches are local; the upstream source clone is not
  committed. The patches are preserved so the probe can be rebuilt.
- The native and HTML files are related views of one translation. They must
  not be reported as two independent confirmations.
- `ABSTAIN` is not an accuracy result and does not shrink the 120-case
  denominator. `ERROR` and `INVALID` are zero here.

## 11. Reproduce

See `README.md` for the exact commands. In short:

```bash
./fetch_model.sh
./build_probe.sh
../../../../.venv/bin/python run_bergamot.py --output-dir . --run-label full
../../../../.venv/bin/python validate_adapter.py \
  predictions-native.jsonl predictions-html.jsonl
../../../../.venv/bin/python check_gold_aware.py \
  predictions-native.jsonl predictions-html.jsonl
```

The worktree-local `.venv` uses Python 3.11.14 and `jsonschema==4.23.0`.
Model weights live in the ignored `.bergamot-model/` cache; the upstream clone
lives in `.bergamot-src/`.

## 12. Review status

**READY FOR INDEPENDENT DESKTOP REVIEW.**

This is technical reference evidence, not a quality result. An independent
reviewer should check the contract mapping, the pinned build/model hashes, the
native and HTML extraction rules, the 109 gold-aware exceptions, and the
ABSTAIN cases before any accuracy or architecture decision. No merge to `main`
is requested here.
