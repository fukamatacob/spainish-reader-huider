# REPORT — ALPHA-IMPORT-DRAFT-PERSISTENCE-01-P1-FIX-01

- Issue: [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20)
- TASK: [comment 7419800821](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7419800821)
- Ревью TL: [comment 7419737199](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7419737199)
- Base: `e8137b694cadf11bf389435a89e168be138e1320`
- Результат: **`fb63853c006a3b3309b595a403dea8a8ef089351` / tree `f1cfa5d7aa35595acc26c70c5fdfd27667a68965`**
- Статус: **READY_FOR_REVIEW — остановлено для ревью TL**

Только R01–R04. Формат хранения, парсер, дедупликация, схема, LC и Reader не
менялись. Межхранилищная атомарность остаётся принятым ограничением.

## R01 — конкурентный доступ

`importBusy = importSaving || importDraftPersisting` — единая граница допуска.
Её читают `setImportTitle`, `setImportText`, `clearImportText`,
`showPasteEditor`, `importTxt`, `confirmReplaceWithPendingFile`,
`loadFileIntoEditor`, `commitImport`, `schedulePreview` и `leaveImportEditor`.
Пока идёт запись, редактирование, preview, commit и повторный выход отклоняются.

Все операции хранилища — загрузка, сохранение, очистка, discard, retry cleanup —
идут через один `draftStoreMutex`, поэтому старый retry не может удалить более
новый снимок.

Тест `anAdmittedPersistenceRejectsEditingCommitAndASecondExit` удерживает запись
детерминированно через seam после `startWrite`, затем пытается редактировать,
менять заголовок, очищать, коммитить и выходить. Ничего не меняется, commit не
происходит, сохраняется именно захваченный черновик.

## R02 — восстановление подключено к UI

- `recoveryError` рендерится баннером в редакторе с действиями **Retry** и
  **Discard** (`import-recovery-banner`, `import-recovery-retry`,
  `import-recovery-discard`).
- Неудачная очистка после commit имеет отдельный баннер с повтором
  (`import-cleanup-banner`, `import-cleanup-retry`).
- Вход в редактор (Paste), файловый пикер и подтверждение замены гейтятся, пока
  снимок нечитаем: байты не перезаписываются до явного discard.
- Library и Reader остаются доступными.
- Ожидающий файл после restore возобновляется, но **не** при нечитаемом снимке.

Тесты: `anUnreadableSnapshotIsSurfacedAndKeptUntilDiscard`,
`aQueuedFileCannotBypassAnUnreadableSnapshot`,
`theCleanupRetryIsAvailableAndClearsTheSnapshot`.

## R03 — достоверность файловых операций

- Чтение через `AtomicFile.openRead()` — путь восстановления backup; предварительной
  проверки `file.exists()` больше нет.
- Чтение ограничено: буфер `MAX_FILE_BYTES + 1`, превышение возвращает `null` и
  трактуется как `Corrupt`.
- После записи сравнивается **точное содержимое**, а не длина.
- `clear()` подтверждает, что удалены и базовый файл, и `.bak`, прежде чем вернуть
  `Saved`.
- Добавлены seam'ы `afterStartWriteForTest` и `beforeVerifyForTest`.

Тесты: `aFailureAfterStartWriteRollsBackToThePreviousSnapshot`,
`aSameSizeFailedReplacementIsDetected`, `anOversizedFileIsRejectedByBoundedRead`,
`aBackupOnlySnapshotIsRecovered`, `clearConfirmsBothRecoverableFilesAreRemoved`.

## R04 — тяжёлая работа вне Main

`loadSavedDraft()` выполняет и чтение, и `toDraft()` внутри
`withContext(Dispatchers.IO)` под мьютексом. `toDraft()` теперь возвращает
`DraftRestore.Restored` или `DraftRestore.Failed`; сбой реконструкции становится
recovery-ошибкой, а не молчаливой потерей provenance.

## Проверки

```
HEAD=fb63853c006a3b3309b595a403dea8a8ef089351
TREE=f1cfa5d7aa35595acc26c70c5fdfd27667a68965
BUILD_EXIT=0
d9fc459171cd29f95ca621437f87d224bae50fb72ffcca5963c407bdec4f5af8  app-debug.apk
41034a349834010eb4cdc75961e36c7ea95db413ab46d068389eb546d9d09023  app-debug-androidTest.apk
Success   (app)
Success   (test apk)
versionCode=5  lastUpdateTime=2026-12-04 21:21:32
OK (30 tests)
OK (16 tests)
```

| Прогон | Результат |
|---|---|
| Store + UI (новые/изменённые) | **30/30 PASS** |
| Затронутые import suites | **16/16 PASS** |

**Fail-fast обязательство выполнено:** `run.sh` собран с `set -eu`, печатает
`HEAD`/`TREE`, завершает работу при `BUILD_EXIT != 0`, проверяет `Success` при
установке и только после этого запускает тесты. В логе зафиксированы SHA, хеши
обоих APK и время установки — прогон привязан к `fb63853`, а не к устаревшему
бинарнику. Ранние мои прогоны в этой серии дважды тестировали старый APK, когда
сборка падала; именно поэтому скрипт теперь падает раньше установки.

### Проверка teeth

Откат гейта `importTxt` при нечитаемом снимке: сборка прошла (0 ошибок), тест
`aQueuedFileCannotBypassAnUnreadableSnapshot` **упал** — значит он ловит реальный
дефект, который я сам и внёс изначально (файл загружался поверх нечитаемых байтов).

## Diff

| Файл | Изменение |
|---|---|
| `ImportDraftStore.kt` | bounded read через openRead, точная верификация, подтверждённый clear, typed restore, seam'ы |
| `AppViewModel.kt` | единый `importBusy`, мьютекс хранилища, recovery retry/discard, гейты входа и очереди, IO-реконструкция |
| `ImportScreen.kt` | freeze при persistence, баннеры recovery/cleanup с действиями |
| `App.kt` | проброс новых параметров |
| `ImportDraftStoreTest.kt` | +5 тестов R03 |
| `ImportDraftPersistenceUiTest.kt` | +4 теста R01/R02 |

Не изменялись: схема, `schemas/*.sql`, парсер, дедупликация, `core/`, LC, Reader.

## Ограничение

Падение процесса между успешным commit и очисткой снимка может оставить
устаревший черновик; транзакция между хранилищами не вводится — это принятое
ограничение.

## Вывод

Все четыре пункта закрыты. Поведение проверено детерминированно, а прогон
привязан к точному SHA с подтверждёнными сборкой и установкой. Готово к ревью TL.
#20 остаётся OPEN, принятый checkpoint Alpha — `fb24376`.
