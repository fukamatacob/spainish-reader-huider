# REPORT — ALPHA-LIBRARY-RENAME-01-CLOSEOUT

- Issue: [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17)
- TASK: [comment 7418031101](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7418031101)
- Ревью TL: [comment 7417875026](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7417875026)
- Base: `58a6e519e1ca06476d482bd71e21b91e5514b50d`
- Статус: **READY_FOR_REVIEW — остановлено для ревью TL**

Ровно три локальных пункта. Схема, идентичность, архитектура, UI, LC и учебные
алгоритмы не менялись.

## R01 — управляющие символы проверяются до trim

### Дефект

`validateTitle` и `renameTitleProblem` вызывали `trim()` **до** проверки, поэтому
внешние `\n`, `\r`, `\t` срезались и `"\nTítulo"` проходил. `U+2028` и `U+2029` не
являются `ISOControl` и тоже проходили. Валидация была продублирована в core и app.

### Исправление

Один общий helper в core — `DocumentTitleRules`:

- `problem(raw)` проверяет запрещённые символы на **исходном** значении;
- пустота определяется по `trim()`, поэтому пробелы-only дают «Title cannot be empty»;
- к `ISOControl` добавлены `U+2028` LINE SEPARATOR и `U+2029` PARAGRAPH SEPARATOR;
- `effectiveTitle(raw)` — это `trim()` и ничего больше.

`UserRepository.renameDocument` и `renameTitleProblem` теперь вызывают этот helper,
а не свои копии, поэтому контракт writer и UI не может разойтись. Валидация, ранее
продублированная в core и app, удалена.

### Тесты

Расширены целевые кейсы: внешние `\n`, `\t`, `\r` с обеих сторон, `U+2028`,
`U+2029`, NUL и `\u0007`; обычные внешние пробелы по-прежнему допустимы; добавлен
тест согласия UI и writer на одинаковом наборе значений.

Проверено откатом (патч → сборка → прогон → восстановление): при возврате
`trim()`-до-проверки `outerControlCharactersAreRejectedNotTrimmed` падает с
`expected:<...control characters> but was:<null>`.

## R02 — конкурентный rename не выдаёт ложный `NotFound`

### Дефект

`renameAfterLostRace` возвращал `NotFound`, если активная строка существует, но её
название отличается от запрошенного. Это нарушало контракт (`NotFound` — только
отсутствующая/удалённая строка) и давало пользователю ложное сообщение.

### Исправление

`renameAfterLostRace` удалён. Решение «-no-op или обновление-» и сам `UPDATE`
теперь находятся в **одной короткой транзакции**:

- `beginTransaction()` → чтение активной строки → `Unchanged` при равенстве или
  `UPDATE` только `title` и `updated_at` → `setTransactionSuccessful()` →
  `endTransaction()` в `finally`;
- `NotFound` возвращается только когда строка действительно не найдена;
- предикат активной строки сохранён, новых типов результата и retry нет.

### Тесты

`concurrentRenamesNeverReportMissing` — два реальных потока через
`CyclicBarrier`, по пять переименований каждый: ни один результат не `NotFound`
и не `Invalid`, строка остаётся одна, заголовок — один из записанных.
`sequentialRenamesAreCoherent` фиксирует no-op и повторное применение.

**Честное замечание:** SQLite сам сериализует писателей, поэтому этот тест не
воспроизводит гонку на реальном устройстве и проходит как с транзакцией, так и без
неё. Транзакция — правильная форма контракта, но данный тест является smoke-тестом
контракта, а не доказательством устранения гонки. Я не выдаю его за большее.

## R03 — сохранность реальной учебной встречи

### Дефект

Тест сравнивал **количество** `learning_encounters`, причём оба значения были
нулевыми; `recordEncounter()` в фикстуре не вызывался.

### Исправление

Фикстура теперь создаёт настоящую сохранённую встречу: текст из двух абзацев с
«manzana» в каждом, lookup в обоих абзацах сбрасывает цикл, а
`recordRealEncounter()` записывает встречу для оставшегося подходящего span.
`require(write is EncounterWrite.Inserted)` гарантирует, что встреча действительно
создана, а тест отдельно проверяет `count("learning_encounters") > 0`.

После переименования сравнивается **содержимое**, а не количество:

- сама строка encounter (`lexical_unit_id`, `sentence_key`,
  `evidence_lookup_event_id`, `epoch`, `recorded_at`);
- `epoch` встреченной единицы и отдельно `epoch` закреплённой;
- все строки `lookup_events` документа;
- учебный статус обеих единиц;
- `source_text`, `source_name`, `source_kind`;
- блоки (id, текст, хеш, смещения) и запись прогресса.

Проверено откатом: без `recordRealEncounter(id)` тест падает с «the fixture must
contain a real saved encounter».

## Проверки

| Прогон | Результат |
|---|---|
| Repository `DocumentRenameTest` | **14/14 PASS** |
| JVM `RenameTitleTest` | **8/8 PASS** |
| UI `LibraryRenameUiTest` (не изменялся) | **4/4 PASS** |

Сырые логи: `rename-repo-tests-raw.txt`, `rename-ui-tests-raw.txt`.

Полный regression по TASK не запускался. APK, архивы и скриншоты не публикуются.

| Временный откат | Результат |
|---|---|
| проверять control-символы после `trim` | JVM FAIL: `expected:<...control characters> but was:<null>` |
| убрать встречу из фикстуры | repo FAIL: «the fixture must contain a real saved encounter» |
| вернуть lost-race `NotFound` | тест контракта проходит (см. замечание в R02) |

## Diff

| Файл | Изменение |
|---|---|
| `core/src/main/.../DocumentTitleRules.kt` | новый: единый контракт заголовка |
| `core/src/main/.../UserRepository.kt` | helper вместо копии; транзакция вместо lost-race |
| `app/src/main/.../RenameTitle.kt` | делегирует в общий helper |
| `core/src/androidTest/.../DocumentRenameTest.kt` | реальная встреча, control-кейсы, конкурентный тест |
| `app/src/test/.../RenameTitleTest.kt` | граничные control-символы и согласие с writer |

Не изменялись: `App.kt`, `LibraryScreen.kt`, `AppViewModel.kt`, схема,
`schemas/*.sql`, `TxtImporter`, `ReaderController`, LC, зависимости.

## Ограничение

Конкурентный тест не воспроизводит реальную гонку (SQLite сериализует писателей),
поэтому он подтверждает контракт, но не является доказательством устранения гонки.
Транзакционная форма выбрана как корректная реализация; если TL нужен именно
детерминированный конкурентный сценарий, понадобится отдельный seam, который в
этом TASK не запрашивался.

## Вывод

Все три пункта закрыты минимально. R01 и R03 подтверждены откатом; R02 исправлен
транзакционно, с честно указанным ограничением теста. Готово к ревью TL. #17
остаётся open/in-progress, принятый checkpoint — `93b777c`.
