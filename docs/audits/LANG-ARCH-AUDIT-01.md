# LANG-ARCH-AUDIT-01 — Language Core architecture audit

**Status:** READY FOR INDEPENDENT ARCHITECTURE REVIEW

**Audit date:** 2026-11-30

**Audit branch:** `audit/language-core-01` from public `work/public-repo-sync-01`

**Baseline:** `6f8a65c6fedc7f62b65ab9bacdf73ff89c1d1928` / tree
`e7d4ebdb4f503f8524df94b8041b1871fe2ebfee`

This is an audit, not an implementation. No Kotlin source, algorithm, language
data, User DB schema or dependency was changed. The current selector is frozen as
a historical baseline for later comparative research; no replacement technology
is selected here.

## 1. Scope and evidence levels

Inspected directly:

- current `:core` Language Core and its tests;
- `ReaderController`, `UserRepository`, User DB schema and the displayed-card
  path;
- current build metadata and dependency declarations;
- local historical PoC 02 worktree at `7696d52b2d2d694186ca7333c8fe4aad50283a7f`,
  tree `84d5a22038e70163ac53c3602d5cab17dd5da034`;
- local historical PoC 03 worktree at `52aeaa814dd177507ba0af415df6d81bc6d7b82c`,
  tree `091b1d2f6c1348555dc72a9f7a0aa378167e6cde`;
- PoC 02/03 reports, manifests, metrics and small result artifacts.

Evidence levels are deliberately separated:

1. **Source inspection** of the current audit branch.
2. **Re-run** of current `:core` and `:app` JVM tests without ignored assets.
3. **Re-run** of PoC 02 fixture tests and PoC 03 offline artifact/protocol tests.
4. **Historical reports/results** from the PoC worktrees. These are not
   independent human confirmation of quality.

The historical holdout/goal data were not copied into this branch. The current
tip does not publish corpus/holdout/gold data. Machine-readable PoC corpus files
remain in the local ignored worktrees only.

## 2. Current pipeline

```text
TXT/paste
  → Document Model / blocks
  → ReaderTokenizer + SpanishNormalizer
  → ReaderController focus session
  → LocalLanguageCore.analyze(WordTarget)
      1. expression index (longest match)
      2. exact form candidates from DelimitedLanguagePack
      3. source-backed form index fallback (form → lemma/POS)
      4. translation filter
      5. SimpleContextRanker / ContextualSenseSelector
      6. Resolved / Ambiguous / Missing / Error
  → LocalDictionaryCandidate / TranslationEntry
  → popover / FullCard
  → visibility acknowledgement
  → UserRepository LookupEvent + lookup_candidates
  → History projection + learning highlight
```

The same `LocalLanguageCore` is used by the Android app and by the JVM
`LinguisticBatchRunner`; there is no second selector in the harness.

## 3. Component table

