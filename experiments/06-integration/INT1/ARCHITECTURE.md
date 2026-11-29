# INT1 — architecture

> **HISTORICAL — Russian-primary/SQLite draft.** This is not the current
> English architecture. Current implementation is documented in
> [docs/ARCHITECTURE.md](../../../docs/ARCHITECTURE.md) and
> [INT1/README.md](README.md); this file is retained only for history.

**Status:** Checkpoint A draft for owner/coordinator approval.
**Worktree:** `worktrees/int1-language-core`
**Branch:** `task/int1-language-core`
**Base:** `dcf9ec88721fea04ba04fae9eff7463e74e1fe5b` (INT0 V3 partial + backlog)
**Scope:** one INT1 build combining the two open technical defects with the
first offline Spanish–Russian Language Core.

This document defines boundaries and contracts. It does not claim that any
source is legally cleared or that the corpus is linguistically final.

## 1. Layers

```text
                 Language Pack (read-only, versioned)
                 ├─ Spanish forms / lemmas / POS
                 ├─ Russian meanings (source + version)
                 ├─ optional English meanings
                 └─ provenance / licence manifest
                              │
                              ▼
:core  LanguageCore (offline, no Compose, no network)
       form lookup → lemma/POS candidates → contextual ranking
       → WordAnalysis(Resolved | Ambiguous | Missing | Error)
                              │
              ┌───────────────┴───────────────┐
              ▼                               ▼
       Reader / Word Card                User DB snapshots
       selection, outside/Back/X         occurrence, chosen meaning,
       focus + learning highlight        source, selection method
                              │
                              ▼
                 LookupEvent / highlight projection
```

DeepSeek remains outside this path. It is an explicit explanation request only;
it never supplies a dictionary meaning or turns `Missing` into `Resolved`.

## 2. Modules

- `:core` — pure domain contracts and the offline Language Core implementation.
  It must not depend on Compose, Android UI, or network clients.
- `:app` — Reader, Word Card, controller/state, settings and UI tests.
- `:llm` — existing explicit DeepSeek client; unchanged by Language Core.
- `:secure` — existing key storage; unchanged.
- A host-side ETL script (not a runtime dependency) builds the read-only
  Language Pack and its manifest. Python is allowed for ETL only.

No new runtime engine or model is introduced by checkpoint A. If the corpus
shows that dictionary-stored forms are insufficient, a morphological runtime is
a separate decision with licence, ARM64 and footprint evidence.

## 3. Language Pack boundary

The Language Pack is a separate read-only SQLite artifact with its own version,
checksum and provenance. It is not the PoC 02 database and is not the User DB.

Minimum logical tables:

```text
forms        normalized form, surface/lemma, POS/UPOS, features, source
lexemes      stable lexeme identity, lemma, POS, source
meanings     stable meaning identity, lemma/POS link, language, text,
             sense label, region/register, source/version/licence
expressions  optional: token sequence, expression identity, meaning link
manifest     component versions, source IDs, licence IDs, checksums
```

The exact SQL is checkpoint B work. Stable user-facing identities must not be
rowids or source order. A meaning is identified by
`(source, source_version, meaning_id)`, not by a Spanish sense ID that may not
exist in another source.

## 4. Language Core contract

```kotlin
interface LanguageCore {
    suspend fun analyze(target: WordTarget): WordAnalysis
}

data class WordTarget(
    val surfaceForm: String,
    val normalizedForm: String,
    val blockId: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val sentence: String,
)

sealed interface WordAnalysis {
    data class Resolved(val meaning: LexicalMeaning)
    data class Ambiguous(val alternatives: List<LexicalMeaning>)
    data class Missing(val reason: MissingReason)
    data class Error(val message: String, val retryable: Boolean)
}
```

`LexicalMeaning` carries `meaningId`, indexed `form`, lemma, POS/UPOS, Russian
text, optional English text, optional sense label/region/register/tags, source
ID, source version and licence ID. The Card contract is in [WORD-CARD.md](WORD-CARD.md).

### Pipeline

1. **Token boundary** — Reader supplies the exact UTF-16 token range and its
   sentence. No whole-document transfer.
2. **Form lookup** — indexed lookup of the normalized surface form.
3. **Lemma/POS candidates** — one form may map to several lemmas/POS. Keep all
   candidates; do not collapse to the first row.
4. **Meaning mapping** — Russian meanings are looked up by lemma/POS/sense
   identity. English is a separate optional field, never proof of Russian.
5. **Contextual ranking** — grammar, agreement, articles/prepositions,
   auxiliaries, nearby words, common expressions and explicit regional tags.
