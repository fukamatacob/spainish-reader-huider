# REPORT — ALPHA-VOCABULARY-CONTEXT-NAV-01 / P1-FIX-01

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7432418180)
- База: `88e27a7a5c0f82f28d2b314b4ede31074c4c633d` / tree `064b1e7b1612dae6daefce6c43ab58e2962be7cb`
- Ветка: `development/alpha-vocabulary-context-nav-01`
- Продуктовый фикс: **`b1254e610d5641d96dcc6b1d30aba4145c98b8c2`** / tree `50c3f3fdf1744faf7c705d97f4fa6fbcccc82e73`
- Статус: **READY_FOR_TL**

Исправлены ровно два lifecycle-дефекта. Схема, Language Core, Reader-маркировка,
затухание/статусы, словарь, генератор и навигация Library не менялись.
Принятый checkpoint остаётся `8b92b9c`. R01-A/R01-B закрыты в границах TASK.

## 1. R01-A — устаревшая карточка и список после записей Reader

### Что было

`leaveReader` / `leaveSettings` возвращали в карточку и вызывали
`ensureDetailLoaded`, который переиспользовал уже загруженный detail. После
реального lookup/promotion или Pin/Known в Reader карточка и список могли
показывать старые счётчики, статус, формы, контексты и membership фильтра.

### Что стало

- `ReaderController` отслеживает **принятые durable writes**: admitted lookup,
  promotion, Pin/Known, anchor и recency.
- Новый `awaitAcceptedWrites()` ждёт progress + recency + admitted
  lookup/promotion/status. Сетевой inference и отменённый/недопущенный lookup в
  барьер не входят.
- При уходе контроллер сначала закрывается для новых записей (`close()`), а уже
  принятые записи продолжают выполняться и дренируются барьером.
- После барьера `refreshContextCard` перечитывает карточку через
  `VocabularyLoader.openDetail(unitId)` и весь список через `refreshVocabulary()`.
  Счётчики и статус вручную не правятся; loader остаётся единственным источником.
- Query (filter/search/sort) не сбрасывается. `vocabularyListState` сохраняется;
  если membership уменьшил коллекцию, listener аккуратно клампит индекс к
  последней доступной строке.

### Приёмочный тест

`acceptedLookupAndPinRefreshTheDetailAndListWithoutResettingTheQuery`:

- реальный lookup через controller/admission path настоящего context Reader;
- реальный Pin через `setCurrentWordPinned`;
- status write намеренно удержан `StatusGate` seam;
- сразу после Back карточка ещё показывает прежний KNOWN, то есть barrier реально
  ждёт запись;
- после release detail показывает PINNED и новый lookup count, список показывает
  Pinned и новый count;
- filter/search/sort и list index/offset не изменились.

## 2. R01-B — гонка закрытия и прогресса

### Что было

Карточка открывалась до завершения `awaitPendingProgress`. Пользователь мог
вернуться в Library и сразу открыть тот же документ, а старый anchor записывался
после того, как новый Reader восстановил более старую позицию.
`onGenuineUserScroll` запускал recency write, который `awaitPendingProgress` не
ждал. `showLibraryFromVocabulary` обходил drain.

### Что стало

- Добавлен `readerExitBarrier`: drain уходящего Reader.
- `openDocument` и `openVocabularyContext` **не создают новый Reader**, пока
  barrier активен: сначала ждут его, затем загружают документ.
- `awaitPendingProgress` теперь ждёт и anchor, и recency.
- `beginReaderExit` закрывает контроллер для новых записей, ждёт принятые записи,
  а затем выполняет переход экрана только при совпадении generation. Поздний
  completion/старый Back не могут переписать более новый экран.
- `showLibrary` получил generation-guard для асинхронной очистки и присвоения
  экрана; повторный Back во время drain не запускает второй переход.
- `showLibraryFromVocabulary` больше не обходит drain: при живом Reader он идёт
  через общий Library route.
- Settings exit использует тот же barrier и generation contract.

### Приёмочный тест

`delayedProgressIsDrainedBeforeAnImmediateLibraryReopenAndRestoresTheNewAnchor`:

