# REPORT — ALPHA-VOCABULARY-CONTEXT-NAV-01 (R01)

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL TASK — ALPHA-VOCABULARY-CONTEXT-NAV-01](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7431568395)
- База: `ee61411a59f47d01a2097a2eefd7bfc24c16ccff` / tree `abe9d73dacdb0a0c58e8ca5be4efad7a7b5feafe`
- Ветка: `development/alpha-vocabulary-context-nav-01`
- Продуктовый коммит: **`b6cf738d516e0e977322e43b93fbefffb6753d03`** / tree `d91a3e47247ac049b71546161ef66bdef12b265d`
- Принятие R02 записано документационным коммитом-ребёнком базы: `58966e6` (содержимое исходного `10aa7f8`, точная база, без продуктовых изменений)
- Статус: **READY_FOR_TL**

R01 реализован в границах задания. Схема, Language Core, Reader-маркировка,
политика затухания/статусов, словарь и навигация Library не менялись.
Checkpoint `c00fb57` не менялся.

## 1. Что реализовано

### Типизированный контекстный запрос

```kotlin
data class VocabularyContextRequest(
    val lexicalUnitId: String,
    val eventId: String,
    val identity: SentenceIdentity,
)
```

Строка контекста в карточке стала кликабельной (`Open in Reader`). Запрос
собирается из `lexicalUnitId`, representative `eventId` и типизированной
`SentenceIdentity` группы. Поиска по тексту/лемме, перехода к первому блоку или
обычному сохранённому anchor при невалидном контексте нет.

### Точное разрешение и проверка

`UserRepository.lookupVocabularyContext` читает только метаданные события и
текущего блока:

- `display_committed = 1`, `resolution = 'RESOLVED'`;
- точные `event id`, `lexical_unit_id`, `document_id`;
- `documents.deleted_at IS NULL`;
- hash события, текущий hash блока и hash из запроса совпадают;
- `documentId`/`blockId` запроса совпадают с событием;
- есть валидный непустой token span.

`ReaderController.load()` для inspection-сессии:

- загружает документ существующим chunk-safe путём **один раз**;
- проверяет `stored.deletedAt == null`;
- сверяет событие с **тем же загруженным Reader-моделью**: block id, сохранённый
  hash, пересчитанный `CanonicalHash.block(text)`, UTF-16 границы, code-point
  boundaries, surface и выведенную `SentenceSegmenter` идентичность предложения;
- публикует `document`/`readerDocument` только после всех проверок;
- ставит `pendingAnchor` на representative token start.

При любом расхождении документ не публикуется, `load()` возвращает `false`, и
карточка остаётся открытой с actionable сообщением. История не пишется.

### Возврат и владение маршрутом

- Reader arrow и system Back возвращают в **исходную карточку** (`VocabularyDetail`
  того же unit), затем существующий back карточки — в список с прежними
  filter/search/sort и `LazyListState` (index + offset).
- `contextReturnUnitId` привязан к Reader-сессии.
- `contextOpenInFlight` блокирует повторный tap.
- `readerSessionGeneration` + отмена `readerLoadJob` не дают позднему completion
  открыть Reader после Back или другого маршрута.
- `leaveReader` и `leaveSettings` игнорируют второй Back от уже уходящей
  композиции; dangling return route не остаётся.
- Settings из context Reader явно закрывает inspection-сессию после
  `awaitPendingProgress()` и возвращает в исходную карточку. Обычный
  Reader → Settings → Back по-прежнему идёт в Library.
- Обычные Library/Start reading маршруты сохраняют Library return и normal resume.

### Прогресс, recency и encounters

- Context jump — программный осмотр: `touchDocument` при load не вызывается,
  начальная строка `reading_progress` не создаётся.
- Ранее записанная строка прогресса и anchor сохраняются байт-в-байт.
- При первом реально потреблённом пользовательском scroll:
  `onGenuineUserScroll()` один раз обновляет recency, а существующий debounced
  `saveAnchor` пишет обычный прогресс.
- Позиционирование контекста помечается как programmatic для encounter policy;
  пассивная стоянка не квалифицирует encounter. Реальный пользовательский scroll
  возвращает обычную provenance. Политика #13 не переписана.
- Lookup/popover/focus/mark при переходе не создаются.

## 2. Приёмочные проверки

Все проверки — Compose/Android и JVM на чистом коммите `b6cf738`.

