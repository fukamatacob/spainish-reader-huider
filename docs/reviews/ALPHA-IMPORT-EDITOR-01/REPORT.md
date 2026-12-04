# REPORT — ALPHA-IMPORT-EDITOR-01

- Issue: [#20 AUD-IMPORT-UX](https://github.com/fukamatacob/spainish-reader-huider/issues/20)
- Связано: #17, #18, #19
- TASK: [comment 7410936798](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7410936798)
- Статус: **READY_FOR_REVIEW — остановлено для независимого ревью**

Один вертикальный срез SPEC §10.2.2. #20 остаётся открытой: отложенные пункты
(копии дубликатов, хранение черновика после смерти процесса) в этот scope не входят.

## 1. Ревизия и окружение

| Поле | Значение |
|---|---|
| База | `9264af5231cbc604b96d218b88d66e6614cd2962` / tree `6696022af9c7b883e87189e0ac24c9a496fa1b04` |
| Документальный перенос | `1a242654f0b0b530774df06cc9aa1331628b6dc1` (только `docs/` и `AGENTS.md`) |
| Ветка | `development/alpha-import-editor-01` |
| Worktree | `ReaderHuider/worktrees/alpha-import-editor-01` |
| Устройство | AVD `handoff-alpha`, Android 16 / API 36, `arm64-v8a`, `emulator-5566`, ADB 15372 |
| JDK / Gradle | Temurin 21 / 9.8.0 offline, compileSdk 37 |

`git diff --name-only 9264af5..1a24265` даёт только документацию; продуктовый
checkpoint не пересобирался. Перед началом `git status` был пуст, `HEAD` совпал
с базой.

## 2. Что реализовано

### 2.1 Один редактор для Paste и TXT

`ImportDraft.kt` (новый) — общий черновик в памяти: `sourceKind`, `sourceName`,
редактируемые `title`/`text`, исходный `Document` для TXT и флаг
`titleIsSuggested`. Черновик живёт ровно столько же, сколько `AppViewModel`; он не
кладётся в Bundle, `rememberSaveable` или User DB, и код нигде не заявляет
сохранность после смерти процесса.

`prepareImport(draft)` — единственная функция, которая строит документ для
сохранения. Её же использует предпросмотр, поэтому число слов и сохраняемый
документ не могут разойтись. Из неё же читает `importProblem`, которую вызывает
`requireImportableDocument`, поэтому кнопка не может быть активной для текста,
который commit затем отвергнет.

Правила подготовки:

| Вход | Что сохраняется |
|---|---|
| Paste, текст изменён | `TxtImporter.importText`, заново построенные блоки и смещения |
| TXT не изменён | исходный декодированный `Document` с его encoding/BOM/warnings |
| TXT изменён | `TxtImporter` по новому тексту + provenance исходного файла |

Для изменённого TXT сохраняется encoding, BOM, ambiguous и warnings исходного
файла, но текст, блоки и смещения строятся заново. Предпросмотр не утверждает,
что отредактированный текст был декодирован повторно.

### 2.2 Число слов

Новый `Document.storedWordCount()` (`DocumentWordCount.kt`) — одна функция,
которую используют и предпросмотр, и `UserRepository.importDocument`. В
репозитории замена чисто рефакторинговой: выражение было
`content.split(Regex("\\s+")).count { it.isNotBlank() }`, стало вызовом той же
логики. Семантика хранения не изменилась.

### 2.3 Поток TXT (SAF)

`AppViewModel.importTxt(uri)` больше не импортирует сразу. Он читает файл
существующим ограниченным читателем (5 MiB), декодирует текущей политикой
(strict BOM/UTF → явный Windows-1252 fallback) и открывает общий редактор.
Записи в БД нет. При отмене выбора ничего не читается. `Uri`-query display name
дополнен fallback на последний сегмент пути, если провайдер не отдал имя.

### 2.4 Два действия

| Действие | Поведение |
|---|---|
| **Start reading** | commit → `openDocument(id)` |
| **Save for later** | commit → `showLibrary()`, без открытия, без progress, без загрузки Language Core |

Оба используют `importDocument`, то есть существующую транзакцию и дедупликацию
по активному canonical content. Повторный идентичный текст возвращает
существующий ID: заголовок, история, прогресс и статусы не сбрасываются.

### 2.5 Черновик, ошибки, отмена

- Back и повторный вход сохраняют черновик (пока жив ViewModel); успешный commit
  очищает его.
- Пустой текст: обе кнопки disabled, в предпросмотре «Nothing to preview yet.».
- NUL и превышение лимитов: actionable-сообщение, кнопки disabled, черновик цел.
- Смена файла при непустом черновике не применяется молча: показывается диалог
  «Replace the current text?» с Replace/Cancel.
- Single-flight: `importSaving` блокирует двойной submit; `importGeneration`
  отбрасывает поздний результат устаревшего запроса; `previewGeneration`
  отбрасывает устаревший разбор после нового нажатия клавиши.
- Ничего не пишется до commit; после успешного commit откат не форсируется.

### 2.6 UI

`ImportScreen` переписан на общий редактор: заголовок, текст, строка provenance
для TXT, предпросмотр абзацев из уже разобранного документа, число слов.
Кнопки `Start reading` и `Save for later` — 48 dp. Длинный текст
рендерится ограниченно: до 40 абзацев и до 400 символов на абзац, остаток
показывается счётчиком, поэтому нет тысяч Compose-узлов.

## 3. Diff

| Файл | Тип |
|---|---|
| `app/src/main/.../ImportDraft.kt` | новый: черновик, подготовка, валидация, provenance |
| `app/src/main/.../ImportScreen.kt` | переписан: общий редактор и предпросмотр |
| `app/src/main/.../AppViewModel.kt` | черновик, чтение TXT без записи, два commit-пути, generation-guard |
| `app/src/main/.../App.kt` | проводка редактора и диалог замены |
| `core/src/main/.../DocumentWordCount.kt` | новый: одна функция подсчёта |
| `core/src/main/.../UserRepository.kt` | рефакторинг на общую функцию (1 строка + импорт) |
| `app/src/androidTest/.../ImportEditorTest.kt` | новый: 8 UI-тестов |
| `app/src/test/.../ImportDraftTest.kt` | новый: 13 JVM-тестов |
| `app/src/androidTest/.../IntegrationFlowTest.kt` | обновлены 2 места под новую кнопку и асинхронный предпросмотр |

Не изменялись: схема, `schemas/*.sql`, `minSdk`, идентичность, Language Core,
учебная политика, палитра.

## 4. Проверки

### 4.1 Unit (JVM)

`:app:testDebugUnitTest --tests '*ImportDraftTest*'` — **13/13 PASS**.
`:app:testDebugUnitTest` целиком — зелёный.

### 4.2 Instrumented UI (API 36)

`ImportEditorTest` — **8/8 PASS**. Покрыто:

| Тест | Что доказывает |
|---|---|
| `saveForLaterStoresOneUnreadDocumentAndOpensNothing` | 1 документ, 0 progress, 0 lookup, Reader не открыт, `last_opened_at = null`, попадание в Want to read, повторное открытие даёт точный текст |
| `startReadingCommitsThenOpensTheReader` | commit + Reader, черновик очищен |
| `backAndReopenKeepTheDraftWithoutWriting` | Back/вход сохраняют текст, 0 записей |
| `emptyTextCannotBeSaved` | обе кнопки disabled, 0 записей |
| `invalidTextReportsAnActionableErrorAndKeepsTheDraft` | NUL: ошибка, disabled, черновик цел |
| `editingTheTitleKeepsItInsteadOfFollowingTheSuggestion` | ручной заголовок не перезаписывается |
| `txtFileEntersTheEditorWithoutWritingAndSavesItsDecodedProvenance` | реальный файл: BOM снят, акценты целы, 0 записей до save, `TXT`/`UTF_8`/`had_bom` сохранены |
| `savingIdenticalTextAgainKeepsTheOriginalDocumentAndItsState` | дубликат: 1 документ, тот же ID/заголовок, opened и progress не сброшены |

### 4.3 Регрессии

| Прогон | Результат |
|---|---|
| `IntegrationFlowTest` (изменён) | **7/7 PASS** |
| `ImportValidationTest` + `LibrarySectionsTest` | **4/4 PASS** |
| Полный app-suite | **130/130 PASS** |

Build: `:app:assembleDebug` и `:app:assembleDebugAndroidTest` — успешно.

Сырые логи: `import-editor-test-raw.txt`, `integration-flow-raw.txt`,
`app-full-suite-raw.txt`.

### 4.4 Ручная проверка на устройстве (API 36)

1. Paste → «Use sample text» → предпросмотр показывает «29 words», абзацы и
   «Saved title: … · source: text»; обе кнопки активны.
2. **Save for later** → Library, секция «Want to read», документ присутствует.
   В БД: `last_opened_at` пуст, `reading_progress` = 0.
3. **Start reading** → Reader с введённым заголовком «Cuento de prueba» и точным
   текстом; в БД `last_opened_at` заполнен.
4. Пустой редактор: кнопки визуально disabled; тап по «Start reading» не создал
   ни одного документа (0 строк) и не сменил экран.
5. Реальный SAF: файл `cuento.txt` (UTF-8 с BOM, Spanish accents, 3 абзаца)
   загружен через системный picker → редактор с «cuento.txt · UTF_8» и
   заголовком «cuento», 0 записей в БД до сохранения; после Start reading в БД
   `TXT`/`cuento.txt`/`UTF_8`/`had_bom=1`, 22 слова.

Скриншоты: `renders/`.

## 5. Ограничения

- Черновик живёт только в пределах ViewModel. Переживание смерти процесса не
  реализовано и не заявляется — это отложенный пункт #20.
- Копия дубликата не реализована: она конфликтует с действующим ограничением
  уникальности активного содержимого. Существующий документ переиспользуется.
- EPUB, Markdown, URL, Share, генератор — вне scope по TASK.
- Проверка проводилась на эмуляторе API 36; физический телефон в этом TASK не
  требовался.
- SAF-путь проверен реальным системным picker с файлом из Downloads. Провайдер
  без `DISPLAY_NAME` покрыт fallback-веткой, но отдельным устройством не
  проверялся.

## 6. Вывод

Срез реализован в границах TASK: общий редактор для Paste и TXT, предпросмотр с
числом слов, `Start reading` против `Save for later`, сохранение черновика в
пределах ViewModel, корректные ошибки и отмена без частичных записей,
сохранение provenance TXT и переиспользование дубликата. Конфликтов, требующих
изменения схемы или контракта, не обнаружено. Остановлено для независимого ревью.
