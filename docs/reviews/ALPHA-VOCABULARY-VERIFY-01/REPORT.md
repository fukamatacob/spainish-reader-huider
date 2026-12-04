# REPORT — ALPHA-VOCABULARY-VERIFY-01

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL TASK — VERIFY-01](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7426853683)
- Base: `cde1c27e298df070cb9ee49e5bfe1a7204ee001c` / tree `49aab4c4093f10dabc2176542da160e5d66838b1`
- Accepted product: `c00fb5713ee770340675f5fdaa56c0fd6421554b`
- Ветка: `verification/alpha-vocabulary-01`
- Статус: **STOPPED FOR TL — найдены расхождения с SPEC §11.2; продуктовый код не менялся**

Проверка существующего кода. Продуктовый диф пуст: `git diff` по `src/main` не
содержит изменений. Добавлен только test-only пробник.

## 1. Что проверялось

Scope — существующие контракты Vocabulary по SPEC §11.1–11.2 и Issue #27.
Вне scope: пороги трудности и мультивыбор (#28), генератор как продукт,
INT1, полный аудит приложения.

Проверены: `VocabularyProjection`, `VocabularyLoader`, `VocabularyScreen`,
`VocabularyDetailScreen`, `AppViewModel` (навигация и статус), запросы
`UserRepository`, существующие тесты.

## 2. Критерий → проверка → результат

Сырые логи: [`raw/jvm-android-suites.txt`](raw/jvm-android-suites.txt),
[`raw/VocabularyRepositoryTest.txt`](raw/VocabularyRepositoryTest.txt),
[`raw/VocabularyNavigationTest.txt`](raw/VocabularyNavigationTest.txt).

| № | Критерий | Проверка | Результат |
|---|---|---|---|
| 1 | Только durable eligible сохранённые единицы; раздельные идентичности/смыслы; ambiguous и uncommitted исключены; корректные счётчики запросов и счётчики всей коллекции | `VocabularyRepositoryTest` (15), `VocabularyProjectionTest` (13) | **PASS** |
| 2 | ALL/PINNED/KNOWN, поиск по лемме/глоссе/форме с установленной нормализацией, три сортировки, предсказуемое пустое состояние | `VocabularyProjectionTest` (13), `VocabularyNavigationTest` (12) | **PASS с оговоркой** — tie-break не покрыт тестом (см. §4) |
| 3 | list → exact-unit detail → back сохраняет query/filter/sort/position; stale reads не публикуются; формы/контексты/источники принадлежат выбранному юниту; явный лимит контекстов с общим числом | `VocabularyNavigationTest`, `VocabularyLoaderTest` (8), `VocabularyRepositoryTest` | **PASS** |
| 4 | pin/known set/unset, счётчики и видимость согласованы с #123; просмотр/поиск/навигация не создают lookup events и не пишут статусы; LLM не обязателен | `VocabularyNavigationTest`, `VocabularyRepositoryTest` | **PASS** |
| 5 | Соответствие SPEC §11.1–11.2, включая context→Reader и возврат; highlight/перевод; generator отдельно; различить absent/unverified/covered | Ручной обзор кода + пробник | **FAIL по двум пунктам SPEC** (см. §3) |

## 3. Найденные расхождения с SPEC (не исправлялись)

### 3.1 Переход «контекст → Reader» отсутствует

SPEC §11.2:

> «По нажатию — открыть исходное место в Reader и дать возможность вернуться к
> словарю с сохранёнными фильтрами, поиском и позицией списка.»

Фактически:

- `VocabularyDetailScreen.kt:59-67` — сигнатура не принимает ни одного callback
  контекста, только `onPinned`, `onKnown`, `onBack`;
- `VocabularyDetailScreen.kt:51` — собственный комментарий файла: «no Reader jump
  or text generation is offered here»;
- `VocabularyDetailScreen.kt:314-327` — `VocabularyContextRow` не кликабелен,
  хотя модель контекста содержит `documentId` и `eventId`;
- `App.kt:110-118` — в экран не передаётся навигация в Reader.

Дополнительно: даже если бы переход был, возврат не сохранил бы состояние.
`Reader` вызывается с `onBack = viewModel::showLibrary` (`App.kt:135`), то есть
ведёт в Library, а не в Vocabulary, и не восстанавливает фильтр/поиск/позицию.

Классификация: **отсутствующая обязательная функциональность** (не дефект
реализации — функции нет). Требует решения TL: входит ли в текущий scope #27 или
выносится отдельно.

### 3.2 «Различные контексты» считаются как события

SPEC §11.2 требует показывать «число успешных обращений и **различных**
сохранённых контекстов». Фактически считаются все события:

- `UserRepository.kt:1060-1068` — `storedContextCount` использует `COUNT(*)` без
  `DISTINCT`;
- `UserRepository.kt:953` — это значение уходит в `totalContextCount`;
- `UserRepository.kt:933-940` — список контекстов тоже без дистинкции.

Пробник `VocabularyDuplicateContextProbeTest`
(`experiments/06-integration/INT0/app/src/androidTest/kotlin/net/awkay/spanishreader/integration/`)
записал одно и то же предложение трижды:

```
PROBE|lookup_events=3|encounterCount=3|storedContexts=3|visibleContexts=3|distinctSentences=1
```

То есть карточка показывает 3 контекста, которые являются одним и тем же
предложением. Это ровно то, о чём предупреждает SPEC рядом: «Не выводить из
числа контекстов число гарантированно прочитанных предложений».

Классификация: **расхождение с формулировкой SPEC**. Существующий тест
`contextsBeyondTheDisplayLimitAreReportedButTruncatedInOrder` закрепляет текущее
поведение: он записывает 205 событий для одного и того же предложения
(`record` берёт `located.sentence`, а документ состоит из одного предложения с
«ventana») и ожидает счётчик 205. То есть тест описывает реализацию, а не
требование SPEC.

### 3.3 Совпавшая словоформа не показывается

`VocabularyProjection.kt:25` вычисляет `VocabularyRow.matchForm`, но
`VocabularyScreen.kt:203` передаёт в строку только `row.entry`, а
`VocabularyListRow` (`:363`) поле формы не принимает и не рендерит. То есть поиск
по словоформе срабатывает, но пользователь не видит, какая форма совпала.

Классификация: **неполнота отображения**; SPEC §11.1 не требует явно показывать
совпавшую форму, поэтому это не противоречие, а незавершённая деталь.

### 3.4 Затухание отметки не отражается в Vocabulary

SPEC §11.1 требует для «Все / просмотренные» включать «затухшие отметки», а
§11.4 отличает затухание от освоения. Реализация хранит затухание
(`EncounterState.automaticIntensity`), но Vocabulary его не читает: в
`VocabularyScreen.kt` и `VocabularyDetailScreen.kt` нет обращений к
`encounterState` / `automaticIntensity`. Статусов только три
(`AUTO_TRACKED`, `PINNED`, `KNOWN`).

Классификация: **не реализовано**; при этом §11.4 относит пороги и веса к
открытым вопросам, поэтому это нельзя считать нарушением без решения TL.

## 4. Что покрыто, что нет

| Пункт | Состояние |
|---|---|
| Durable collection из `saved_words`, ambiguous/uncommitted исключены | покрыто тестами |
| Раздельные смыслы одной формы | покрыто (`twoDifferentMeaningsOfOneFormStaySeparate`) |
| Счётчики всей коллекции vs видимого окна | покрыто (`filterCountsDescribeTheWholeCollection…`) |
| Поиск лемма/глосса/форма, NFC + регистр, диакритика значима | покрыто |
| Три сортировки | покрыто, **tie-break не покрыт** |
| Пустое состояние и no-match (UI) | реализовано, **UI-тестом не покрыто** |
| Stale reads не публикуются (list и detail) | покрыто (`VocabularyLoaderTest`, 8) |
| Позиция списка, фильтр, поиск, сорт после возврата | покрыто |
| Контексты принадлежат выбранному юниту, лимит 200 + общее число | покрыто |
| pin/known set/unset, счётчики, карточка не закрывается | покрыто |
| Просмотр не создаёт events/статусы | покрыто |
| Без LLM | покрыто (`vocabularyReadsWithoutAnyLanguageBinding`) |
| context → Reader и возврат | **отсутствует** |
| «Различные» контексты | **расхождение** (пробник) |
| Затухание в списке | **не реализовано** |
| Generator entry | **отсутствует**; отдельная зависимость (см. §5) |

Tie-break проверен по коду: все три сортировки завершаются
`thenBy { lexicalUnitId }`, то есть порядок детерминирован, но тестом не
зафиксирован.

## 5. Границы утверждений

- **INT1 не проверялся.** PROJECT_STATE фиксирует `DEVICE TESTED — PARTIAL` без
  независимой приёмки продукта/APK. Эта задача не даёт и не подразумевает
  приёмку INT1.
- **Полное закрытие #27 не заявляется.** Два пункта SPEC отсутствуют или
  расходятся, генератор вынесен отдельно, #28 не открывался.
- **Политика удалённого источника** остаётся нерешённой по SPEC; в коде контексты
  джойнят `documents` с `ON DELETE RESTRICT`, поэтому удаление документа
  блокируется на уровне схемы. Проверять сценарий удалённого источника без
  решения TL нецелесообразно.
- **Геометрия карточки** на устройстве не проверялась отдельно: экран открывается
  в инструментальных тестах, но визуальная глубина раскрытия — вопрос устройства.

## 6. Прогоны

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, 0 skipped |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, 0 skipped |
| `VocabularyRepositoryTest` (Android) | **15/15 PASS** |
| `VocabularyNavigationTest` (Android) | **12/12 PASS** |
| `VocabularyDuplicateContextProbeTest` (новый, Android) | **1/1 PASS** — измерение, не требование |

Итого 48 существующих тестов зелёные; пробник добавлен для измерения.

## 7. Привязка evidence

```
HEAD=cde1c27e298df070cb9ee49e5bfe1a7204ee001c
TREE=49aab4c4093f10dabc2176542da160e5d66838b1
BUILD_APK_SHA=a1b1b2b63b951545231d0d609922fc5e46cb6d18169b3e06c0f16efa3fb54343
INSTALLED_APK_SHA=a1b1b2b63b951545231d0d609922fc5e46cb6d18169b3e06c0f16efa3fb54343
BINDING=installed-apk-equals-build
```

Устройство: `handoff-alpha`, `sdk_gphone64_arm64`, API 36, arm64-v8a,
1080×2340, density 420, `font_scale` 1.0.

## 8. Diff

| Файл | Изменение |
|---|---|
| `VocabularyDuplicateContextProbeTest.kt` | новый test-only пробник, измеряет «различные контексты» |
| `docs/reviews/ALPHA-VOCABULARY-VERIFY-01/` | отчёт, скрипты, сырые логи |

Продуктовый код **не менялся**. Лимиты, схема, парсер, LC, Reader и формат
хранения не тронуты.

## 9. Что нужно от TL

1. **Context → Reader (§3.1).** Это прямое требование §11.2, которого нет.
   Нужно решение: включить в #27 или вынести отдельной задачей. Также нужен
   контракт возврата: какой экран и какое состояние восстанавливать.
2. **«Различные контексты» (§3.2).** Решить, считать ли уникальные предложения
   или оставить счётчик событий. Это меняет и README-формулировку, и тест
   `contextsBeyondTheDisplayLimit…`, который сейчас закрепляет текущее поведение.
3. **Затухание и генератор (§3.4, §5).** Подтвердить, что оба остаются вне
   текущего scope #27.

#27 остаётся OPEN. Merge, релиз и смена checkpoint не выполнялись.