6. **Policy** — return `Resolved` only where the evidence is sufficient;
   otherwise `Ambiguous`; if no Russian meaning exists, `Missing`.
7. **Snapshot** — the chosen meaning and source are persisted in User DB; the
   occurrence and source remain linked.

### Lemmatization

The first implementation uses dictionary-stored forms (`comió → comer`,
`fui → ir/ser`, `ventanas → ventana`). It does not invent a lemma for an unseen
form. If the form is absent, the result is `Missing` or `Ambiguous`, not a
fabricated analysis.

This is a deliberate limitation, not an Alpha requirement. A morphological
runtime may be considered later only if the fixed corpus demonstrates a real
gap and the owner approves the engine/licence/size decision.

### Context ranking

The analyzer is explainable and bounded:

- candidate POS/UPOS and morphology;
- articles, prepositions, auxiliaries and agreement;
- adjacent tokens and a small set of dictionary expressions;
- explicit regional/register tags.

It is not a trained WSD model and does not call an LLM. If `banco` has no
disambiguating context, the result is `Ambiguous` (`банк` / `скамейка`); it must
not guess confidently. `vino` in `Ayer vino mi amigo` is distinguished by the
verb construction; `vino` in `Bebimos vino tinto` by the noun construction.

## 5. Reader integration

- The Reader remains `LazyColumn`-based.
- A tap starts one token-scoped analysis on `Dispatchers.IO`; scrolling is not
  blocked.
- A new word/tap cancels or ignores the previous generation; a late response
  cannot replace the new card.
- No full document is loaded for one lookup; the existing Document Model and
  token offsets are used.
- Local lookup performs no network call. DeepSeek is only the explicit AI action.
- The card state machine handles outside tap, Back, X, replacement and stale
  responses; see [WORD-CARD.md](WORD-CARD.md).

## 6. User DB

The existing User DB stores documents, blocks, progress, lexical units,
lookup events/candidates and saved words. INT1 needs to preserve:

- the document/block/UTF-16 occurrence;
- the selected meaning/candidate and its Russian/English text;
- source ID/version/licence and selection method (`DIRECT`, `CONTEXT`,
  `USER_SELECTED`);
- enough snapshot data to show the same committed result after restart;
- the link from LookupEvent to the learning highlight.

The migration is **additive** and must:

- preserve all existing documents, history and progress;
- not rewrite old gloss snapshots;
- pass an upgrade test on a populated v1 database;
- keep position/anchors untouched.

No migration is written before the schema contract is approved in checkpoint A/B.

## 7. Learning highlight

Minimal INT1 behavior:

- a successful committed `Resolved` or user-selected lookup may produce one
  neutral amber learning mark for the lexical unit;
- `Ambiguous`, `Missing`, AI explanations and mere card opening do not;
- the blue focus bubble is separate and temporary;
- viewing is not `Learned`;
- no decay algorithm, qualified-encounter scoring, or automatic `Learned`
  status in INT1.

The existing LookupEvent occurrence key and display-commit rules remain the
source of truth. Highlight projection must be idempotent across recomposition
and app restart.

## 8. Offline DeepSeek boundary

The Language Core never depends on DeepSeek. The explicit AI action has a
separate error contract:

- no usable network → `No internet connection. Connect and retry.`;
- network present but DNS/server/route unreachable → a clear reachability error
  with retry;
- technical details such as `host resolution failed` go to diagnostic logs only;
- local word card remains fully usable;
- no automatic requests.

See [WORD-CARD.md](WORD-CARD.md) and checkpoint B/C for tests.

## 9. Performance and device evidence

- Lookup is token-scoped and indexed; no all-document parsing for one tap.
- Measure p50/p95 lookup time, cold start, memory and APK/data footprint on
  ARM64 Android emulator.
- Repeat the critical measurements on the S25 Plus in checkpoint D.
- Do not invent hard size limits in this checkpoint. The temporary INT0 Reader
  limits are not Alpha requirements and are not part of Language Core.
- No network in local lookup; no paid live request in tests.

## 10. Checkpoint B/C/D

- **A:** contracts, sources, corpus, acceptance (this directory).
- **B:** build the Language Pack prototype and `LanguageCore` with unit tests,
  baseline/top-1 comparison and the fixed corpus harness.
- **C:** Reader/Word Card/highlight/offline DeepSeek integration and
  instrumentation tests.
- **D:** one owner build, correctness-of-meaning evaluation, ARM64/S25
  measurements, final report.

## 11. Non-goals

- trained WSD model or local LLM;
- mass machine translation of English glosses;
- full Alpha/MVP vocabulary, decay or SRS;
- distribution of an uncleared combined database;
- changing PoC 02 DB variant A;
- new DeepSeek tasks or paid live calls.
