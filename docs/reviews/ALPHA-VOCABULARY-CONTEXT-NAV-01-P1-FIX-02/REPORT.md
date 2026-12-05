# REPORT — ALPHA-VOCABULARY-CONTEXT-NAV-01 / P1-FIX-02

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-02](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7432896165)
- База: `7676e09f4072e9b8478de41b79723b84e34ddf49` / tree `db10d4e5041b2aa2ac19abb09ae093c53651d26f`
- Ветка: `development/alpha-vocabulary-context-nav-01`
- Продуктовый фикс: **`4580d3ba82ea77bf38bfbd3804adb17672adb37f`** / tree `4617625d7ddf8484c0831f34b05d93c5923adad8`
- Статус: **READY_FOR_TL**

Закрыты ровно два остаточных lifecycle-дефекта. Принятый checkpoint остаётся
`8b92b9c`; схема, Language Core, Reader-маркировка, затухание/статусы, словарь,
генератор и обычная навигация Library не менялись.

## 1. Residual A — stale status actions и stale card

### Что было

После Back из Reader карточка показывалась до завершения старого accepted status
write. Кнопки Pin/Known оставались активными, а `setVocabularyStatus` не проверял
drain. Пользователь мог снять Known на устаревшей карточке, а более ранний Reader
Pin затем перезаписывал результат.

### Что стало

- Добавлен `vocabularyStatusReady`: false на время ухода Reader и до тех пор, пока
  `VocabularyLoader` не опубликует авторитетную текущую карточку.
- UI получает `vocabularyStatusActionsBlocked = busy || !ready`; обе status-кнопки
  действительно disabled.
- `setVocabularyStatus` проверяет ready/busy/barrier и **отклоняет прямой вызов**
  во время дренажа.
- `openVocabularyContext` не допускает переход из stale-карточки, во время её
  status write или пока активен exit barrier.
- После завершения accepted writes barrier **всегда** перечитывает коллекцию и
  текущую открытую карточку — включая другой unit — независимо от того,
  изменилась ли generation маршрута. Generation защищает только публикацию экрана.
  Ушедшая карточка не переоткрывается и не переадресуется.
- `publishDetailState` включает actions только после settled-чтения текущей
  карточки; чтение показывает существующий индикатор загрузки, а не stale actions.

### Приёмочный тест

`acceptedLookupAndPinRefreshTheDetailAndListWithoutResettingTheQuery` расширен:

- Reader делает реальный lookup и Pin; status write удержан `StatusGate`;
- после Back на stale-карточке обе кнопки `assertIsNotEnabled`;
- прямой `setVocabularyStatus(known = false)` отклонён, durable status остаётся KNOWN;
- прямой `openVocabularyContext` во время дренажа не открывает Reader;
- после release карточка авторитетно читается: PINNED и новый lookup count,
  действия снова enabled, query/filter/sort/index/offset сохранены;
- новое действие пользователя (Unpin) выполняется уже на авторитетной карточке и
  финальный durable status — AUTO_TRACKED, а не старое запоздалое значение.

## 2. Residual B — deferred Reader admission и freeze уходящего контроллера

### Что было

`openDocument`, ожидавший `readerExitBarrier`, проверял только generation. Явный
переход в Settings/History или другую вкладку не отменял отложенный допуск, и
позднее освобождение barrier могло открыть Reader поверх нового намерения.
Аналогично pending context admission переживал уход и повторный вход в ту же
карточку. `close()` снимал фокус, но не запрещал новые lookup/status/progress
записи, пока Reader ещё оставался в композиции при обычном `showLibrary`.

### Что стало

- Введён `pendingAdmissionGeneration`. Deferred `openDocument` и pending context
  admission привязаны к токену **и** к origin screen.
- Токен инвалидируется явной конкурирующей навигацией: Settings, History, Library,
  Vocabulary/tab switch, Library search, open detail, Back из карточки, import,
  picker, paste, rename, commit import и новый openDocument.
- Позднее освобождение barrier не меняет текущий маршрут; более поздний явный
  reopen открывает документ обычным путём.
- `ReaderController.freezeForExit()` — терминальное состояние уходящей сессии:
  `onTokenTap`, `acknowledgeDisplayed`, candidate promotion, status actions,
  progress/recency callbacks и encounter observation отклоняются; уже accepted
  writes не отменяются.
- Вместо ссылки «последний job» контроллер ведёт **set accepted writes**. Барьер
  join-ит снимок множества до пустоты, поэтому overlapping lookup/promotion/
  status/progress/recency не теряются. Unadmitted inference не ожидается.
- Обычный `showLibrary` по-прежнему держит Reader в композиции до завершения
  принятых записей, но сессия уже frozen; Back/navigation остаются доступны.

