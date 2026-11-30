# LEXICAL-GENERALIZATION-01-A — BLOCKED

**Status:** BLOCKED — fixed pronoun quota is unsatisfiable under the frozen
lemma cap. No final dataset was emitted.

- Base: `993103065936721fb641ab5bf52dd601677c9b40` / tree
  `18baa536e5c72169f544c952bcfd8d480e0779d7`
- Branch: `research/lexical-generalization-01`
- Experiment: `experiments/06-integration/LEXICAL-EVAL/generalization-01/`
- Source: Universal Dependencies Spanish-GSD **UD 2.18**, tag `r2.18`,
  commit `6364fa8cf5420ff7156e6b383d25936d759c68a3`, tree
  `8e204a96b3b71ef276525f17728561c224ff081d`.

## Blocker

`PRON_OBJECT_REFLEXIVE` requires 10 cases, but the eligible UD pronoun targets
have only three normalized UD lemmas:

```text
él  3780 candidates
yo   364 candidates
tú   114 candidates
```

With the required maximum of two occurrences per normalized lemma, the
theoretical maximum is **6**, not 10. The missing quota is **4 cases** (and
therefore 4 of the required 100 unique sentences). The builder does not relax
the cap, alter strata, substitute other pronouns or choose another corpus.

Projected composition if all other strata are accepted:

```text
single-word selected       76 / 80
MWE pairs selected         20 / 20
projected records         116 / 120
projected unique sentences 96 / 100
projected tap_only         96
projected given_span       20
```

Exact evidence: `selection-audit.json`, `selection-protocol.json`,
`source-provenance.json`, `repro/reproducibility.json`.

## What is and is not present

Present:

- deterministic CoNLL-U parser and selection builder;
- pinned source provenance and licence/attribution evidence;
- full eligibility counts, per-stratum candidate counts, selected candidate
  identifiers and rejection reasons;
- 20 selected MWE expressions and 76 selected single-word cases in the audit;
- two byte-identical build runs;
- core parser/MWT/offset/fixed-expression tests;
- independent blocked-audit validator.

Not present by design:

- no `generalization-input.jsonl`;
- no `reviewer-metadata.jsonl`;
- no complete manifest for a 120-record dataset;
- no English translations, gold, model runs or inference.

The intended model-visible schema is preserved as
`generalization-input.schema.json` for a future corrected task.

## Reproduce the blocker

```bash
git clone --branch r2.18 --depth 1 \
  https://github.com/UniversalDependencies/UD_Spanish-GSD.git .ud-source

python3 build_generalization.py --out-dir repro/run1
python3 build_generalization.py --out-dir repro/run2
python3 compare_builds.py

python3 -m unittest test_generalization_core.py -v
python3 validate_blocked_audit.py
```

The builder exits with code **3** and prints the missing quota. Both runs emit
byte-identical `selection-audit.json`, `selection-protocol.json` and
`source-provenance.json`; see `repro/reproducibility.json`.

## Files

| File | Purpose |
|---|---|
| `build_generalization.py` | Deterministic builder; stops before final output on quota failure |
| `generalization_core.py` | CoNLL-U parser, surface/UTF-16 mapping, fixed groups, hashing |
| `selection-audit.json` | Exact counts, selected candidates, rejection reasons, missing quota |
| `selection-protocol.json` | Frozen selection protocol and ID assignment |
| `source-provenance.json` | Source revision, file hashes, licence and attribution |
| `generalization-input.schema.json` | Intended gold-free input schema (not emitted) |
| `validate_blocked_audit.py` | Recomputes the blocker from the pinned source |
| `test_generalization_core.py` | Parser, MWT, SpaceAfter, UTF-16, fixed-group tests |
| `repro/` | Two-run determinism evidence |
| `logs/` | Build, test and validation logs |
| `licenses/` | UD-Spanish-GSD licence, README and CC BY-SA 4.0 text |
| `ATTRIBUTION.md` | Source attribution and licence notice |
| `REPORT.md` | Full blocked handoff |

No full corpus, model, cache or virtual environment is committed. Only tooling,
source identifiers, counts and word-form metadata are public in this checkpoint.