| Area | Source / method | Data source | Actual algorithm | Public interface | Existing evidence | Main limits |
|---|---|---|---|---|---|---|
| Tokenization | `core/.../reader/ReaderTokenizer.kt:21` `tokenize`; `ReaderModels.kt:35` `ReaderDocument.from` | Paragraph text | Regex `[\p{L}\p{M}]+(?:['’][\p{L}\p{M}]+)?`; UTF-16 block offsets; NFC+lowercase via `SpanishNormalizer` | `ReaderTokenizer`, `ReaderToken`, `ReaderDocument` | `ReaderCoreTest` tokenizer/offset tests | Apostrophe/hyphen only when present in regex; no language-aware segmentation; no punctuation tokens |
| Sentence/context bounds | `SentenceSegmenter.kt:18` `boundsAt`; `ContextClipper.kt:...` | Block text | Scan to `.?!…` (and leading `¿¡`); clip to 4,000 UTF-16 units while preserving token/code-point boundaries | `SentenceBounds`, `ContextClipper.clip` | `ReaderCoreTest` 8 tests; ReaderController long-context tests | Heuristic, not a trained sentence segmenter; abbreviations/ellipsis can be wrong |
| Normalization | `core/.../model/SpanishNormalizer.kt:11` `normalize` | Surface form | NFC + Unicode lowercase; accents and `ñ` retained | `SpanishNormalizer` | `ReaderCoreTest`, PoC 02 tests | No stemming; no accent folding at this layer |
| Pack/candidate retrieval | `DelimitedLanguagePack.kt:12-124` | `int1-english-pack.tsv` (ignored) | `byForm` exact map; `byFoldedForm` only when exactly one exact form folds to the key; lazy `byLemma` map; returns all matching meanings | `LanguagePack.candidates`, `candidatesForLemma` | `LocalLanguageCoreTest` pack tests; test evidence | Corpus-targeted TSV subset, not full dictionary; no SQLite in app; ignored assets |
| Form→lemma/POS fallback | `FormIndex.kt:52` `DelimitedFormIndex.lookup` | `int1-english-forms.tsv` (ignored) | One sorted `Array<String>`, binary search on form; parses matching rows; folded aliases only when unambiguous | `FormIndex`, `FormLink` | `videos` form-index test; `LocalLanguageCoreTest` accent tests; `RealPackReaderPathTest` | Only forms whose lexeme is already in the pack; no general morphological analyzer; index absent from clean checkout |
| Expression recognition | `ExpressionIndex.kt:39` `match`; `expressionHeads`; `DelimitedExpressionIndex.kt` | `int1-english-expressions.tsv` (ignored) | Pre-index by content head; longest expression first; regex word boundaries; trailing `de` accepts `de|del`; function words excluded from heads; proper nouns excluded at import | `ExpressionIndex.match`, `ExpressionEntry` | `LocalLanguageCoreTest` expression tests; PoC 02/03 expression checks | No general MWE parser; only real exported surfaces; no span precision/recall; expression must contain tapped content head |
| POS/morphology | `LexicalMeaning` fields in `LanguageModels.kt`; pack fields | PoC 02-derived TSV | POS/UPOS from source rows; `frequency_lemma`/`frequency_pos` used as a prior; no contextual POS tagger | `LexicalMeaning.pos/upos/...` | `LocalLanguageCoreTest`, diagnostics tests | No FEATS, dependency parse, or independent morphological model; source labels vary |
| Ranking/selection | `SimpleContextRanker.kt:14-297`; `ContextualSenseSelector.kt:35-116` | Pack candidates, sentence neighbours, source sense/frequency metadata | Expression → explicit word rules → contextual nominal/verb selector → determiner/frequency/sense fallbacks; ambiguity preserved when margin is insufficient | `ContextRanker.rank`, `Ranking` | 21 `LocalLanguageCoreTest`; diagnostics; our core run 86/86 | Rule-based and word-specific; tune/test leakage risk; no trained WSD; no gold quality proof |
| Display conversion | `ReaderController.kt:554-636`; `List<LexicalMeaning>.toLookupResult` and `toCandidate` | `WordAnalysis` | `gloss = contextualTranslation ?: translation`; candidate key = meaningId; lexeme/sense/form UIDs; rank order; primary + alternatives | `LocalLookupResult`, `TranslationEntry` | `ReaderControllerTest`, `RealPackReaderPathTest` | UI displays selected source gloss; not an independent translation model; missing translation never becomes Resolved |
| Persistence/highlight | `ReaderController.kt:260-370, 638-694`; `UserRepository.kt:290-556`; `schemas/1.sql` | LookupAcknowledgement, User DB | Visibility gate; session/displayVersion check; direct RESOLVED stores one candidate; AMBIGUOUS stores all; promotion records USER_SELECTED; highlights group committed RESOLVED+AMBIGUOUS by occurrence | `recordDisplayedLookup`, `promoteCandidate`, `highlights` | `UserRepositoryTest` 21; ReaderController UI tests | DB/UX contract, not linguistic correctness; duplicate occurrences intentionally share one highlight |

### 3.1 Exact result mapping

`ReaderController.lookupWithLanguageCore` builds a sentence-relative `WordTarget`
and calls `LanguageCore.analyze`. `LocalLanguageCore` returns:

- `Resolved(meaning, alternatives)` when a primary is selected;
- `Ambiguous(alternatives)` when ≥2 candidates remain;
- `Missing(NO_FORM | NO_TRANSLATION | NO_CANDIDATE | ...)`;
- `Error(message)` on pack/index failure.

`toLookupResult` maps meanings to `LocalDictionaryCandidate`; `toEntry` exposes
the first candidate as `primary` and the rest as `alternatives`. A direct
`RESOLVED` acknowledgement persists only the primary candidate; an `AMBIGUOUS`
acknowledgement persists all candidates. `UserRepository` creates `lexical_units`
and `lookup_candidates`, then `History`/highlight read only
`display_committed = 1`.

## 4. Word-specific rules and priority

