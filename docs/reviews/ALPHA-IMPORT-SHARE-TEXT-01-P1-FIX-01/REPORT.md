# REPORT — ALPHA-IMPORT-SHARE-TEXT-01 / P1-FIX-01 (#134)

- Issue: [#134](https://github.com/fukamatacob/spainish-reader-huider/issues/134)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/134#issuecomment-7442947233)
- База: `c0b8ec03e8506afa3c0f936e28433b3625420d4d` / tree `811fa51920dc25990a533c45a3c4178dab6bd5e1`
- Ветка: `development/alpha-import-share-text-01`
- Продуктовый фикс: **`96210a0e01df28991ec10ad1bd9b9eb8a67eb13a`** / tree `341a5553f4b8c8f4088b1b9aaf9d87d6b8d3a9ca`
- Test-only тайминг-фиксы: `b6768b1`, `f22f6cc`
- Статус: **READY FOR TL**

Закрыты R01, R02 и R03. Принятый checkpoint остаётся `4580d3b`; Reader, LC, схема,
политики и манифест не менялись. Внешнее delivery evidence прошлого прогона остаётся
действительным (манифест и путь доставки не изменены), поэтому повторный shell-sender
не запускался.

## 1. R01 — невалидный Share больше не уничтожает черновик

### Было

`adoptShare` присваивал новый `ImportDraft` в `importDraft` **до** подготовки, затем
`preview()` запускал тяжёлую валидацию. Падение подготовки (абзац > 50 000 UTF-16,
NUL, слишком много блоков) оставляло редактор с уже потерянным старым черновиком.

### Стало

- Новый `adoptShare` **не трогает** текущий draft до успешной подготовки: сохраняются
  `retainedDraft` и `retainedPreview`, кандидат создаётся отдельным объектом.
- Кандидат прогоняется через существующий `prepareHeavy` (тот же `ImportOwner`,
  `preparationMutex`, `prepareImport`, `importProblem`, `storedWordCount`). Никакого
  нового парсера и параллельной тяжёлой работы.
- При `HeavyPreparation.Invalid` или исключении восстанавливаются точный draft,
  title, provenance и preview; показывается существующее сообщение валидации.
  Snapshot на диске не трогается вообще (запись происходит только на commit/leave).
- При успехе в `importDraft` попадает уже провалидированный кандидат и сразу
  публикуется `ImportPreview.Ready`, без повторного парсинга.
- Поздний кандидат не может заменить более новые правки/маршрут: публикация идёт
  только при `importOwner.owns(token)`.
- `confirmShareReplace` и `openPendingShare` пере-проверяют полный admission-предикат
  (`shareAdmissionOpen()`: recovery, retry, busy, picker, reader barrier, status,
  rename) **в момент выполнения**, а не только при показе диалога.

### Тесты

- `anInvalidSharedDraftNeverReplacesTheExistingDraftOrItsSnapshot`: реальный валидный
  сохранённый черновик + Share-абзац на 54 000 символов (проходит общий лимит 2M,
  падает на ReaderSupport 50 000). Утверждаются точный старый текст, title,
  восстановленный `ImportPreview.Ready`, наличие сообщения, **побайтово неизменный
  snapshot** и отсутствие документов.
- `anInvalidSharedDraftWithNulNeverReplacesTheExistingDraft`: кандидат с NUL, старый
  черновик сохранён, сообщение существующей валидации, 0 документов.

## 2. R02 — восстановление черновика больше не перекрыто

### Было

Pending-окно было модальным `AlertDialog` даже при unreadable snapshot. Open
отказывал, а Retry/Discard находились под диалогом; Cancel/backdrop уничтожал запрос.
`discardUnreadableImportDraft` не возобновлял Share.

### Стало

- Pending Share теперь **немодальная нижняя панель** (`share-notice`), которая не
  блокирует Library. Существующий `library-draft-notice` с Retry/Discard остаётся
  доступным; при recovery Open в панели disabled, а Cancel — явный.
- Сообщения и диалоги не перекрываются: панель скрывается, пока показан
  app-level `message`, пока открыт replace-диалог файла или Share.
- `discardUnreadableImportDraft` после успешного clear вызывает
  `resumePendingShareAfterRestore()`, поэтому запрос появляется снова. При неудачном
  discard/retry запрос и байты сохраняются.
- Автоматически принимается только холодный Share, пришедший **во время** начального
  restore; в остальных случаях нужен явный Open.
- Один слот: повторный Share или picker получает явный отказ, без замены.

### Тесты

- `aPendingShareOverAnUnreadableSnapshotKeepsRecoveryReachableAndResumesAfterDiscard`:
  реальный corrupt snapshot + pending Share; обе панели видимы, Retry/Discard
  доступны, Discard удаляет байты и возобновляет запрос, Open принимает точный текст,
  0 документов.
- `aFailedRecoveryRetryPreservesTheSnapshotAndThePendingShare`: существующий seam
  `beforeLoadForTest` заставляет retry упасть; байты snapshot и pending-запрос
  сохраняются.

## 3. R03 — пользовательский маршрут и честность evidence

- Тёплый Reader-тест теперь проверяет реальный UI: панель видна, `share-open`
  **disabled** пока Reader жив, запрос не отменяется; после системного Back
  (`onBackPressedDispatcher`) панель снова доступна, и **клик по `share-open`**
  открывает редактор. Durable anchor до и после совпадает.
- Recreation-тест усилен: утверждается точный неизменённый первый черновик, ровно
  один ожидающий второй запрос в `pendingShareReplace`, отсутствие replay и
  отсутствие busy/message.
- `MainActivity`: комментарий исправлен (`setIntent` вызывается и записывает текущий
  intent); `action` и MIME проверяются **до** чтения `EXTRA_TEXT`; malformed extra
  безопасно превращается в отказ, без падения.
- LLM: `lookup_events` больше не используется как доказательство отсутствия сетевого
  вызова. Нет mock/count seam, поэтому evidence помечено как **инспекция пути
  исходников**: [`raw/llm-path-inspection.txt`](raw/llm-path-inspection.txt) —
  в Share/import/prepare/commit/edit path нет обращений к `LlmCoordinator`; только
  управление ключом и Reader-конструктор.

## 4. Test-only тайминг-фиксы

`ImportEditorTest` читал `lastOpenedAt` сразу после смены экрана на `Reader`, хотя
писатель — асинхронный `ReaderController.load()`. Это существовавшая гонка теста, не
продукта: два теста ждали screen, а не durable-строку. Исправлено ожиданием
durable-сигнала и повторным чтением строки после ожидания. Продуктовый код не
затронут.

## 5. Прогоны на чистом `f22f6cc`

Полный лог: [`raw/final-run.txt`](raw/final-run.txt). `STATUS` и `PRODUCT_DIFF`
пустые.

| Прогон | Результат |
|---|---|
| `ShareTextTest` (JVM) | **8/8 PASS**, skipped=0 |
| `ImportDraftTest` (JVM) | **13/13 PASS**, skipped=0 |
| `ShareTextDeliveryTest` (Android) | **OK (12 tests)** |
| `ImportEditorTest` | **OK (8 tests)** |
| `ImportLifecycleTest` | **OK (5 tests)** |
| `ImportDraftPersistenceUiTest` | **OK (15 tests)** |
| `ImportPreviewLifecycleTest` | **OK (3 tests)** |

Итого: **21 JVM + 43 Android**, без failures и skipped.

## 6. Привязка

```
HEAD=f22f6cca7c318eb684ef00664dc7d9b79b8acd66
TREE=dfee8cb89b80ab3913992902a8ff9be88eae2dbd
BUILD_APK_SHA=30308eb4d4a40a8b573598ad77710955d252dce2cc894946018a937cb6d6e104
BUILD_TEST_APK_SHA=944906ba151369afe58b8d3885bc25a1c558cc184cc31f455c0b4c3cd40be561
INSTALLED_APK_SHA=30308eb4d4a40a8b573598ad77710955d252dce2cc894946018a937cb6d6e104
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5566` (handoff-alpha), adb server `127.0.0.1:15372`, API 36,
1080×2340, 420 dpi, `font_scale 1.0`. `emulator-5554` (#136) не использовался.

## 7. Diff

| Файл | Изменение |
|---|---|
| `AppViewModel.kt` | staged `adoptShare` через `prepareHeavy`, полный `shareAdmissionOpen`, non-blocking notice state, resume после discard, cold-only auto-adopt |
| `App.kt` | модальный Share-диалог заменён немодальной панелью `share-notice` с явным Cancel |
| `MainActivity.kt` | action/MIME до decode, безопасный malformed extra, исправленный комментарий |
| `ShareTextDeliveryTest.kt` | R01 invalid/NUL, R02 recovery/discard/retry, R03 реальный UI-маршрут и строгий recreation |
| `ImportEditorTest.kt` | test-only ожидание durable `lastOpenedAt` |

Продуктовый diff (без тестов): 3 файла, +283/−69.

## 8. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- Внешнее shell-delivery evidence (отчёт предыдущего среза) не перегенерировалось:
  манифест и путь Activity не изменены; точечный in-app `ShareTextDeliveryTest` 12/12
  покрывает изменённые места доставки.
- `lookup_events` не является счётчиком сети; отсутствие LLM подтверждено инспекцией
  пути исходников, а не исполняемым счётчиком.
- Pending in-memory Share не durable через process death (по TASK).
- Манифест / `singleTask` hunk остаётся точкой проверки при интеграции #136.
- Схема, LC, Reader, маркировка, затухание/статусы и словарь не менялись. Merge,
  релиз и owner-device проверка не выполнялись.

#134 остаётся **OPEN**, WIP=1. Checkpoint — `4580d3b`. #136 продолжается независимо.