### Приёмочные тесты

`delayedProgressIsDrainedBeforeAnImmediateLibraryReopenAndRestoresTheNewAnchor`
расширен:

- `ProgressWriteGate` удерживает anchor и recency, реальный swipe;
- после Back → карточка → список → Library немедленный клик по документу ставит
  open в очередь, но новый Reader не допускается;
- до release выбирается Settings; после release экран остаётся Settings, Reader
  не открывается;
- затем явный Back из Settings и повторный explicit reopen открывает документ и
  восстанавливает сохранённый anchor; recency дренирована.

`aDepartingControllerRejectsLateWritesButDrainsTheAcceptedOne` (focused controller
test):

- accepted `saveAnchor` до `freezeForExit` всё равно записывается;
- поздние tap, saveAnchor и recency после freeze не создают history/progress/
  recency;
- `awaitAcceptedWrites` завершает именно принятую запись.

## 3. Сохранённые проверки

Без изменения поведения прошли:

- точная геометрия строки внутри длинного абзаца;
- passive context visit, cancellation, stale/deleted source;
- normal Reader resume, encounters, lookup/status и Vocabulary navigation;
- принятые R02 repository/navigation/probe проверки.

## 4. Прогоны

Полный лог: [`raw/final-run.txt`](raw/final-run.txt).
`STATUS` и `PRODUCT_DIFF` пустые — прогон на чистом закоммиченном `4580d3b`.

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, skipped=0 |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, skipped=0 |
| `VocabularyContextNavigationTest` (Android) | **OK (8 tests)** |
| `VocabularyRepositoryTest` (Android) | **OK (26 tests)** |
| `VocabularyNavigationTest` (Android) | **OK (13 tests)** |
| `VocabularyDuplicateContextProbeTest` (Android) | **OK (1 test)** |
| `ReaderControllerTest` (Android) | **OK (44 tests)** |
| `ReaderResumeTest` (Android) | **OK (3 tests)** |
| `EncounterReaderTest` (Android) | **OK (5 tests)** |
| `ReaderControllerCancellationTest` (Android) | **OK (2 tests)** |

Итого: **21 JVM + 102 Android**, без failures и skipped.

Сырые логи каждой suite — в [`raw/`](raw/). Скрипт:
[`run-all.sh`](run-all.sh).

### Среда прогона

Общий эмулятор до запуска держал diagnostic-приложение другого задания и был
перегружен; более ранняя попытка evidence не использована как результат. Финальный
прогон выполнен после перезагрузки эмулятора; скрипт фиксирует force-stop
diagnostic-приложения, wake/unlock и затем запускает suite. В финальном прогоне
`EncounterReaderTest` прошёл 5/5 с первого запуска; PixelCopy-падения в него нет.

## 5. Привязка

```
HEAD=4580d3ba82ea77bf38bfbd3804adb17672adb37f
TREE=4617625d7ddf8484c0831f34b05d93c5923adad8
BUILD_APK_SHA=da7a6b43ab26afbb0d8ae91a258a9c6f319318b3a86cad8cf8c8505748151aff
BUILD_TEST_APK_SHA=bc95a7b505a850be67ca0d0743ac72ff11cdfd56edc267c4fae3637f7cc7a8fd
INSTALLED_APK_SHA=da7a6b43ab26afbb0d8ae91a258a9c6f319318b3a86cad8cf8c8505748151aff
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5554`, `sdk_gphone64_arm64`, Android 16 / API 36,
arm64-v8a, 1440×3120, density 515, `font_scale 1.0`. Хеш установленного APK
прочитан с устройства.

## 6. Diff

| Файл | Изменение |
|---|---|
| `AppViewModel.kt` | status readiness, UI/VM guard, pending admission token+origin, freeze, refresh current card/list независимо от generation |
| `ReaderController.kt` | accepted-writes set, `freezeForExit`, late-input guards, drain без "last job" |
| `App.kt` | combined status-actions blocked flag |
| `ReaderControllerTest.kt` | departing-controller late-write regression |
| `VocabularyContextNavigationTest.kt` | disabled/direct-refused stale actions, context refusal, Settings cancellation, explicit reopen, final new action |

Продуктовый diff: 5 файлов, +260/−44.

## 7. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- Test seams остаются test-only; production использует `None`/обычный binding.
- Схема, LC, Reader-маркировка, затухание/статусы, словарь, генератор, #28 и
  INT1 не менялись. Merge, релиз и owner-device проверка не выполнялись.

#27 остаётся **OPEN**, WIP=1. Принятый Alpha product — `8b92b9c`.
INT1 остаётся `DEVICE TESTED — PARTIAL` и блокирует закрытие всего #27.
