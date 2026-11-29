# INT1 0.3.1 — P1/P2 fix build and engineering acceptance

**Status:** historical record for the old `0.3.1-int1` APK built from `62ffc75`;
emulator engineering validation **PASS**. Physical Samsung S25 Plus D-test:
**NOT PERFORMED**. INT1 remains **DEVICE TESTED — PARTIAL** until the phone
report; it is **not** closed as Engineering Validation Complete.
The old APK was not pushed and is **not accepted**. The current public Git
workflow is in [docs/DEVELOPMENT_WORKFLOW.md](../../../docs/DEVELOPMENT_WORKFLOW.md).
PoC 02 was not modified.

> The later UX test build `0.3.1-ux1-int1` (`4772bb5`, versionCode 5) is also
> **not accepted**: independent APK review is **BLOCKED** by the missing binary,
> and its physical D-test was not performed. This document does not accept
> either APK.

**APK:** `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.1-int1-dprep.apk`
**SHA-256:** `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e`
**versionCode / versionName:** `4` / `0.3.1-int1`
**Size:** 26,215,690 bytes (0.3.0: 23,806,817; +2.4 MB)
**Package/signature:** `net.awkay.spanishreader.integration`, Android Debug
(same certificate as 0.3.0; install over 0.3.0, do not uninstall).
**Code checkpoint:** `62ffc75` (`ea3fd4c` + P1/P2 change set; clean worktree at
build time). The pack, form index and APK are git-ignored and live outside the
commit.

Evidence environment: `reader-poc01-s25` AVD, Android 16, debug build. This is
not the physical phone and does not replace it.

## 1. Engineering acceptance (what this build claims)

| Area | Result | Evidence |
|---|---|---|
| P1 History, Resolved with alternatives | **PASS** | 0.3.0 reproduced `History write failed: resolved result must have one candidate`. 0.3.1 writes one `RESOLVED` event with `candidate_count=1`; the new `ventana` event stores one candidate, gloss `window`. |
| P1 History, explicitly selected alternative | **PASS** | Instrumentation promotes the **second** candidate of an Ambiguous card; History stores `to have lunch`, not the displayed first gloss. |
| P1 History, error visible/closable | **PASS** | Error banner has `Dismiss`; a stale `History write failed` clears only after a successful write; real write failures stay visible. |
| P1 highlight | **PASS** | Committed Resolved with alternatives highlights; Ambiguous without selection does not; promotion highlights; double-tap expansion keeps one event; a new controller restores the committed highlight. `ReaderControllerTest` 13/13. |
| P1 User DB | **PASS** | No schema/migration change; v1 `user_version=1`. Existing 0.3.0 data survives the in-place update (section 3). |
| P2 form→lemma, source-backed | **PASS** | `videos → video / video` reaches the card. 17 of the 20 ordinary-text forms that were Missing in 0.3.0 now reach a candidate. No `-s` or invented lemma: only PoC 02 `form_lexemes` rows whose lexeme is in the English pack. |
| P2 accentless input | **PASS** | `llovia → llover` via a derived alias; aliases are emitted only when the folded key is unambiguous and not an exact form. `adan` / `agitelo` have no alias, so a homograph cannot be chosen silently. |
| P2 out-of-pack forms | **PASS (correctly Missing)** | Remaining ordinary Missing forms are `despertador`, `toldo`, `empanadas`; they are absent from the selected pack, so the new copy says the form is not in the local English pack. These are [pack-coverage gaps](BACKLOG-ENGLISH-PACK.md), not PoC 07 WSD cases. |
| P2 offline states | **PASS (emulator)** | Preflight runs before Loading; no HTTP attempt on a non-validated network; local dictionary still works; offline / endpoint-unreachable / HTTP / timeout have distinct messages and Retry. Physical offline behavior is checked in section 4; logcat is required only if the loading state recurs with the network off. |
| Reader/popover/card/position | **PASS** | Existing integration flows and the full device suite pass; no Reader or layout rewrite. |
| Regressions | **PASS (technical run)** | **95/95 JVM + 54/54 Android = 149/149**. Modules: core 47 JVM + 17 Android, app 16 + 26, llm 3, secure 29 + 11. This is not product acceptance; see section 2.1. |

