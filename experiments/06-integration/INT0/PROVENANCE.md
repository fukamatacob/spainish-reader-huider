# INT0 Provenance and Reuse Register

**Status:** Checkpoint A proposal. Every copied/adapted file must keep this register
up to date and a header/source note where practical.

## 1. Base and source checkpoints

| Source | Worktree / branch | SHA | Use in INT0 |
|---|---|---|---|
| PoC 05 integration base | `worktrees/poc-05`, `poc/05-integrations` | `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab` | base for this task; Visual Grammar v2 final local checkpoint |
| PoC 05A Document Model | `poc-05` history | `13f7e3e68b5ddf6cbe9586b2448e7c9daf26b79a` | Document Model, decoder, TXT importer, stable IDs |
| PoC 05D LLM client | `poc-05` at INT0 base | `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab` (lineage `1e13348ae25eff6f90c86020df080af91f3cd783`) | LLM models/client/service/prompt contract, including the additive `thinkingMode` field |
| PoC 05E secure storage | `poc-05` at INT0 base | `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab` (security lineage `8d971c6b03b7b6b2e84357d0ae3e55c1362d25e9`) | Keystore store, credential provider, secure session |
| PoC 02 dictionary | `worktrees/poc-02`, `poc/02-dictionary` | `7696d52b2d2d694186ca7333c8fe4aad50283a7f` | SQLite schema concepts, lookup semantics, synthetic fixture concepts |
| PoC 03 NLP | `worktrees/poc-03`, `poc/03-contextual-nlp` | `52aeaa814dd177507ba0af415df6d81bc6d7b82c` | **not reused** in INT0 |
| PoC 04 Reader | `worktrees/poc-04`, `poc/04-reader` | `56f2b176113b453f7707ab62f404c326a0a6159f` | Reader geometry, gestures, Compose interaction patterns |
| Donor Spanish Reader | `awkay/spanish-reader` | `78de2b613e4145bb8104548ddf42b4f4555a75f5` | MIT; no code copied verbatim; only documented ideas |

PoC 05 head `00d11dc` contains the final v2 review docs and is the exact source for
copied 05D/05E files. The older component SHAs are lineage references only. INT0
must record the exact imported blob hashes (path + `git rev-parse <sha>:<path>`)
when code is copied in B, and must inspect the packaged APK/assets to prove that
Kaikki/Doozan data and the 2.16 GB DB are absent.

## 2. Component reuse decisions

| Component | Source | Decision | Notes |
|---|---|---|---|
| `TextDecoder` | 05A | **ADAPT** | Keep BOM/strict UTF-8/explicit CP1252 policy; UI exposes no silent guessing. |
| `TxtImporter` | 05A | **ADAPT** | Keep paragraph/block preservation; INT0 rejects empty input at save. |
| `DocumentModel` + stable IDs + `anchorAt` | 05A | **ADAPT** | Shared model; add persistence mapping; do not fork a second model. |
| CommonMark/Markdown adapter | 05A | **NOT INTEGRATED** | Markdown is out of INT0 UI; no CommonMark dependency needed yet. |
| `ReaderDocument`/`ReaderGeometry`/`ReaderScreen` | 04 | **ADAPT** | Keep real `TextLayoutResult` hit testing and gesture/stale-response behavior; replace stub data with Document/tokenizer/dictionary. |
| `ReaderState` | 04 | **REWRITE/ADAPT** | Preserve generation/cancellation ideas; add real User DB and local dictionary states. |
| Reader system fonts | 04 | **TEMPORARY** | Not Terra Bento final fonts; documented limitation. |
| `LlmModels`/`LlmClient`/`LlmService`/`LlmPrompt` | 05D | **ADAPT** | Preserve four working operation contracts; UI exposes only clarify/sentence translation. |
| `AndroidKeystoreSecretStore`/`SecretEnvelope` | 05E | **ADAPT** | Rename profile namespace; no macOS Keychain import; Android UI only. |
| `KeystoreCredentialProvider`/`SecureLlmSession` | 05E | **ADAPT** | One fixed DeepSeek connection; preserve cancellation/revocation semantics. |
| PoC 02 full SQLite DB | 02 | **NOT SHIPPED** | 2.16 GB derivative data; licence/share-alike unresolved and too large. |
| PoC 02 schema/lookup concepts | 02 | **ADAPT** | Implement a small Kotlin read-only lookup against a CC0 fixture; keep candidates/ambiguity. |
| PoC 03 OpenNLP/UDPipe | 03 | **NOT INTEGRATED** | No approved runtime/model/licence decision; long-press phrase detection omitted. |
| Visual Grammar v1/v2 | 05E/vg2 | **NOT INTEGRATED** | Preserved as research; no vg2 source or UI in INT0. |
| TTS | 05E | **NOT INTEGRATED** | Out of INT0 scope. |
| Full dictionary/NLP/LLM prefetch | 02/03/05D | **NOT INTEGRATED** | No mandatory background preprocessing; local lookup and explicit AI only. |

