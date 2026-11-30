# Reference-to-wrapper diff

The accepted reference adapters are **not modified in place**. The benchmark
wrappers import their model-free and model-facing functions and add only the
authorized dataset-specific orchestration. The table below is the complete
behavioral diff at the wrapper boundary.

## Frozen references

| Component | Checkpoint | Artifact SHA-256 |
|---|---|---|
| Bergamot adapter | `0fb5b28` | `run_bergamot.py` `15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1` |
| Bergamot probe source | `0fb5b28` | `bergamot_probe.cpp` `97508f7a97f1ae04571f76cce4a4db6bbc7b7551d802a60e0dd22ea44f31564f` |
| Bergamot config | `0fb5b28` | `config.yml` `c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f` |
| SimAlign adapter | `9931030` | `simalign_adapter.py` `a10e84234ead87e09cee6a2d879d1149e9bc3f3f7a407690b01324cd721e5603` |
| SimAlign core | `9931030` | `simalign_core.py` `cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080` |
| SimAlign protocol | `9931030` | `protocol.json` `dc13a6af27edc212dc70a31235f10732634fae6fbef5ce39782b21427def774c` |

## Functions called unchanged

### B1

- `run_bergamot.run_probe`
- `run_bergamot.native_extraction`
- `run_bergamot.html_extraction`
- `run_bergamot.make_prediction`
- `run_bergamot.make_request`
- `run_bergamot.model_visible`

### B2

- `simalign_adapter.engine_object`
- `simalign_adapter.load_aligner`
- `simalign_adapter.process_case`
- `simalign_adapter.peak_rss_kb`
- `simalign_core` tokenization, alignment-input selection and lexical extraction
  through the unchanged reference adapter.

No translation, alignment, tokenizer, extraction, punctuation, confidence,
MWE-discovery or abstention code was copied or reimplemented in the wrappers.

## Authorized wrapper differences

| Area | Reference | Wrapper |
|---|---|---|
| Input path/hash | v2 `dev-input.jsonl` / `55745bd…` | A2 `generalization-input.jsonl` / `50b2cac…` |
| Dataset ID | `lexical-eval-dev-v2` | `lexical-eval-generalization-v1` |
| Case IDs | `LEF-*` | `GEN-*` |
| Output paths | reference experiment dir | `local-artifacts/benchmark/run*/b1|b2` |
| Prediction schema | shared v3 / simalign v1 | local `generalization-prediction-v1` extension |
| MT provenance | reference predictions file | B1 `mt-only.jsonl` hash |
| MT freeze | none | B1 `mt-only.jsonl` + `mt-manifest.json`; B2 consumes only it |
| Local metadata | none | benchmark/method fields and benchmark hashes |

The local extension only **adds** fields and changes dataset/provenance
identifiers. It does not remove or relax any shared v3 semantic condition.

## Semantic-preservation evidence

1. Reference file hashes are recorded above and checked by `preflight.py`.
2. Wrappers call the reference functions listed above; no algorithm body is
   duplicated.
3. B1 checks byte-identical MT within every MWE pair before extraction.
4. B2 verifies every MT hash before alignment and never reruns Bergamot.
5. After GO, a second complete run is compared to the first with
   `compare_benchmark_runs.py`, excluding only timing/memory.
6. The four methods use the same frozen input and MT; no method-specific
   input/projection changes.

## A2-to-B dataflow

```text
accepted A2 input (120)
        |
        +--> B1 Bergamot probe (one plain translation per case)
        |       |
        |       +--> MT-only freeze (4 fields) --> B2 only
        |       +--> Native extraction / HTML projection
        |
        +--> B2 join MT-only + case/tap/given span
                |
                +--> one SimAlign call -> ArgMax + IterMax
```

No reviewer-only annotation, gold, previous prediction, semantic-review error
list or IKHOU artifact is read.
