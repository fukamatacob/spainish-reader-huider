# REPORT — ALPHA-IMPORT-EDITOR-01-CLOSEOUT

- Issue: [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20)
- TASK: [comment 7412006847](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7412006847)
- Ревью TL: [comment 7411960439](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7411960439)
- Base: `52f1203fba3698c32a733801b9ab4a4abb16e928`
- Статус: **READY_FOR_REVIEW — остановлено для ревью TL**

Scope ровно тот, что задан: затронутое управление состоянием и навигацией импорта
и затронутые тесты. Парсер, схема, политика, копии дубликатов, долговременные
черновики и лимиты не менялись. #20 остаётся открытой.

## 1. R01 — владение подготовкой, редактированием и сохранением

Одна граница — `ImportOwner` внутри `AppViewModel`. Это существующий в проекте
паттерн `Job` + generation (как в `LibraryLoader` и `VocabularyLoader`), не новая
навигационная архитектура. Любая новая операция отменяет Job и инкрементирует
generation; публиковать результат может только владелец текущей generation.

| Дефект из ревью | Исправление |
|---|---|
| `App.kt:169` системный Back обходит `leaveImportEditor` | `Screen.Import` теперь направляет Back в `leaveImportEditor` |
| выход только инкрементировал `previewGeneration` | `leaveImportEditor` идёт через `importOwner.begin()`, снимает `importPreparing` и гасит устаревший предпросмотр |
| `loadFileIntoEditor` стартовал из Library без владения навигацией | экран `Screen.Import` захватывается синхронно на входе в чтение; `importPreparing = true` выставляется до запуска корутины |
| `showPasteEditor`/`openDocument`/`showSettings` не инвалидировали ожидающую загрузку | `showPasteEditor` и `leaveImportEditor` вызывают `begin()`; `importTxt`/`setImportText`/`setImportTitle`/`clearImportText`/`confirmReplaceWithPendingFile` отказывают при `importSaving` |
| `commitImport` проверял generation только ПОСЛЕ записи | владение проверяется до допуска записи, непосредственно перед `importDocument` |
| Back во время сохранения мог вернуть в Library, затем поздний commit открывал Reader | `importSaving` замораживает Back, редактирование и конкурирующий вход; commit после сохранения сам решает навигацию один раз |
| `finally` был привязан к generation, `importSaving` мог залипнуть | `importSaving` освобождается в негейченном `finally` той операции, которая его выставила |

Дополнительно: `showPasteEditor` вызывал `begin()` без проверки `importSaving`, то
есть мог инвалидировать уже допущенный commit. Это нашёл новый тест; добавлена
проверка.

### Загрузка файла

- Состояние загрузки входит синхронно: экран редактора уже активен, Back доступен.
- Пока идёт чтение, поля и «Use sample text»/«Clear» неактивны, а в предпросмотре
  есть «Reading file…» и кнопка **Cancel** — она ведёт в тот же `leaveImportEditor`.
- Черновик не заменяется, пока чтение реально не завершилось.
- Непустой черновик по-прежнему требует подтверждения Replace.

### Сохранение

- `importSaving` выставляется до запуска корутины, поэтому второй submit
  отклоняется в точке входа, а не после записи.
- Пока commit допущен, Back/toolbar/поля заморожены.
- Поздний результат устаревшей операции не пишет и не публикует.

## 2. R02 — жизненный цикл предпросмотра

- Один latest-only Job: каждое нажатие клавиши отменяет предыдущий разбор и
  инкрементирует generation. Неограниченной очереди параллельных разборов больше
  нет.
- Разбор **и** `storedWordCount()` считаются вместе на `Dispatchers.IO`.
- Предпросмотр инвалидируется при выходе, очистке, успешном сохранении и новом
  черновике.
- Исключения подготовки публикуются как `ImportPreview.Invalid`; `CancellationException`
  переотбрасывается.
- **Временная ошибка записи отделена от недопустимого текста.** Раньше любой сбой
  commit ставил `Invalid` и навсегда отключал обе кнопки до редактирования. Теперь:
  - `InvalidImportText` (текст невалиден) → `Invalid`, пока текст не изменён;
  - любой другой сбой → черновик и текст целы, восстанавливается уже вычисленный
    `Ready`-предпросмотр, обе кнопки снова доступны для повтора.

