CHECKPOINT — ALPHA-PIN-KNOWN-01
===============================
Parent #10 · related #27 · #3 worktree · branch development/alpha
Stage: **CHECKPOINT**, stopped for independent technical acceptance.
Visual review: ACCEPTED. The one visual change requested (star -> plus) is done.
#3 stays open. Pin/Known learning mechanics beyond this scope not started.

1. EXACT REVISIONS
------------------
  HEAD    8642de6ead2d946584242668c8c15897884af6cd
  tree    682e7b21ebe7429060f14b33835fbf6c917cda67
  parent  744a41ec85d0647d50e3457030562f0fd9f26837
  base    2570075c5d09c3c5a35e86f187ba8bf51f2c48f4 (accepted APK e4493f2d)

  Product diff dd24e8b..8642de6, experiments/ only — 9 files, +904 / -30
    UserRepository.kt         savedWordStatus / setWordPinned / setWordKnown,
                              KNOWN-aware highlight query
    ReaderController.kt       status state, bound write, promotion awareness
    ReaderScreen.kt           + and check actions, window-scoped ack gate,
                              primary-by-identity fix
    VocabularyDetailScreen.kt + and check actions
    AppViewModel.kt           card/list/counter refresh
    App.kt                    wiring
    UserRepositoryTest.kt     +5 tests
    ReaderControllerTest.kt   +4 tests, 2 corrected assertions
    VocabularyNavigationTest.kt +2 tests

  Not touched: schema, USER_DB_VERSION, lexical identity, Language Core,
  dictionaries, Library, Reader layout beyond these two actions, palette,
  fonts, Gradle files. External AGENTS.md / docs changes were not overwritten
  and are excluded from this diff.

2. CLI VERSION — FACTUAL ANSWER
-------------------------------
  The CLI actually deployed at ~/Open Code Projects/ReaderHuider/tools/android-handoff
  corresponds to commit **a161894523286e453619a2b80ebd6219d13ded24**, on
  branch codex/android-handoff-alpha-pilot:

      006d540  Use compatible Alpha signing for the APK handoff pilot
      beddacf  Install a guided Alpha handoff entry point
      e780d8c  fix(handoff): declare the four untracked dictionary assets as
               pinned build inputs
      a161894  fix(handoff): run one Gradle invocation per Android test selector

  So the previous review target 006d540 is NOT the deployed version: there are
  three commits on top of it. `beddacf` was already present in the deployed copy
  but had no branch ref; `e780d8c` and `a161894` are the two fixes produced in
  response to the review, and the later run additionally carries the third
  selector fix the TL assigned. All three assigned maintenance items are
  present:

    1. preflight allow-list limited to the four pinned asset paths
       pipeline.py `require(ignored <= allowed, ...)`
    2. fingerprint includes the asset manifest and verified digests
       pipeline.py inputs() `"build_assets": {...}`
    3. one Gradle invocation per Android test selector
       pipeline.py `for index, invocation in enumerate(runs, start=1)`

  Deployed files are byte-identical to the committed worktree:
    assets.py, build-assets.json, handoff, pipeline.py, selfcheck-assets.py
  selfcheck-assets.py: 8/8 controls pass.
  No infrastructure development was resumed; only these three fixes.

3. THE TWO ReaderControllerTest FAILURES — CAUSE AND RESOLUTION
---------------------------------------------------------------
  I did not accept the earlier "inherited" claim either. I reproduced both on
  the real accepted base 2570075c in a separate detached worktree with the
  pinned dictionaries copied in, and got:

    BASE 2570075c, :app:connectedDebugAndroidTest ReaderControllerTest
      26 tests, 3 failures
        bubbleShowsThreeSelectableMeaningsAndFullCardScrollsToFooter
        longAiSuccessScrollsInBodyAndKeepsFooterAndCloseReachable
        fullCardWithManyMeaningsScrollsToFooterAndCloses

  They are not pre-existing in the sense of "unrelated": they are a real
  regression introduced by the accepted R2 commit (they pass at 5e53279).
  The TL was right to reject my earlier wording.

3a. Root cause of the functional one (a real bug, now fixed)
    All three failing tests run at fontScale 1.5. Measured on device:
      popover window rect   0,0 .. 488,503
      first row rect        19,19 .. 311,174
      reader text viewport  starts around y=300
    The quick popover is a separate window laid over the reader. When the font
    scale makes it tall it is positioned above the word, over the toolbar. The
    acknowledgement gate required a positive intersection of the row with the
    scrolling text column, which no longer happened, so the row was never
    "displayed", no LookupEvent was written, session.admitted stayed false and
    ReaderController.selectCandidate returned early. Promotion was impossible.
    Proven directly: forcing acknowledgeDisplayed on the same session made
    history appear and promotion succeed (RESOLVED / USER_SELECTED). With the
    gate repaired the UI path does it by itself.
    Fix: the popover receives the reader window bounds, which is the correct
    visibility region for a window that floats over the whole reader. The
    acknowledgement contract, session identity and no-extra-event behaviour are
    unchanged.

