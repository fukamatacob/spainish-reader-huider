# INT1 — offline Spanish → English Language Core

**Status:** historical record for the old 0.3.1 APK built from `62ffc75`.
Physical S25 Plus D-test for that APK remains unperformed. INT1 remains
**DEVICE TESTED — PARTIAL** and is **not** Engineering Validation Complete.
The frozen APK was not pushed; the current public workflow is defined in
[docs/DEVELOPMENT_WORKFLOW.md](../../../docs/DEVELOPMENT_WORKFLOW.md). PoC 02
variant A was not modified.
**Direction:** Spanish → English per [SPEC v0.22](../../../SPEC.md). The
Russian-primary experiment is archived and is not a current requirement.

> **Current UX test build is separate.** `0.3.1-ux1-int1` (`4772bb5`,
> versionCode 5) is an internal test APK and is **not accepted**. Independent
> APK review is **BLOCKED** because the binary was not supplied; the physical
> S25 Plus D-test was not performed. See `docs/PROJECT_STATE.md`. The old
> `0.3.1-int1` APK below is also not accepted.

## Historical checkpoint (old 0.3.1 APK)

| Field | Value |
|---|---|
| Branch | `task/int1-language-core` |
| Code checkpoint | `62ffc75` |
| Documentation | POST-AUDIT-01 after `458306c` (review bundle baseline) |
| Base | `dcf9ec8` (`task/integration-00-vertical-slice`) |
| Worktree | `ReaderHuider/worktrees/int1-language-core` |
| APK | `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.1-int1-dprep.apk` |
| APK SHA-256 | `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e` |
| versionCode / versionName | `4` / `0.3.1-int1` |
| Size | 26,215,690 bytes |

This old APK corresponds to code `62ffc75`. Later UX code and the separate
`0.3.1-ux1-int1` test build are not part of this old APK. 0.3.0 is
`DEVICE TESTED — PARTIAL` on S25 Plus; the old 0.3.1 has not completed its
physical D-test and was not accepted.

## What is implemented

- Real PoC 02-derived English pack, expressions and a source-backed
  form→lemma/POS index; **internal, licence-unresolved, not distributable**.
- `:core` Language Core with `Resolved | Ambiguous | Missing | Error`,
  conservative contextual selection, form index fallback, User DB v1.
- `:app` Compose Reader, popover/Word Card, History, learning highlight,
  reading position and explicit DeepSeek preflight/retry.
- 0.3.1 P1/P2 fixes:
  - History stores one primary candidate for direct `Resolved`; alternatives
    stay in the card.
  - Ambiguous promotion stores the actually selected candidate.
  - History error banner is dismissible; stale write errors clear after a
    successful write.
  - `videos → video`; source-backed form index; unambiguous accent aliases.
  - Missing copy describes the local English Pack, not the old CC0 fixture.
  - Debug-only offline/HTTP diagnostics; no secret/payload logs.

Current architecture: [docs/ARCHITECTURE.md](../../../docs/ARCHITECTURE.md).

## Test evidence

Full module run on 29.11.2026, AVD `reader-poc01-s25`, Android 16:

| Module | JVM | Android |
|---|---:|---:|
| `:core` | 47 | 17 |
| `:app` | 16 | 26 |
| `:llm` | 3 | — |
| `:secure` | 29 | 11 |
| **Total** | **95** | **54** |

**149/149 PASS** is a technical test-run result, not product acceptance:

- Without the ignored external pack/text, core reports **13 skipped + 34
  executed**; one executed test returns early without `INT1_EN_FORMS`. Thus 14
  core tests do not exercise real external data; a clean checkout is not a
  real-pack language run.
- `EnglishPackAuditTest`, `NaturalSelectionEvaluationTest`,
  `FreshNaturalEvaluationTest` and `FinalUnseenEvaluationTest` print
  Correct/Wrong/Ambiguous/Missing; they do not assert language correctness.
- `635 Resolved / 257 Ambiguous / 3 Missing` is an outcome count, not evidence
  that the 635 translations are correct.

Commands and exact limits:
[TEST-EVIDENCE-0.3.1.md](TEST-EVIDENCE-0.3.1.md).