The explicit `when (normalized)` in `SimpleContextRanker.kt:52-231` runs **before**
the general `ContextualSenseSelector.rank`, before the determiner fallback, before
the dominant-frequency fallback, and before the single-group primary fallback.
The expression index runs earlier than all word candidates.

| Rule (line) | Cue/action | Current test coverage | Known dependency / risk |
|---|---|---|---|
| `banco` (53) | bench cues (`parque`, `senté`, `plaza`, `madera`) vs bank cues (`dinero`, `sacar`, `cuenta`, `oficina`, ...); choose tag `bench`/`bank` | `LocalLanguageCoreTest.bancoIsResolvedOnlyWithContextAndOtherwiseAmbiguous` uses exactly “Me senté en un banco del parque.” and “Fui al banco a sacar dinero.” | Cues overlap the regression sentences; no general semantic model; other contexts stay Ambiguous |
| `como/cómo` (66) | `cómo` → adverb; food words (`pan`, `carne`, ...) → `comer`; otherwise conjunction/adverb | `conjunctionAndVerbComoUseDifferentContexts` uses “¿Cómo estás?” and “Como pan todos los días.” | A verb `como` with no food noun, or conjunction with food, can be misclassified |
| `bajo` (78) | furniture/place cues → preposition; speaking cues (`habla`, `voz`, `favor`, ...) → adverb | `prepositionAndAdverbBajoUseDifferentContexts` uses “El libro está bajo la mesa.” / “Habla bajo, por favor.” | Fixed cue lists; no general syntax |
| `llama` (91) | fire cues → noun; `llama a/por` or mother/phone cues → verb | `nounAndVerbLlamaUseDifferentContexts` uses “La llama del fuego era alta.” / “Ella llama a su madre.” | Fixed cue lists; `llamar` vs noun without cues falls through |
| `fui` (105) | movement phrases → `ir`; person/adjective phrases → `ser` | `fuiIrAndSerUseDifferentContexts` uses “Fui a la escuela.” / “Fui una persona tímida.” | Phrase-list rule; no general `ir`/`ser` disambiguation |
| `guagua` (118) | always chooses tag `bus`/`regional` | `guaguaUsesRegionalMeaningAndNeverFabricatesIt` uses “En Cuba tomamos una guagua.” | No region check; if the pack contains the bus tag, it may choose bus even where the context means “baby”/other sense |
| `no` (123) | PART/ADV reading | `negationAndAdjectiveAreNotTop1Accidents` uses “No tengo tiempo.” | Does not test noun “no”; generic closed-class rule |
| `tranquilo/tranquila/...` (132) | adjective, excluding `tranquilar` verb | `negationAndAdjectiveAreNotTop1Accidents` uses “La niña está tranquila.” | Word-family rule; no full morphology |
| `ventana/ventanas` (141) | opening/window cues choose noun | `singleTranslationCandidateResolvesWithoutADictionaryLottery` uses “La ventana está abierta.” | Only opening context; otherwise falls through |
| `abuela/abuelas` (153) | feminine noun lemma | `feminineAbuelaDoesNotBecomeAbuelo` uses “Mi abuela vive aquí.” | Word-specific; no general gender model |
| `quejas` (162) | noun vs `quejarse` cues | No direct current `LocalLanguageCoreTest`; historical checkpoint mentions the branch | Untested branch in the current clean test set |
| `sí` (170) | tag `yes` | No direct current test | Accent-sensitive; no general interjection/pronoun disambiguation |
| `ya` (174) | completed-action regex | No direct current test | Regex-specific; not a general tense analyzer |
| `por` (183) | benefit/`por favor` cues → “for” | No direct current test | Fixed phrase list |
| `muy` (189) | “very” | No direct current test | Always forces a gloss |
| `hay` (193) | existential | No direct current test | Always existential |
| `nada` (198) | negative concord if `no ` present | No direct current test | Context-insensitive beyond the cue |
| `nadie` (204) | pronoun | No direct current test | Always pronoun |
| `ni` (208) | double `ni` → conjunction | No direct current test | Fixed regex |
| `mientras` (215) | “while” | No direct current test | Always conjunction |
| `mucho/...` (219) | determiner before a non-adverb noun | No direct current test | Fixed post-quantifier exclusion list |
| `a` (227) | preposition | No direct current test | Always preposition |

This table is descriptive, not an endorsement. The rules are regression code, not
evidence of general WSD quality.

## 5. General `ContextualSenseSelector` behaviour

`ContextualSenseSelector.rank` (`ContextualSenseSelector.kt:35-116`) is a
grammatical/sense heuristic:

