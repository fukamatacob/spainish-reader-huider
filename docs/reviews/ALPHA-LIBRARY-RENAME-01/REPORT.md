# REPORT — ALPHA-LIBRARY-RENAME-01

- Issue: [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17)
- TASK: [comment 7415880390](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7415880390)
- Base: `93b777c0cb71cab3b2cfcaf78bd10b3724d7732a` / tree `3034da96466a9649d73e990878b8840ae0cac340`
- Статус: **READY_FOR_REVIEW — остановлено для независимого ревью**

Scoped-срез под обязательством document-management в #17. Схема, идентичность,
дедупликация, LC, парсер, прогресс и учебная политика не менялись. Политика
архива/удаления этим заданием не утверждается.

## 1. Repository contract

`UserRepository.renameDocument(documentId, newTitle)` с явным результатом:

| Результат | Когда |
|---|---|
| `Renamed` | заголовок реально изменился и строка обновлена |
| `Unchanged` | сохранённый заголовок уже равен запрошенному; записи нет |
| `NotFound` | нет активной строки с таким id |
| `Invalid(message)` | пусто, NUL или перевод строки/управляющий символ |

Свойства контракта:

- обновляются только `title` и `updated_at`; `last_opened_at`, `created_at`,
  source metadata, `content_hash`, model version, blocks revision и все строки
  прогресса/истории/лексики/встреч не затрагиваются;
- `UPDATE` — один условный запрос `id = ? AND deleted_at IS NULL AND title = ?`,
  поэтому отсутствующий или soft-deleted документ не может быть создан;
- равенство проверяется **до** записи, поэтому no-op не двигает `updated_at`;
- при проигранной гонке (между чтением и записью) результат перечитывается и
  описывает фактическое состояние, а не выдаёт ложный успех;
- обрезаются только внешние пробелы; внутренние пробелы, акценты и длина
  сохраняются как введены; длинный валидный заголовок редактируется;
- валидация зеркалится в UI (`renameTitleProblem`), но repository остаётся
  авторитетом.

Заголовок в истории и Vocabulary читается существующими `JOIN documents`, поэтому
после rename новые имена появляются без копирования строк.

## 2. UI

- Компактное overflow-действие 48 dp на каждом документе: Continue card, все
  home-строки и результаты поиска. Меню содержит только **Rename**; Archive/Delete
  отсутствуют.
- Тап по строке по-прежнему открывает Reader; overflow открывает только меню и
  никогда не навигирует.
- Диалог с single-line полем, заполненным текущим заголовком, Save/Cancel; при
  пустом/невалидном значении Save disabled и показана actionable ошибка с
  сохранённым черновиком.
- Цель привязана к `documentId`, а не к позиции или заголовку.
- `AppViewModel` владеет целью, черновиком и единственным in-flight сохранением;
  запись идёт на IO; повторный submit и закрытие во время допущенного сохранения
  блокируются; успех закрывает диалог и обновляет список через существующий
  `LibraryLoader` refresh.
- Rename — явное действие, поэтому оно потребляет startup-решение до диалога.
- Запрос поиска не меняется; членство в результатах обновляется после
  авторитетной перезагрузки, и переименованный документ может исчезнуть из
  выдачи, если перестал совпадать.
- Сортировка, membership секций и startup не тронуты. Использованы существующие
  Terra Bento компоненты; нового экрана и редизайна нет.

## 3. Проверки

### 3.1 Repository — 11/11 PASS

`DocumentRenameTest` (реальная БД, синтетические документы с progress, committed
lookup и закреплением): правильный id; неизменность source/block/identity/
progress/learning/history; видимость через history и vocabulary joins; дедуп
возвращает исходный id; одинаковые заголовки независимо адресуемы; invalid/
missing/deleted и идентичный заголовок без мутаций; семантика `updated_at`;
trim; длинный заголовок; сохранность после reopen.

### 3.2 UI-side validation — 5/5 PASS

`RenameTitleTest`: валидные значения, blank, NUL, переводы строк/control,
внутренние пробелы.

### 3.3 Фактический UI — 4/4 PASS

`LibraryRenameUiTest` на предзаполненной библиотеке:

| Тест | Что доказывает |
|---|---|
| `continueCardOverflowTargetsTheContinueDocument` | overflow Continue card открывает диалог, привязанный к этому id |
| `renameChangesTheTitleOnlyKeepsIdentityAndSearchMembership` | Cancel и invalid не меняют данные; реальный save меняет отображаемый заголовок, сохраняет тот же id и progress, не пишет lookup |
| `renamingFromSearchUpdatesMembershipAndKeepsTheQuery` | запрос не меняется, членство обновляется, документ остаётся с тем же id |
| `tappingTheRowOpensTheReaderButTheOverflowDoesNot` | overflow не открывает Reader, тап по строке открывает |

Сырые логи: `rename-repo-tests-raw.txt`, `rename-ui-tests-raw.txt`.

### 3.4 Проверка, что тесты не фиктивны

| Временный откат | Результат |
|---|---|
| изменять `last_opened_at` при rename | repo FAIL: «last_opened_at must not change» |
| убрать no-op short-circuit | repo FAIL: expected `Unchanged`, was `Renamed` |
| убрать refresh после успешного rename | UI FAIL |

**Важное замечание о методике:** первые teeth-прогоны давали ложный «OK», потому
что я восстанавливал исходник до установки APK, и на устройстве оставался старый
бинарник. Проверка переделана: патч → сборка → установка → прогон → восстановление,
с подтверждением, что сборка прошла без ошибок. Только после этого откат
refresh действительно дал FAIL. Ложных утверждений в этом отчёте нет.

## 4. Diff

| Файл | Изменение |
|---|---|
| `core/src/main/.../UserRepository.kt` | `renameDocument` + `RenameResult` + валидация |
| `app/src/main/.../RenameTitle.kt` | UI-side валидация, зеркало контракта |
| `app/src/main/.../AppViewModel.kt` | цель/черновик/сохранение rename, потребление startup |
| `app/src/main/.../LibraryScreen.kt` | overflow на Continue/home/search, проброс `onRename` |
| `app/src/main/.../App.kt` | диалог Rename |
| `app/src/test/.../RenameTitleTest.kt` | 5 JVM-тестов |
| `core/src/androidTest/.../DocumentRenameTest.kt` | 11 repo-тестов |
| `app/src/androidTest/.../LibraryRenameUiTest.kt` | 4 UI-теста |

Не изменялись: схема, `schemas/*.sql`, `TxtImporter`, `ReaderController`,
`LibraryProjection`, LC, зависимости.

## 5. Ограничение

Тест использует предзаполненную библиотеку из двух документов. Continue card
рендерится вместо обычной строки и имеет отдельный тег overflow, поэтому helper
разрешает фактический тег по проекции. Это деталь теста, не продукта.

## 6. Вывод

Контракт rename реализован как узкая metadata-операция; UI даёт одно доступное
overflow-действие на документ и не меняет навигацию, поиск, сортировку или
startup. Готово к независимому ревью. #17 остаётся открытой.
