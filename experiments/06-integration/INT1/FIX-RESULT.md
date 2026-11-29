# INT1 — contextual-selection fix result (0.3.0)

**Status:** implemented and regression-tested; one new internal APK built.
Physical S25 Plus D-test: **DEVICE TESTED — PARTIAL**. `vino`, `mujer`,
`música`, `parque`, `juntos` and Reader basics are confirmed; History,
highlight, `videos` and physical offline DeepSeek remain open. See
[RCA-DTEST-0.3.0.md](RCA-DTEST-0.3.0.md). No push/merge. PoC 02 was not modified.
Follow-up P1/P2 fixes and the 0.3.1 build: [D-TEST-0.3.1.md](D-TEST-0.3.1.md).

## 1. What changed

- Added `ContextualSenseSelector` as a general layer, applied after the existing
  high-confidence rules:
  - grammatical interpretation first (noun/adjective vs finite verb) from
    neighbouring token candidates, determiners and closed-class words;
  - the source frequency lemma/POS is used only after a grammatical reading is
    chosen; it is not transferred across a homographic form;
  - source sense 0 is only a weak tie-breaker, never sufficient alone;
  - duplicate glosses are collapsed for selection and card alternatives while
    the source rows remain in the pack;
  - regional/technical/rare senses are demoted or kept in `More`; broad regional
    alternatives still force Ambiguous rather than guessing;
  - `música` is filtered to the dominant `música` lemma; `músico/musician` enters
    only in a person-subject context (`La música escribió/habló/cantó…`).
- `WordAnalysis.Resolved` now carries relevant alternatives.
  `LocalLookupResult.resolvedPrimary` distinguishes a selected main from a true
  Ambiguous result. `ReaderController` maps a main to `LookupUi.Success` and
  keeps the rest for `More`; `LookupUi.Multiple` remains for unresolved cases.
  Reader layout, popover, History, highlight and position are unchanged.
- `ReaderController` cache key now includes the sentence, so the same surface
  form in different contexts cannot reuse the first answer (`vino` wine vs
  `venir`).
- Offline preflight now runs before `AiUi.Loading`; a true no-network state shows
  the explicit offline error without a loading flash or HTTP request. A
  validated network with an unreachable DeepSeek still has its separate
  connection error path.

No `vino → venir` special case was added.

## 2. Required regression cases

| Case | Before | Now |
|---|---|---|
| `Mateo vino después de desayunar.` | `vino/NOUN: wine` | `venir/VERB: to come` |
| `Bebimos vino tinto.` | wine | wine |
| `El vino llegó después.` | wine | wine |
| `Ayer vino Ana.` | to come | to come |
| `Una mujer habló.` | Ambiguous woman/wife | woman |
| `Su mujer llegó temprano.` | Ambiguous woman/wife | wife |
| `Escuchamos música en el coche.` | music/song/musician | music; song in More |
| `La música escribió una partitura.` | music or overload | `músico/NOUN: musician` |
| `El tiempo y la familia.` | Ambiguous family/relative | family; relative in More |
| `En el parque había niños.` | Ambiguous park/parking/ammo | park; parking in More |
| `El parque de artillería estaba cerrado.` | Ambiguous | Ambiguous (no forced park) |
| `Decidieron continuar el paseo juntos.` | Ambiguous together/joined/next to | together |

All 12 pass through `RealPackSelectionTest` (core) and the same context is
covered by `RealPackReaderPathTest` through `ReaderController` and Card DTOs.

## 3. Post-fix natural sets

| Set | Items | Correct | Wrong | Ambiguous | Missing |
|---|---:|---:|---:|---:|---:|
| Frozen post-fix set | 12 | 11 | 0 | 1 (expected) | 0 |
| Fresh post-fix set | 12 | 11 | 0 | 1 (expected) | 0 |
| Final set (current) | 12 | 11 | 0 | 1 (expected) | 0 |
| Final set (old 0.2.0 code) | 12 | 4 | 0 | 8 | 0 |

The expected ambiguous items are `parque de bomberos/artillería` compounds, not
ordinary `park` uses. The final set was created after the fix and was not used to
add word-specific rules; the only later change was a general C100 `banco`
regression guard.

The old 100-item C corpus now reports 88 correct, 0 wrong, 12 Ambiguous
(precision 100%). It remains an agent-drafted, corpus-targeted closed set and is
not user-quality evidence.

Ordinary A2–B1 text: **635 Resolved / 240 Ambiguous / 20 Missing / 0 Error**,
59 ms for 895 tokens (65 µs/token, JVM, pack preloaded). This is the only
ordinary-text trend recorded here: 596 → 635 Resolved. There is **no independent
semantic review of those 635 translations**, so this is not semantic accuracy.
The selector is confirmed on the limited required/natural sets, not arbitrary
text.

`parque de bomberos` (fire station) and `parque de artillería` (artillery depot)
are MWEs; Ambiguous is not a fully correct translation for them. They are queued
for the future MWE corpus, not a 0.3.0 blocker.

## 4. Tests and APK

- Core JVM with real pack + owner text: **44/44 PASS**.
- App JVM: **16/16 PASS**.
- Instrumentation: **22/22 PASS**, including:
  - full ReaderController → Language Core → Card DTO path for both `vino`
    contexts, `mujer` woman/wife, `música`, `parque`, `familia`, `juntos`;
  - offline preflight before Loading and no HTTP request.
- APK: `reader-huider-en-0.3.0-int1-dprep.apk`
  - versionCode `3`, versionName `0.3.0-int1`
  - SHA-256 `5c1c65fc2b4abe2483d5c35835157f938a82ef9d3e1e0d31dc9714b19159161b`
  - size 23,806,817 bytes
  - no Russian asset; same debug signer as V3
  - D→0.3.0 update preserved documents/lookup_events/reading_progress
    (`1/1/1`, user_version `1`).
- Evidence: [results/fix-metrics.txt](results/fix-metrics.txt),
  [results/final-eval-old.txt](results/final-eval-old.txt), core/app test XMLs.

## 5. Remaining limits

- Regional defaults remain conservative: broad regional alternatives (e.g.
  `foco`, `plata`) can still force Ambiguous instead of a country guess.
- Agent-drafted labels and the corpus-targeted pack still limit claims.
- Physical S25 Plus validation is the owner’s manual step; this document does
  not claim it.
- Internal, licence-unresolved build: do not distribute.
