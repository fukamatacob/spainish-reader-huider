# REVIEW — LEXICAL-EVAL-FREEZE-01: frozen development input v1

Reviewer: **pending independent lexical-eval reviewer**
Date: 30 November 2026
Task: LEXICAL-EVAL-FREEZE-01
Base: `73a17053500bc125bbfac6ef96aa7750a40a0b32` / tree
`9aea6fd2022195996212065515e573ca94dd9dd3`
Branch: `research/lexical-eval-freeze-01`
Mode: read-only review; corrections require a separate assignment.

## 1. Scope

Review the frozen development input for `DICT-XS-DESKTOP-01` and
`BERGAMOT-DESKTOP-01`, not engine quality. No dict-xs or Bergamot result exists
yet, and no model was run for this checkpoint.

Artifacts:

- `dev-input.jsonl` — 120 target occurrences;
- `dev-gold-draft.jsonl` — draft gold, all `UNREVIEWED`;
- `provenance.json` — source pages, revisions, licences, body hashes;
- `dev-input.manifest.json` — freeze hashes;
- `schemas/` — input, gold-draft and prediction schemas;
- `tools/validate_dev_set.py` — offset/schema/gold/manifest validator;
- `REPORT.md`, `METRICS.md`, `PREDICTIONS.md`, `SELECTION.md`.

## 2. Acceptance criteria

| Criterion | Status | Evidence / required check |
|---|---|---|
| Exactly 120 cases, 110 single-word, 10 MWE | SELF-CHECK PASS; reviewer reproduce | `python3 tools/validate_dev_set.py --selftest` |
| Unique `LEF-0001`…`LEF-0120` IDs and unique target spans | SELF-CHECK PASS; reviewer reproduce | validator duplicate-span/ID checks |
| UTF-16 offsets and exact target slices | SELF-CHECK PASS; reviewer reproduce | validator, including surrogate/combining-mark selftests |
| Input contains no gold fields; gold IDs match input | SELF-CHECK PASS; reviewer reproduce | validator |
| Source is public domain; transcription attribution present | REVIEW REQUIRED | `provenance.json`, Wikisource revision IDs, CC BY-SA 4.0 notice |
| Gold is separate, `UNREVIEWED`, and not a blind holdout | REVIEW REQUIRED | `dev-gold-draft.jsonl`, `README.md` |
| Acceptable English sets are context-appropriate | REVIEW REQUIRED | all 120 records; see review questions below |
| MWE boundaries/interpretations are defensible | REVIEW REQUIRED | 10 MWE cases |
| Prediction schema is shared and engine-neutral | REVIEW REQUIRED | `schemas/predictions.schema.json`, `PREDICTIONS.md` |
| Metrics separate translation from alignment and keep fixed denominators | REVIEW REQUIRED | `METRICS.md` |
| Freeze hashes match the files | SELF-CHECK PASS; reviewer reproduce | manifest + `README.md` |
| No model/dictionary/engine/paid/live run | AUTHOR CONFIRMATION | no prediction files or model artifacts in this checkpoint |
| No Language Core/Reader/User DB/WSD change | AUTHOR CONFIRMATION | diff limited to `experiments/06-integration/LEXICAL-EVAL/` and docs |
| No old disclosed holdout used as the source | AUTHOR CONFIRMATION | `SELECTION.md`, `provenance.json` |

## 3. Specific review questions

1. **`mundo` LEF-0114** — `Todo el mundo` means “everyone/everybody”, not
   “world”. The draft now lists `everyone`, `everybody`. Confirm this convention
   is correct for a lexical target.
2. **`mujer`** — LEF-0001/0044 are “woman”; LEF-0074/0116 are “wife”. Confirm
   that the per-occurrence acceptable sets should be context-specific rather
   than always accepting both.
3. **`Historia` / `historia`** — LEF-0006 refers to the Academy of History
   (`history`); LEF-0023 means the present story (`story`, `tale`). Confirm the
   distinction.
4. **`gusto` LEF-0038** — ironic “what a pleasure/joy”; confirm `taste`/`liking`
   should not be accepted.
5. **`casa` / `camino` / `hora` / `tiempo`** — confirm whether idiomatic
   occurrences should accept only the contextual equivalents or a broader
   dictionary set.
6. **MWE boundaries** — `delante de`, `por eso`, `sin duda`, `de repente` are
   included as multiword expressions; confirm they are in scope for the MWE
   metric.
7. **Alignment** — the frozen target span is exact. Confirm the future
   Bergamot task fixes one matrix-to-span method before running and does not
   adapt it per case.
8. **Case hash** — confirm `case_sha256` should be the SHA-256 of the exact
   UTF-8 JSONL line ending at (not including) the newline, as specified in
   `PREDICTIONS.md`.

## 4. Verdict

**PENDING.** Not approved, not rejected, no accuracy claim. The author stops
here for independent lexical-eval review.

After review acceptance, the next tasks are `DICT-XS-DESKTOP-01` and
`BERGAMOT-DESKTOP-01`; they must use the frozen input hash and shared prediction
schema. Merge/default-branch decisions remain with the owner.
