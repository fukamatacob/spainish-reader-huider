# REPORT — ALPHA-READER-RESUME-01

- Issue: [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17), связано #4/#2
- TASK: [comment 7413107261](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7413107261)
- Base: `3f827f903b442d8a6b848deb2841e67e2b2348ef` / tree `6d3985993c00f49c24ef0e827633d65e86ba9299`
- Статус: **READY_FOR_REVIEW — остановлено для независимого ревью**

Один scoped-срез: SPEC §10.1 — при старте открыть последний незавершённый
текст на сохранённой позиции. Схема, представление anchor, семантика прогресса,
политика last-opened, LC и дизайн не менялись.

## 1. Что сделано

Одноразовый startup-выбор на каждый новый `AppViewModel`, поверх уже
существующих механизмов: `LibraryLoader` (первый авторитетный снимок),
`LibraryProjection.continueReading` (последний открытый незавершённый) и
`ReaderController.load` (точное восстановление UTF16-anchor). Второго чтения БД
нет: решение использует снимок, который загрузчик уже произвёл.

`maybeResumeLastUnfinishedText(state)` вызывается из listener `LibraryLoader`
только когда чтение завершилось (`!state.reading`), и:

1. сразу выходит, если решение уже принято;
2. сразу выходит, если экран уже не `Library` — пользователь начал другое
   действие, и этот выбор постоянен;
3. при ошибке чтения остаётся в Library (существующая подача ошибки) и
   **расходует** решение, чтобы повторный refresh не запускал авто-восстановление;
4. берёт `continueReading` из projection — если кандидата нет, остаётся Library;
5. **расходует решение до** вызова `openDocument`, поэтому сбой открытия не
   создаёт цикл повторных попыток и нет fallback на более старый текст.

Явная навигация расходует решение через `consumeStartupResume()`:
`openDocument`, `showPasteEditor`, `importTxt`, `showHistory`, `showSettings`,
`showVocabulary`. Поэтому медленный первый снимок не может переопределить выбор
пользователя.

## 2. Проверки

Все проверки — на реальном `AppViewModel` и реальной БД с синтетическими
данными. Задержка удерживается `CompletableDeferred`, без `sleep`.

### Целевые сценарии — 7/7 PASS

`ReaderResumeTest` (Activity, БД предзаполнена **до** запуска Activity, поэтому
первый снимок — синтетический):

| Тест | Что доказывает |
|---|---|
| `startupOpensTheLatestUnfinishedTextAtItsSavedOffset` | открывается нужный ID, а не более свежий завершённый/непрочитанный; `pendingAnchor.offsetInBlockUtf16 == 7` (ненулевой); сохранённый anchor не перезаписан; 0 lookup_events и 0 learning_encounters |
| `explicitReturnToLibraryThenRefreshDoesNotResumeAgain` | явный возврат и два refresh остаются в Library |
| `rotationKeepsTheCurrentScreenAndDoesNotResumeAgain` | текущий экран сохраняется, повторного открытия нет |

`ReaderResumeDecisionTest` (свежий ViewModel, изолированная БД — TASK это
допускает для startup-логики):

| Тест | Что доказывает |
|---|---|
| `startupStaysInLibraryWhenNothingIsUnfinished` | пустая библиотека остаётся Library, Reader не создан |
| `finishedAndUnreadDocumentsAreNeverResumed` | завершённые и непрочитанные не выбираются |
| `aDelayedInitialSnapshotCannotOverrideAnExplicitUserChoice` | удерживается настоящий первый разбор; пользователь уходит в History; поздний снимок не меняет экран и не открывает Reader |
| `anOrdinaryRefreshNeverResumes` | три обычных refresh после явного действия не открывают документ |

### Затронутые существующие suites — 21/21 PASS

`LibrarySectionsTest`, `IntegrationFlowTest`, `VocabularyNavigationTest`.

### Проверка, что тесты не фиктивны

| Временный откат | Результат |
|---|---|
| убрать `openDocument(item.document.id)` | `startupOpensTheLatest…` FAIL |
| выбирать `state.items.firstOrNull()` вместо `continueReading` | FAIL (открылся не тот документ) |
| убрать и проверку экрана, и `consumeStartupResume()` | `aDelayedInitialSnapshot…` FAIL: «a late snapshot must not replace the user's screen» |

Исправления восстановлены; финальные прогоны — на итоговом коде.

## 3. Что пришлось адаптировать и почему

Два существующих теста предполагали, что при старте всегда Library. Это не
ослабление проверок, а следствие нового поведения:

- `LibrarySectionsTest`: Activity компонуется до `@Before`, поэтому авто-старт
  мог законно открыть документ, оставшийся от предыдущего теста этого класса.
  В `setUp` добавлен возврат в Library и ожидание пустого снимка; сами тесты не
  изменены.
- `IntegrationFlowTest`: у класса не было своей БД, и последовательные прогоны
  оставляли кандидата на авто-старт. Класс переведён на изолированную БД, что
  также корректно для тестов, пишущих реальные lookup'ы.

Авто-старт здесь не «обходится»: он покрыт `ReaderResumeTest`.

## 4. Diff

| Файл | Изменение |
|---|---|
| `app/src/main/.../AppViewModel.kt` | one-shot startup-решение, consumption из явной навигации |
| `app/src/main/.../IntegrationApplication.kt` | тестовый seam на Application (см. ниже) |
| `app/src/main/.../StartupResumeTestSeams.kt` | новый, один хук, `null` в production |
| `app/src/androidTest/.../ReaderResumeTest.kt` | новый: 3 целевых теста |
| `app/src/androidTest/.../ReaderResumeDecisionTest.kt` | новый: 4 целевых теста |
| `app/src/androidTest/.../LibrarySectionsTest.kt` | адаптация fixture под новое поведение |
| `app/src/androidTest/.../IntegrationFlowTest.kt` | изолированная БД + возврат в Library |

Не изменялись: `ReaderController.kt`, `ReaderScreen.kt`, `TxtImporter`,
схема, `schemas/*.sql`, лимиты, политика last-opened, LC.

## 5. Ограничения

- Seam живёт на `IntegrationApplication`, а не на `AppViewModel`: `by viewModels()`
  требует конструктор ровно с `Application`, а тест должен установить хук **до**
  первого чтения. В production хук `null`, путь не изменён. TL уже принял
  внутренний seam в предыдущем closeout; здесь он по той же схеме, но размещён
  на Application по технической необходимости. Если TL предпочитает иное
  размещение — это отдельное решение.
- Восстановление выполняется один раз за жизнь `AppViewModel`. Переживание
  смерти процесса для других экранов не добавлялось — только одобренное
  поведение startup Reader/Library.
- Проверено на эмуляторе API 36. Физический телефон и новый force-stop harness
  по TASK не требовались (#66 уже принят).

## 6. Вывод

Startup-восстановление реализовано в границах TASK на существующих механизмах,
без новых чтений БД, без записи anchor/lookup/encounter и без нового
навигационного слоя. Готово к независимому ревью. #17 остаётся открытой для
остальных обязательств.
