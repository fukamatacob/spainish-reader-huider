# GRAMMAR-REFERENCE-AUTHORING-B05 — REPORT

Status: READY FOR TL REVIEW (after FIX-01)

## Assignment

- Issue: #142; original GO comment 7678283531, review comment 7678683915, FIX-01 GO.
- Base SHA for the original batch: `041cbf24b5760ed90f3a938eb574c71b5935ffe3`.
- Base SHA for FIX-01: `46e56448ee88d15a78f827c7b1235ee5ed7e81e4`.
- Branch: `task/grammar-reference-authoring-b05`; same worktree.
- Output: `experiments/grammar-reference-authoring-b05/batch.json` and this report. No frozen file (catalog, source map, batches, validator, pilot, contract) was modified.

## Model route

- Route configured by the owner for this assignment: DeepSeek via Claude Code.
- The session alias reports Claude Sonnet 5 (`claude-sonnet-5`). Per the TL's review note, that label is treated as a compatibility alias; no independent evidence of the actual backend is available in this session, so this report does not claim either way. No credentials or configuration were inspected.

## Timing (local MSK, UTC+3)

| Event | Time |
|---|---|
| Worktree created | 22:13:32 |
| Drafting start | 22:16:40 |
| First validation | 22:16:49 |
| Original correction pass | 22:17:17 – 22:17:35 |
| Original re-validation | 22:17:48 |
| Original report written | 22:18:03 – 22:18:40 |
| FIX-01 start | 22:27:58 |
| FIX-01 validation | 22:28:11 |

- Original drafting: ~3.5 minutes. Original corrections: ~1 minute. FIX-01 edit + validation: under 1 minute.
- No separate timing measurement was added for FIX-01 beyond these command timestamps.

## Changes per item

### Original draft (before first review)

Entry fields: `aspect.recent` usage narrowed; `aspect.repeat` function trimmed and contrast replaced to avoid colliding with fixed case C07; `aspect.stop` contrast replaced; `modal.hay-que` example and contrast changed to avoid duplicating fixed cases C11 and C13. Case explanations in C01, C06, C08, C09, C11, C12 were tightened. No case Spanish string, status or link changed at that stage.

### FIX-01 (this revision, targeted only)

1. `aspect.stop`: example now `Dejó de leer el informe.` / contrast `Terminó de leer el informe.`, with a distinction that separates stopping from completing the reading. Cessation/endpoint/negation claims unchanged; the negative non-omission boundary remains in `usage` and C10.
2. `P05-C09`: status changed negative → linked; same span `No dejó de llover` (0–17), topic `aspect.stop`, claims `["cessation","negation"]`; explanation states that `no` denies the stopping, so the rain continued.
3. `P05-C06`: explanation no longer infers regained ability; it now states the sentence does not specify loss of ability versus a temporary stop.
4. `aspect.recent`: contrast now a completion example (`acabó de reparar la caldera a las seis`), distinction drawn between immediate anteriority and completion at a stated time; usage carries a scope qualifier about ordinary present/imperfect anchoring with no absolute exclusion. `P05-C03` explanation qualified as the phase reading in this context.
5. `modal.hay-que`: usage and contrast distinction use "identifies … through the first-person plural verb form" rather than "names"; C13 explanation aligned. C12 explanation now says the future locates the necessity in the future without entailing that it first arises then. Minority clitic-climbing caveat kept; no dialect claims added.
6. Report: claim total corrected to 12 entry claim IDs; status counts 8 linked / 5 negative; route handled as alias vs configured route; no self-referential SHA update in the report body (the handoff SHA is posted in #142).

No other entry, case, sentence, ID or frozen file was changed.

## Structural check (as specified)

Command: the minimal Python block from step 2 of the original GO, run from the worktree root, plus the exact fixed-sentence assertion.

Result after FIX-01: `B05 structural PASS`; `exact fixed sentences PASS (13/13, in order)`; statuses `{linked: 8, negative: 5}`; `P05-C09` links to `aspect.stop` with `["cessation","negation"]`. Offsets were computed with Python string indexing, not estimated.

A structural PASS does not verify authorship, grammatical support or translation quality.

## Sources

The TL-supplied claim packet is the only source basis; no internet retrieval was performed for this batch.

- aspect.recent: NGLE §§28.9h–m, 28.11i and following.
- aspect.repeat: NGLE §28.9n; DPD volver(se) §§1–2.
- aspect.stop: NGLE §§28.11a–f (esp. a–d), §28.15n; gerund periphrasis link.
- modal.hay-que: DPD haber §3b; DPD pronombres personales átonos §3d; NGLE §16.12.

Source access was selectively checked by the TL; this report does not claim independent verification.

## Claim coverage

- aspect.recent: recent, boundary, negation (3).
- aspect.repeat: repetition, restoration, lexical (3).
- aspect.stop: cessation, endpoint, negation (3).
- modal.hay-que: necessity, impersonal, clitics (3).

12 entry claim IDs in total, all exercised. No claim held or escalated.

## Limitations

- No `regional_scope` field: the packet supplies no approved regional claim.
- Uncertainty fields state actual boundaries, not filler.
- Token count and cost: UNKNOWN.
- No merge; no further authoring authorized until this correction is reviewed.

## Remote

- Branch: `task/grammar-reference-authoring-b05`; remote ref verified with `git ls-remote`.
- FIX-01 base: `46e56448ee88d15a78f827c7b1235ee5ed7e81e4`.
- Handoff SHA, file paths and structural result are posted in issue #142 rather than embedded here, to avoid a self-referential commit SHA.
