# Third-party notices and licence map

This file records the runtime dependency graph of PoC 05B and the licence
texts retained in this directory. It is an inventory, not legal advice.

| Artifact | Version | Licence | Text / source |
|---|---|---|---|
| `org.readium.kotlin-toolkit:readium-shared` | 3.4.0 | BSD-3-Clause | `readium-BSD-3-Clause.txt` |
| `org.readium.kotlin-toolkit:readium-streamer` | 3.4.0 | BSD-3-Clause | `readium-BSD-3-Clause.txt` |
| `org.jsoup:jsoup` | 1.23.2 | MIT | `jsoup-MIT.txt`; APK also carries `META-INF/jsoup/LICENSE` |
| `com.mcxiaoke.koi:core` | 0.5.5 | Apache-2.0 | `Apache-2.0.txt` |
| `com.jakewharton.timber:timber` | 5.0.1 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.11.0 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm` | 1.11.0 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-datetime-jvm` | 0.8.0 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm` | 1.11.0 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm` | 1.11.0 | Apache-2.0 | `Apache-2.0.txt` |
| `androidx.annotation:annotation-jvm` | 1.10.0 | Apache-2.0 | `Apache-2.0.txt`; APK carries its licence under `META-INF/androidx/...` |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.20 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlin:kotlin-reflect` | 2.4.20 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains.kotlin:kotlin-parcelize-runtime` | 2.4.20 | Apache-2.0 | `Apache-2.0.txt` |
| `org.jetbrains:annotations` | 23.0.0 | Apache-2.0 | `Apache-2.0.txt` |
| `com.android.tools:desugar_jdk_libs` | 2.1.5 | GPL-2.0 with Classpath Exception | `desugar-jdk-libs-GPL-2.0-with-Classpath-Exception.txt` |
| `org.commonmark:commonmark` (05A) | 0.33.0 | BSD-2-Clause | `../../05A/third-party-commonmark-LICENSE.txt` |
| AndroidX Test runner/ext/core (test only) | 1.5.0 / 1.1.5 / 1.7.0 | Apache-2.0 | not packaged in the app runtime |
| JUnit 4 (tests only) | 4.13.2 | EPL-1.0 | not packaged in the app runtime |

## Packaging notes

- `readium-navigator`, `readium-opds`, `readium-lcp` and separate PDF modules
  are not dependencies. The Readium shared/streamer AARs nevertheless contain
  some PDF/OPDS/LCP-related classes; the importer instantiates only
  `EpubParser`.
- The debug APK is not byte-for-byte reproducible between incremental and clean
  Gradle builds. A clean build is required for a stable size comparison.
- Before distributing a release APK, re-run the licence inventory against the
  final R8/resource-shrunk APK and include all required notices.
