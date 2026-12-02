# Фактическая архитектура

Обновлено: 30 ноября 2026 г. (Roadmap v2; LEXICAL-EVAL-FREEZE-01-R1; фактический код не изменён).
Документ описывает **работающий локальный код** INT1 и его проверенные
границы. Исторические `INT1/ARCHITECTURE.md` (Russian/SQLite draft) и
`TECHNICAL_AUDIT.md` (донор) не заменяют этот документ. Текущий
`SimpleContextRanker`/`ContextualSenseSelector` — **исторический baseline**, не
принятая продуктовая архитектура; подробный аудит:
[LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md).

## 0. Фактическая, исследовательская и целевая архитектура

Документ разделён на три части.

- **§§1–8 описывают фактическую архитектуру** работающего кода INT1 на
  checkpoint `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb`. Это наблюдаемое
  состояние, а не утверждённая цель.
- **§9 — исследуемая архитектура, не реализация.** Раздел фиксирует
  исследовательские направления (dict-xs, Bergamot, нейтральный baseline и
  связанные ограничения). Он не является ни фактической, ни утверждённой
  целевой архитектурой.
- **Целевая архитектура Language Core** утверждена отдельно:
  [LANGUAGE_CORE_SPEC.md](LANGUAGE_CORE_SPEC.md),
  [LANGUAGE_CORE_ACCEPTANCE.md](LANGUAGE_CORE_ACCEPTANCE.md) и
  [ADR-022](TECHNICAL_DECISIONS.md#adr-022). Она описывает заменяемый Language
  Core, стабильный доменный контракт, независимую идентичность пользовательских
  данных и deterministic fake для продуктовой разработки.

Целевая архитектура **не реализована**. Ни один раздел фактической или
исследовательской архитектуры не следует читать как её подтверждение.
Расхождения между фактом и целью зафиксированы в private evidence
RISK_EVIDENCE_MATRIX; метаданные и доступ — через
[#100](https://github.com/fukamatacob/spainish-reader-huider/issues/100).

### 0.1 Подтверждённые ограничения фактического кода

Независимо подтверждены аудитом исходников checkpoint `2cd6408` (см. #100):

| ID | Подтверждённое ограничение |
|---|---|
| R01 | Reader зависит от словарного ресурса: путь `WordAnalysis → LocalLookupResult → TranslationEntry` требует словарного DTO |
| R02 | `WordTarget` передаётся с sentence-relative координатами, тогда как DTO документирует block-relative |
| R04 | Mapper теряет часть provenance и объединяет кандидатов по совпадающим lemma/POS/gloss |
| R06 | User ID (lexical unit) зависит от версии словаря и form UID |
| R07 | Новый контекстный gloss для того же ID конфликтует с проверкой immutable lexical snapshot |
| R08 | История привязана к старой сегментации/ревизии текста |

Подтверждённые ограничения — это факты о текущем коде, а не дефекты целевой
архитектуры. Runtime-дефекты, Android-поведение и миграции реальной User DB
здесь не воспроизводились. Старый словарный DTO-путь и целевой contract seam
сосуществуют: целевой seam вводится адаптером, а не заменой DTO.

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
  → Document Model / blocks
  → ReaderTokenizer + SpanishNormalizer (UTF-16 block offsets)
  → ReaderController focus session
  → LocalLanguageCore.analyze(WordTarget)
      → expression index (longest match)
      → exact form lookup (DelimitedLanguagePack)
      → source-backed form index fallback (form → lemma/POS)
      → target-language candidates (translation filter)
      → SimpleContextRanker
          → explicit word-specific rules
          → ContextualSenseSelector
          → determiner / frequency / primary-sense fallbacks
      → Resolved / Ambiguous / Missing / Error
  → TranslationEntry / quick popover / full Word Card / More
  → LookupAcknowledgement (only when the card row is actually visible)
  → User DB v1 LookupEvent + candidates
  → history projection / learning highlight
```

Порядок приоритета: expression index → word-specific `when` branches →
`ContextualSenseSelector` → determiner/frequency/single-group fallbacks. Это
эвристика на source metadata и соседних словах, не trained WSD и не
morphological analyzer.

`Resolved` с alternatives означает выбранный primary + alternatives для
карточки. В History для direct `RESOLVED` пишется **один** primary candidate;
alternatives не считаются просмотренными значениями. Для `Ambiguous` событие
хранит набор кандидатов; explicit promotion записывает фактически выбранный
кандидат.

### 2.1 Компоненты Language Core

| Функция | Файл / метод | Источник |
|---|---|---|
| Токенизация и UTF-16 offsets | `core/.../reader/ReaderTokenizer.kt` `tokenize`, `ReaderModels.kt` `ReaderDocument.from` | paragraph text |
| Нормализация | `core/.../model/SpanishNormalizer.kt` `normalize` | surface form; NFC + lowercase, accents kept |
| Границы предложения/контекста | `SentenceSegmenter.boundsAt`, `ContextClipper.clip` | block text |
| Exact/folded/lemma lookup | `DelimitedLanguagePack.candidates`, `candidatesForLemma` | `int1-english-pack.tsv` (ignored) |
| Form→lemma/POS | `DelimitedFormIndex.lookup` | `int1-english-forms.tsv` (ignored) |
| Expressions | `LongestMatchExpressionIndex.match`, `expressionHeads` | `int1-english-expressions.tsv` (ignored) |
| Word-specific rules | `SimpleContextRanker.rank`, `when (normalized)` lines 52–231 | pack candidates + sentence cues |
| General selector | `ContextualSenseSelector.rank` | neighbour candidates, POS, source sense/frequency |
| Result facade | `LocalLanguageCore.analyze` | expression/exact/form-index/ranker |
| Card/History mapping | `ReaderController.lookupWithLanguageCore`, `toLookupResult`, `toEntry`, `toAcknowledgement` | `WordAnalysis` → local candidate/acknowledgement |
| Persistence/highlight | `UserRepository.recordDisplayedLookup`, `promoteCandidate`, `highlights` | User DB v1 |

Полная таблица с ограничениями и тестами — в
[LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md).

## 3. Language Pack и form index

Текущий English Pack — внутренний TSV-набор, производный от PoC 02 variant A
(read-only), не SQLite-пакет и не распространяемый артефакт:

- `int1-english-pack.tsv` — около 14.5 MB, meanings/form/POS/source metadata;
- `int1-english-expressions.tsv` — около 1.3 MB, real expression rows;
- `int1-english-forms.tsv` — около 11.65 MB, source-backed form→lemma/POS links
  с однозначными accent-folded aliases.

Assets **ignored by Git**; лицензии/provenance не разрешены. `AppContainer`
загружает их, если они присутствуют; без них Language Core не получает реальный
English pack, а real-data Android tests нельзя считать выполненными в чистом
checkout без внешних ресурсов.

Известное ограничение: `AppContainer` перехватывает ошибки expressions/form
index через `getOrDefault(empty)`/`getOrNull()`, поэтому отсутствующий или
повреждённый обязательный ресурс может дать reduced-coverage core без явного
состояния ошибки. Это зафиксировано как residual в `INT1/SCOPE-0.3.2.md` и не
исправляется в этом аудите.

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
`RESOLVED` **и** `AMBIGUOUS` events, сгруппированные по `occurrence_key`.
История не должна содержать LookupEvent, который не был показан. P1/P2
изменения 0.3.1 не добавляют миграцию и не меняют v1 contract.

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

Исторический полный прогон 30.11.2026 на `4772bb5` (real pack + Android):

| Модуль | JVM | Android |
|---|---:|---:|
| `:core` | 86 | 21 |
| `:app` | 19 | 39 |
| `:llm` | 3 | — |
| `:secure` | 29 | 11 |
| **Итого** | **137** | **71** |

Все 208 прошли на `reader-poc01-s25` AVD, Android 16. Это техническая проверка
интеграции и контрактов, не product acceptance. English evaluation-тесты
частично только печатают метрики; real-data тесты требуют ignored assets.
Physical S25 Plus D-test, live API, API 26 и лицензии остаются отдельными
уровнями проверки.

В LANG-ARCH-AUDIT-01 на `6f8a65c` без ignored assets перезапущены
`:core:testDebugUnitTest` **86/86** и `:app:testDebugUnitTest` **19/19**.
Это regression/contract evidence, не языковое качество.

См. `INT1/TEST-EVIDENCE-0.3.1.md`, `INT1/D-TEST-0.3.1.md` и
[LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md).

## 7. Что не реализовано / не подтверждено

- Нет trained WSD-модели, Stanza/AMuSE/embeddings или PoC 07 runtime.
- PoC 03 contextual NLP не интегрирован; текущий selector — rule-based и
  содержит word-specific ветки, замороженные как historical baseline.
- Основной аудит выполнен; R1 по исходным историям PoC 02/03 **BLOCKED** и отделён от критического пути dict-xs/Bergamot. Обзор готовых технологий завершён, но PoC 07 inference не запускался; ни один engine не выбран.
- Нет полного/лицензионно очищенного English Pack; текущий пакет —
  corpus-targeted internal subset.
- Нет независимого human-reviewed корпуса, blinded holdout или подтверждения
  семантической точности 635 Resolved. Former disclosed holdouts — regression,
  не independent.
- Нет физического S25 Plus результата 0.3.1; нет live DeepSeek проверки.
  Физический телефон не используется для массовой лингвистической оценки.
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
- [LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md) — фактический аудит
  Language Core, word-specific правил, PoC 02/03 и известных ограничений.

## 9. Исследуемая архитектура (не реализация)

[Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md) определяет сравнение dict-xs (target-aware lexical translation), Bergamot (MT + alignment/span extraction и HTML projection) и нейтрального словарного baseline на общих входах. Given-span не доказывает tap-only MWE discovery. LEXICAL-EVAL-FREEZE-01-R1 фиксирует development v2: `tap_only` передаёт только sentence + tapped token, `given_span` — oracle-span; gold MWE span не является входом для tap-only; alignment разделён на source span, discovered MWE span и English target span; dict-xs/dictionary baseline не обязаны выдавать межъязыковой alignment. v1 сохранён как historical. Морфология, словарные альтернативы, provenance, MWE discovery и политика неопределённости — отдельные контракты. Старый selector не возвращается как production fallback. Выбор кандидата только после независимой оценки; Android integration отдельно после решения и проверки ARM64 feasibility, parity, latency/RAM, отмены и офлайна. Сохраняются Reader/UI/Document Model и User DB. Ничего из этого раздела не объявлено интегрированным.