### 1.1 P1 implementation

`ReaderController.toAcknowledgement` now persists only `candidates.take(1)` when
`resolvedPrimary` is true. The full candidate list remains in
`LookupUi.Success`/`Entry` for `More`; it is not treated as viewed meanings.
Ambiguous results still persist all candidates so an explicit promotion can
reference any of them. Promotion records the actually selected candidate.

The v1 contract and triggers are unchanged: a direct `RESOLVED` event has
exactly one candidate; a promoted event keeps the Ambiguous display snapshot and
one selected candidate (`USER_SELECTED`).

A new deliberate lookup of the same word is a new focus session and may create a
new `LookupEvent`; that is expected. The defect was duplicate rows for **one**
displayed lookup, not multiple user lookups. The write is idempotent for one
session/acknowledgement, and double-tap expansion reuses one session.

### 1.2 P2 form index

Built from the read-only PoC 02 DB for lexemes already present in the English
pack:

```text
exact form links        130,767
exported rows           164,292   (exact + unambiguous folded aliases)
forms file              11,652,551 bytes raw / 1,204,339 bytes in APK
range                   19,774 pack forms, 80,244 meanings
```

Selection rule for the exported subset: a form must have a source frequency row
or belong to a lexeme with at most 20 forms. This keeps the index small without
inventing relations. The runtime keeps one form-sorted `String` array and binary
searches it; the first construction of a map of 130k objects exhausted the
192 MB process heap, so that design was discarded.

Ordinary-text audit (895 tokens, not a gold corpus):

```text
0.3.0:  635 Resolved / 240 Ambiguous / 20 Missing / 0 Error
0.3.1:  635 Resolved / 257 Ambiguous /  3 Missing / 0 Error
        missing = despertador, toldo, empanadas
```

Latency: warm exact lookup 0–1 ms; first fallback lookup 37–50 ms (includes
lazy lemma index); ordinary audit 96–120 ms for 895 tokens (107–134 µs/token),
no regression against the prior 140 ms run.

Memory/size growth, measured on the same AVD and build:

| Metric | without form index | with form index | delta |
|---|---|---|---|
| Dalvik heap allocated | 72.1 MB | 90.0 MB | **+17.9 MB** |
| Total PSS | 251.7 MB | 266.9 MB | **+15.2 MB** |
| `languageCore` load | 3,076 ms | 3,188–3,246 ms | **+0.1–0.2 s** |
| APK | 25.0 MB (measurement build) | 26.2 MB | **+1.2 MB compressed** |

`Dalvik heap allocated` and `Total PSS` are different measurements of the same
process; **do not add +17.9 MB and +15.2 MB**. They answer different questions:
heap allocation vs the process's proportional resident set. The table reports
both views, not a 33 MB total.

These are snapshots, not absolute peak consumption. Before optimizing the
index, measure absolute peak memory and repeat the size/RAM/latency set on the
S25 Plus, not only the emulator. Index optimization is deferred until those
physical measurements; no index change is made for 0.3.1.

### 1.3 Offline implementation

Debug-only logcat fields: network available/validated snapshot, transport,
`HTTP attempt action=…`, result class and elapsed ms. No payload, key or
endpoint body is logged; preflight and diagnostic logs are gated by
`BuildConfig.DEBUG`. A request is only attempted after preflight passes.
`OfflinePolicy`, `NetworkFailurePolicy` and `LlmErrorPresenter` keep the three
user-visible states separate:

- no validated network → `No internet connection. Connect and retry.`
- validated network, host unreachable → `Cannot reach DeepSeek. …`
- HTTP/timeout → status or `DeepSeek request timed out. Retry.`

`Retry clarify` / `Retry translation` re-runs the explicit action. The local
dictionary path never depends on this state.