## 3. Licence register (initial)

| Item | Licence | Obligation / status |
|---|---|---|
| INT0 original code | project code | Follow project ownership; no donor code copied verbatim |
| PoC 05A/B/C/D/E own code | project code, already reviewed | Preserve notices and source SHA |
| Donor `awkay/spanish-reader` | MIT | No verbatim copy in INT0; if any snippet is copied later, retain MIT notice and commit SHA |
| CommonMark Java | BSD-2-Clause | Not used in INT0 unless Markdown is added; no dependency now |
| OkHttp/Okio | Apache-2.0 | Keep `NOTICES`/Apache text in app distribution |
| kotlinx-coroutines/serialization | Apache-2.0 | Keep notices |
| AndroidX/Compose/Material 3 | Apache-2.0 | Keep notices |
| Material icons | Apache-2.0 | Keep notices |
| JUnit (test only) | EPL-1.0 | Not in runtime APK |
| Dictionary fixture | **CC0-1.0, own synthetic data** | Keep source TSV/JSON and generation manifest; explicitly label limited coverage |
| Kaikki/Wiktionary data | CC BY-SA 4.0 + GFDL | **not shipped**; full DB remains local |
| Doozan forms/frequency | CC BY 4.0 / CC BY-SA 3.0, upstream derived | **not shipped**; legal review required before any distribution |
| UDPipe/OpenNLP models | not selected | no model/data shipped |

The full 2.16 GB DB and raw Kaikki/Doozan files must remain in ignored local caches.
Only a small, original CC0 fixture plus its generation script/manifest may enter
Git/APK. This is a hard gate: no derivative Wiktionary database is packaged until
the owner obtains a licence review.

## 4. Dictionary fixture provenance

B will add `dictionary-fixture/` containing:

- `words.tsv` — hand-authored A2/common Spanish entries with English glosses,
  POS, lemma and selected inflected forms, including the positive INT0 sample
  cases (`comió`, `vino`, `fui`, `banco`) and `ventana` outside the sample.
  `guagua` is **not** in the positive fixture; it lives only in a separate
  negative-test fixture to prove the explicit missing state;
- `build_fixture.py` — deterministic SQLite builder;
- `manifest.json` — source label and owner `original CC0-1.0`, counts, SHA-256,
  schema/fixture tokenizer/normalizer versions and exact source list;
- generated `int0-dictionary-v1.db` — small asset, committed only if the licence
  register confirms CC0 and the size is measured/reported.

No Wiktionary/Doozan rows are copied into this fixture. If a word is not in the
fixture, the UI shows a limited-coverage missing state, not a guessed translation.

## 5. Change control

- When copying a file, add a short header: `Adapted from <project> <path> at <SHA>;
  see INT0/PROVENANCE.md`.
- Update this register in the same commit as any new copied dependency/data.
- Re-check the actual release APK/AAB notices before any distribution; this
  register is not a legal opinion.
