# REPORT — ALPHA-IMPORT-SHARE-TEXT-01 / P1-FIX-03 (#134)

- Issue: [#134](https://github.com/fukamatacob/spainish-reader-huider/issues/134)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-03](https://github.com/fukamatacob/spainish-reader-huider/issues/134#issuecomment-7444295172)
- База: `7b685e7fc081ff06fb9324ee0ca20e7b181dcd83` / tree `44906b3deab4ddd0225b147ed88955da3c1d8152`
- Ветка: `development/alpha-import-share-text-01`
- Продуктовый фикс: **`5a08f275b3af1f766c1aa44e23a934f2a9b039a7`** / tree `75fac0795647330660731a2e4457003bb7e656a5`
- Статус: **READY FOR TL**

Закрыты блокирующая регрессия отклонённого Share и остаток cold-restore navigation
ownership. Checkpoint остаётся `4580d3b`; манифест, Reader, LC, схема и UI-редизайн
не менялись.

## 1. Blocking: отклонённый Share убивал допущенный picker

### Что было

`acceptSharedText` инкрементировал `importIntentGeneration` **до** проверки
`pendingFileImport`/`importPreparing`/`importBusy`. Отклонённый Share уже продвигал
поколение:

- существующее file-confirmation имело старое `pendingFileIntentGeneration`;
  `confirmReplaceWithPendingFile` обнулял pending, затем молча выходил по mismatch —
  пользователь нажимал Replace, файл не загружался;
- уже идущее чтение файла получало stale-результат и оставляло `importPreparing=true`;
- `importTxt` делал тот же инкремент до допуска.

### Что стало

- **Допуск проверяется до любого изменения слота.** `acceptSharedText` сначала
  отклоняет запрос (pending Share, importBusy/preparing, rename, pending/queued file,
  активный picker launch) и только затем трогает состояние.
- Поколение «на момент результата» удалено полностью. Вместо него —
  **явная идентичность запуска picker**:
  - `beginPickerLaunch()` вызывается в composition **непосредственно перед**
    `fileLauncher.launch(...)` и возвращает токен;
  - `importTxt(uri, launchToken)` сверяет токен с `activePickerLaunch` и снимает его
    ровно один раз своим результатом;
  - `cancelPickerLaunch(token)` освобождает слот при отмене SAF;
  - пока `activePickerLaunch != null`, Share отклоняется явно и picker сохраняется до
    callback/отмены.
- `confirmReplaceWithPendingFile` больше не зависит от поколения: он проверяет
  readable-гейт и отсутствие конкурирующего Share, затем загружает файл.
- Принятый контракт `ImportOwner` cancellation не менялся.

## 2. Остаток: cold auto-adoption и явная навигация

- `coldShareNavigationGeneration` фиксирует explicit navigation intent, в котором
  пришёл холодный Share.
- `invalidatePendingAdmissions()` (вызывается всеми явными маршрутами) инкрементирует
  `explicitNavigationGeneration` и **сбрасывает** cold-eligibility.
- `resumePendingShareAfterRestore` требует совпадения и restore-поколения, и
  navigation-поколения. Уход в History и возврат в Library до завершения restore
  больше не воскрешает авто-принятие.
- Notice не скрывается при отказе: `sharePromptVisible` остаётся, Open включает
  `shareAdmissionOpen()`, а `sharePromptBlockedReason` даёт actionable причину
  (включая активный picker).

## 3. Тесты

`ShareTextDeliveryTest` — **17** тестов.

| Тест | Что доказывает |
|---|---|
| `aPendingFileConfirmationOwnsTheSlotAndANewerShareCannotReplaceIt` | отклонённый Share не убивает confirmation: после OK и реального **Replace** загружается точное содержимое файла, preview Ready, `importPreparing=false`; исходный черновик сохранялся до успеха; затем Share допускается |
| `aRejectedShareDoesNotInvalidateAnAdmittedFileRead` | удержанное чтение через `beforeRead`, отклонённый Share, после release файл публикуется и `importPreparing` сбрасывается |
| `aHeldInitialRestoreFollowedByANewerRouteKeepsTheShareVisibleWithoutAutoOpening` | History → **возврат в Library** до release: авто-открытия нет, запрос видим, explicit Open даёт точный текст |

Негативное доказательство: временно возвращён старый порядок (инкремент поколения до
допуска) — оба файловых теста падают с `ComposeTimeoutException`
(`Tests run: 2, Failures: 2`). Сырой лог:
[`raw/negative-rejected-share.txt`](raw/negative-rejected-share.txt).

## 4. Прогоны на чистом `5a08f27`

Полный лог: [`raw/final-run.txt`](raw/final-run.txt). `STATUS` и `PRODUCT_DIFF`
пустые.

| Прогон | Результат |
|---|---|
| `ShareTextTest` (JVM) | **8/8 PASS**, skipped=0 |
| `ImportDraftTest` (JVM) | **13/13 PASS**, skipped=0 |
| `ShareTextDeliveryTest` (Android) | **OK (17 tests)** |
| `ImportLifecycleTest` | **OK (5 tests)** |
| `ImportEditorTest` | **OK (8 tests)** |

Итого: **21 JVM + 30 Android**, без failures и skipped.

## 5. Привязка

```
HEAD=5a08f275b3af1f766c1aa44e23a934f2a9b039a7
TREE=75fac0795647330660731a2e4457003bb7e656a5
BUILD_APK_SHA=00fec6d2e8e5a1451e398bf9eff0781948a0e31da3506feeb5ee33c42411d803
BUILD_TEST_APK_SHA=aee12f0227c816ced88af98aefa6d80c266d2b665c4846b60d034762eb32f5be
INSTALLED_APK_SHA=00fec6d2e8e5a1451e398bf9eff0781948a0e31da3506feeb5ee33c42411d803
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5566` (handoff-alpha), adb server `127.0.0.1:15372`, API 36,
1080×2340, 420 dpi. `emulator-5554` (#136) не использовался.

## 6. Diff

| Файл | Изменение |
|---|---|
| `AppViewModel.kt` | допуск до мутации, явный picker-launch token, `cancelPickerLaunch`, cold navigation generation, blocked reason для picker |
| `App.kt` | выделение launch-токена перед `launcher.launch`, сверка результата/отмены |
| `ShareTextDeliveryTest.kt` | фактический Replace-путь, held file read, History→Library до release |

Продуктовый diff: 2 файла, +106/−42.

## 7. Инварианты

- `cancelSharePreparation()` вызывается **после** `importOwner.begin()`, поэтому новый
  владелец уже установлен и отменённая Share-операция не может освободить чужой
  токен. Отдельного механизма для этого не добавлено.
- Отклонённый запрос никогда не продвигает идентичность уже допущенной операции.
- Один picker launch = один result/cancel; повторный callback не проходит сверку.

## 8. Ограничения

- Проверка на эмуляторе, не на устройстве владельца; внешний resolver-прогон не
  повторялся (доставка не менялась).
- Pending in-memory Share не durable через process death (по TASK).
- Манифест / `singleTask` hunk остаётся точкой проверки при интеграции #136.
- Merge, релиз и owner-device проверка не выполнялись.

#134 остаётся **OPEN**, WIP=1. Checkpoint — `4580d3b`. #136 продолжается независимо.