## 2. Test commands and results

```bash
# from experiments/06-integration/INT0
export INT1_EN_PACK="$PWD/core/src/main/assets/int1-english-pack.tsv"
export INT1_EN_EXPRESSIONS="$PWD/core/src/main/assets/int1-english-expressions.tsv"
export INT1_EN_FORMS="$PWD/core/src/main/assets/int1-english-forms.tsv"
export INT1_CORPUS_EN="$PWD/../INT1/corpus-en.tsv"
export INT1_ORDINARY_TEXT="$PWD/../INT1/research/fixtures/05_lectura_cotidiana_a2b1_utf8.txt"

./gradlew --offline --no-daemon --rerun-tasks --console=plain \
  :core:testDebugUnitTest :app:testDebugUnitTest \
  :llm:testDebugUnitTest :secure:testDebugUnitTest
# 95/95 JVM: core 47, app 16, llm 3, secure 29

./gradlew --offline --no-daemon --console=plain \
  :core:connectedDebugAndroidTest \
  :app:connectedDebugAndroidTest \
  :secure:connectedDebugAndroidTest
# 54/54 Android: core 17, app 26, secure 11
```

The app Android run covers `ReaderControllerTest` (13), `RealPackReaderPathTest`
(4), `IntegrationFlowTest` (7) and `ImportValidationTest` (2). Full commands,
input hashes and caveats: [TEST-EVIDENCE-0.3.1.md](TEST-EVIDENCE-0.3.1.md).

### 2.1 What 149/149 does and does not prove

It proves that the executed technical tests pass on the stated environment. It
does **not** prove product or language quality:

- Without the ignored English Pack/expressions/form index/owner text, core
  reports **13 skipped + 34 executed**; one executed test
  (`formIndexRejectsAmbiguousAccentFolding`) returns early without
  `INT1_EN_FORMS`. Thus **14 core tests do not exercise real external data**, and
  a clean checkout is not a real-pack language run.
- `EnglishPackAuditTest`, `NaturalSelectionEvaluationTest`,
  `FreshNaturalEvaluationTest` and `FinalUnseenEvaluationTest` print
  Correct/Wrong/Ambiguous/Missing; they do not assert language correctness.
- Labels are agent drafts; there is no blinded holdout or independent human
  review.
- `635 Resolved / 257 Ambiguous / 3 Missing` is an outcome count, not evidence
  that the 635 Resolved translations are correct.

The 0.3.1 ordinary-text run is preserved separately:
[ordinary-text-audit-0.3.1-458306c.md](results/ordinary-text-audit-0.3.1-458306c.md).
The tracked 240/20 file remains the historical 0.3.0 result and is not
overwritten.

## 3. Update over 0.3.0 preserves the User DB

Procedure: install 0.3.0 (versionCode 3), create/seed one v1 document and one
committed `RESOLVED` lookup, open History, then `adb install -r` 0.3.1
(versionCode 4) without uninstalling.

```text
                    before 0.3.1   after 0.3.1
documents                 1              1
committed lookup_events   1              1
lexical_units             1              1
saved_words               1              1
user_version              1              1
History                   ventana/window ventana/window
```

No migration was run; the update keeps the same package/signature and the v1
schema. Gradle's instrumentation task uninstalls the app after a test run, so a
manual update check must be done outside that task (as above).

## 4. Physical D-test checklist (0.3.1)

Install over 0.3.0, do not uninstall. Keep a note of what is engineering vs
language quality.

1. History from 0.3.0 is still present; reading position restores.
2. `Mateo vino después de desayunar.` → `venir / VERB / to come`;
   `Bebimos vino tinto.` → `vino / wine`.
3. Look up `ventana` or `música` (Resolved with `More`): no
   `History write failed`; the word highlights; History shows one primary
   gloss, not every alternative.
4. `videos` → `video`; `despertador` / `toldo` / `empanadas` → new local-pack
   Missing copy (no CC0-fixture text).