1. Remove multiword-lemma and `EXPR` candidates; return `null` for function-word
   homographs.
2. Split usable candidates into nominal (`NOUN/ADJ`) and `VERB` groups.
3. Infer a nominal vs verbal reading from the previous/next token, determiners,
   `subjectRole`, and next-agentive cues. Neighbour POS/lemma comes from the same
   pack; no external POS tagger is used.
4. For verbs, only one lemma group is accepted; the chosen sense is the lowest
   source `senseIndex`.
5. For nominals, prefer nouns over adjectives unless an intensifier/adjective
   context applies; use person/relation/possessive cues and a unique
   `frequencyLemma` prior.
6. Score senses using source `senseIndex`, gloss simplicity, possessive/
   relation/indefinite/definite cues, person cues, uncountability and
   adverb-like glosses; require a margin of 1 for a “strong” rule, otherwise 3.
7. Build up to six alternatives and return `null` when the margin is insufficient.

There is no learned WSD model, no contextual POS tagger, no morphological FEATS
and no dependency parser in the current core. The current code is a
source-metadata-plus-keyword/grammar heuristic.

## 6. Baseline freeze

| Field | Value |
|---|---|
| Audit baseline HEAD | `6f8a65c6fedc7f62b65ab9bacdf73ff89c1d1928` |
| Baseline tree | `e7d4ebdb4f503f8524df94b8041b1871fe2ebfee` |
| Kotlin / algorithm / User DB changes in this audit | none |
| Core main dependencies | `kotlinx-coroutines-android:1.11.0` only |
| App language path | Compose Reader + `LocalLanguageCore`; no NLP library |
| External language resources | ignored `int1-english-pack.tsv`, `int1-english-expressions.tsv`, `int1-english-forms.tsv` |
| Public interface | `LanguageCore.analyze`, `LanguageCoreDiagnostics.analyzeWithTrace`, `LanguagePack`, `ContextRanker` |
| User DB | schema v1, unchanged |

The current selector is the comparison baseline. It must not be extended with new
word-specific rules while the off-the-shelf comparison is being prepared.

### 6.1 Tests re-run in this audit

In `worktrees/audit-language-core-01` (clean checkout, ignored language assets
not present):

```text
:core:testDebugUnitTest   86/86 PASS
:app:testDebugUnitTest    19/19 PASS
Total                    105/105 PASS
```

The core run includes `LocalLanguageCoreTest` 21/21,
`LanguageCoreDiagnosticsTest` 7/7, `ReaderCoreTest` 8/8,
`LinguisticScorerTest` 37/37, `LinguisticBatchRunnerTest` 8/8,
`TxtImporterTest` 5/5. These are selector/contract regressions with synthetic
packs, not real-language quality evidence. The earlier 208-test Android+JVM run
at `4772bb5` used the real pack and included Android instrumentation; it was not
re-run here because the clean audit checkout intentionally lacks the ignored
assets.

## 7. PoC 02 — recovered dictionary/ETL baseline

| Field | Value |
|---|---|
| Branch | `poc/02-dictionary` |
| Commit | `7696d52b2d2d694186ca7333c8fe4aad50283a7f` |
| Tree | `84d5a22038e70163ac53c3602d5cab17dd5da034` |
| Worktree status | clean |
| Full DB | local `.cache/db/spanish.db`, `2,159,194,112` bytes |
| DB SHA-256 | `07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9` |
| Raw sources | local ignored `.cache/raw/`; hashes match `results/manifest.json` |

### 7.1 Sources and licences

| Source | Version / snapshot | Licence | Use |
|---|---|---|---|
| Kaikki / Wiktextract Spanish JSONL | Wiktionary dump 2026-10-01; extract 2026-10-30; wiktextract `19f9a30…`; 1,119,672,965 B | CC BY-SA 4.0 + GFDL | lexemes, senses, glosses, forms |
| Doozan `es_allforms.csv` | commit `8e3d52e…`; data 2026-11-01; 73,972,529 B | repo CC-BY-4.0; file derived from Wiktionary/FreeLing; share-alike/legal review pending | forms |
| Doozan `frequency.csv` | same commit; 2,676,359 B | CC-BY-SA 3.0 (hermitdave/FrequencyWords) | frequency ranking |

Raw files and the full DB are not in Git. The DB is a derivative of
Wiktionary/Doozan data; publication/distribution is not approved.

### 7.2 Schema and counts

