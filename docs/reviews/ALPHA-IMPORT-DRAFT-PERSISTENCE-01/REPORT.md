# REPORT — ALPHA-IMPORT-DRAFT-PERSISTENCE-01

- Issue: [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20)
- TASK: [comment 7418666845](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7418666845)
- Base: `fb24376a3baacf4e1c46adf08e1d7da0258010ce` / tree `d7f1e6da9a2f7ee6693b9b358b573148e9c4bc4a`
- Статус: **READY_FOR_REVIEW — остановлено для независимого ревью**

Scoped-срез #20: SPEC §10.2.2 требует сохранять незавершённый черновик при
выходе из редактора. Схема, идентичность, дедупликация, парсер, LC, Reader и
учебные алгоритмы не менялись. Принятые editor/ownership/preparation mutex не
переделывались.

## 1. Хранилище

`ImportDraftStore` — один версионированный JSON-снимок через
`android.util.AtomicFile` в `noBackupFilesDir`:

- не SharedPreferences, не Bundle, не cache, не User DB, не облако;
- `AtomicFile` даёт откат при неудачной записи: полузаписанный снимок не заменяет
  предыдущий;
- текст хранится JSON-строками, поэтому UTF-16, CRLF, акценты, non-BMP и
  авторские переносы сохраняются без нормализации;
- для TXT хранится только декодированный `sourceText` и provenance (encoding,
  BOM, ambiguity, warnings, source metadata). Блоки и главы не сериализуются —
  оригинальный `Document` восстанавливается существующим
  `TxtImporter.importText(...)` с точной decode-provenance. Повторного чтения URI
  и повторного декодирования байтов нет;
- границы: каждая текстовая часть проверяется по `ImportLimits.maxChars` **до**
  записи и до разбора; файл ограничен 16 MiB; превышение — явная ошибка, а не
  усечение;
- `load()` различает `Missing` / `Loaded` / `Corrupt` / `Failed` и никогда не
  перезаписывает нечитаемый файл;
- содержимое не логируется.

## 2. Поведение

- Выход — только принятый путь: toolbar/system Back через `leaveImportEditor`.
  Он отменяет ожидающие read/preview, захватывает текущий черновик, пишет на IO и
  только при успехе уходит в Library.
- При ошибке записи черновик и экран сохраняются, показывается actionable
  сообщение; ложного успеха нет.
- Пустой текст и пустой заголовок вместе удаляют снимок; текст без заголовка или
  заголовок без текста сохраняются.
- `leaveImportEditor` замораживается на время admitted persistence (флаг
  `importDraftPersisting`), конкурирующие write/clear не пересекаются.
- Свежий `AppViewModel` читает снимок один раз, асинхронно, и **не** блокирует
  Library/Reader. Вход в импорт (Paste/TXT) гейтится до завершения чтения, поэтому
  пустой новый черновик не может перезаписать сохранённый.
- После восстановления preview пересчитывается тем же единственным worker'ом.
- TXT-выбор после восстановления проходит обычное подтверждение замены; отмена и
  сбой чтения сохраняют восстановленный черновик.
- Потребление startup-решения на границе файлового пикера сохранено.
- Успешный commit очищает снимок **после** получения durable ID (включая
  дубликат). Ошибка очистки отделена от ошибки записи документа: документ
  остаётся закоммиченным, снимок помечается как требующий retry, повторная очистка
  доступна.
- Межхранилищная атомарность не заявляется: падение процесса между commit и
  очисткой может оставить устаревший снимок; существующая дедупликация не даст
  создать дубликат или сбросить документ.

## 3. Проверки

### Хранилище — 15/15 PASS

`ImportDraftStoreTest`: Paste-roundtrip с CRLF и акцентами, non-BMP, флаг
suggested-title, нетронутый TXT с BOM, Windows-1252 fallback provenance,
отредактированный TXT, очистка, пустой снимок, corrupt-файл (не перезаписывается),
неподдерживаемая версия, превышение лимита (не усекается), точный лимит,
неудачная запись сохраняет предыдущий снимок, неудачная очистка сохраняет снимок.

