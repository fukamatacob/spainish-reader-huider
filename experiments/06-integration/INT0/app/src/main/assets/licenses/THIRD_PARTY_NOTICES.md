# Reader Huider third-party notices

These notices accompany the ARM64 Reader Huider application
(`net.awkay.spanishreader.integration.anchored`) with Language Core v1.

## Android runtime

[android-runtime.tsv](android-runtime.tsv) lists all 138 external coordinates
resolved in `debugRuntimeClasspath`, including three BOMs (dependency
metadata). It identifies the licence text for each coordinate. It includes
Guava ListenableFuture 1.0 (Apache-2.0, inherited from Guava parent
26.0-android) and Microsoft ONNX Runtime Android 1.22.0 (MIT).
ONNX Runtime's [licence](ONNX-Runtime-MIT.txt) and version-matched
[third-party notices](ONNX-Runtime-ThirdPartyNotices.txt) accompany
`libonnxruntime.so` and `libonnxruntime4j_jni.so`.
CommonMark includes the Atlassian BSD notice from the 0.33.0 JAR.

The APK also contains the Android core-library desugaring runtime
(`com.android.tools:desugar_jdk_libs:2.1.5`) in the `j$.*` namespace.
This is resolved by Android through a separate build configuration.
See [GPL 2.0 with the Classpath Exception](Desugar-JDK-Libs-GPL-2.0-Classpath.txt),
[additional licence information](Desugar-JDK-Libs-Additional-License-Info.txt)
and [corresponding source](SOURCE_AND_DATA.md).

## Offline translation and alignment

- **Bergamot Translator**, revision
  `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`, [MPL 2.0](MPL-2.0.txt).
  Reader Huider builds the ARM64 JNI library with a local JNI bridge and
  Android build and exception-handling patches. [Source availability](SOURCE_AND_DATA.md)
  identifies the corresponding source package.
- **Marian**, **SentencePiece**, **Ruy** (including **cpuinfo** and **clog**),
  **SIMD Utils**, **ssplit-cpp**, **PCRE2 10.39** and the bundled
  SentencePiece third-party code are covered by the accompanying named
  licence files. The SentencePiece and Ruy licence texts and PCRE2 copyright
  notices are retained. [Marian vendored notices](Marian-Vendored-Notices.txt)
  accompany the Marian licence.
- **Android NDK r28c libc++** (`libc++_shared.so`), [LLVM libc++ licence,
  exceptions and legacy notices](LLVM-libcxx-LICENSE.txt).
- **Mozilla Firefox Translations Spanish → English model, vocabulary and
  shortlist** were obtained from the Mozilla model registry and decompressed
  for local use. The model repository uses [MPL 2.0](MPL-2.0.txt).
  See [source availability](SOURCE_AND_DATA.md) for the exact upstream files.
- **BERT Base Multilingual Cased** by Google, upstream revision
  `3f076fdb1ab68d5b2880cb87a0886f315b8146f8`, [Apache 2.0](Apache-2.0.txt).
  Reader Huider uses the first eight layers exported to ONNX and quantized to
  INT8, with the corresponding WordPiece tokenizer and vocabulary. The
  alignment method is adapted from [SimAlign](https://github.com/cisnlp/simalign),
  revision `ca1932a3655e54880f6f92b73c59100c171c31da`, [MIT](SimAlign-MIT.txt).

## Dictionary and expression data

Data from [Wiktionary contributors](https://en.wiktionary.org/wiki/Wiktionary:Copyrights),
extracted by [Wiktextract / Kaikki.org](https://kaikki.org/dictionary/Spanish/index.html)
from the 2026-10-01 English Wiktionary dump. Reader Huider selects and reformats
entries, shortens some glosses, compiles inflections and expressions into TSV
files, and projects expression data into the runtime inventory.

Forms derived from [Doozan Spanish Data](https://github.com/doozan/spanish_data/tree/8e3d52ebb39217bdb8b3998500c92ddf7dfd519a)
(`es_allforms.csv`, data dated 2026-11-01) originate in Wiktionary.
Credit to Doozan and contributors for their work, and to Wiktionary contributors
for the underlying data. The Wiktionary-derived material is provided on the
[CC BY-SA 4.0](CC-BY-SA-4.0.txt) path. Preserve the Doozan repository attribution
([CC BY 4.0](CC-BY-4.0.txt)) and the credit to
[FrequencyWords / hermitdave](https://github.com/hermitdave/FrequencyWords)
for Doozan frequency data ([CC BY-SA 3.0](CC-BY-SA-3.0.html)).
Frequency evidence also credits the Real Academia Española's
[Corpus de Referencia del Español Actual (CREA)](https://corpus.rae.es/creanet.html)
for frequency inputs. See [data availability](SOURCE_AND_DATA.md) for the
distributable files and retained upstream credits.

The small original INT0 SQLite fixture (`int0-dictionary-v1.db`) is
[CC0 1.0](CC0-1.0.txt).

## Fonts

[Literata](Literata-OFL.txt) and [Manrope](Manrope-OFL.txt) retain their
copyright statements and SIL Open Font License texts.