`etl/schema.sql` defines `provenance`, `lexemes`, `senses`, `forms`,
`form_lexemes`, `expressions`, `expression_tokens`, `examples`, `frequency`,
`manifest`. External identity is deterministic `uid`/`source_entry_id`, not
rowid.

Actual full build:

```text
lexemes            118,476
senses             148,233
forms            5,266,392
form_lexemes     5,098,861
examples            18,644
expressions          4,136
expression_tokens   14,103
frequency            159,927
unique lemmas      106,823
unique forms     2,852,853
integrity_check    ok
ETL               249.06 s, max RSS 2,572,976,128 B
```

### 7.3 Candidate lookup and metrics

`etl/lookup.py` is deterministic and context-free:

- exact normalized form first;
- direct lemma matches added;
- standard `al`/`del` contraction expansion;
- real expression rows, including complement-prefix `darse cuenta` vs
  `darse cuenta de`;
- optional folded/accentless fallback only when no exact candidates;
- rank = `log10(frequency+1)` + small exact-match bonus, stable uid tie-break;
- all candidates retained; no semantic selection.

Provisional corpus v0: 347 word tokens (228 normal / 54 holdout / 65 challenge),
author-annotated synthetic A2 text, CC0-1.0, **not independently verified**.

| Split | Candidate coverage | Top-1 lemma | Top-1 UPOS |
|---|---:|---:|---:|
| normal | 226/228 = 99.12% | 208/228 = 91.23% | 203/228 = **89.04%** |
| holdout | 54/54 = 100% | 46/54 = 85.19% | 48/54 = 88.89% |
| challenge | 65/65 = 100% | 61/65 = 93.85% | 62/65 = 95.38% |
| all | 345/347 = 99.42% | 315/347 = 90.78% | 313/347 = 90.20% |

The normal top-1 UPOS is below the 90% guideline; the holdout is small and
author-labelled. Candidate coverage is multi-candidate and cannot be compared
directly with a single-hypothesis engine.

PoC 02 fixture/unit tests were re-run: **24/24 PASS**. These test ETL/lookup
contracts on synthetic fixtures, not full Spanish coverage. The full DB exists
locally with the pinned SHA, but raw/DB publication is blocked by licence review.

### 7.4 English Pack derived from PoC 02

`INT1/PACK-SELECTION.md` and `research/build_english_pack.py`:

- selected union of every target word in the fixed dev/holdout lists plus the
  top 20,000 frequency forms;
- 19,774 requested forms; 18,291 present after usable-gloss filtering;
- 80,244 meaning rows; 13,952 source lexemes; 14.5 MB TSV;
- 9,023 expression rows / 7,593 surfaces, selected from real forms whose tokens
  intersect content targets plus the real expressions table;
- a source-gloss filter removes meta/technical senses and shortens
  parentheticals without inventing translations.

This selection explicitly uses dev/holdout target words, so candidate recall on
those sets is closed-set and potentially inflated. The pack is about 0.64% of
source forms, not a complete dictionary. The full PoC 02 DB is never packaged.

## 8. PoC 03 — recovered contextual NLP comparison

| Field | Value |
|---|---|
| Branch | `poc/03-contextual-nlp` |
| Commit | `52aeaa814dd177507ba0af415df6d81bc6d7b82c` |
| Tree | `091b1d2f6c1348555dc72a9f7a0aa378167e6cde` |
| Base | PoC 02 `7696d52…` |
| Worktree status | clean |
| Corpus | byte-for-byte PoC 02 v0; 347 tokens; SHA-256 in `results/dependency.json` |

### 8.1 Tools actually run

| Tool | Version | Evidence | Licence |
|---|---|---|---|
| Apache OpenNLP | 2.5.4; Spanish UD-GSD models 1.3-2.5.4 | Mac predictions + Android emulator harness; model/jar hashes in `models/manifest.json` | Apache-2.0 tools/models; training UD Spanish-GSD CC BY-SA 4.0 |
| UDPipe | 1.3.1; `spanish-gsd-ud-2.5-191206.udpipe` 29,122,974 B | Mac only; model SHA-256 `97d78e83…47c9` | code MPL-2.0; model **CC BY-NC-SA 4.0** |
| OpenNLP Android | patched local jar only | emulator API 36 arm64; original jar fails `XmlUtil` secure-processing; patch documented | local patch, not upstream; no security proof |
| UDPipe Android | not built | no NDK/JNI; `UDPIPE_ANDROID.md` | blocked toolchain + model licence |

