# Integration 0 — Vertical Slice

**ID:** INT0
**Branch:** `task/integration-00-vertical-slice`
**Base:** `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab` (PoC 05 / Visual Grammar v2 final local checkpoint)
**Implementation commit:** `bbc2b5b668c107e187caaf5c00401e54f89337dd`
**Post-R3 INT0 fixes:** `645d075e60a78be8b3a1abf436cf3b8b13220991`
**Worktree:** `ReaderHuider/worktrees/integration-00-vertical-slice`
**Status:** Checkpoint A PASS (Codex R9); B/C/D implementation present. **V3 is DEVICE TESTED — PARTIAL** and is the basis for the next iteration. V3 PASS: ordinary TXT/`ventana`, long TXT/scrolling, History (including previous-build migration), oversized-paragraph refusal. Open defects: offline DeepSeek recognition and outside-tap popover closing; Windows-1251 not separately confirmed; V3 position not separately itemized. There is no separate V4: **INT1** combines the two fixes with Language Core. The defects remain open until INT1 is built and tested. R4 remains BLOCKED (reviewer quota); no live DeepSeek request and no new DeepSeek task.

## Goal

One installable Android/Kotlin/Compose application with the complete offline loop:

`paste/TXT -> Library -> Reader -> local limited dictionary -> ReadingProgress + LookupHistory -> restart/force-stop recovery`

DeepSeek is optional and only on an explicit user action. The build is a technical integration slice before Alpha, not Alpha and not a PoC mass-merge.

## Scope

In:

- paste text and TXT import with BOM-aware decoding;
- one shared Document Model with stable blocks/anchors;
- Library with continue-reading and document list;
- Reader with Single Tap quick local result, Double Tap full card, focus/selection,
  no reflow, reading-position persistence and stale-response protection;
- a small, reproducible, licence-safe dictionary fixture (not the 2.16 GB database);
- a real User DB for documents, blocks, progress, lexical identity, lookup events
  and saved-word statuses;
- a minimal Vocabulary/History screen showing successful lookups;
- one DeepSeek profile, key entered through an Android UI and stored with Android
  Keystore, explicit word clarification and optional sentence translation;
- JVM/Android tests, an installable APK and an S25 Plus manual checklist.

Out:

- Markdown, EPUB, URL, TTS and Visual Grammar UI;
- full 2.16 GB dictionary, final contextual NLP, long-press expression detection;
- full Vocabulary, decay/qualified-encounter algorithm, statistics and filters;
- generation of learning texts, multiple providers, cloud sync/backup/export;
- Alpha/Beta/MVP release claims.

## Checkpoints

| Checkpoint | Deliverable | Status |
|---|---|---|
| A | architecture, provenance, User DB contract, Codex review | **PASS (R9)** |
| B | paste/TXT -> Library -> Reader -> local lookup -> progress/history | **PASS on emulator** |
| C | on-demand DeepSeek with secure key entry | **wired + mock-tested; no live** |
| D | JVM/Android tests, APK, S25 Plus checklist | **V3 DEVICE TESTED — PARTIAL; 92/92; offline recognition and outside-tap popover are open INT1 backlog defects; R4 blocked** |

A is accepted. B works on the emulator, including ambiguity/promotion, missing
words and progress restore. C is wired and mock-tested without a live call. D has
the APK/tests and the S25 checklist. V3 is DEVICE TESTED — PARTIAL; the two known
defects and the Language Core are [INT1 backlog](BACKLOG.md) scope. The V3
transfer package is [device-smoke/README.md](device-smoke/README.md). See
[results/int0-fixes.md](results/int0-fixes.md).

Evidence: [REPORT.md](REPORT.md), [CHECKPOINT-B-D.md](CHECKPOINT-B-D.md),
[results/manual-flow.md](results/manual-flow.md).

## Checkpoint A documents

- [ARCHITECTURE.md](ARCHITECTURE.md) — module diagram, flows, decisions, test strategy.
- [USER-DB-CONTRACT.md](USER-DB-CONTRACT.md) — proposed persistent identity/event contract.
- [PROVENANCE.md](PROVENANCE.md) — exact source SHAs, reuse decisions, licences.

## Environment (expected, to be verified in B)

| Item | Value |
|---|---|
| Host | MacBook Pro Apple M2, macOS arm64 |
| JDK | Temurin 21.0.13.1 from the local cache |
| Gradle / AGP / Kotlin | 9.8.0 / 9.4.1 / 2.4.20 |
| compileSdk / targetSdk / minSdk | 37 / 36 / 26 |
| Compose BOM | 2026.09.00 |
| Emulator | existing `reader-poc01-s25`, Android 16 / API 36, arm64-v8a |
| Physical device | Samsung Galaxy S25 Plus — availability checked in D |

No new SDK/NDK/emulator, paid API call, push or merge is part of checkpoint A.

## Rules carried into implementation

- Local reading and lookup must work with the network off.
- Domain/core code must not depend on Compose.
- Dictionary DB is read-only; User DB is a separate app-private SQLite database.
- No secret in source, preferences, logs or Git.
- A failed/ambiguous/import/scroll/card-expansion event must not create a false
  successful LookupEvent.
- Visual Grammar v1/v2 is not integrated. The v2 prototype remains in PoC 05 for Beta.
- All copied/adapted components retain source SHA and licence provenance.