| Требование TASK | Проверка |
|---|---|
| Click verified context → exact source occurrence | `exactContextOpensTheNewestDuplicateSentenceAndBothBackRoutesRestoreTheList` |
| Duplicate sentence text и same token offset в двух разных блоках | тот же тест: два блока одного документа, одинаковый текст, одинаковые offsets, разные `blockId` |
| Выбран точный representative среди повторов | тот же тест: два события одной единицы, representative — новейшее; группа и row tag проверены |
| Target виден, даже если отличается от durable resume | тот же тест: progress стоит в block 0, target — block 21; block 0 отсутствует, block 21 у верха viewport |
| Arrow round trip → same detail → list state | тот же тест: filter KNOWN, search, sort ALPHABETICAL, scrolled list; index/offset до и после равны |
| System Back round trip | `systemBackDuringLoadReturnsToTheCardAndALateCompletionCannotReopenTheReader` |
| Passive visit: progress/recency/lookup/encounter unchanged | тест выше + `passiveContextLoadLeavesProgressAndRecencyUntouchedButNormalLoadDoesNot`; пассивная стоянка 2.5 s |
| No-progress case | `aNoProgressInspectionStaysPassiveUntilARealUserScrollStartsTheNormalSave` |
| Genuine user scroll → normal progress path | тот же тест: swipe, затем реальная строка `reading_progress` и recency |
| Unavailable/stale source fails safely | `staleAndDeletedSourcesFailOnTheSameCardWithoutWritingHistoryOrProgress` (stale hash и soft-deleted документ) |
| Delayed request/back/rapid repeat | last completion + duplicate tap в `systemBackDuringLoad...`; exact identity mismatch в `contextLoadPublishesOnlyAnExactTokenAnchorFromTheSameModel` |
| Settings entry cannot leave dangling route | `settingsFromAContextReaderReturnToTheOriginatingCardWithoutADanglingRoute` |
| Ordinary Library route/resume unchanged | `ReaderResumeTest`, `ordinaryLoadStillCreatesTheInitialProgressRowAndRecency` |
| Lookup/encounter regressions untouched | `EncounterReaderTest`, `ReaderControllerTest`, probe |

### Точные негативные случаи

- Repository отказывает: отсутствующий event, чужой unit, чужой document, чужой
  block, stale block hash, soft-deleted document.
- Ambiguous event не открывается; после promotion тот же event открывается как
  RESOLVED (`committedContextLookupRefusesAnAmbiguousOrUncommittedEvent`).
- Controller не публикует модель, если запрошенная sentence identity не совпадает
  с выведенной из загруженного блока.
- UI при stale/удалённом источнике остаётся на карточке, показывает сообщение,
  не меняет lookup/encounter counts и progress.
- Late completion после Back не открывает Reader и не оставляет controller.

## 3. Прогоны

Полный лог: [`raw/final-run.txt`](raw/final-run.txt).
`STATUS` и `PRODUCT_DIFF` в нём пустые — прогон шёл на чистом
закоммиченном состоянии.

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, skipped=0 |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, skipped=0 |
| `VocabularyContextNavigationTest` (Android) | **OK (5 tests)** |
| `VocabularyRepositoryTest` (Android) | **OK (26 tests)** |
| `VocabularyNavigationTest` (Android) | **OK (13 tests)** |
| `VocabularyDuplicateContextProbeTest` (Android) | **OK (1 test)** |
| `ReaderControllerTest` (Android) | **OK (41 tests)** |
| `ReaderResumeTest` (Android) | **OK (3 tests)** |
| `EncounterReaderTest` (Android) | **OK (5 tests)** |
| `ReaderControllerCancellationTest` (Android) | **OK (2 tests)** |

Итого: **21 JVM + 96 Android**, без skipped и без failures.

Сырые логи каждой suite — в [`raw/`](raw/). Скрипт:
[`run-all.sh`](run-all.sh).

## 4. Привязка

```
HEAD=b6cf738d516e0e977322e43b93fbefffb6753d03
TREE=d91a3e47247ac049b71546161ef66bdef12b265d
BUILD_APK_SHA=94ade984a652fcf13945aac745e47a7fb443e505d723620753f71e8344d170f0
INSTALLED_APK_SHA=94ade984a652fcf13945aac745e47a7fb443e505d723620753f71e8344d170f0
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5554`, `sdk_gphone64_arm64`, Android 16 / API 36,
arm64-v8a, 1440×3120, density 515, `font_scale 1.0`. Хеш установленного APK
прочитан с устройства.

## 5. Diff

| Файл | Изменение |
|---|---|
| `VocabularyModels.kt` | typed `VocabularyContextRequest`, `CommittedVocabularyContext`, `VocabularyContextLookup` |
| `UserRepository.kt` | read-only разрешение exact committed RESOLVED event с проверкой active document и hash блока |
| `ReaderController.kt` | inspection load, model-проверка target, token anchor, `load(): Boolean`, recency только после genuine scroll |
| `AppViewModel.kt` | context route/return target, generation/ownership, duplicate-tap gate, settings return |
| `App.kt` | context callback, Reader/Settings back routes |
| `VocabularyDetailScreen.kt` | кликабельная verified context row с typed request |
| `ReaderScreen.kt` | genuine-scroll сигнал, test tag загрузки |
| `ReaderNavigationTestSeams.kt` | единственный новый test-only seam (production его не задаёт) |
| тесты | новая Compose-приёмка, repository/controller негативы, обновлённый merged-row assertion, drain async jobs в teardown |

Продуктовый diff: 12 файлов, +1434/−32.

## 6. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- `ReaderNavigationTestSeams` — тестовый seam в app-модуле, как существующие
  `ImportTestSeams`/`StartupResumeTestSeams`; production его не устанавливает.
- UI-строка контекста теперь одна clickable semantics unit; существующий тест
  переведён с descendant-текстов на merged-текст строки.
- В `ReaderControllerTest.tearDown` добавлен drain отменённых IO-jobs перед
  закрытием БД: это устраняет уже существовавшую гонку teardown, не меняя
  продуктовый код.
- Схема, Language Core, Reader-маркировка, затухание, статусы, словарь,
  генератор, #28 и INT1 не менялись. Merge, релиз и owner-device проверка не
  выполнялись.

#27 остаётся **OPEN**, WIP=1. R01 передан на приёмку TL.
