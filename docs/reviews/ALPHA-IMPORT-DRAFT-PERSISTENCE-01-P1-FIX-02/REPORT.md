# REPORT — ALPHA-IMPORT-DRAFT-PERSISTENCE-01-P1-FIX-02

- Issue: [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20)
- TASK: [comment 7420630104](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7420630104)
- Ревью TL: [comment 7420570737](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7420570737)
- Base: evidence `516ad945a253b92d43e1f0727d3de7683a4b7cce`, product `fb63853c006a3b3309b595a403dea8a8ef089351`
- Продуктовый результат: **`106cf03b7ec801acb9d2f6c6d946eca72318d192` / tree `5ee6ca3b81cbef167b1c33a3dd066a12b3b01fd0`**
- Статус: **READY_FOR_REVIEW — остановлено для ревью TL**

Только остаточные R01/R02 и недостающий тест R03. R04 и принятые части R03 не
перерабатывались. Формат хранения, схема, парсер, дедупликация, LC и Reader не
менялись; межхранилищная атомарность остаётся принятым ограничением.

## R02 — recovery достижим из Library

- Новый компактный `LibraryDraftNotice` в Library: Retry/Discard для recovery и
  «Remove draft copy» для pending cleanup. Library остаётся полностью рабочей, в
  редактор никто не выталкивается.
- Один предикат `importDraftEntryAllowed()` (`restored && !recovering &&
  recoveryError == null`) читают пикер, вход в редактор и подтверждение замены.
  Он же используется для отрисовки диалога, поэтому отрисовка и допуск не могут
  разойтись.
- Очередь файла отделена от подтверждённой замены: `queuedFileImport` (тихо
  ждёт restore) против `pendingFileImport` (диалог). Раньше это было одно поле.
- Retry не очищает ошибку преждевременно и держит `importDraftRecovering = true`
  на всё время, поэтому вход закрыт и во время retry.
- Пикер в `App.kt` запускается только при `importDraftEntryAllowed()`.

## R01 — мьютекс перестал быть единственной идентичностью

- Очистка после commit теперь идёт через `draftStoreMutex` (раньше обходила его).
- Введено монотонное `draftStoreGeneration`. Неудачная очистка запоминает
  поколение, которым владела (`pendingCleanupGeneration`).
- Успешные save, clear и discard увеличивают поколение и **инвалидируют** pending
  cleanup, поэтому старый intent не сработает позже.
- Retry проверяет, что всё ещё владеет текущим снимком, и **только тогда**
  удаляет; иначе сбрасывает устаревший intent, не трогая новый черновик.
- Retry уважает и `importSaving` (через `draftStoreAdmissionOpen()`), а не только
  `importDraftPersisting`.

## R03 — тест на верификацию, а не до записи

`aSameSizeFailedReplacementIsDetectedAtVerification` использует существующий
`beforeVerifyForTest`: повреждение подставляется **после** успешной записи и
**перед** проверкой, причём размер совпадает. Проверяется `Failed` и сохранность
предыдущего снимка. Проверка только по длине такой тест не прошла бы.

## Тесты

| Прогон | Результат |
|---|---|
| Store + UI (`ImportDraftStoreTest`, `ImportDraftPersistenceUiTest`) | **34/34 PASS** |
| Затронутые import suites | **16/16 PASS** |

Новые/переработанные сценарии:

- `aColdStartOnLibraryOffersRealRecoveryActions` — Recovery виден и нажимается
  **на Library** (Retry и Discard), байты сохраняются до discard.
- `aFileQueuedDuringTheRestoreIsConfirmedOnlyAfterItSettles` — restore удерживается
  детерминированно; файл попадает в очередь, без диалога; диалог появляется только
  после restore и отменяется реальной кнопкой.
- `aStaleCleanupRetryNeverDeletesANewerSnapshot` — после неудачной очистки
  записывается более новый черновик; устаревший retry его не удаляет.
- `aSuccessfulSaveClearsThePreseededSavedSnapshot` — снимок сначала реально
  создаётся на диске, затем commit его очищает.
- `aFailedSnapshotCleanupKeepsTheDocumentAndTheLibraryRetryClearsIt` — снимок
  предзаполнен, очистка падает, retry нажимается в UI Library.
- `aDelayedRecoveryRetryKeepsTheEntryGateClosed` — во время удерживаемого retry
  вход закрыт.
- `aSameSizeFailedReplacementIsDetectedAtVerification` — R03 через `beforeVerify`.

### Проверка teeth

| Временный откат | Результат |
|---|---|
| убрать проверку владения поколением в retry | `aStaleCleanupRetryNeverDeletesANewerSnapshot` падает: `expected:<Segundo…> but was:<null>` |
| убрать инвалидацию pending cleanup при успешном leave | тот же тест падает (проверка поколения не спасает, если intent не инвалидирован) |

Оба слоя реальны: инвалидация и проверка поколения защищают независимо.

## Fail-fast и происхождение прогона

```
HEAD=106cf03b7ec801acb9d2f6c6d946eca72318d192
TREE=5ee6ca3b81cbef167b1c33a3dd066a12b3b01fd0
BUILD_EXIT=0
6981eb95…  app-debug.apk
34687af6…  app-debug-androidTest.apk
Success / Success
versionCode=5  lastUpdateTime=2026-12-04 21:57
OK (34 tests)
OK (16 tests)
SCRIPT_EXIT=0
```

Требование TL выполнено: `run.sh` теперь **завершается ненулевым кодом при
провале тестов** — `run_suite` проверяет наличие `^OK (` и делает `exit 1` иначе,
вместо прежних `|| true` и `grep | tail`. Это наблюдалось на промежуточном
прогоне (`SCRIPT_EXIT=1` при двух падениях), а финальный прогон даёт `0`.

## Diff

| Файл | Изменение |
|---|---|
| `AppViewModel.kt` | notice-состояние, разделённые очередь/подтверждение, `importDraftEntryAllowed`, поколение снимка, retry с проверкой владения, mutex для commit-clear |
| `LibraryScreen.kt` | `LibraryDraftNotice` с Recovery/Cleanup действиями |
| `App.kt` | гейт пикера и условный диалог замены |
| `ImportDraftStore.kt` | seam `beforeLoadForTest` для детерминированного restore/retry |
| `ImportDraftPersistenceUiTest.kt` | переработанные и новые UI-сценарии |
| `ImportDraftStoreTest.kt` | тест верификации через `beforeVerify` |

Не изменялись: схема, `schemas/*.sql`, парсер, дедупликация, `core/`, LC, Reader,
формат хранения.

## Ограничение

Падение процесса между успешным commit и очисткой снимка может оставить
устаревший черновик; транзакция между хранилищами не вводится. Устаревший intent
теперь инвалидируется и не может удалить более новый снимок.

## Вывод

Все остаточные пункты закрыты. Прогон привязан к точному SHA с подтверждёнными
сборкой, установкой и ненулевым кодом при провале. Готово к ревью TL. #20
остаётся OPEN, принятый checkpoint Alpha — `fb24376`.