3b. The stale assertion (not deleted, not disabled)
    longAiSuccessScrollsInBodyAndKeepsFooterAndCloseReachable asserted that
    full-card-footer is displayed after an AI success. Terra Compact deliberately
    empties the AI row on success: the answer lives in the scrolling body and the
    header cross is the exit. The test now asserts its real contract — the long
    answer is reachable by scrolling and the close action stays displayed — and
    no longer requires a zero-height row to be visible.

  Result on the delivered checkpoint:
    ReaderControllerTest   30 / 30 pass
    TerraBentoReaderTest    7 / 7 pass
  The same class failed at 2570075c, so this commit also removes a regression
  that predates the Pin/Known work.

4. TEST EVIDENCE ON 8642de6
---------------------------
  :core UserRepositoryTest, instrumentation on emulator-5554
      26 / 26 pass   XML timestamp 2026-12-03T23:04:55Z
      tests/core/TEST-reader-poc01-s25(AVD) - 16.xml
      Covers: all status transitions and idempotence; row/history/contexts/
      progress preserved across close+reopen; unknown id rejected; KNOWN
      isolated to the confirmed unit and not the shared surface; KNOWN surviving
      a new lookup.

  :app assigned Pin/Known tests via the CLI checkpoint run           9 / 9 pass
      tests/app/1/run1..run9-*.xml
      ReaderControllerTest: pin/known on committed resolved (no extra
        LookupEvent), ambiguous before/after promotion, focus change during the
        write, geometry at 1.3 font scale.
      VocabularyNavigationTest: status change updates card+counters+list state;
        card not closed by the change.
      TerraBentoReaderTest: resolved/ambiguous popover and content-height card.

  Full JVM suite and full Android regression were not run, per the task.

5. APK
------
  RUN     artifacts/android-handoff/20261204-015807-350624-checkpoint-8642de6ead
  status  READY_FOR_REVIEW
  SHA-256 146e83ab5b787587ccbc8406d4c1471564acf184d85964c06ca99ff4b1bff324
  size    26 429 706 bytes
  commit  8642de6ead2d946584242668c8c15897884af6cd
  build_assets 4 / 4 verified inside the APK, byte-identical to the accepted
  build. The packaging defect from the previous iteration did not recur.

6. BEHAVIOUR DELIVERED
----------------------
  Storage: one exact stored lexical_unit_id; AUTO_TRACKED <-> PINNED,
  any -> KNOWN, KNOWN -> AUTO_TRACKED, same target idempotent; KNOWN drops a pin;
  a pin does not clear an explicit learned mark. Row updated in place, so
  created_at, history, contexts, forms and progress survive, and no LookupEvent
  is created by a status change.

  Reader: + and check in the Terra Compact header before the cross, 22 dp glyphs
  in 48 dp targets, inkMuted inactive, primary on primaryContainer active,
  accessible Pin/Unpin/Mark as known/Unmark as known. Actions inert until the
  lookup is committed and a unit is addressable; the shown status is read back
  from the database; the write is bound to unit + session + generation captured
  at tap time; SQLite on IO; failures reported without showing success.

  Marking: KNOWN suppresses the amber marking of that unit's confirmed
  occurrences only, unmarking restores it, no propagation by surface/lemma/gloss.

  Vocabulary: same actions via the same repository contract; the open card
  updates in place and the list/counters/filter are re-read while the card stays
  open; search, sort and position preserved; stale async results cannot publish
  over a newer card or status.

7. PREVIEW CHANGE REQUESTED AND DONE
------------------------------------
  Star -> plus, keeping position, dimensions, colour states and touch targets.
  screenshots/01-fullcard-actions-inactive.png (outlined +, inkMuted)
  screenshots/02-fullcard-actions-pinned.png   (filled +, primary on Orange tint)
  The same icon is used on the Vocabulary card so both surfaces match.

8. NOT VERIFIED / OPEN
----------------------
  - Physical Samsung S25 Plus: emulator only.
  - TalkBack not driven by hand; accessible names asserted, not heard.
  - Qualified encounters and decay remain out of scope by the TASK.
  - `:core` instrumentation tests are not reachable through the CLI's
    :app-only Android task, so they were run with Gradle directly and their
    original XML is included separately under tests/core/.
