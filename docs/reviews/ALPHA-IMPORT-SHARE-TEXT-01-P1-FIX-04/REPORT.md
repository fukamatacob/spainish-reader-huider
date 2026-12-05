# REPORT — ALPHA-IMPORT-SHARE-TEXT-01 / P1-FIX-04 (#134)

- Issue: [#134](https://github.com/fukamatacob/spainish-reader-huider/issues/134)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-04](https://github.com/fukamatacob/spainish-reader-huider/issues/134#issuecomment-7444804542)
- База: `f587db3b64822deaf26a5f6ee211d2dcc3d54fb0` / tree `1d322947fbce4b64ae3ea1ce1926de7ebb038282`
- Ветка: `development/alpha-import-share-text-01`
- Продуктовый фикс: **`0887d25a25ef6cacf09eecfd6e8fc3cb5aafa202`** / tree `94738f7b88f085536166e1f99588c50f672f829a`
- Статус: **READY FOR TL**

Закрыт ровно один блокирующий дефект: реальный SAF lifecycle владел запуском в двух
местах. Новых иерархий поколений нет, `ImportOwner` cancellation contract не менялся.
Checkpoint остаётся `4580d3b`; Reader / LC / манифест / схема не трогались.

## 1. Дефект

`App.kt` держал `pendingPickerLaunch` как обычный `remember { mutableStateOf(...) }`, а
ViewModel — `activePickerLaunch`. Два владельца одного слота:

- picker открыт, Activity пересоздана (поворот/смена конфигурации) — Compose-токен
  терялся, callback приходил с `launchToken == null` и игнорировался;
- в retained ViewModel `activePickerLaunch` оставался навсегда, и все последующие Share
  отклонялись как «picker занят»;
- `beginPickerLaunch` безусловно перезаписывал владельца, а `importTxt` выходил по
  `importBusy` до потребления совпавшего запуска;
- тесты этот контракт не покрывали: все файловые тесты звали `vm.importTxt(uri)` напрямую.

## 2. Что стало

**Один launcher — один слот во ViewModel.**

- `pickerLaunchPending: Boolean` — единственный наблюдаемый слот, живёт в retained
  ViewModel. Никакого второго Compose-токена и никакой идентичности запуска.
- `beginPickerLaunch(): Boolean` допускает запуск только когда слот свободен и
  `importDraftEntryAllowed()`; проверка идёт **до** любой мутации. Вызывающий стартует
  `fileLauncher.launch(...)` лишь после допуска; исключение при старте освобождает слот
  (`cancelPickerLaunch()`), поэтому фантомного владельца не остаётся.
- Реальный callback — единственный зарегистрированный `OpenDocument` launcher —
  проходит через `finishPickerResult(uri: Uri?)`:
  - слот потребляется **ровно один раз до** любого решения;
  - `null` (отмена) только освобождает слот;
  - повторный/поздний callback ничего не находит и игнорируется;
  - non-null URI идёт через прежние принятые гейты (`pendingShare`, `pendingFileImport`,
    restore-readiness, непустой черновик → explicit Replace).
- Share по-прежнему явно отклоняется, пока picker допущен, и **не** инвалидирует уже
  допущенное чтение/подтверждение.
- Registry launcher не может запустить второй запрос, пока первый не завершён:
  кнопка при занятом слоте не доходит до `launch`, а второй `beginPickerLaunch` не
  допускается.
- Восстановленный registry-результат без выдающегося запуска не создаёт вечного
  владельца: слот пуст, URI проходит обычный безопасный вход импорта/recovery.
- Неблокирующее замечание TL учтено: `sharePromptCanOpen` теперь согласован с реально
  допустимым маршрутом (`Library` или `Import`), как и проверяет `openPendingShare`.

## 3. Тест

Новый `FilePickerRegistryLifecycleTest` (2 теста). Picker регистрируется в **реальном**
`rememberLauncherForActivityResult`, но на инжектированном `ActivityResultRegistry`
(тестовый seam на `IntegrationApplication`), поэтому callback доставляется фреймворковым
`dispatchResult` по реальному requestCode, а не вызовом ViewModel.

| Тест | Что доказывает |
|---|---|
| `aCancelledPickerSurvivesRecreationAndReleasesTheSlotExactlyOnce` | запуск выдающийся; второй запуск невозможен; конкурирующий Share отклонён и слот сохранён; **Activity пересоздана** — тот же ViewModel и слот живы; отмена освобождает слот ровно один раз; дубль-callback ничего не воскрешает; Share сразу снова допускается и принимается в редактор |
| `aPickedFileAfterRecreationReachesTheEditorWithItsExactText` | после пересоздания non-null результат даёт точный текст, `ImportPreview.Ready`, `original` файла, слот освобождён, `documents/reading_progress/lookup_events = 0`; повторный результат не читает файл заново |

**Негативный контроль.** Временно возвращён Compose-токен (`remember`-владелец рядом с
VM-слотом) — оба теста падают ровно на точках приёмки: ожидание результата после
пересоздания и ожидание освобождения слота после отмены (`Tests run: 2, Failures: 2`).
Сырой лог: [`raw/negative-split-ownership.txt`](raw/negative-split-ownership.txt).
Исправленный код затем прогнан заново — зелено.

Остальные принятые тесты не менялись.

## 4. Прогоны на чистом `0887d25`

Полный лог: [`raw/final-run.txt`](raw/final-run.txt). `STATUS` и `PRODUCT_DIFF` пустые.

| Прогон | Результат |
|---|---|
| `FilePickerRegistryLifecycleTest` | **OK (2 tests)** |
| `ShareTextDeliveryTest` | **OK (17 tests)** |
| `ImportLifecycleTest` | **OK (5 tests)** |
| `ImportEditorTest` | **OK (8 tests)** |

Итого **32 Android-теста**, 0 failures/skips. Полный regression и мутационная серия не
запускались (по TASK).

## 5. Привязка

```
HEAD=0887d25a25ef6cacf09eecfd6e8fc3cb5aafa202
TREE=94738f7b88f085536166e1f99588c50f672f829a
BUILD_APK_SHA=953e33aab282286484d91bce9f1a134d061293f206ca3dea42f0292814330eeb
BUILD_TEST_APK_SHA=402209b5499d5c335ea04d8d07f461e704a371a5688161684707777d9b8af5ef
INSTALLED_APK_SHA=953e33aab282286484d91bce9f1a134d061293f206ca3dea42f0292814330eeb
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5566` (handoff-alpha), adb server `127.0.0.1:15372`, API 36,
1080×2340, 420 dpi. `emulator-5554` (#136) не использовался.

## 6. Diff

| Файл | Изменение |
|---|---|
| `App.kt` | один `rememberLauncherForActivityResult`, callback → `finishPickerResult`; допуск до `launch`, освобождение при ошибке старта; тестовый registry host |
| `AppViewModel.kt` | единственный VM-слот `pickerLaunchPending`, `beginPickerLaunch`/`cancelPickerLaunch`, `finishPickerResult`, `adoptPickedFile`; `sharePromptCanOpen` согласован с маршрутом |
| `IntegrationApplication.kt` | тестовый seam: инжектируемый `ActivityResultRegistry` |
| `FilePickerRegistryLifecycleTest.kt` | новый фокусный lifecycle-тест (2 пути) |

Продуктовый diff (без теста): 3 файла, +109/−70.

## 7. Инварианты

- Владелец слота ровно один — ViewModel; пересоздание Activity его не теряет.
- Любой реальный callback (включая отмену) потребляет слот до решения о принятии.
- Отклонённый запрос никогда не продвигает и не освобождает чужой допущенный запуск.
- `ImportOwner` cancellation contract не менялся.

## 8. Ограничения

- Проверка на эмуляторе, не на устройстве владельца; внешний resolver-прогон не
  повторялся (доставка не менялась).
- Pending in-memory Share не durable через process death (по TASK).
- Восстановленный registry-результат после process death покрыт логикой безопасного
  входа, отдельным процесс-тестом не проверялся.
- Манифест / `singleTask` hunk остаётся точкой проверки при интеграции #136.
- Merge, релиз, owner-device проверка не выполнялись.

#134 остаётся **OPEN**, WIP=1. Checkpoint — `4580d3b`. #136 продолжается независимо.
#17 не запускался, переключение исполнителя не выполнялось.
