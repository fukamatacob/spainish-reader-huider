# Third-party notices — PoC 05D

Инвентарь фактического runtime/test graph. Это не юридическое заключение; перед release нужна проверка
фактического R8/resource-shrunk APK/AAB.

| Artifact | Version | Licence | Text / source |
|---|---|---|---|
| `com.squareup.okhttp3:okhttp` | 5.5.0 | Apache-2.0 | `Apache-2.0.txt`; https://square.github.io/okhttp/ |
| `com.squareup.okio:okio` | 3.18.1 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android/core` | 1.11.0 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-serialization-json/core` | 1.12.0 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.20 resolved | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains:annotations` | 23.0.0 | Apache-2.0 | `Apache-2.0.txt` |
| `androidx.annotation:annotation` | 1.10.0 | Apache-2.0 | `Apache-2.0.txt` |

Test-only (не входит в runtime app): JUnit 4.13.2 (EPL-1.0), MockWebServer3 5.5.0 и okhttp-tls 5.5.0
(Apache-2.0), kotlinx-coroutines-test 1.11.0 (Apache-2.0), AndroidX Test runner/ext/core
(Apache-2.0). JUnit/AndroidX license documents могут присутствовать в test APK, но не в runtime APK.

PoC 05D не использует Klead, CommonMark, Readium, desugar_jdk_libs или TTS. Донор Spanish Reader
(MIT, commit `78de2b613e4145bb8104548ddf42b4f4555a75f5`) не копируется как зависимость; переиспользованы
только идеи контрактов, перечисленные в REPORT.md.
