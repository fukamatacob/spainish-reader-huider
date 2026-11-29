# INT1 0.3.1 — test evidence (POST-AUDIT-01)

**Date:** 2026-11-29
**Repository HEAD:** `458306c08d0eae494d66c62284cd7654b052f420`
**Code checkpoint:** `62ffc75`
**Environment:** macOS Apple Silicon, JDK 21, Gradle offline,
`reader-poc01-s25` AVD, Android 16, ARM64
**External assets:** ignored English Pack, expressions, form index and owner
ordinary text supplied locally; they are not in Git.

## Result

The full module set was run, not only `:app`:

| Module | JVM | Android | Result |
|---|---:|---:|---|
| `:core` | 47 | 17 | PASS |
| `:app` | 16 | 26 | PASS |
| `:llm` | 3 | — | PASS |
| `:secure` | 29 | 11 | PASS |
| **Total** | **95** | **54** | **149/149 PASS** |

This is a **technical test-run result**, not confirmation of product
requirements.

## Commands

From `experiments/06-integration/INT0`:

```bash
export INT1_EN_PACK="$PWD/core/src/main/assets/int1-english-pack.tsv"
export INT1_EN_EXPRESSIONS="$PWD/core/src/main/assets/int1-english-expressions.tsv"
export INT1_EN_FORMS="$PWD/core/src/main/assets/int1-english-forms.tsv"
export INT1_CORPUS_EN="$PWD/../INT1/corpus-en.tsv"
export INT1_ORDINARY_TEXT="$PWD/../INT1/research/fixtures/05_lectura_cotidiana_a2b1_utf8.txt"

./gradlew --offline --no-daemon --rerun-tasks --console=plain \
  :core:testDebugUnitTest :app:testDebugUnitTest \
  :llm:testDebugUnitTest :secure:testDebugUnitTest

./gradlew --offline --no-daemon --console=plain \
  :core:connectedDebugAndroidTest \
  :app:connectedDebugAndroidTest \
  :secure:connectedDebugAndroidTest
```

## What the counts include

- `:core` JVM includes 8 `ReaderCoreTest`, 5 `TxtImporterTest`, 20
  `LocalLanguageCoreTest`, 8 `RealPackSelectionTest`, 1 `EnglishPackAuditTest`,
  1 `OrdinaryTextAuditTest`, 1 `HomographDiagnosisTest` and three 12-case
  evaluation tests (`Natural`, `Fresh`, `Final`).
- `:app` Android includes 13 `ReaderControllerTest`, 4
  `RealPackReaderPathTest`, 7 `IntegrationFlowTest` and 2
  `ImportValidationTest`.
- `:core` Android is the 17-case `UserRepositoryTest`.
- `:secure` Android is the 11-case `AndroidKeystoreSecretStoreTest`.
- `:llm` is the 3-case mock contract test.

## Limitations of this result

1. Without the ignored external assets, core reports **13 skipped tests and 34
   executed**; one executed test (`formIndexRejectsAmbiguousAccentFolding`)
   returns early without `INT1_EN_FORMS`. Therefore **14 core tests do not
   exercise real external data**; a clean checkout is not a real-pack language
   run.
2. `EnglishPackAuditTest`, `NaturalSelectionEvaluationTest`,
   `FreshNaturalEvaluationTest` and `FinalUnseenEvaluationTest` **print**
   Correct/Wrong/Ambiguous/Missing; they do not assert language correctness.
3. The English labels are agent drafts. There is no independent human semantic
   review and no blinded holdout.
4. `635 Resolved / 257 Ambiguous / 3 Missing` is an outcome count; it does not
   prove that the 635 Resolved translations are correct.
5. The test run does not replace the physical S25 Plus D-test, live DeepSeek
   verification, licence review or API 26 verification.

## Related evidence

- [D-TEST-0.3.1.md](D-TEST-0.3.1.md)
- [ordinary-text-audit-0.3.1-458306c.md](results/ordinary-text-audit-0.3.1-458306c.md)
- [ordinary-text-audit.txt](results/ordinary-text-audit.txt) — historical 0.3.0,
  `240/20`, preserved unchanged.
