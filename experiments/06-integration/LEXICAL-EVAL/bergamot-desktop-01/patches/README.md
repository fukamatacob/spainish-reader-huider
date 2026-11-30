# Local build-compatibility patches

These patches are applied by `../build_probe.sh` to the pinned upstream tree:

1. `0001-add-probe-target.patch` — adds the `bergamot_probe` executable target.
2. `0002-marian-build-compat.patch` — macOS clang compatibility in marian-dev:
   zlib must not shadow `fdopen`, and two stack-trace buffer sizes must be
   `constexpr` for the fixed-size arrays.
3. `0003-sentencepiece-build-compat.patch` — clang rejects the out-of-range
   `ScriptType(-1)` sentinel in sentencepiece trainer validation; `255` is used
   instead.

None of these patches changes translation, the soft alignment matrix, the HTML
projector or the model. They are recorded so the probe can be rebuilt from the
pinned commit. The upstream source tree itself is not committed.
