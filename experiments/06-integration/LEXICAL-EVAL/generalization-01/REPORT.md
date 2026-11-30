# LEXICAL-GENERALIZATION-01-A — BLOCKED report

**Status:** BLOCKED — the fixed single-word pronoun quota cannot be satisfied
under the required lemma cap. No final dataset was emitted.

- Base: `993103065936721fb641ab5bf52dd601677c9b40` / tree
  `18baa536e5c72169f544c952bcfd8d480e0779d7`
- Branch: `research/lexical-generalization-01`
- Worktree: `ReaderHuider/worktrees/lexical-generalization-01`
- Experiment: `experiments/06-integration/LEXICAL-EVAL/generalization-01/`
- Source: Universal Dependencies Spanish-GSD, **UD 2.18**, tag `r2.18`
- Source commit / tree: `6364fa8cf5420ff7156e6b383d25936d759c68a3` /
  `8e204a96b3b71ef276525f17728561c224ff081d`

## 1. Scope and isolation

This stage was to prepare a fresh, source-independent development input only.
No Bergamot, SimAlign, dictionary, tokenizer, prompt or other model was run. No
English translation, expected lexical answer or English span annotation was
created. No gold, previous predictions, previous extracted spans or semantic
review error list was read. IKHOU-RECOVERY-01 was not accessed.

## 2. Pinned source

| Item | Value |
|---|---|
| Repository | `https://github.com/UniversalDependencies/UD_Spanish-GSD` |
| Release | UD 2.18 (tag `r2.18`) |
| Commit | `6364fa8cf5420ff7156e6b383d25936d759c68a3` |
| Tree | `8e204a96b3b71ef276525f17728561c224ff081d` |
| Documentation | `https://universaldependencies.org/treebanks/es_gsd/index.html` |
| Licence | CC BY-SA 4.0 |
| Train file | `es_gsd-ud-train.conllu`, 14,186 sentences, SHA-256 `9e527de0e45dca4a8ef00105a3ebd102da941964b35f01916a6baa6288130f7b` |
| Dev file | `es_gsd-ud-dev.conllu`, 1,400 sentences, SHA-256 `704fb19afc0a34cff476e1a70351b7026c4364f862e8e8388b02873852567c22` |
| Test file | `es_gsd-ud-test.conllu`, 427 sentences, SHA-256 `ecce253f44bffaa9803ae7ec0c10911c13e4f1fc3cb439dbd1db2cebe0a12741` |

The source clone is local and ignored; the full corpus is not committed. Licence,
README and CC BY-SA 4.0 text are preserved in `licenses/`; attribution is in
`ATTRIBUTION.md` and `source-provenance.json`.

## 3. Eligibility and parsing

The builder parsed all 16,013 source sentences and verified exact orthographic
surface-to-`# text` mapping, CoNLL-U MWT structure, `SpaceAfter=No`, code-point
to UTF-16 conversion, and fixed-expression components.

| Filter | Count |
|---|---:|
| Source sentences | 16,013 |
| Invalid control/format character (`Cc/Cf/Cs`) | 7 |
| Outside 5–35 orthographic surface tokens | 3,636 |
| Exact overlap with previous frozen dev input | 0 |
| Eligible sentences | 12,370 |
| Unique eligible sentence texts | 12,292 |

Sentence length counts every orthographic surface token, including punctuation;
an MWT counts as one surface token. Previous dev input was read only for exact
`sentence` overlap (97 unique texts, frozen SHA-256
`55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725`).

## 4. MWE selection

MWE selection ran first, using connected components of `deprel=fixed` edges.
Each expression was required to be contiguous, 2–5 orthographic words, fully
accounted for at surface level, and to have a non-head lexical tap.

| Metric | Count |
|---|---:|
| Raw MWE candidates | 1,195 |
| Distinct normalized expression surfaces | 141 |
| Selected pairs | 20 |
| Rejected during greedy selection | 10 duplicate expression |
| Required pairs | 20 |
| Selected records | 40 (`tap_only` + `given_span`) |

The 20 selected expressions and their taps are listed in
`selection-audit.json` under `mwe.selected_candidates`. They include ordinary
fixed sequences such as `sin embargo`, `mientras que`, `debido a`,
`con respecto a` and `hoy en día`. `UD fixed` is only the selection mechanism;
boundary and lexical relevance remain subject to independent review.

## 5. Single-word strata and the blocker

Seven strata reached 10/10. The pronoun stratum reached only 6/10.

| Stratum | Candidates | Selected | Required | Rejections |
|---|---:|---:|---:|---|
| NOUN | 46,762 | 10 | 10 | — |
| ADJ | 15,225 | 10 | 10 | — |
| VERB_FIN_IND | 12,402 | 10 | 10 | 1 lemma cap |
| VERB_FIN_OTHER | 771 | 10 | 10 | 2 lemma cap |
| VERB_NONFIN_NO_CLITIC | 8,223 | 10 | 10 | 1 sentence reuse |
| VERB_ATTACHED_CLITIC | 737 | 10 | 10 | — |
| PRON_OBJECT_REFLEXIVE | 4,253 | **6** | **10** | **4,214 lemma cap; 33 sentence reuse; 4 missing** |
| ADV_FUNCTION | ADV 6,943; FUNC 80,331 | 10 (5+5) | 10 | — |

Candidate construction excluded 2,425 tokens participating in fixed
expressions and 648 tokens marked `Typo=Yes`.

### Exact missing quota

`selection-audit.json`:

