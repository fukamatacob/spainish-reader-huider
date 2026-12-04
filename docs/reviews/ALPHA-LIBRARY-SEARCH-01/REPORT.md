# REPORT — ALPHA-LIBRARY-SEARCH-01

- Issue: [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17)
- TASK: [comment 7414766565](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7414766565)
- Base: `7625b5f3e6ab11838955b1e9a1317c32ef35ae4d` / tree `4dff5f8440476eb01c9f77cf323750585b9eedd5`
- Статус: **READY_FOR_REVIEW — остановлено для независимого ревью**

Scoped-срез по SPEC §10.1: компактный поиск по названию документа в Library.
Core, схема, парсер, LC, anchor и `LibraryProjection` не менялись. #17 остаётся
открытой для archive/actions.

## 1. Что сделано

### 1.1 Чистая проекция поиска

`LibrarySearch` (новый файл) — фильтр над уже полученными строками Library:

- подстрочный матч по названию, без учёта регистра;
- обе стороны приводятся к Unicode **NFC**, поэтому канонически эквивалентные
  строки совпадают, а диакритика остаётся значимой («cafe» ≠ «café»);
- только NFC и lowercase: без транслитерации, fuzzy, стемминга и full-text;
- внешние пробелы запроса обрезаются;
- порядок — входной, то есть `LibraryProjection.all`, поэтому результат никогда
  не переупорядочивается и не дублируется.

Пустой/пробельный запрос — **не поиск**: `isSearching = false`, возвращается
неизменённый список, экран рисует прежние home-секции.

### 1.2 Состояние в AppViewModel

- `librarySearchOpen`, `librarySearchQuery` и вычисляемый `librarySearch`.
- Результат считается из `library` в памяти: **ни одного запроса к БД на
  нажатие клавиши**, без LC и без чтения `source_text`.
- `openLibrarySearch()` потребляет startup-решение **до** ввода текста.
- `closeLibrarySearch()` сбрасывает запрос и возвращает home.
- Состояние живёт в ViewModel, поэтому переживает и roundtrip в Reader, и
  поворот; на диск не пишется.

### 1.3 UI

- Компактная иконка поиска в существующем заголовке (48 dp, `Search library`).
- В режиме поиска — поле в стиле Vocabulary search (глиф, плейсхолдер, 48 dp,
  `ImeAction.Search`) и кнопка **Close** (48 dp, `library-search-close`).
- Результаты — существующий `ReadingRow`, без нового визуального языка.
- Пустой результат — отдельное сообщение `No documents match "…"`, отличное и
  от подтверждённо пустой библиотеки, и от ошибки чтения.
- Home-секции вынесены в `LibraryHomeSections` **дословно** (порядок, теги,
  поведение сохранены), чтобы режимы не делили разметку.

## 2. Проверки

### 2.1 Чистая проекция — 13/13 PASS

`LibrarySearchTest` (JVM, без БД и эмулятора):

| Тест | Что доказывает |
|---|---|
| `blankQueryIsNotASearchAndLeavesTheLibraryUnchanged` | пустой запрос не поиск, список тот же |
| `searchSpansStartedUnreadAndFinishedDocuments` | поиск по всем трём секциям |
| `matchIsCaseInsensitive` | регистронезависимость |
| `outerWhitespaceIsTrimmedBeforeMatching` | обрезка пробелов |
| `accentsRemainSignificant` | «Cancion» не матчит «Canción» |
| `canonicallyEquivalentNfcAndNfdMatchEachOther` | NFC/NFD совпадают |
| `duplicateTitlesStayDistinctRowsInIncomingOrder` | дубликат названия — разные строки, порядок сохранён |
| `resultsPreserveTheAuthoritativeProjectionOrder` | подпоследовательность `all` |
| `noMatchesProducesAnEmptyResultThatIsStillASearch` | пусто ≠ не поиск |
| `searchingNeverMutatesOrReordersTheInput` | вход не меняется |
| `theOriginalProjectionIsUnchangedBySearching` | `LibraryProjection` идентичен до/после |
| `substringMatchesAnywhereInTheTitle` | матч в середине/конце |
| `filterIsTheSameOrderAsTheProjectionAllForEveryHit` | порядок = `all` |

### 2.2 Фактический UI — 5/5 PASS

`LibrarySearchUiTest` (реальный `AppViewModel` + Activity + предзаполненная БД):

| Тест | Что доказывает |
|---|---|
| `searchFindsAcrossSectionsOpensTheRightDocumentAndRestoresHome` | находит finished и unread, лишних строк нет, открывает верный ID, запрос и результаты переживают Reader, Close возвращает home |
| `searchingAndClearingChangesNoUserData` | до открытия результата не меняются progress, lookup, encounters, recency, число документов |
| `noResultsIsDistinctFromTheEmptyLibraryMessage` | отдельное сообщение, не `library-empty`/`library-loading` |
| `blankQueryShowsAHintNotAnEmptyResult` | подсказка, а не «нет результатов» |
| `aReadFailureIsDistinctFromNoResults` | нет ложной ошибки; приоритет error выше no-results |

### 2.3 Задержанный старт — 1/1 PASS

`LibrarySearchStartupTest`: первый снимок удерживается через существующий seam
**до** запуска Activity; пользователь нажимает реальную кнопку поиска, решение
потреблено до отпускания снимка; после отпускания Reader не открывается, экран
остаётся в поиске, результаты корректны, 0 lookup и 0 встреч.

### 2.4 Затронутые существующие suites — 6/6 PASS

`LibrarySectionsTest`, `ReaderResumeTest`, `ReaderResumeFilePickerTest` — рефактор
экрана и новое состояние поиска не изменили принятое поведение.

Сырые логи: `search-tests-raw.txt`, `affected-suites-raw.txt`.

### 2.5 Проверка, что тесты не фиктивны

| Временный откат | Результат |
|---|---|
| сделать `filter` акцентно-независимым | JVM: **1 failed** (ловит `accentsRemainSignificant`) |
| отключить фильтрацию (возвращать всё) | UI: FAIL (ловит лишние строки) |
| убрать `consumeStartupResume()` из `openLibrarySearch` | startup: FAIL «entering search must consume the startup decision» |

Исправления восстановлены; финальные прогоны — на итоговом коде.

## 3. Diff

| Файл | Изменение |
|---|---|
| `app/src/main/.../LibrarySearch.kt` | новый: чистая NFC/регистронезависимая проекция поиска |
| `app/src/main/.../AppViewModel.kt` | состояние поиска, потребление startup при входе |
| `app/src/main/.../LibraryScreen.kt` | иконка поиска, поле, список результатов, home вынесен дословно |
| `app/src/test/.../LibrarySearchTest.kt` | новый: 13 JVM-тестов |
| `app/src/androidTest/.../LibrarySearchUiTest.kt` | новый: 5 UI-тестов |
| `app/src/androidTest/.../LibrarySearchStartupTest.kt` | новый: задержанный старт |

Не изменялись: `core/`, схема, `schemas/*.sql`, `LibraryProjection.kt`,
`ReaderController.kt`, `ReaderScreen.kt`, `TxtImporter`, LC, зависимости.

## 4. Ограничение

Поиск — только по названию (как в TASK): тексты документов не индексируются и не
читаются, поэтому поиск по содержимому не входит в этот срез. Archive/rename/
delete и постоянные режимы сортировки остаются открытыми в #17.

## 5. Вывод

Поиск реализован как чистая презентационная проекция над уже авторитетным
списком Library, без обращений к БД на ввод, без LC и без записи пользовательских
данных. Каждый слой подтверждён откатом соответствующего исправления. Готово к
независимому ревью.
