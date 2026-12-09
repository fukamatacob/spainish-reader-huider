# Corresponding source and downloadable data

These materials accompany the Reader Huider ARM64 download. Distribute this
file and THIRD_PARTY_NOTICES.md together with all licence texts in this
directory. For the existing owner APK, this directory is a companion download.
Subsequent builds include it as Android assets under `assets/licenses/`.

## Bergamot executable form

The companion download `bergamot-android-source.tar.gz` provides the pinned
Bergamot 9271618ebbdc5d21ac4dc4df9e72beb7ce644774 source, its pinned
submodules, and Reader Huider's corresponding CMake files, Android JNI
wrapper, build instructions and five patches. These are the inputs for
`libbergamot_android.so` identified by the maintained build evidence.
MPL 2.0 §3.2(a) requires informing recipients how to obtain the covered source
by reasonable means in a timely manner, at no more than the cost of
distribution. Provide this archive in the same download location as the APK,
with no additional access barrier for its recipients. Keep upstream
copyright and licence notices with the source as required by MPL 2.0 §3.4.

The Mozilla model and related files are available in their upstream gzipped
form from the registry entry `retrain_hr_HbNjJ60BTwmVTbhfFxuduA`:

- [Model](https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/models/es-en/retrain_hr_HbNjJ60BTwmVTbhfFxuduA/exported/model.esen.intgemm.alphas.bin.gz)
- [Vocabulary](https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/models/es-en/retrain_hr_HbNjJ60BTwmVTbhfFxuduA/exported/vocab.esen.spm.gz)
- [Lexical shortlist](https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/models/es-en/retrain_hr_HbNjJ60BTwmVTbhfFxuduA/exported/lex.50.50.esen.s2t.bin.gz)
- [Mozilla model source repository](https://github.com/mozilla/firefox-translations-models)
- [mBERT upstream model and tokenizer](https://huggingface.co/google-bert/bert-base-multilingual-cased/tree/3f076fdb1ab68d5b2880cb87a0886f315b8146f8)

## Desugared OpenJDK library

Accompany the APK with `desugar-jdk-libs-2.1.5-source.tar.gz` in the same
download location. It contains upstream source and build definitions at
[the revision preparing version 2.1.5](https://github.com/google/desugar_jdk_libs/commit/73170c345e6a762fc6a1f0301bb15218850023ef).
The component's [GPL 2.0 and Classpath Exception](Desugar-JDK-Libs-GPL-2.0-Classpath.txt)
accompany both distributions. The source accompaniment follows GPL 2.0 §3,
including equivalent access to source for a network download.

## Dictionary and expression data

The companion directory `dictionary-data/` contains the exact TSV exports
and runtime text inventory used in Reader Huider, with source attribution
and transformation details in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
Use [CC BY-SA 4.0](CC-BY-SA-4.0.txt) for the Wiktionary-derived adaptation.
Under CC BY-SA 4.0 §3(a)–(b), retain credit and licence information, identify
modifications, and keep the adapted material available under the applicable
share-alike terms without additional restrictions. Preserve the separate
[CC BY-SA 3.0](CC-BY-SA-3.0.html) credit for FrequencyWords material.
The terms for the dictionary exports do not change the terms of independent
application code. Recipients can download the dictionary materials separately
from the APK. The complete historical PoC database and evaluation sets are
outside this package.

- `int1-english-pack.tsv`
- `int1-english-expressions.tsv`
- `int1-english-forms.tsv`
- `u_inventory.txt` and `u_inventory.manifest.json`

Upstream attribution and source locations are in the notices. The companion
files' SHA-256 values bind the data to the distributed snapshot.
