# Third-party notices — PoC 05E

This is an inventory, not a legal opinion. Before distributing a release APK/AAB, re-check notices in
the actual R8/resource-shrunk artifact.

| Artifact | Version | Licence | Use |
|---|---:|---|---|
| Android framework `android.security.keystore`, `android.speech.tts` | API 36 | Android SDK / platform terms | Runtime APIs; no third-party source copied |
| `com.squareup.okhttp3:okhttp` | 5.5.0 | Apache-2.0 | Transitive from PoC 05D LLM library |
| `com.squareup.okio:okio` | 3.18.1 | Apache-2.0 | Transitive from OkHttp |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android/core` | 1.11.0 | Apache-2.0 | Coroutines, background I/O |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.12.0 | Apache-2.0 | Transitive from PoC 05D |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.20 | Apache-2.0 | Kotlin runtime |
| `androidx.annotation:annotation` | 1.10.0 | Apache-2.0 | Transitive AndroidX |
| `androidx.tracing:tracing` | 1.2.0 | Apache-2.0 | Forced API-compatible version for 05D OkHttp Android startup; cached locally |
| `androidx.startup:startup-runtime` | 1.2.0 | Apache-2.0 | Transitive from OkHttp Android |

Test-only (not production runtime): JUnit 4.13.2 (EPL-1.0), kotlin-test-junit 2.4.20 (Apache-2.0),
kotlinx-coroutines-test 1.11.0 (Apache-2.0), AndroidX Test runner 1.5.0 / ext-junit 1.1.5 /
core-ktx 1.7.0 (Apache-2.0).

The Apache-2.0 text is in `Apache-2.0.txt`. The donor `awkay/spanish-reader` (MIT, commit
`78de2b613e4145bb8104548ddf42b4f4555a75f5`) is not copied as a dependency or source; only ideas
already documented by PoC 05D were reused. PoC 05E does not copy TTS engine voice data.
