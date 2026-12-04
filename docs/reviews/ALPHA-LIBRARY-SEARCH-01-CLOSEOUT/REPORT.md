# REPORT — ALPHA-LIBRARY-SEARCH-01-CLOSEOUT

- Issue: [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17)
- TASK: [comment 7415395390](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7415395390)
- Ревью TL: [comment 7415241257](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7415241257)
- Base: `07e11b1ec9f06f64ac5000b46c6c6f92ad78805f`
- Статус: **READY_FOR_REVIEW — остановлено для ревью TL**

Ровно три локальных исправления. Архитектура, дизайн, Core, БД, LC и
startup-механизм не менялись.

## R01 — поиск фильтрует авторитетную проекцию

### Дефект

`AppViewModel.librarySearch` вызывал `LibrarySearch.filter(library, …)`, то есть
фильтровал **сырой порядок репозитория**. Репозиторий сортирует по
`COALESCE(last_opened_at, created_at)`, а авторитетный порядок —
`continueReading + readingNow + wantToRead + finished`, поэтому недавно открытый,
но раньше созданный документ оказывался не на своём месте.

### Исправление

Добавлен `LibrarySearch.searchLibrary(library, query)` — единственная production
точка входа, которая фильтрует `LibraryProjection.from(library).all`. И `AppViewModel`,
и тест используют именно её, поэтому тест проверяет настоящий вызывающий путь, а
не отдельную копию логики. Новый sort не вводился.

### Тест

Прежние тесты порядка работали на уже упорядоченной по секциям фикстуре. Добавлены
два теста на перемешанный «репозиторный» порядок:

- фикстура: started-документ, созданный первым, но открытый недавно (9000);
  finished (8000); started (3000); unread. Сырой порядок — `continue, done, reading, want`;
- тест утверждает **точную ожидаемую последовательность ID** production-пути:
  `continue, reading, want, done`, и отдельно проверяет, что сырой порядок от неё
  отличается;
- второй тест: частичный матч `casa` даёт `a, c, b` — finished последним, хотя он
  новее unread.

Проверено откатом: при возврате фильтрации сырого списка оба теста падают с
`expected:<[a, c, b]> but was:<[a, b, c]>` и `expected:<[continue, reading, want, done]>`.

## R02 — пустой запрос показывает домашние секции

### Дефект

Экран заменял home-секции на `LibrarySearchSection` уже при `librarySearchOpen`, а
при пустом запросе рисовал только hint. Тест `blankQueryShowsAHintNotAnEmptyResult`
закреплял противоположное требованию поведение.

### Исправление

Поле поиска рендерится при `librarySearchOpen` всегда. Ниже:

- пустой или пробельный запрос (`!isSearching`) → те же `LibraryHomeSections`, что
  и обычно: Continue card, действия, все четыре секции;
- непустой запрос → только плоский список результатов.

`closeLibrarySearch()` по-прежнему очищает запрос. Редизайна нет.

### Тест

`aBlankQueryShowsTheHomeSectionsWithTheFieldStillOpen` заменяет прежний:

- открыть поиск с пустым полем → поле видно, видны «Add something to read»,
  Paste/Load TXT и все четыре предзаполненных документа;
- hint и empty-сообщение отсутствуют;
- ввод `sol` → остаётся только совпавший документ, home-секции уходят;
- стирание в пустую строку и ввод одних пробелов → секции возвращаются, поле
  остаётся открытым.

Проверено откатом: при возврате старого условия тест падает.

## R03 — ошибка не стирает последние результаты

### Дефект

При `error != null` экран показывал сообщение об ошибке **вместо** списка
результатов. Тест `aReadFailureIsDistinctFromNoResults` ошибку вообще не
инициировал.

### Исправление

`LibrarySearchResults` показывает баннер ошибки с «Try again» **отдельно** от
результатов и больше не заменяет их. Пустой список при наличии ошибки не
показывается как «нет совпадений»: сообщение о пустом результате выводится только
при отсутствии ошибки. Это соответствует контракту `LibraryLoader`, который
сохраняет последний успешный список.

### Тест

`aRefreshFailureKeepsTheLastResultsAndShowsItsOwnError` вызывает **настоящий** сбой:

- в существующий тестовый seam `StartupResumeTestSeams` добавлен
  `beforeEveryLibraryRead` (в production `null`), который бросает `IOException`;
- после успешного поиска `sol` включается сбой и вызывается `refreshLibrary()`;
- проверяется `libraryError != null`, наличие баннера `library-search-error`,
  сохранение того же списка ID результатов, отсутствие `library-search-empty` и
  сохранение запроса;
- после снятия сбоя и повторной загрузки ошибка исчезает, результаты на месте.

Проверено откатом: если ошибка снова заменяет список, тест падает.

## Проверки

| Прогон | Результат |
|---|---|
| JVM `LibrarySearchTest` | **15/15 PASS** |
| UI `LibrarySearchUiTest` + `LibrarySearchStartupTest` | **6/6 PASS** |
| Затронутые существующие suites (`LibrarySectionsTest`, `ReaderResumeTest`) | **5/5 PASS** |

Сырые логи: `search-ui-tests-raw.txt`, `affected-suites-raw.txt`.

Полный regression по TASK не запускался. APK, архивы и скриншоты не публикуются.

| Временный откат | Результат |
|---|---|
| фильтровать сырой `library` | JVM: 2 failed с точными несовпадениями последовательности |
| показывать поиск при пустом запросе | UI: FAIL (home-секции отсутствуют) |
| при ошибке заменять результаты | UI: FAIL («must survive a refresh failure») |

## Diff

| Файл | Изменение |
|---|---|
| `app/src/main/.../LibrarySearch.kt` | `searchLibrary` — production-путь через `LibraryProjection.all` |
| `app/src/main/.../AppViewModel.kt` | использует `searchLibrary` |
| `app/src/main/.../LibraryScreen.kt` | поле постоянно, home при пустом запросе, ошибка отдельно от результатов |
| `app/src/main/.../StartupResumeTestSeams.kt` | `beforeEveryLibraryRead` (production `null`) |
| `app/src/test/.../LibrarySearchTest.kt` | 2 теста на реальный порядок production-пути |
| `app/src/androidTest/.../LibrarySearchUiTest.kt` | R02 и R03 заменены на целевые сценарии с фактической ошибкой |

Не изменялись: `core/`, схема, `schemas/*.sql`, `LibraryProjection.kt`,
`ReaderController`, `ReaderScreen`, LC, зависимости.

## Ограничение

Второй seam (`beforeEveryLibraryRead`) добавлен в существующий тестовый объект,
чтобы ошибку чтения можно было вызвать детерминированно. В production он `null`,
и путь чтения не изменён; накладных расходов, кроме одной проверки на `null`,
нет. Если TL предпочитает не расширять seam, это отдельное решение.

## Вывод

Все три пункта закрыты минимально и в заданных границах, каждый подтверждён
откатом исправления. Готово к ревью TL. #17 остаётся открытой.