### Фактический UI — 6/6 PASS

`ImportDraftPersistenceUiTest` на **новом** `AppViewModel` (не recreate):

| Тест | Что доказывает |
|---|---|
| `aFreshViewModelRestoresTheDraftAfterLeavingTheEditor` | точный текст/заголовок восстановлены, preview пересчитан (8 слов), 0 документов/progress/lookup |
| `aSuccessfulSaveClearsTheSavedSnapshot` | после commit новый VM пуст, документ один |
| `aFailedCommitKeepsTheSavedDraft` | сбой commit ничего не пишет, черновик сохраняется и восстанавливается |
| `aFailedSnapshotCleanupDoesNotUndoTheCommittedImport` | документ закоммичен, cleanup pending, retry очищает без повторного импорта |
| `leavingWithAnEmptyDraftRemovesTheSnapshot` | пустой черновик удаляет снимок |
| `importEntryCannotOverwriteASnapshotBeforeTheRestoreSettles` | преждевременный вход не затирает снимок |

### Затронутые существующие suites — 16/16 PASS

`ImportEditorTest`, `ImportLifecycleTest`, `ImportPreviewLifecycleTest`.

### Проверка, что тесты не фиктивны

Откат persistence (patch → build → install → run → restore): целевой тест падает.
Первые два отката дали ложный «OK», потому что сборка падала и на устройстве
оставался старый APK; после исправления типа сборка прошла (0 ошибок) и тест
корректно упал.

Сырые логи: `draft-tests-raw.txt`, `affected-import-tests-raw.txt`.

## 4. Diff

| Файл | Изменение |
|---|---|
| `app/src/main/.../ImportDraftStore.kt` | новый: версионированный AtomicFile-снимок, encode/decode, restore |
| `app/src/main/.../AppContainer.kt` | store + тестовое имя файла |
| `app/src/main/.../AppViewModel.kt` | restore-гейт, persist на выходе, очистка после commit, retry cleanup |
| `app/src/androidTest/.../ImportDraftStoreTest.kt` | 15 тестов хранилища |
| `app/src/androidTest/.../ImportDraftPersistenceUiTest.kt` | 6 тестов на новом VM |
| `app/src/androidTest/.../ImportEditorTest.kt` | ожидание restore-гейта и своё имя снимка |

Не изменялись: `core/`, схема, `schemas/*.sql`, `TxtImporter`, `TextDecoder`,
`ReaderController`, `ReaderScreen`, LC, зависимости.

## 5. Обнаруженные и исправленные по ходу дефекты

- Restore запускался в `init` до инициализации объявленного ниже состояния →
  `NullPointerException` в конструкторе. Перенесён в `init` после полей.
- Восстановленный черновик не получал preview (оставался `Empty`). Добавлен
  пересчёт тем же worker'ом.
- `save()` не проверял текстовый лимит и не подтверждал, что запись реально
  легла: `AtomicFile.finishWrite` не сообщает о неудачной замене. Добавлены
  проверка лимита до записи и пост-проверка размера файла.
- Гейт входа сломал существующие тесты `ImportEditorTest` (они кликали до
  завершения restore и делили продакшн-файл снимка). Добавлено ожидание гейта,
  изолированное имя файла и сброс состояния между тестами.

## 6. Ограничение

Межхранилищная атомарность не реализована и не заявляется: падение процесса
между успешным commit и очисткой снимка оставит устаревший черновик. Он не
создаст дубликат благодаря существующей дедупликации контента. Множественные
черновики, облако и автосохранение на каждое нажатие не реализованы — по TASK.

## 7. Вывод

Черновик переживает смерть процесса: новый `AppViewModel` восстанавливает точный
текст, заголовок, TXT-provenance и preview, ничего не коммитя. Успешный commit
очищает снимок, ошибки записи и очистки различаются и остаются retryable.
Готово к независимому ревью. #20 остаётся открытой.
