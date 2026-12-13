# GRAMMAR-REFERENCE-AUTHORING-B05 — REPORT

Status: READY FOR TL REVIEW

## Assignment

- Issue: #142, comment 7678283531 (GO / DeepSeek via Claude Code).
- Base SHA: `041cbf24b5760ed90f3a938eb574c71b5935ffe3`.
- Branch: `task/grammar-reference-authoring-b05`.
- Worktree: `/Users/gregorymatasov/Open Code Projects/ReaderHuider-grammar-reference-authoring-b05`.
- Output: `experiments/grammar-reference-authoring-b05/batch.json` only, plus this report. No frozen file (catalog, source map, batches, validator, pilot, contract) was modified.

## Model route

- Assigned route: DeepSeek via Claude Code.
- Actual session: Claude Code inside the Claude desktop app, model reported by the session as Claude Sonnet 5 (`claude-sonnet-5`). This is not DeepSeek; recorded here as a route discrepancy rather than corrected.

## Timing (local MSK, UTC+3)

Exact command timestamps:

| Event | Time |
|---|---|
| Worktree created at base SHA | 2026-12-13 22:13:32 |
| Drafting start (batch written) | 22:16:40 |
| First validation | 22:16:49 |
| Correction pass | 22:17:17 – 22:17:35 |
| Re-validation | 22:17:48 |
| Report written | 22:18:03 – 22:18:40 |

- Drafting (entries + 13 cases, offsets computed by Python): ~3.5 minutes.
- First validation: under 1 minute (the gate and exact-sentence assertion both PASS).
- Semantic review and corrections: ~1 minute (12 field changes across 4 entries and 6 cases).
- Re-validation: under 1 minute (PASS).

The bulk of the elapsed time before drafting was reading the contract, AGENTS.md, AUTHORING.md, the pilot JSON and `validate.py`; roughly 3 minutes of retrieval and reading.

## Changes per item after the first draft

Entry field changes (12 total):

- `aspect.recent` — usage: removed an unsupported blanket statement that the recent reading is limited to present/imperfect; narrowed the negation note to `no acabo de entender`.
- `aspect.repeat` — function: dropped the extra "need not repeat in every detail" gloss, which went beyond the packet. Contrast replaced to avoid colliding with the fixed case `Volvió a la oficina`, and distinction rewritten as destination, not event.
- `aspect.stop` — contrast replaced with `Siguieron buscando al perro hasta el anochecer` so the contrast exercises cessation versus continuation; distinction rewritten.
- `modal.hay-que` — example and contrast changed to `Hay que / Tenemos que entregar las llaves…` to avoid duplicating fixed cases C11 and C13.

Case explanation changes (7): C01, C06, C08, C09, C11, C12 tightened; C02 verified unchanged after review. No case Spanish string, status or link changed.

One scripting error (a malformed Python literal) occurred in the first correction attempt; it wrote nothing and the correction was rerun cleanly.

## Structural check (as specified)

Command: the exact minimal Python block from step 2 of the GO, run from the worktree root, plus an assertion that the 13 case strings equal the fixed sentences in order.

Result: `B05 structural PASS` and `exact fixed sentences PASS`. Status distribution: linked 7, negative 6. Offsets were computed with Python `str.find` on the exact `es` strings, not estimated by hand.

A structural PASS does not verify authorship, grammatical support or translation quality.

## Sources

The TL-supplied claim packet is the only source basis; no internet retrieval was performed for this batch. Packet references used, as listed in the GO:

- aspect.recent: NGLE §§28.9h–m, 28.11i and following; periphrasis links supplied in the packet.
- aspect.repeat: NGLE §28.9n; DPD volver(se) §§1–2.
- aspect.stop: NGLE §§28.11a–f (esp. a–d), §28.15n; gerund periphrasis link.
- modal.hay-que: DPD haber §3b; DPD pronombres personales átonos §3d; NGLE §16.12.

Source access was selectively checked by the TL; this report does not claim the author independently verified them.

## Claim coverage

- aspect.recent: recent, boundary, negation.
- aspect.repeat: repetition, restoration, lexical.
- aspect.stop: cessation, endpoint, negation.
- modal.hay-que: necessity, impersonal, clitics.

All nine claim IDs are exercised. No claim was held or escalated.

## Limitations

- No `regional_scope` field was added: the packet supplies no approved regional claim.
- The uncertainty fields state actual boundaries (interval length, antecedent date, borderline negation uses, agent attribution) rather than filler.
- Token count and cost: UNKNOWN (the harness exposed no counter this session).
- Branch pushed source-only; no merge, no push to other branches.

## Remote

- Pushed commit (full SHA): `835c2f93ea8a147873dd2a321b2f02fbab245d21`.
- Remote ref: `refs/heads/task/grammar-reference-authoring-b05`, verified with `git ls-remote`.
- Base: `041cbf24b5760ed90f3a938eb574c71b5935ffe3`.
- Files: `experiments/grammar-reference-authoring-b05/batch.json`, `experiments/grammar-reference-authoring-b05/REPORT.md`.
- Structural result: PASS (4 entries, 13 cases, linked 7 / negative 6, exact fixed strings matched in order).
- SHA posted in issue #142 for TL review.