- `ProgressWriteGate` детерминированно удерживает anchor и recency;
- реальный swipe в context Reader;
- Back → карточка → список → Library → немедленное открытие того же документа;
- пока запись удержана, новый Reader **не допускается**, экран остаётся Library;
- после release записывается точный новый durable anchor, recency обновляется;
- новый Reader восстанавливает именно этот anchor/позицию;
- повторная проверка после settle подтверждает, что поздний старый completion не
  заменил новый controller и не изменил durable row.

## 3. Точная строка внутри длинного абзаца

`contextAnchorRestoresTheExactLineInsideOneLongParagraph` использует один длинный
абзац; целевой токен находится глубоко внутри него (line > 10), а не на первом
экране. После settle тест читает реальный `TextLayoutResult` через существующую
semantics-геометрию и утверждает:

- абзац прокручен внутри себя (`paragraphTop < viewportTop`);
- верх и низ **именно целевой строки** находятся внутри viewport.

Это закрывает пробел, где прежний тест проверял только видимость абзаца.

## 4. Сохранённые регрессии

Без изменений поведения прошли:

- passive context visit (progress/recency/lookup/encounter не пишутся);
- cancelled/delayed context load и rapid repeat;
- stale hash / soft-deleted source остаются на карточке;
- normal Library route, Reader resume, encounters, lookup/status regressions.

## 5. Прогоны

Полный лог: [`raw/final-run.txt`](raw/final-run.txt).
`STATUS` и `PRODUCT_DIFF` пустые — прогон на чистом закоммиченном `b1254e6`.

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, skipped=0 |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, skipped=0 |
| `VocabularyContextNavigationTest` (Android) | **OK (8 tests)** |
| `VocabularyRepositoryTest` (Android) | **OK (26 tests)** |
| `VocabularyNavigationTest` (Android) | **OK (13 tests)** |
| `VocabularyDuplicateContextProbeTest` (Android) | **OK (1 test)** |
| `ReaderControllerTest` (Android) | **OK (43 tests)** |
| `ReaderResumeTest` (Android) | **OK (3 tests)** |
| `EncounterReaderTest` (Android) | **OK (5 tests)** |
| `ReaderControllerCancellationTest` (Android) | **OK (2 tests)** |

Итого: **21 JVM + 101 Android**, без failures и skipped.

Сырые логи каждой suite — в [`raw/`](raw/). Скрипт:
[`run-all.sh`](run-all.sh).

## 6. Привязка

```
HEAD=b1254e610d5641d96dcc6b1d30aba4145c98b8c2
TREE=50c3f3fdf1744faf7c705d97f4fa6fbcccc82e73
BUILD_APK_SHA=119ec977d89abe6c87cf2da8aab1123dbf27ab909df17b8d25f03060fb026b4d
INSTALLED_APK_SHA=119ec977d89abe6c87cf2da8aab1123dbf27ab909df17b8d25f03060fb026b4d
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5554`, `sdk_gphone64_arm64`, Android 16 / API 36,
arm64-v8a, 1440×3120, density 515, `font_scale 1.0`. Хеш установленного APK
прочитан с устройства.

## 7. Diff

| Файл | Изменение |
|---|---|
| `ReaderController.kt` | `ProgressWriteGate`, tracking admitted lookup/promotion/status/progress/recency, `awaitAcceptedWrites`, recency в `awaitPendingProgress` |
| `AppViewModel.kt` | `readerExitBarrier`, generation-guarded exit, admission wait для `openDocument`/context, authoritative detail+list refresh, list clamp, settings/Library routes |
| `ReaderNavigationTestSeams.kt` | test-only `progressGate`, `statusGate`, `lookupBindingOverride` |
| `ReaderControllerTest.kt` | delayed status и delayed anchor/recency barrier regressions |
| `VocabularyContextNavigationTest.kt` | delayed-write freshness, immediate-reopen progress race, exact in-paragraph line, adapter-compatible fixture identity |

Продуктовый diff: 5 файлов, +626/−52.

## 8. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- Новые seams — test-only; production использует `None` и обычный binding.
- Schema, LC, Reader-маркировка, затухание/статусы, словарь, генератор, #28 и
  INT1 не менялись. Merge, релиз и owner-device проверка не выполнялись.
- INT1 остаётся `DEVICE TESTED — PARTIAL` и блокирует закрытие всего #27.

#27 остаётся **OPEN**, WIP=1. Принятый Alpha product — `8b92b9c`.
