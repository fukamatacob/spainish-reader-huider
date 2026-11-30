# MWE-SOURCE-UNIT-01 — dictionary-based source span candidates

**Status:** READY FOR INDEPENDENT MWE REVIEW

- Base: `0e148bdc80c9ad2f74916a877682333b2f9d7577` / tree
  `2be3757ad17a6743ad7d1c6d1761614be1218f1c`
- Branch: `research/mwe-source-unit-01`
- Experiment: `experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/`
- Database: PoC 02 research SQLite, 2,159,194,112 B,
  SHA-256 `07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9`
- Input: accepted A2 tap-only projection, 100 records,
  projection SHA-256 `8652dc300ff19472afa9ea39f645472b5ce67dd7e0122c734c6f0f9cd1b2170d`

This is a source-side candidate-generation diagnostic. It does not perform MT,
alignment, WSD, linguistic scoring or Android work.

## Inventory configurations

- **E:** `expressions` table, source-backed, at least two lexical tokens, explicit
  `pos='name'` excluded.
- **F:** multiword `forms` linked through `form_lexemes` to lexemes with
  dictionary senses, at least two lexical tokens, explicit PROPN annotations and
  forms linked to PROPN lexemes excluded.
- **U:** E ∪ F, preserving every source entry and provenance.

## Fixed baselines

- **UNIQUE:** one distinct span → selected; none → tap-only; multiple → ambiguous.
- **LONGEST:** maximum lexical-token count; unique max → selected; tie →
  ambiguous; none → tap-only.

No confidence is claimed.

## Results at a glance

| Config | NO_CANDIDATE | UNIQUE | MULTIPLE |
|---|---:|---:|---:|
| E | 98 | 2 | 0 |
| F | 75 | 21 | 4 |
| U | 75 | 21 | 4 |

Six prediction files × 100 records; three candidate evidence files × 100
records. Optimized trie and exhaustive token-sequence matching agree on all
100 cases and all three inventories. Two complete runs are semantically
identical.

## Reproduce

```bash
python3.11 -m venv .venv
.venv/bin/pip install -r requirements.lock

.venv/bin/python prepare_input.py
.venv/bin/python run_experiment.py --out-dir local-artifacts/run1 --run-label run1
.venv/bin/python run_experiment.py --out-dir local-artifacts/run2 --run-label run2
.venv/bin/python validate_results.py --dir local-artifacts/run1
.venv/bin/python validate_results.py --dir local-artifacts/run2
.venv/bin/python compare_runs.py --run1 local-artifacts/run1 --run2 local-artifacts/run2
.venv/bin/python -m unittest test_mwe_source.py -v
```

The database, sentence-bearing input, inventories, candidates and predictions
are local-only. Public Git carries tooling, synthetic tests, documentation,
aggregate metrics, hashes and provenance metadata only.

See `REPORT.md` for counts, resource measurements, limitations and validation.