5. Ambiguous word (e.g. `abierta`): no highlight before selection; pick the
   second meaning; the highlight appears and History shows that selected gloss.
6. Restart the app: the highlight and History entry persist. A new deliberate
   lookup of the same word may create a new `LookupEvent`; that is normal. The
   failure would be duplicate rows for one displayed lookup, not several user
   lookups of one word.
7. Airplane mode: on Samsung, Wi-Fi may stay on after enabling airplane mode.
   Manually turn off Wi-Fi and mobile data, then run the explicit AI action.
   Expect `No internet connection` before a loading flash; the local dictionary
   still works; Retry after reconnecting.
8. Do not artificially break DeepSeek access through Wi-Fi. A successful Retry
   after restoring the internet is enough; the endpoint-unreachable path is
   covered by automated tests. Logcat is optional. Capture it only if
   `Talking to DeepSeek…` still appears while Wi-Fi and mobile data are off;
   then record the validated state, connection type and whether an HTTP attempt
   was logged.
9. Report pass/fail per item. Engineering failures block closure; wrong
   sense/rare/regional choices are PoC 07 language-quality inputs.

## 5. Acceptance criteria

### 5.1 Device acceptance (0.3.1)

Device acceptance is met only when the physical S25 Plus D-test in section 4
passes **without technical regressions**:

1. History writes without errors and preserves the selected value: the primary
   for a direct Resolved result, and the actually selected candidate after
   promotion.
2. Highlight is predictable and survives an app restart.
3. New word forms are found through the source-backed form index.
4. Offline behavior works: no infinite Loading, an explicit network state, and
   the local dictionary remains usable.
5. Previously fixed Reader functions show no regression: popover, Word Card,
   reading position and update over 0.3.0.

### 5.2 Engineering Validation Complete

Engineering Validation Complete is a higher bar than Device acceptance. It
requires all of the following:

1. Device acceptance 0.3.1 is met.
2. An independent code review of the INT1 range has no blocking findings.
3. Documents and verifiable evidence are aligned with the actual code and with
   the tested artifact.

Device acceptance alone does **not** close INT1 as Engineering Validation
Complete. The current status is `DEVICE TESTED — PARTIAL`; the physical report
and independent review are still pending.

### 5.3 Separate blockers and limits

- English Pack licence/provenance is a separate **distribution** blocker; it is
  not fixed by Device acceptance or by Engineering Validation Complete.
- An independent linguistic corpus and human review are separate blockers for
  any translator-quality claim.
- 257 of 895 ordinary-audit tokens (~29%) are Ambiguous, and the 635 Resolved
  may contain wrong senses. These remain PoC 07 inputs, not an INT1 engineering
  failure.
- No independent English pre-registration exists. The C target numbers in
  `CHECKPOINT-C-EN.md` were recorded post hoc and must not be presented as
  preregistered acceptance.

## 6. Limits

- Emulator results only; the physical S25 Plus and its network are the
  acceptance environment.
- Physical offline behavior is part of the checklist. Logcat is **not** a
  closure condition; it is needed only if the infinite-loading state recurs with
  Wi-Fi and mobile data off.
- `Resolved` is not semantic accuracy. The ordinary audit counts outcomes, not
  correctness; 257/895 (~29%) Ambiguous and possible errors among 635 Resolved
  remain PoC 07 inputs.
- `despertador`, `toldo` and `empanadas` are English Pack coverage gaps, not WSD
  inputs. See [BACKLOG-ENGLISH-PACK.md](BACKLOG-ENGLISH-PACK.md).
- The English pack and form index are internal, licence-unresolved assets; they
  are git-ignored and must not be published.
- Known WSD inputs (`viaje en tren`, `su amiga`, `pantalla`, `etiqueta`,
  `video`, `parque de bomberos/artillería`, rare/regional senses) stay in
  [ROADMAP-POC07-WSD.md](../../../docs/ROADMAP-POC07-WSD.md); they are not
  evidence for or against this engineering fix.
