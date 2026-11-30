# LEXICAL-GENERALIZATION-01-B — frozen four-method benchmark

**Status:** READY FOR INDEPENDENT MT ANNOTATION

- Public tooling checkpoint: `5e8f9f8316bc94b7de0142a0e5f44a496445fbe4` /
  tree `b5a6a2e2d1f16a19b01c41f354412647ef684577`
- Branch: `research/lexical-generalization-01`
- Experiment: `experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark/`
- Input: `50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e`
  (47,434 B, 120 records, 100 unique sentences)
- No gold, semantic review, blind material or IKHOU artifact was read.

## 1. B1 — frozen Bergamot MT

One plain translation per case; Native and HTML methods use the same plain MT.

| Method | OK | ABSTAIN | ERROR | INVALID |
|---|---:|---:|---:|---:|
| Native | 104 | 16 | 0 | 0 |
| HTML | 103 | 17 | 0 | 0 |

- MT-only records: 120; SHA-256
  `597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b`.
- MWE pair MT identity: **PASS**; both members have byte-identical MT.
- Probe: model load 38.040 ms; probe wall 4,738.674 ms; peak RSS 356,816 KiB.
- Native p50/p95: 36.738 / 55.285 ms; HTML: 36.699 / 55.204 ms.
- Native abstentions: 16 `NO_ALIGNED_TARGET_TOKEN`; HTML: 17
  `EMPTY_TARGET_SPAN`. Known reference limitations, not repaired.
- Raw probe records: 121 (one warmup + 120 cases).

## 2. B2 — frozen SimAlign on unchanged MT

B2 consumed only B1 MT; Bergamot was not rerun.

| Method | OK | ABSTAIN | ERROR | INVALID |
|---|---:|---:|---:|---:|
| ArgMax | 99 | 21 | 0 | 0 |
| IterMax | 109 | 11 | 0 | 0 |

- Alignment input SHA-256:
  `3c45102fac49050d81b99dd60b6b691d0f79fc3200911953a40cdc2f6eb8289d`.
- MT hash copied and verified on every case; MT identity across all four
  methods: **PASS**.
- Cold init 2,228.846 ms; model load 268.779 ms; warmup 689.897 ms; peak RSS
  680,112 KiB; model bundle 717,256,259 B.
- ArgMax p50/p95: 172.373 / 300.470 ms; IterMax: 172.665 / 300.564 ms.
- Joint SimAlign alignment p50/p95: 168.053 / 296.961 ms. ArgMax and IterMax
  share one upstream call; no independent per-method inference latency is
  claimed.
- Preprocessing p50/p95: 2.309 / 9.033 ms.
- Lexical extraction p50/p95: ArgMax 0.071 / 0.195 ms; IterMax 0.055 / 0.267 ms.
- Upstream: `ca1932a3655e54880f6f92b73c59100c171c31da`; mBERT revision
  `3f076fdb1ab68d5b2880cb87a0886f315b8146f8`; layer 8; BPE; `ai`;
  distortion 0.0; CPU float32; 8 threads.

## 3. Validation

- Four files × 120 records = **480** prediction records.
- Case IDs/order identical across methods; no duplicate IDs.
- Input identity, source spans, MT text/hashes, model-input hashes and target
  UTF-16 spans validated.
- Raw Native matrices, HTML projections and SimAlign index pairs validated.
- Status/null consistency and no invented MWE discovery validated.
- Sidecars: B1 model inputs 120, B1 raw probe 121, B2 raw alignments 120,
  B2 model inputs 120.
- Run 1 validation: **OK**; Run 2 validation: **OK**.
- Repeat comparison: **IDENTICAL**, 0 differences across B1/B2 predictions,
  MT-only, raw probe, raw alignments and model-input evidence. Only documented
  timing fields are excluded; all source text, token tables, matrices, HTML
  projections and extracted spans remain in the comparison.
- Phase 0 tests: 10/10 pass.

## 4. Artifact hashes

| Artifact | SHA-256 |
|---|---|
| MT-only | `597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b` |
| Native | `3b63a6ffddf9223a389fcba321e553f2dd19a69f3c2c520c672f7c2104958d78` |
| HTML | `6536b43d0f95f00327e134e67d9efc2e88aa787b048fc25df70767697ea971d3` |
| ArgMax | `59a3ce030cca676ef469c7ccef57269b0318f2a90ab6a2ab41d73088282b44ac` |
| IterMax | `9111bf8bee65805183934fe499bebe0645187dd0efd9ffce4c6d4ab157cbc36d` |
| Raw Bergamot probe | `83d70e2500d4db346ac900291cf9dad37783264da201c891d9d74efebe954767` |
| Raw SimAlign alignments | `2cd8765075013bcde55cbf7be78545b10f505043f2f865481cb6cd4575fb6cb4` |

The complete artifact hash table is in `evidence/artifact-hashes.json`.

## 5. Handoff separation

**Archive 1 (created first, local):**
`GENERALIZATION-01-B-MT-ONLY.zip` — MT-only JSONL, MT manifest, input/model
hashes and technical provenance; no predictions or lexical examples.

**Archive 2 (local, retained until reviewer confirms English span annotation
freeze):** `GENERALIZATION-01-B-PREDICTIONS.zip` — four prediction files, raw
Bergamot probe evidence, raw SimAlign alignments, model-input evidence,
manifests, validation logs, repeat evidence, this report, SHA256SUMS and the
exact Git diff from the Phase 0 checkpoint to the B results checkpoint.

Sentence-bearing inputs, MT, predictions, raw evidence and archives are
local-only and are not in public Git history. Public Git carries tooling,
documentation, non-sentence manifests, status counts and hashes only.

## 6. Limitations

- No accuracy or linguistic scoring was performed.
- OK means a span was emitted, not that the translation is linguistically
  correct.
- Native/HTML extraction limitations and SimAlign abstentions are preserved.
- Desktop macOS arm64 CPU only; no Android or production claim.
- This is a development generalization benchmark, not a blind holdout.

**STOP — READY FOR INDEPENDENT MT ANNOTATION.**
