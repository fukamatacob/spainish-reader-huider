# REPORT — ALPHA-IMPORT-SHARE-TEXT-01 / P1-FIX-02 (#134)

- Issue: [#134](https://github.com/fukamatacob/spainish-reader-huider/issues/134)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-02](https://github.com/fukamatacob/spainish-reader-huider/issues/134#issuecomment-7443933807)
- База: `e6c9b103461a9da5c50209421dd1910b8134a671` / tree `2e8cdb3ca4736002e93b79ba5e7bd63adeab4334`
- Ветка: `development/alpha-import-share-text-01`
- Продуктовый фикс: **`3667b784b38c6f9c70420403f90b61d6e555591e`** / tree `bc68450feba41080086b7eb6b4ae6b4d5424aec2`
- Статус: **READY FOR TL**

Закрыты blocking residual (stale `shareAdopting`) и связанное владение слотом. Checkpoint
остаётся `4580d3b`; Reader, LC, схема, манифест и политики не менялись.

## 1. Blocking: отмена Share оставляла навсегда закрытый admission

### Что было

`adoptShare` ставил `shareAdopting = true` и сбрасывал его только в ветках
Ready/Invalid/обычного исключения. `catch (CancellationException)` бросал дальше без
сброса, а `leaveImportEditor` очищал `importPreparing`, но не `shareAdopting`. Back
разрешён во время подготовки (`frozen = saving || persisting`), поэтому после Back и
следующего валидного Share `shareAdmissionOpen()` навсегда возвращал false до
пересоздания ViewModel.

### Что стало

- Отдельного boolean больше нет: владение Share-подготовкой — это **один
  owner-scoped токен** `shareOperationToken`, сравниваемый с `ImportOwner.current`.
- `ImportOwner` получил `current`; `sharePreparationActive` = токен совпадает с
  текущим владельцем. Продвижение владельца (Back, новый Share, picker, commit, edit)
  **синхронно** делает операцию не-владеющей: сбрасывать флаг в `finally` не нужно и
  невозможно «забыть».
- `finishShareOperation(token)` освобождает состояние только пока токен всё ещё
  владеет; позднее завершение старой операции не очищает новую и не публикует draft.
- `cancelSharePreparation()` вызывается из `leaveImportEditor`, `loadFileIntoEditor`,
  `showPasteEditor`, `commitImport` и `schedulePreview` — то есть из всех путей,
  которые продвигают владельца.
- Семантика Back сохранена: отменённый кандидат отбрасывается как обычный Back в
  редакторе, не прячется как pending text; сохранённый черновик и snapshot не
  затрагиваются, записей в БД нет.

### Негативное доказательство

Временно возвращён «залипающий» boolean (`sharePreparationActive` читает
`shareAdoptingSticky`, который никто не сбрасывает). Тест
`editorBackDuringHeldSharePreparationReleasesOwnershipAndAdmitsTheNextShare` падает
именно на недоступности следующего Share:

```
INSTRUMENTATION_STATUS: stack=androidx.compose.ui.test.ComposeTimeoutException:
Condition still not satisfied after 20000 ms
Tests run: 1, Failures: 1
```

Сырой лог: [`raw/negative-stale-share-flag.txt`](raw/negative-stale-share-flag.txt).
После восстановления корректного источника тест зелёный.

## 2. Связанное владение: cold restore и видимость запроса

- `coldInitialShare: Boolean` заменён на `coldShareRestoreGeneration: Int?` +
  `restoreGeneration`. Авто-принятие возможно только когда поколение restore
  совпадает с тем, что приняло Share. `retryImportDraftRecovery` инкрементирует
  поколение и очищает cold-владельца, поэтому retry и последующий провал не
  авто-принимают запрос.
- `resumePendingShareAfterRestore` при несовпадении/обычной ситуации **не скрывает**
  запрос: выставляет `sharePromptVisible = true` и оставляет явный Open.
- `acceptSharedText` больше не скрывает notice до защищённой попытки: видимость
  ставится сразу, а Open включается только когда и маршрут, и `shareAdmissionOpen()`
  разрешают.
- Новый `sharePromptBlockedReason` даёт actionable причину для каждой блокировки
  (Reader, recovery, retry, busy, picker, rename, незавершённый drain). UI показывает
  её в `share-notice-reason`; Open disabled, Cancel всегда доступен.
- Холодный Share во время **начального** restore по-прежнему автоматически
  принимается только этим restore; после начального restore (успех или провал) —
  только явный Open.

## 3. Единственный слот Share ↔ picker

- `importIntentGeneration` — идентичность текущего import-намерения. Share и явное
  подтверждение replacement повышают её; picker фиксирует поколение при постановке
  `pendingFileImport` и при чтении файла.
- `confirmReplaceWithPendingFile` и завершение `loadFileIntoEditor` проверяют
  поколение: устаревший файловый результат не может заменить более новый принятый
  Share.
- `importTxt` при уже ожидающем Share отказывает явно вместо замены; при
  неразрешённом file-confirmation новый Share также не забирает слот.

## 4. Тесты

`ShareTextDeliveryTest` расширен с 12 до **16** тестов:

| Тест | Что доказывает |
|---|---|
| `editorBackDuringHeldSharePreparationReleasesOwnershipAndAdmitsTheNextShare` | удержанная подготовка + реальный Back: snapshot исходного черновика побайтово цел, следующий Share принимается, публикуется только точный новый текст, старый не публикует |
| `aHeldInitialRestoreFollowedByANewerRouteKeepsTheShareVisibleWithoutAutoOpening` | удержанный начальный restore + явный History: нет авто-открытия, запрос видим, explicit Open даёт точный текст |
| `aFailedInitialRestoreDoesNotAutoAdoptTheHeldShareAndKeepsItVisible` | провал начального restore: нет авто-принятия, Open disabled, после Discard — явный Open |
| `aPendingFileConfirmationOwnsTheSlotAndANewerShareCannotReplaceIt` | незавершённый file-confirm не вытесняется Share; после Cancel Share допускается |

Плюс сохранены 12 тестов P1-FIX-01 (invalid/NUL retention, corrupt restore,
failed-retry bytes, exact recreation, warm Reader Back→Open и др.).

## 5. Прогоны на чистом `3667b78`

Полный лог: [`raw/final-run.txt`](raw/final-run.txt). `STATUS` и `PRODUCT_DIFF`
пустые.

| Прогон | Результат |
|---|---|
| `ShareTextTest` (JVM) | **8/8 PASS**, skipped=0 |
| `ImportDraftTest` (JVM) | **13/13 PASS**, skipped=0 |
| `ShareTextDeliveryTest` (Android) | **OK (16 tests)** |
| `ImportEditorTest` | **OK (8 tests)** |
| `ImportLifecycleTest` | **OK (5 tests)** |
| `ImportDraftPersistenceUiTest` | **OK (15 tests)** |
| `ImportPreviewLifecycleTest` | **OK (3 tests)** |

Итого: **21 JVM + 47 Android**, без failures и skipped.

## 6. Привязка

```
HEAD=3667b784b38c6f9c70420403f90b61d6e555591e
TREE=bc68450feba41080086b7eb6b4ae6b4d5424aec2
BUILD_APK_SHA=14ac88c65b97597157652ace2fb25b1f0a7a34d03589591559a37c3efa28dfc2
BUILD_TEST_APK_SHA=15aea8bf27abbfdf5739eb6d09cc22d01720ee6832f9e4758a573d870ebfb27e
INSTALLED_APK_SHA=14ac88c65b97597157652ace2fb25b1f0a7a34d03589591559a37c3efa28dfc2
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5566` (handoff-alpha), adb server `127.0.0.1:15372`, API 36,
1080×2340, 420 dpi. `emulator-5554` (#136) не использовался.

## 7. Diff

| Файл | Изменение |
|---|---|
| `AppViewModel.kt` | owner-token вместо boolean, `cancelSharePreparation` во всех путях смены владельца, restore generation, видимость notice + blocked reason, import-intent поколение для picker |
| `App.kt` | причина блокировки в `share-notice-reason`, Open по полному admission |
| `ShareTextDeliveryTest.kt` | 4 новых регрессии (held Back, held restore + новый маршрут, провал restore, picker-слот) |

Продуктовый diff: 2 файла, +198/−55.

## 8. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- Внешнее resolver-evidence не повторялось: манифест и путь Activity не изменены.
- Pending in-memory Share не durable через process death (по TASK).
- Манифест / `singleTask` hunk остаётся точкой проверки при интеграции #136.
- Схема, LC, Reader, маркировка и словарь не менялись. Merge, релиз и owner-device
  проверка не выполнялись.

#134 остаётся **OPEN**, WIP=1. Checkpoint — `4580d3b`. #136 продолжается независимо.