Inputs: gold tokens with UTF-16 offsets for POS/lemma; raw tokenizer alignment
also measured. OpenNLP tokenizer exact gold spans 346/347 = 99.71%; UDPipe
335/347 = 96.54% with 88 segments vs 44, so alignment is preliminary.

### 8.2 Measured quality (historical, provisional corpus)

| System | Normal lemma raw | Normal lemma UD-alias | Normal POS | All POS |
|---|---:|---:|---:|---:|
| SQLite-only baseline | 91.23% | 94.30% | 89.04% | 90.20% |
| OpenNLP 2.5.4 | 82.46% | 88.16% | 88.16% | 88.47% |
| UDPipe 1.3.1 GSD | 82.46% | 89.47% | **94.30%** | **93.95%** |
| SQLite + UDPipe POS | **96.05%** | **96.49%** | 99.12% | 99.14% |
| SQLite + OpenNLP POS | **96.05%** | **96.49%** | 97.37% | 97.98% |

The hybrid is a candidate/POS filter, not a new WSD model:

- take PoC 02 candidates;
- take the engine's predicted POS;
- filter candidates by POS; if none match, use dictionary ranking; if multiple
  remain, keep dictionary order and mark `pos_ambiguous`;
- gold is used only by the separate scorer, never for selection.

Key limits:

- 347 synthetic tokens, one gold MWE, author-draft labels; not a product
  benchmark.
- `fui` ir/ser remains unresolved; `banco` bank/bench is not solved by POS;
  voseo/clitics are poorly handled; OpenNLP no FEATS/dependencies; UDPipe model
  is non-commercial.
- OpenNLP Android patch removes a JAXP secure-processing flag; acceptable only
  for trusted bundled model XML, needs upstream/device recheck.
- Hybrid gain over the OpenNLP hybrid is only 1–4 tokens on this corpus.
- No final engine was selected.

PoC 03 offline protocol/artifact tests were re-run: **32/32 PASS**. This verifies
the recorded predictions/metrics and hybrid selection protocol; it does not
re-validate the language quality against independent gold. The models are
present locally with matching hashes, but are not in Git.

## 9. Missing evidence / not claimed

- No independent human-reviewed Spanish/English gold, no owner-held blind
  holdout, and no evidence that any historical holdout is independent. The
  executor must not seek or read the future blind holdout/gold.
- No proof that the 100-item dev corpus, old holdout, or holdout-2 generalizes to
  ordinary Spanish; labels are agent drafts and the pack is target-word closed.
- No real-text semantic evaluation of the current `SimpleContextRanker`; its
  tests are regression examples, often the same sentences that define the
  cues.
- No Android runtime measurement of UDPipe; no physical S25 Plus mass linguistic
  evaluation. The phone is not a benchmark harness for WSD.
- No legal approval for PoC 02 raw data/DB, English Pack, OpenNLP training-data
  obligations, or UDPipe GSD model.
- PoC 02 full ETL was not re-run in this audit (2.16 GB DB already present with
  pinned SHA); PoC 03 quality runs were not re-executed; only offline artifact
  tests were re-run.
- No final architecture or third-party technology is selected.

## 10. Decisions recorded for the next stage

1. Further word-specific WSD development is **frozen**.
2. `SimpleContextRanker`/`ContextualSenseSelector` at `6f8a65c` is the historical
   comparison baseline.
3. Ready-made NLP/WSD technologies are researched before choosing a new
   architecture; no technology is preselected.
4. The PoC 02/03 audit precedes PoC 07; PoC 07 is not started.
5. Previously disclosed holdout sets are regression data only; a new independent
   holdout/gold remains outside executor access.
6. Physical phones are not used for mass linguistic evaluation.
7. No new word rules, libraries, models, dictionary repacks or User DB changes
   are part of this audit.

## 11. Reproduce this audit

Current branch:

```bash
cd experiments/06-integration/INT0
./gradlew --offline --no-daemon :core:testDebugUnitTest :app:testDebugUnitTest
```

PoC 02 historical worktree:

```bash
cd worktrees/poc-02/experiments/02-dictionary
python3 -m unittest discover -s tests -v
shasum -a 256 .cache/db/spanish.db
```

PoC 03 historical worktree:

```bash
cd worktrees/poc-03/experiments/03-contextual-nlp
sh scripts/verify.sh
```

The PoC worktrees and their `.cache` data are local historical evidence, not part
of the public audit branch. Exact commit/tree hashes and the hashes above make
the claims checkable; raw data, models and APKs are not published.
