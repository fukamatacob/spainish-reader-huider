# LEXICAL-GENERALIZATION-01-A2 — dataset freeze completion

**Status:** READY FOR INDEPENDENT DATASET REVIEW

- Base A checkpoint: `e347317cd6f4e41ec54d57b4c344060dbe1596c5` / tree
  `7889a68553499a0b05a680994cb9ad0f136a7241`
- Branch: `research/lexical-generalization-01`
- Worktree: `ReaderHuider/worktrees/lexical-generalization-01`
- Experiment: `experiments/06-integration/LEXICAL-EVAL/generalization-01/`
- Source: UD Spanish-GSD 2.18, tag `r2.18`, commit
  `6364fa8cf5420ff7156e6b383d25936d759c68a3`, tree
  `8e204a96b3b71ef276525f17728561c224ff081d`.
- No Bergamot/SimAlign/dictionary inference, no English gold, no previous
  prediction or semantic-review access, no IKHOU interaction.

The A checkpoint remains in Git history and in `REPORT.md`; its BLOCKED evidence
is preserved. A2 applies the reviewer-authorized corrections.

## 1. Authorized corrections

1. **Pronoun diversity.** `PRON_OBJECT_REFLEXIVE` keeps quota 10 but uses a
   normalized-surface cap of 2 instead of the global lemma cap. Canonical key:
   `unicodedata.normalize("NFC", surface).casefold()`. The standalone unstressed
   inventory is `me, te, se, lo, la, los, las, le, les, nos, os`. Stressed
   pronouns and pronouns inside an MWT are excluded. UD lemma/FEATS/dependency
   annotations are preserved in reviewer metadata.
2. **Foreign targets.** `Foreign=Yes` targets are excluded before ranking. For an
   MWT, any constituent triggers exclusion; for an MWE, any member triggers
   exclusion. Unrelated foreign words in the sentence do not exclude it.
3. **Fixed exclusion.** Single-word targets are excluded if any syntactic token
   participates in any `deprel=fixed` edge, including both endpoints. This is
   independent of the smaller set of MWE-eligible fixed expressions.
4. **Preserved protocol.** Source, ranking prefix/serialization, stratum order,
   sentence length, exact sentence uniqueness, previous-dev overlap exclusion,
   UTF-16 coordinates, Typo exclusion, 8×10 single-word strata, 5 ADV + 5
   function words, 20 MWE expressions and paired modes are unchanged.
5. **Materialization.** The successful path now emits the complete 120-record
   input, separate reviewer metadata and a validated final manifest. The A
   blocker remains historically documented.

## 2. Composition

| Item | Count |
|---|---:|
| Records | **120** |
| Unique sentences | **100** |
| Single-word cases | **80** (8 strata × 10) |
| MWE pairs | **20** (40 records) |
| `tap_only` | **100** |
| `given_span` | **20** |
| `GEN-0001..GEN-0080` | single-word, stratum order |
| `GEN-0081..GEN-0120` | MWE pair, `tap_only` then `given_span` |

| Stratum | Selected |
|---|---:|
| NOUN | 10 |
| ADJ | 10 |
| VERB_FIN_IND | 10 |
| VERB_FIN_OTHER | 10 |
| VERB_NONFIN_NO_CLITIC | 10 |
| VERB_ATTACHED_CLITIC | 10 |
| PRON_OBJECT_REFLEXIVE | 10 |
| ADV_FUNCTION (5 ADV + 5 function) | 10 |
| MWE_FIXED pairs | 20 |

Every MWE pair has identical sentence text and identical tap offsets; the
`given_span` member is the complete expression span. No duplicate sentence
occurs outside the 20 intentional pairs.

## 3. Source and eligibility

Source files verified:

| File | Sentences | SHA-256 |
|---|---:|---|
| `es_gsd-ud-train.conllu` | 14,186 | `9e527de0e45dca4a8ef00105a3ebd102da941964b35f01916a6baa6288130f7b` |
| `es_gsd-ud-dev.conllu` | 1,400 | `704fb19afc0a34cff476e1a70351b7026c4364f862e8e8388b02873852567c22` |
| `es_gsd-ud-test.conllu` | 427 | `ecce253f44bffaa9803ae7ec0c10911c13e4f1fc3cb439dbd1db2cebe0a12741` |

| Filter | Count |
|---|---:|
| Total source sentences | 16,013 |
| Invalid control/format character | 7 |
| Length outside 5–35 orthographic surface tokens | 3,636 |
| Exact previous-dev overlap | 0 |
| Eligible sentences | 12,370 |
| Unique eligible sentence texts | 12,292 |

Candidate construction rejected 2,633 fixed-relation targets, 151 foreign
targets, 20 pronouns outside the inventory and 648 Typo targets.

## 4. Pronoun distribution (new surface cap)

Eligible pronoun counts by normalized surface:

```text
se 2880, le 323, lo 284, me 239, la 121, nos 118, te 94, les 79, los 60,
las 23, os 17
```

Eligible counts by UD lemma:

```text
él 3770, yo 357, tú 111
```

