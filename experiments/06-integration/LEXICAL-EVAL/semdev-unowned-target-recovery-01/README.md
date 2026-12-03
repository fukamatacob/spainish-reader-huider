# SEMDEV-UNOWNED-TARGET-RECOVERY-01

**Status:** READY FOR REVIEW — research only. No product change, no merge, no
model or extractor change.

Task: [#121](https://github.com/fukamatacob/spainish-reader-huider/issues/121).
Research base: `a86609833f079e0af59d7e7691a47588165df7cf`
(historical H `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb`).
Branch: `research/semdev-unowned-target-recovery-01`.

One fixed hypothesis, no variants and no tuning: recover **globally unowned
lexical target words** by reverse cosine agreement over the **saved** #104
vectors, then feed the union of original and recovered word pairs to the
**unchanged** extractor with the original U-LONGEST source indices.

This directory is the only change on the branch.

## What was run

- Input: private `ARGMAX-SEMDEV-TECHNICAL-EVIDENCE.zip`, SHA-256
  `f2364b7dcc0b62e9ba00c25cea515f70fcaff37c12748425bb0ac24db0e0fbd5`
  (49,098,017 B), `stage-b-run1/records.jsonl` SHA-256
  `bee7e5a5c5f87c709dc119123ce76f2fa5e8a2b4927cf203f0656549cbc01bd9`.
- 120 NPZ tensor files verified against `alignment.tensors.path` /
  `alignment.tensors.sha256` and every per-array dtype, shape and content hash.
- Frozen `simalign_core.py` extractor
  `cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080`
  (blob `858459545fafbc73e73dec6f0508c423227c177e`) — hashed at import and
  refused on mismatch. Not modified.
- Accepted #104 runner `e2912c97399ad03a23100266e866ee8054c91fb0`, entry
  script `565f75cae637bff52cae6b5c3ec1f6293ed42621181cd5c792125651978a4332` —
  read only, not modified.
- **No new inference.** 0 ONNX sessions, 0 MT requests, no model load, no new
  package. Only saved vectors and saved records.

### Baseline reproduction (required gate)

| Check | Result |
|---|---|
| Records + input aggregate hash | PASS (120 rows, `bb1750fb…`) |
| NPZ file and per-array hashes | PASS (120/120) |
| Replayed mutual ArgMax BPE links == `bpe_inter_pairs` | PASS 120/120 |
| Replayed word pairs == `word_inter_pairs` | PASS 120/120 |
| Unchanged extractor == recorded extraction | PASS 120/120 (97 OK, 23 ABSTAIN, 0 ERROR) |

No mismatch occurred, so no repair path was needed or taken.

## Candidate contract (as implemented)

1. A target **word** is eligible only if it is lexical and has **no incoming
   edge** in the original `word_inter_pairs`. Owned targets are never
   reassigned; punctuation never acquires an owner.
2. Similarity is the pinned SimAlign one:
   `(cosine_similarity(source_post_slice, target_post_slice) + 1) / 2`, with
   distortion 0.0, on the saved float32 slices.
3. For **each** BPE piece of the target word, the maximum over all source BPE
   pieces must be finite and **strictly positive**. All tied maximizing source
   positions must project to exactly **one** lexical source word, and every
   piece must agree on that same source word. Absent, ambiguous, non-lexical,
   non-positive or divergent evidence rejects the target.
4. Added edges are exactly `(source_word, target_word)` from a single
   simultaneous pass in ascending target order. Original pairs are preserved,
   there are no chains, no gap relaxation, no alternate extractor, no source
   selection change, no position/case rules and no score threshold other than
   positivity.
5. Pairs are merged, sorted and passed to the unchanged
   `extract_target_span` with the original `selected_source_indices`.

## Results (technical extraction only)

| Metric | Baseline | Candidate |
|---|---:|---:|
| OK | 97 | 100 |
| ABSTAIN | 23 | 20 |
| ERROR | 0 | 0 |
| Globally unowned lexical targets considered | — | 287 |
| Recovered targets | — | 270 |
| Recovered cases | — | 105 |
| Rejected targets | — | 17 (9 `DIVERGENT_PIECE_OWNERS`, 8 `SOURCE_NOT_LEXICAL`) |
| Changed status | — | 7 |
| Changed designated primary | — | 13 |

New OK from ABSTAIN: `SD01-0051`, `SD01-0059`, `SD01-0093`, `SD01-0103`,
`SD01-0114`. New ABSTAIN from OK: `SD01-0033`, `SD01-0092` (both now
`DISCONTIGUOUS_TARGET_ALIGNMENT`).

All 13 changed cases, with token indices (no corpus or MT text):

| Case | Published diagnosis | Baseline retained target indices | Candidate retained target indices | Technical change |
|---|---|---|---|---|
| SD01-0010 | — | `[18]` | `[18,19]` | primary extended |
| SD01-0028 | OVERT | `[9]` | `[8,9]` | primary extended |
| SD01-0033 | — | `[6]` | `[6,22]` | OK → ABSTAIN (discontiguous) |
| SD01-0043 | — | `[24]` | `[24,25]` | primary extended |
| SD01-0051 | MT_DEFECT | `[22,24]` | `[22,23,24]` | ABSTAIN → OK (gap filled) |
| SD01-0059 | OVERT_SPLIT | `[]` | `[4]` | ABSTAIN → OK |
| SD01-0074 | — | `[3]` | `[3,4]` | primary extended |
| SD01-0092 | — | `[2]` | `[2,4]` | OK → ABSTAIN (discontiguous) |
| SD01-0093 | OVERT | `[]` | `[2]` | ABSTAIN → OK |
| SD01-0103 | OVERT | `[]` | `[40]` | ABSTAIN → OK (single token) |
| SD01-0106 | OVERT | `[5]` | `[4,5]` | primary extended |
| SD01-0114 | OVERT | `[0,2]` | `[0,1,2]` | ABSTAIN → OK (gap filled) |
| SD01-0117 | OVERT | `[31,32]` | `[31,32,33,34]` | primary extended |

The designated primary strings are kept only in ignored `local-artifacts/` and
are not reproduced in this public directory.

### Coverage of the ten published OVERT cases

6 of 10 changed, 4 of 10 unchanged. The four misses have two distinct causes:

- `SD01-0015` (needed target `23`) and `SD01-0068` (needed target `12`): the
  target **was** recovered, but its reverse-maximum source word is outside the
  selected U-LONGEST unit (selected `[9]` in both; owners `2` and `12`
  respectively), so the frozen extractor still abstains. Recovery cannot fix a
  source-selection mismatch by design.
- `SD01-0024` (needed `27,28`) and `SD01-0061` (needed `28,29`): those targets
  are **already owned** by other source words (`31,33` and `25,26`
  respectively). The fixed contract forbids reassignment, so the candidate
  correctly left them alone. `SD01-0061` target `30` stayed owned by selected
  source `27`, unchanged.

`SD01-0024` and `SD01-0061` are the two cases the upstream diagnosis flagged as
"missing tokens already linked to other Spanish words"; `SD01-0015`/`0068` are
the "all missing tokens globally unowned" cases that the selection boundary
still blocks.

This is a measured outcome, not the theoretical 10-case ceiling. Recovering a
target index is necessary but not sufficient: the edge must attach to a source
word inside the selected unit, and the contract forbids taking a target away
from an existing owner.

## What this does and does not show

- It shows the fixed reverse-agreement rule is deterministic, contract-faithful
  and produces 13 changed extraction results with 0 errors on frozen vectors.
- It does **not** show a semantic gain. Correctness is not scored here; the
  frozen rubric, sealed baseline and oracle spans belong to the independent TL
  review.
- Four changed cases were previously `CORRECT` with a different preferred span
  (`0010`, `0043`, `0074`, `0117`), so a primary change is not automatically an
  improvement; it can equally be a regression. The acceptance thresholds (`≥4`
  net CORRECT, `≤1` prior-CORRECT regression) can only be judged after that
  adjudication.
- `SD01-0059` is an `OVERT_SPLIT` case where the diagnosis warned about an
  external negation; its new `OK` result is exactly the kind of output that
  needs semantic review, not acceptance by metric alone.
- Only saved mBERT vectors were used. This is not evidence about a real
  re-run aligner, a different model, or a production pipeline.
- Two technical regressions exist and are reported, not hidden:
  `SD01-0033` and `SD01-0092` moved OK → ABSTAIN. In both, one recovered edge
  attached far from the baseline-linked token, so the unchanged extractor saw an
  internal lexical gap and abstained. Their published sealed verdicts were
  `UNSUPPORTED_GLOSS`, i.e. the old `OK` output was already judged unsupported,
  but the abstention is still a coverage loss that the TL review must weigh.
- `SD01-0051` (diagnosis `MT_DEFECT`) and `SD01-0059` (`OVERT_SPLIT`) gained an
  `OK` span. Neither is evidence of correctness: the diagnosis explicitly said
  gap repair alone does not fix `0051` and that `0059` crosses an external
  negation.

## Files

| File | Contents |
|---|---|
| `adapter.py` | Validation, pinned similarity, mutual ArgMax replay, recovery rule, extractor call |
| `test_adapter.py` | 26 synthetic tests on the real adapter functions |
| `replay.py` | Deterministic 120-case replay; writes text-free evidence |
| `evidence/summary.json` | Aggregate metrics, pins, environment, output hashes |
| `evidence/baseline-records.jsonl` | Per-case reproduced baseline (no text) |
| `evidence/candidate-records.jsonl` | Per-case original/candidate pairs, added edges, per-piece maxima and tie owners, reject reasons, changed spans, hashes (no text) |
| `evidence/transitions.json` | The 13 changed cases with published verdicts and diagnosis class |
| `evidence/overt-technical-change.json` | The ten published OVERT cases, changed/unchanged |
| `evidence/tests.txt` | Test run output |
| `evidence/replay.stdout.txt`, `evidence/replay.stderr.txt` | Exact run output and exit |

`local-artifacts/` (ignored, never committed) holds the same per-case records
with the designated primary translation strings, for the owner/TL only.

## Reproduce

```bash
PY=../aligner-compact-01/.venv-onnx/bin/python   # Python 3.11.14, NumPy 1.26.4, scikit-learn 1.5.2
$PY -m unittest test_adapter -v
$PY replay.py --local-dir local-artifacts
```

`--evidence-root` defaults to the private archive location; nothing writes into
it. A second run produced byte-identical output.

Environment used: Python 3.11.14 (macOS 26.5.2 arm64), NumPy 1.26.4,
scikit-learn 1.5.2, SciPy 1.13.1 — the existing `aligner-compact-01`
`.venv-onnx`. No package was installed.

### Verification recorded

| Command | Exit | Result |
|---|---:|---|
| `py -m unittest test_adapter -v` | 0 | 26 tests OK (`evidence/tests.txt`) |
| `py replay.py --local-dir local-artifacts` | 0 | baseline 120/120, candidate 100 OK / 20 ABSTAIN / 0 ERROR (`evidence/replay.stdout.txt`) |
| repeat `replay.py` + `cmp` | 0 | byte-identical `candidate-records.jsonl` and `summary.json` |
| `shasum -a 256 -c evidence/SHA256SUMS.txt` | 0 | all 8 evidence files OK |
| staged tree scan | — | no `.zip`, `.npz`, `.venv`, `local-artifacts`, sentence or MT field |

## Limits and provenance

- Source corpus: UD Spanish-AnCora r2.17
  (`f503b2dfb4bca0a4224668ca31a24f5b9092bd63`, CC BY 4.0 treebank); underlying
  news-text redistribution rights remain unresolved (#99). No sentence, MT text
  or primary translation string is published here.
- SEMDEV is an exposed development set, not a blind holdout. No holdout, gold or
  reference file was read by `adapter.py`, `test_adapter.py` or `replay.py`.
- Semantic comparison against baseline was not performed by this executor.
  Ready for independent TL review; no auto-adoption.
