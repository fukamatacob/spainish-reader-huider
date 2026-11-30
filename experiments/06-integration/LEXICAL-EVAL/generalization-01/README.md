# LEXICAL-GENERALIZATION-01-A2 — DATASET COMPLETE (LOCAL)

**Status:** READY FOR INDEPENDENT DATASET REVIEW

- Base checkpoint: `e347317cd6f4e41ec54d57b4c344060dbe1596c5` / tree
  `7889a68553499a0b05a680994cb9ad0f136a7241`
- Branch: `research/lexical-generalization-01`
- Experiment: `experiments/06-integration/LEXICAL-EVAL/generalization-01/`
- Source: Universal Dependencies Spanish-GSD **UD 2.18**, tag `r2.18`,
  commit `6364fa8cf5420ff7156e6b383d25936d759c68a3`, tree
  `8e204a96b3b71ef276525f17728561c224ff081d`.

The previous A checkpoint remains in Git history and in `REPORT.md`; its
BLOCKED evidence is preserved. A2 applies the reviewer-authorized corrections and
completes the dataset.

## Final dataset

| Item | Value |
|---|---|---:|
| Records | 120 |
| Unique sentences | 100 |
| Single-word cases | 80 (8 strata × 10) |
| MWE pairs | 20 (40 records) |
| `tap_only` | 100 |
| `given_span` | 20 |
| Input bytes / SHA-256 | 47,434 / `50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e` |
| Metadata bytes / SHA-256 | 202,188 / `e9cc503a618b40f476915e07a4981ecbffa089f20933ed4abf251c17d91b5013` |
| Final manifest SHA-256 | `e81d026e87601e6c0a9590b99c317f72af1ef7180755e923c3414f8d76f3ea1f` |

**Publication split:** the full input, reviewer metadata, final manifest and
review ZIP are **local only** and are excluded from public Git history. The
public branch carries tooling, documentation, licence evidence, source
identifiers, non-sentence audit metadata and hashes.

Local dataset path:

```text
local-artifacts/run1/generalization-input.jsonl
local-artifacts/run1/reviewer-metadata.jsonl
local-artifacts/run1/generalization-input.manifest.json
```

Review ZIP:

```text
handoff/LEXICAL-GENERALIZATION-01-A2-dataset.zip
```

## A2 corrections

- `PRON_OBJECT_REFLEXIVE` keeps quota 10 but uses a normalized-surface cap of
  2 instead of the lemma cap. Canonical key:
  `unicodedata.normalize("NFC", surface).casefold()`.
- The pronoun inventory is `me, te, se, lo, la, los, las, le, les, nos, os`;
  stressed pronouns and pronouns inside an orthographic MWT are excluded.
- `Foreign=Yes` targets are excluded before ranking. Any foreign constituent of
  an MWT or any foreign member of an MWE excludes that candidate.
- Single-word fixed exclusion uses **all** annotated `deprel=fixed` endpoints,
  including fixed relations outside the eligible MWE set.
- Non-pronoun single-word strata keep the global lemma cap of 2.
- Original hash ranking, ordering, sentence length, previous-dev exclusion,
  UTF-16 offsets, Typo exclusion and MWE pairing rules are unchanged.

## Reproduce

```bash
git clone --branch r2.18 --depth 1 \
  https://github.com/UniversalDependencies/UD_Spanish-GSD.git .ud-source

python3 build_generalization.py --out-dir local-artifacts/run1
python3 build_generalization.py --out-dir local-artifacts/run2
python3 compare_a2_builds.py
python3 validate_generalization.py --dir local-artifacts/run1 --write-manifest
python3 validate_generalization.py --dir local-artifacts/run2 --write-manifest

python3 -m unittest test_generalization_core.py test_generalization_a2.py -v
python3 build_selection_differences.py
```

Both builds produced byte-identical input, metadata and manifests; both complete
validators passed. See `repro/reproducibility-a2.json`, `logs/` and
`REPORT-A2.md`.

## Public files

| File | Purpose |
|---|---|
| `build_generalization.py` | Complete A2 builder |
| `generalization_core.py` | CoNLL-U parser, offsets, fixed groups, hashing |
| `validate_generalization.py` | Complete-dataset validator; writes manifest after PASS |
| `generalization-input.schema.json` | Gold-free input schema |
| `selection-audit.json` | Counts, selected identifiers, pronoun distributions, rejections |
| `selection-protocol.json` | Corrected v2 protocol |
| `source-provenance.json` | Source revision, hashes, licence and local-only policy |
| `selection-differences.json` | A→A2 candidate changes and attribution |
| `repro/reproducibility-a2.json` | Two-build byte-identity evidence |
| `generalization-input.manifest.json` | Validated manifest with dataset hashes (no sentences) |
| `REPORT-A2.md` | Full handoff |
| `REPORT.md` | Historical A BLOCKED report |
| `tests/`, `logs/`, `licenses/` | Tests, run logs and attribution/licence evidence |

No full corpus, model, cache or virtual environment is committed.