## Ordinary-text and evaluation metrics

| Run | Result | Status |
|---|---|---|
| 0.3.0 ordinary text | 635 Resolved / 240 Ambiguous / 20 Missing | historical; `results/ordinary-text-audit.txt` |
| 0.3.1 ordinary text | 635 Resolved / 257 Ambiguous / 3 Missing | reproduced; [raw evidence](results/ordinary-text-audit-0.3.1-458306c.md) |
| C 100-item closed corpus | 88 correct / 12 Ambiguous, 0 wrong in the later run | `FIX-RESULT.md`; corpus-targeted, agent labels |
| Holdout-2 | 27/30 resolved correct, 3 Ambiguous | agent-drafted, not blinded |

`CHECKPOINT-C-EN.md` records the earlier 87/13 result. The English C target
numbers were **not independently pre-registered**; they are post-hoc project
targets. Do not present them as preregistration. No new preregistration is
created retroactively.

## Known limits

- The English Pack is a corpus-targeted internal subset; candidate recall on
  dev/holdout is closed-set and potentially inflated
  ([PACK-SELECTION.md](PACK-SELECTION.md)).
- No independent human-reviewed semantic corpus or blinded holdout. 257/895
  (~29%) Ambiguous and possible errors among 635 Resolved remain limitations for
  any translator-quality claim.
- English Pack licences/provenance unresolved; APK/data must not be distributed.
- No independent code review of INT1. INT0 R4 was BLOCKED by reviewer quota.
- Physical 0.3.1 D-test, live DeepSeek, API 26 and real S25 Plus memory/latency
  are not yet verified.
- PoC 07 is **not started**; it remains a documentation roadmap.

## Historical documents

These are retained for history and are **not** the current English contract:

- [ACCEPTANCE.md](ACCEPTANCE.md) — Russian-primary rubric; no English replacement
  exists.
- [ARCHITECTURE.md](ARCHITECTURE.md) — Russian/SQLite draft; current
  architecture is [docs/ARCHITECTURE.md](../../../docs/ARCHITECTURE.md).
- [WORD-CARD.md](WORD-CARD.md) — Russian-first card notes.
- [INT0/BACKLOG.md](../INT0/BACKLOG.md) — its Russian-primary INT1 section is
  historical and conflicts with SPEC v0.22.
- [D-TEST-0.3.0.md](D-TEST-0.3.0.md), [FIX-RESULT.md](FIX-RESULT.md) and
  [CHECKPOINT-C-EN.md](CHECKPOINT-C-EN.md) — historical checkpoints; current
  0.3.1 status is in [D-TEST-0.3.1.md](D-TEST-0.3.1.md).

## Gates

1. **Device acceptance:** physical 0.3.1 D-test passes without technical
   regressions (History, highlight, forms, offline, Reader/position, update).
2. **Engineering Validation Complete:** Device acceptance + independent code
   review without blocking findings + documents/evidence aligned with code.
   Neither condition is met yet.
3. **Distribution:** separate English Pack licence/provenance decision.
4. **Language quality:** independent linguistic corpus and human review; until
   then all quality figures are provisional.
5. **PoC 07:** separate assignment; not part of INT1.

## Evidence index

- [D-TEST-0.3.1.md](D-TEST-0.3.1.md) — current physical checklist/status.
- [RCA-DTEST-0.3.0.md](RCA-DTEST-0.3.0.md) — 0.3.0 root causes.
- [PACK-SELECTION.md](PACK-SELECTION.md) — pack construction and bias.
- [ENGLISH-PACK.md](ENGLISH-PACK.md) — C pack contents.
- [HOLDOUT-2-C.md](HOLDOUT-2-C.md) — post-C holdout run.
- [TEST-EVIDENCE-0.3.1.md](TEST-EVIDENCE-0.3.1.md) — counts and commands.
- [BACKLOG-ENGLISH-PACK.md](BACKLOG-ENGLISH-PACK.md) — future coverage work.
- [ROADMAP-POC07-WSD.md](../../../docs/ROADMAP-POC07-WSD.md) — approved
  documentation only, not started.