```json
{
  "stratum": "PRON_OBJECT_REFLEXIVE",
  "required": 10,
  "selected": 6,
  "missing": 4,
  "theoretical_max_under_cap": 6,
  "cause": "Only normalized UD lemmas tú, yo, él are available; with max 2 per lemma the theoretical maximum is 6, below the required 10."
}
```

Across all eligible sentences (before MWE sentence exclusion), the pronoun
candidate lemmas are:

```text
él  3780
yo   364
tú   114
```

The required maximum is two occurrences of the same normalized UD lemma across
the 80 single-word cases. Three lemmas × 2 = **6 maximum**, so **4 cases are
structurally impossible**. After the 20 MWE sentences are excluded the counts
are él 3,776 / yo 364 / tú 113, with the same maximum 6; the builder selected
6. The 6 selected pronoun cases are in `selection-audit.json` under
`single_strata.PRON_OBJECT_REFLEXIVE.selected_candidates`.

This is not a parser or corpus-size shortage. It is caused by UD Spanish-GSD
using the personal-pronoun lemma `él` for all third-person clitics and similar
lemma collapse for first/second person. Applying the required lemma cap to that
stratum makes a 10-case quota mathematically impossible.

## 6. Projected totals and missing output

| Metric | Projected | Required | Missing |
|---|---:|---:|---:|
| Single-word records | 76 | 80 | 4 |
| MWE pairs | 20 | 20 | 0 |
| MWE records | 40 | 40 | 0 |
| Total records | 116 | 120 | 4 |
| Unique sentences | 96 | 100 | 4 |
| `tap_only` | 96 | 100 | 4 |
| `given_span` | 20 | 20 | 0 |

Because the composition is incomplete, the builder did **not** emit:

- `generalization-input.jsonl`;
- `reviewer-metadata.jsonl`;
- a final `generalization-input.manifest.json`;
- any `GEN-0001…GEN-0120` dataset.

`generalization-input.schema.json` preserves the intended model-visible contract
for a future corrected task. `selection-audit.json` preserves the selected
candidates and rejection counts so the blocker can be reproduced.

## 7. Determinism and validation

Two independent builds from the same pinned source produced byte-identical
`selection-audit.json`, `selection-protocol.json` and `source-provenance.json`:

```text
selection-audit.json        b7262f4d5d62e0590fe7100997d9e2e2548b572be3833dc2cd0afd5f5bdc0e5b
selection-protocol.json     b112154da2fca0f08708d8f72fc67ae484adc674167f7ef4c38fac7641ce8d7d
source-provenance.json      c4b713487b223293d659ecdaf7ca3f9f29f1726cc4b9fbbc2948c4ec17fbd6d9
```

Both builds exited with code 3 and printed the same missing quota. Evidence:
`repro/reproducibility.json`, `logs/build-run1.txt`, `logs/build-run2.txt`.

Core tests (9) cover MWT surface handling, `SpaceAfter=No`, combining marks,
supplementary Unicode, split-surrogate rejection, fixed expressions, hashing,
normalization and lemma-cap arithmetic:

```text
python3 -m unittest test_generalization_core.py -v
# 9 tests, OK
```

The independent blocked-audit validator re-parses the source and recomputes the
eligibility and pronoun lemma counts, then checks the audit, protocol,
provenance and two-run determinism:

```text
python3 validate_blocked_audit.py
# OK: PRON_OBJECT_REFLEXIVE 10 required, 6 selected, 4 missing
```

No complete-dataset validator was run because no complete dataset exists; it
would have no valid 120-record input to accept.

## 8. Publication and handoff

The source checkout and full corpus are not committed. This checkpoint contains
tooling, source identifiers, counts, selected candidate IDs/forms and licence
evidence only; it contains no complete corpus sentences. The source is CC BY-SA
4.0 with attribution and share-alike notices in `ATTRIBUTION.md`,
`source-provenance.json` and `licenses/`.

**Decision required from the technical lead:** the fixed pronoun quota, the
lemma cap, or the pronoun stratum definition must change before a complete
120-record dataset can be built without violating the task. The builder was
intentionally not relaxed.

## 9. Artifact hashes

| Artifact | SHA-256 |
|---|---|
| `selection-audit.json` | `b7262f4d5d62e0590fe7100997d9e2e2548b572be3833dc2cd0afd5f5bdc0e5b` |
| `selection-protocol.json` | `b112154da2fca0f08708d8f72fc67ae484adc674167f7ef4c38fac7641ce8d7d` |
| `source-provenance.json` | `c4b713487b223293d659ecdaf7ca3f9f29f1726cc4b9fbbc2948c4ec17fbd6d9` |
| `generalization-input.schema.json` | `3139d99fbf8b630a95e7d679b6cbeb368c86c012d09d97637325c9cbacaab83b` |
| `build_generalization.py` | `d45a2cdaf1dcfc4ed2f1e5b7381cae25402b83191fc807d6e0e03aa3ca872591` |
| `generalization_core.py` | `f1c9c85d465e711932941306f902dd7ca92166454d5283b91f02d96406e38d02` |
| `validate_blocked_audit.py` | `e4d776f2b9c6ca25167808aadd4f095a20bf8630d961ef6d687e349cd2ca5149` |
| `test_generalization_core.py` | `fd787a2f6d9c84264e230fbddf262c1672d566fd3afe97fbc8189a601729712f` |
| `repro/reproducibility.json` | `c048b7d10c0766298e144b32150dbf8f9ab6adcd2c066e4ccf342bb81a7dffb8` |

**STOP — BLOCKED, NOT READY FOR DATASET REVIEW.**
