# INT0 backlog and next iteration — INT1

> **HISTORICAL NOTE (POST-AUDIT-01).** The Russian-primary INT1 section below is
> withdrawn by SPEC v0.22 and is **not** the current English contract. It is
> retained to preserve the 0.3.0-era reasoning. Current state:
> [INT1/README.md](../INT1/README.md) and
> [docs/ARCHITECTURE.md](../../../docs/ARCHITECTURE.md). Do not use “Russian is
> primary; English is optional” as an active requirement.

**Status:** **V3 DEVICE TESTED — PARTIAL.** V3 is accepted as the basis for the
next iteration, but INT0 is **not fully accepted**. The two known defects below
stay open in the backlog and are **not declared fixed** until INT1 is built and
tested.

**V3 APK SHA-256:**
`2e64f912d6cce6e93b618903d7d2e6924ceb9ef2408d385291ae45fa277fa13e`

**Decision:** do not build a separate V4 for the two defects. The next single
build is **INT1**, combining the popover/offline fixes with the Language Core
integration.

## V3 owner-reported physical results

| Scenario | V3 result | Note |
|---|---|---|
| `01_espanol_ventana_utf8.txt` — ordinary TXT, `ventana`, translation | **PASS** | owner-reported |
| `02_espanol_largo_utf8.txt` — 2,500 paragraphs, scrolling | **PASS** | owner-reported; position restore was not separately itemized in the V3 result summary |
| History write/display | **PASS** | previous-build history survived the Update |
| `03_parrafo_excesivo_utf8.txt` — oversized paragraph | **PASS** | owner-reported |
| `04_sinteticheskij_windows1251.txt` — Windows-1251 | **NOT CONFIRMED** | no separate screenshot confirmation; clarify whether the scenario was run |
| Offline DeepSeek recognition | **FAIL** | known open defect |
| Close popover by tapping outside | **FAIL** | known open defect |

Do not infer untested behavior from V2 or the emulator. V2 position restore was
PASS, but V3 changed the Reader to `LazyColumn`; V3 position restore is not
separately reported here. The long-TXT PASS covers import/scrolling, not a
standalone position claim.

## Open defects (INT1 scope)

### 1. Popover / Word card dismissal

Expected mechanics:

- tap a word opens its translation;
- tap outside the card closes it and removes the word highlight;
- tap another word replaces the card content;
- **Back** closes the card without leaving the Reader;
- the expanded Word card closes with **X**, **Back**, or a tap outside its area.

Suspected regression after moving the Reader to `LazyColumn`: touch handling and
gesture interception areas changed. Reproduce before fixing; add tests for
outside tap, Back, X and word replacement.

### 2. Offline DeepSeek handling

Separate two cases:

- **no usable connection** -> user-facing **“No internet connection”**;
- **connection exists but DNS/server/route is unavailable** -> a clear
  connection error with a retry action.

In both cases the local word card must remain usable. The technical detail
`host resolution failed` belongs in diagnostic logs only, not in the main user
text. Investigate why preflight did not stop the request: Android airplane mode
does not guarantee that Wi-Fi is off, and Wi-Fi does not guarantee that DeepSeek
is reachable. The exact cause of the V3 miss is not established yet; INT1 must
find and close it with a test.

## Language Core in INT1

The same INT1 iteration must include:

- local dictionary lookup and lemmatization;
- contextual ranking;
- a new word-card presentation;
- a source of quality **Russian** meanings (Russian is primary; English is
  optional/additional);
- alternative meanings in the card;
- confidence shown only after calibration;
- linking `LookupEvent` to a learning highlight.

Do **not** mass-translate English glosses automatically without a separate
design and quality review.

## INT1 acceptance

- Full offline translation on a limited but representative set of texts.
- Verify **correctness of meanings**, not merely that an answer exists.
- Connect the local language mechanism to the user-facing card, alternatives,
  progress/history and learning highlight.
- Produce **one** next build for the owner to test the complete user scenario.
- Automated tests and emulator checks are required for the two technical fixes;
  completed Alpha is not required.
- V3 is the base; do not re-run unrelated V3 device scenarios unless the owner
  asks.

## Constraints and legal

- No separate V4.
- No new DeepSeek task; no paid live requests.
- No Codex run; no push/merge; ledger unchanged.
- PoC 02 remains on variant **A**; database unchanged.
- Do not distribute a legally unconfirmed combined database. Licence/provenance
  preparation for legal review continues; no mass publication.
- INT1 starts only after the owner/coordinator assigns it; this backlog is not an
  implementation claim.

## Links

- [REPORT.md](REPORT.md)
- [S25-CHECKLIST.md](S25-CHECKLIST.md)
- [results/physical-s25-txt.md](results/physical-s25-txt.md)
- [results/summary.json](results/summary.json)
- [device-smoke/README.md](device-smoke/README.md)