## 3. Тестовый seam

`ImportTestSeams` — три хука (`beforeRead`, `beforePrepare`, `beforeWrite`) на
границах, которые иначе проверяются только таймингом. В production все `null`;
устанавливаются только инструментальными тестами, которые удерживают или роняют
одну границу и затем отпускают. Никакой новой архитектуры и крупной инфраструктуры.

## 4. Diff

| Файл | Изменение |
|---|---|
| `app/src/main/.../AppViewModel.kt` | `ImportOwner`, чтение с владением, commit с допуском до записи, latest-only предпросмотр, retry |
| `app/src/main/.../App.kt` | системный Back идёт через `leaveImportEditor` |
| `app/src/main/.../ImportScreen.kt` | заморозка Back/полей при сохранении, Cancel при чтении, `import-back` |
| `app/src/main/.../ImportTestSeams.kt` | новый, только для тестов |
| `app/src/androidTest/.../ImportLifecycleTest.kt` | новый: 4 детерминированных теста R01 |
| `app/src/androidTest/.../ImportPreviewLifecycleTest.kt` | новый: 3 детерминированных теста R02 |

Не изменялись: `ImportDraft.kt` (контракт подготовки и `TxtImporter` остались
прежними), схема, `schemas/*.sql`, лимиты, политика, `minSdk`.

## 5. Проверки

Каждая задержка удерживается `CompletableDeferred` и отпускается явно; `sleep` нет.

### Новые сценарии — 7/7 PASS

`ImportLifecycleTest` (4):

| Тест | Что доказывает |
|---|---|
| `aLateFileReadCannotOverwriteANewerPasteDraftOrNavigate` | позднее чтение после выхода и новой вставки не перезаписывает черновик, не навигирует, не пишет, не оставляет флаг |
| `systemBackLeavesTheEditorThroughItsOwnExitAndKeepsTheDraft` | фактический системный Back идёт путём редактора и сохраняет черновик |
| `anAdmittedSaveIsSingleFlightAndDoesNotReopenOrStickBusy` | приостановленный commit: дубль и Back отклонены, ровно 1 документ, Reader не переоткрыт, busy снят |
| `editingDuringAFileReadDoesNotLeaveTheLoadingStateStuck` | правка во время чтения снимает загрузку и не даёт позднему чтению заменить текст |

`ImportPreviewLifecycleTest` (3):

| Тест | Что доказывает |
|---|---|
| `aDelayedOlderPreviewCannotOverwriteANewerOne` | задержанный старый разбор не публикуется поверх нового |
| `clearingTheTextInvalidatesAnOutstandingPreview` | очистка инвалидирует незавершённый разбор |
| `aTransientWriteFailureCanBeRetriedWithoutEditing` | сбой записи оставляет валидный черновик и обе кнопки; повтор пишет ровно 1 документ |

### Принятые пути — 17/17 PASS

`ImportEditorTest` + `ImportValidationTest` + `IntegrationFlowTest`.

### JVM

`ImportDraftTest` — 13/13 PASS (контракт подготовки не изменился).

Полный suite по TASK не перезапускался. Сырые логи:
`new-tests-raw.txt`, `accepted-tests-raw.txt`.

Build: `:app:assembleDebug` и `:app:assembleDebugAndroidTest` — успешно.

## 6. Ограничения

- Ретрай после временного сбоя восстанавливает уже вычисленный `Ready`-предпросмотр.
  Если сбой случился до его вычисления (например, отказ в самой подготовке), редактор
  покажет `Empty` и потребует повторного ввода — запись всё равно уже невозможна.
- `ImportTestSeams` — тестовый seam в production-классе. Он инертен (все хуки
  `null`), но остаётся в коде; если TL предпочитает держать такие точки вне
  production-исходников, это отдельное решение.
- Проверено на эмуляторе API 36; физический телефон в TASK не требовался.

## 7. Вывод

R01 и R02 закрыты в границах TASK. Два дефекта найдены самими новыми тестами и
исправлены до публикации: незаблокированный `showPasteEditor` при допущенном
сохранении и залипание `importPreparing` при правке во время чтения. Back во время
сохранения теперь поглощается, а не завершает Activity. Готово к ревью TL.