The theoretical maximum under the surface cap is **22** (11 surfaces × 2), above
the required 10. The selected distribution is:

```text
surface:    le 1, les 2, lo 1, me 1, nos 2, se 2, te 1
lemma:      él 6, yo 3, tú 1
dependency: expl:pv 4, obj 2, obl:arg 4
```

Selected FEATS combinations are preserved in `selection-audit.json` under
`single_strata.PRON_OBJECT_REFLEXIVE.selected_feats_distribution`. Five
candidates were rejected during pronoun selection by the surface cap; no lemma
cap was applied to this stratum.

## 5. Foreign and fixed filters

- `foreign_target` construction rejections: **151**.
- MWE foreign-member rejections: **0** (the selected MWE set is identical to A).
- All-fixed-edge endpoint exclusions: **2,633** candidate targets.
- `pronoun_outside_inventory`: **20** (stressed or otherwise outside the approved
  inventory).
- MWE selection remains 20 distinct normalized expressions, 1,195 raw
  candidates, 141 distinct surfaces, 10 duplicate-expression skips.

## 6. Selection differences A → A2

`selection-differences.json` records 73 common single-word candidates, 3 removed
and 7 added; all 20 MWE expressions are common.

| Attribution | Count |
|---|---:|
| Authorized pronoun surface cap | 6 (1 removed, 5 added) |
| Authorized expanded fixed exclusion | 1 removed |
| Authorized Foreign=Yes filter | 1 removed |
| Deterministic downstream sentence reuse | 2 (1 fixed replacement, 1 foreign replacement) |

The removed fixed target was `Alrededor`; the removed foreign target was `Let`.
The pronoun changes are the intended effect of replacing the lemma cap with the
surface cap. MWE selection is unchanged.

## 7. Dataset hashes

| Artifact | Bytes | SHA-256 |
|---|---:|---|
| `generalization-input.jsonl` | 47,434 | `50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e` |
| `reviewer-metadata.jsonl` | 202,188 | `e9cc503a618b40f476915e07a4981ecbffa089f20933ed4abf251c17d91b5013` |
| `generalization-input.manifest.json` | — | `e81d026e87601e6c0a9590b99c317f72af1ef7180755e923c3414f8d76f3ea1f` |
| `selection-audit.json` | — | `48ee33363b214245106b50a8304179b97b7bcfc983c5186a786ed0fe8df5abd4` |
| `selection-protocol.json` | — | `f8aad04e11e85c9365cc38ef188c9acfdd5321e813db72325929ea62e764527f` |
| `source-provenance.json` | — | `cfa74f7859dadf99f72ea3c18e97ae7e56e102a6f13942011e2e07e7e505e14a` |

The final manifest records source revision, source file hashes, input/metadata
hashes, counts, pronoun distributions, tooling hashes and validator evidence.
It contains no sentences.

## 8. Validation and reproducibility

Two complete builds into fresh directories produced **byte-identical**
`generalization-input.jsonl`, `reviewer-metadata.jsonl`, manifests, audit,
protocol, provenance and build metadata. Both complete-dataset validations
returned OK and wrote identical manifests.

```text
python3 build_generalization.py --out-dir local-artifacts/run1
python3 build_generalization.py --out-dir local-artifacts/run2
python3 compare_a2_builds.py
python3 validate_generalization.py --dir local-artifacts/run1 --write-manifest
python3 validate_generalization.py --dir local-artifacts/run2 --write-manifest
python3 -m unittest test_generalization_core.py test_generalization_a2.py -v
```

- 19 tests: OK (9 original A tests + 10 A2 tests).
- Complete validator run 1: OK; run 2: OK.
- Validator checks actual JSONL against pinned source, annotations, protocol,
  UTF-16/combining boundaries, strata, caps, foreign/fixed exclusions, MWE
  pairing, sentence uniqueness and manifest hashes.
- Reproducibility evidence: `repro/reproducibility-a2.json`.
- Logs: `logs/build-a2-run1.txt`, `build-a2-run2.txt`,
  `validate-a2-run1.txt`, `validate-a2-run2.txt`, `tests-a2.txt`.

## 9. Publication and handoff

The upstream corpus distinguishes annotation licensing from rights to the
underlying sentence text. The full dataset is therefore **local only**:

- `local-artifacts/run1/generalization-input.jsonl`
- `local-artifacts/run1/reviewer-metadata.jsonl`
- `local-artifacts/run1/generalization-input.manifest.json`
- `handoff/LEXICAL-GENERALIZATION-01-A2-dataset.zip`

The public branch contains only publication-eligible tooling, documentation,
licence evidence, source identifiers, non-sentence audit metadata and hashes.
No full corpus, input JSONL, reviewer metadata or sentence-bearing artifact is in
public Git history.

Exact Git diff from A to A2 is available with:

```bash
git diff e347317cd6f4e41ec54d57b4c344060dbe1596c5..<A2_HEAD>
```

A copy (`A2-GIT-DIFF.txt`) and SHA-256 sums are inside the local review ZIP.

**STOP — READY FOR INDEPENDENT DATASET REVIEW.**
