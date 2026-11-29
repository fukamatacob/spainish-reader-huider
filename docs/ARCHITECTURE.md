# Фактическая архитектура

Обновлено: 29 ноября 2026 г. (POST-AUDIT-01).
Документ описывает **работающий локальный код** INT1 и его проверенные
границы. Исторические `INT1/ARCHITECTURE.md` (Russian/SQLite draft) и
`TECHNICAL_AUDIT.md` (донор) не заменяют этот документ.

## 1. Модули

| Модуль | Назначение | Ключевые точки |
|---|---|---|
| `:core` | Языковое ядро, Reader-домен, User DB | `LanguageCore`, `LocalLanguageCore`, `DelimitedLanguagePack`, `FormIndex`, `UserRepository`, `UserDatabase` |
| `:app` | Android UI и orchestration | `ReaderController`, `ReaderScreen`, `AppContainer`, `LlmCoordinator`, `NetworkStatus` |
| `:llm` | DeepSeek client/contracts | mock-only tests; live-запросы не являются частью CI |
| `:secure` | Ключи и secure session | `AndroidKeystoreSecretStore`, `SecureLlmSession` |

`AGENTS.md` требует native Kotlin/Compose, offline-first, отдельные language
data/cache/User DB и отсутствие обязательного backend. Текущая реализация этому
соответствует: локальный словарь работает без сети, DeepSeek — только explicit.

## 2. Поток Reader → Language Core → Card

```text
TXT/paste
  → Document Model / blocks / tokens
  → ReaderController focus session
  → LocalLanguageCore.analyze(WordTarget)
      → expression index (longest match)
      → exact form lookup
      → source-backed form index fallback (form → lemma/POS)
      → target-language candidates
      → ContextualSenseSelector + conservative fallback
      → Resolved / Ambiguous / Missing / Error
  → TranslationEntry / quick popover / full Word Card / More
  → LookupAcknowledgement (only when the card row is actually visible)
  → User DB v1 LookupEvent + candidates
  → history projection / learning highlight
```

`Resolved` с alternatives означает выбранный primary + alternatives для
карточки. В History для direct `RESOLVED` пишется **один** primary candidate;
alternatives не считаются просмотренными значениями. Для `Ambiguous` событие
хранит набор кандидатов; explicit promotion записывает фактически выбранный
кандидат.

## 3. Language Pack и form index

Текущий English Pack — внутренний TSV-набор, производный от PoC 02 variant A
(read-only), не SQLite-пакет и не распространяемый артефакт:

- `int1-english-pack.tsv` — около 14.5 MB, meanings/form/POS/source metadata;
- `int1-english-expressions.tsv` — около 1.3 MB, real expression rows;
- `int1-english-forms.tsv` — около 11.65 MB, source-backed form→lemma/POS links
  с однозначными accent-folded aliases.

Assets **ignored by Git**; лицензии/provenance не разрешены. `AppContainer`
загружает их, если они присутствуют; без них Language Core не получает реальный
English pack, а real-data тесты пропускаются через `assumeTrue`.

`DelimitedLanguagePack` хранит exact-form map и lazy lemma map.
`DelimitedFormIndex` — один form-sorted `Array<String>` + binary search; это
сделано после того, как map из ~130k объектов исчерпала 192 MB heap на AVD.
`LocalLanguageCore` использует form index только после exact miss; он не
изменяет Reader token и не изобретает лемму.

## 4. User DB и Reader state

`UserDatabase` — SQLiteOpenHelper, schema asset `schemas/1.sql`,
`USER_DB_VERSION = 1`. Схема и helper не менялись между 0.3.0 и 0.3.1.
Отдельная User DB хранит:

- documents/blocks;
- reading progress;
- lexical units;
- lookup events/candidates;
- saved words.

History query читает только `display_committed = 1`; highlight — committed
`RESOLVED` events. История не должна содержать LookupEvent, который не был
показан. P1/P2 изменения 0.3.1 не добавляют миграцию и не меняют v1 contract.

Reader UI: `LazyColumn`, quick popover, full card, outside/Back/X dismissal,
reading position, highlight. `ReaderController` сериализует admitted History
write, защищает late response по session/generation и очищает stale History
error после успешной записи.

## 5. LLM, offline и безопасность

- `NetworkStatus` читает `ConnectivityManager` capabilities
  (`INTERNET`, `VALIDATED`, transport) и не делает запрос.
- `LlmCoordinator` проверяет preflight **до** `Loading`; при отсутствии
  validated network возвращает explicit offline error без HTTP.
- Различаются: no internet, validated network + unreachable host, HTTP status,
  timeout. Debug logcat содержит preflight snapshot, `HTTP attempt` и result
  class+ms; payload/key не логируются.
- Ключи хранятся через Android Keystore/secure session; в Git ключей нет.
- Physical S25 Plus network behavior remains unverified; emulator tests inject
  a network predicate and do not prove the phone's Wi-Fi/cellular path.

## 6. Тесты и evidence levels

Фактический прогон 29.11.2026:

| Модуль | JVM | Android |
|---|---:|---:|
| `:core` | 47 | 17 |
| `:app` | 16 | 26 |
| `:llm` | 3 | — |
| `:secure` | 29 | 11 |
| **Итого** | **95** | **54** |

Все 149 прошли на `reader-poc01-s25` AVD, Android 16. Это техническая проверка
интеграции и контрактов, не product acceptance. English evaluation-тесты
частично только печатают метрики; real-data тесты требуют ignored assets.
Physical S25 Plus D-test, live API, API 26 и лицензии остаются отдельными
уровнями проверки.

См. `INT1/TEST-EVIDENCE-0.3.1.md` и `INT1/D-TEST-0.3.1.md`.

## 7. Что не реализовано / не подтверждено

- Нет trained WSD-модели, Stanza/AMuSE/embeddings или PoC 07 runtime.
- PoC 03 contextual NLP не интегрирован; текущий selector — rule-based.
- Нет полного/лицензионно очищенного English Pack; текущий пакет —
  corpus-targeted internal subset.
- Нет независимого human-reviewed корпуса, blinded holdout или подтверждения
  семантической точности 635 Resolved.
- Нет физического S25 Plus результата 0.3.1; нет live DeepSeek проверки.
- API 26 migration/initialization и реальные peak memory/latency на телефоне не
  подтверждены.

## 8. Ссылки

- [SPEC.md](../SPEC.md) — требования, v0.22.
- [PROJECT_STATE.md](PROJECT_STATE.md) — текущий индекс.
- [TECHNICAL_DECISIONS.md](TECHNICAL_DECISIONS.md) — журнал с исходной и
  текущей записями.
- [INT1/README.md](../experiments/06-integration/INT1/README.md) — INT1 status.
- [INT1/PACK-SELECTION.md](../experiments/06-integration/INT1/PACK-SELECTION.md)
  — происхождение и bias пака.
