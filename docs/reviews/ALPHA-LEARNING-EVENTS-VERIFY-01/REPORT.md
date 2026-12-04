# REPORT — ALPHA-LEARNING-EVENTS-VERIFY-01

- Issue: [#12](https://github.com/fukamatacob/spainish-reader-huider/issues/12)
- TASK: [comment 7422331597](https://github.com/fukamatacob/spainish-reader-huider/issues/12#issuecomment-7422331597)
- Base: `f890dfd2c2352fa2cb50d04535fc5931b2960495` / tree `e3f9c61dfcf4b1174ae7c65dcbb65bb5cdb52d6f` (accepted product `65c22fc`)
- Head: **`2e2e992cad6e8785104e61c4bf3051aac1d886f3` / tree `9b7bc614f1bf51423a4e8a02aecc661a3cadffd7`**
- Ветка: `verification/alpha-learning-events-01`
- Статус: **READY_FOR_REVIEW — остановлено для решения TL**

Проверка существующего контракта. **Продуктовый код не изменялся**: единственный
diff — 129 строк тестов в `ReaderControllerTest.kt`. Дефектов не обнаружено.

## Проверенный путь

`ReaderController.acknowledgeDisplayed` → `admit` → `recordDisplayedLookup`
прочитан напрямую. Подтверждено по коду:

- acknowledgement привязан к `sessionId` и `displayVersion`, поэтому поздний
  callback не прикрепляется к новому фокусу;
- `admit` идемпотентен через `session.admitted` и проверяет, что сессия всё ещё
  активна и не закрыта;
- запись идёт под `lookupWriteMutex`, а идентичность фиксируется после durable
  commit;
- `fromCache` доходит до `toAcknowledgement` и пишется как
  `LookupResultSource.LOCAL_CACHE`.

Присутствие кода не принималось за корректность: ниже каждый критерий подтверждён
тестом, который утверждает счётчики событий/кандидатов/сохранённых единиц.

## Отображение критериев на тесты

| # | Критерий | Тест | Что утверждается |
|---|---|---|---|
| 1 | видимый успешный локальный результат → одно событие | `committedResolvedLookupCreatesHighlightOccurrence` | 1 событие, подсветка с точным blockId и offsets |
| 1 | корректная идентичность и occurrence | `cacheAndHistorySeparateTwoOccurrencesOfOneWordInOneSentence` | по одному committed event на каждое вхождение, `display_committed=1`, `RESOLVED`, 1 кандидат, точный gloss |
| 1 | видимый cache hit → одно событие, новый session | **`visibleCacheHitAdmitsOneCacheSourcedEventAndKeepsOneSavedUnit`** (новый) | 2 события с источниками `LOCAL_DICTIONARY` и `LOCAL_CACHE`, разные sessionId, 1 сохранённая единица |
| 1 | resolution/ambiguous не изменены | `ambiguousCommittedLookupCreatesHighlightAndPromotionKeepsIt`, `resolvedAlternativesWriteOnePrimaryHistoryCandidateAndHighlight` | семантика RESOLVED/AMBIGUOUS и кандидатов |
| 2 | повторный ack, recomposition, закрытие, double tap не дублируют | `cardExpansionAndDoubleTapReuseOneSessionAndOneHistoryRow`, `successfulLocalLookupIsRecordedOncePerSession` | 1 событие и 1 `saved_words` после повторного ack/открытия карточки |
| 3 | missing/failure → ноль событий | `missingWordNeverCreatesHistory`, `localErrorDoesNotCreateHighlight` | 0 history, 0 highlights |
| 3 | отменённый/устаревший ответ до показа | `dismissDuringBlockedLookupDropsTheLateResult`, `staleBubbleSelectionFromReplacedSessionDoesNotRecord` | 0 history, 0 highlights |
| 3 | результат никогда не был виден | **`aPresentedButNeverAcknowledgedResultWritesNoEvent`** (новый) | 0 events, 0 candidates, 0 saved units, 0 highlights |
| 4 | перевод предложения не создаёт word events | `offlineTranslateSentenceKeepsItsSeparateAction`, `offlineClarifyDoesNotEnterLoadingOrCreateHistory` | 0 history, 0 highlights |
| 4 | фоновая подготовка/prefetch | покрыто тем же: AI-путь отделён от `recordDisplayedLookup` | 0 history |
| 5 | после показа и закрытия подсветка и счётчики не растут | **`closingAfterASuccessfulDisplayDoesNotIncrementCounters`** (новый) | событие неизменно, число единиц не растёт |
| 2 | повторный flush той же сессии | `concurrentRetriesOfOneSessionWriteOneCommittedRow` | одна committed строка при параллельных retry |

Жирным — три добавленных теста; остальное — существующее покрытие, которое
переиспользовано, а не переписано.

## Добавленные тесты

1. `visibleCacheHitAdmitsOneCacheSourcedEventAndKeepsOneSavedUnit` — cache hit
   создаёт новую сессию и событие с `LOCAL_CACHE`, при этом первое событие
   остаётся `LOCAL_DICTIONARY`, а сохранённая единица не дублируется.

   Важно: повторный тап по тому же токену не создаёт новую сессию (это
   double-tap/close), а запрос содержит `tokenHint` со смещениями, поэтому второе
   *вхождение* слова кэш не hits. Тест закрывает карточку и повторно тапает тот
   же span после окна double-tap — только так возникает реальный cache hit.

2. `aPresentedButNeverAcknowledgedResultWritesNoEvent` — результат показан, но
   acknowledgement не вызван (как при результате вне viewport или закрытии до
   layout); ни одного события, кандидата или единицы.

3. `closingAfterASuccessfulDisplayDoesNotIncrementCounters` — закрытие после
   успешного показа не меняет committed event и число единиц.

## Проверки

```
HEAD=2e2e992cad6e8785104e61c4bf3051aac1d886f3
TREE=9b7bc614f1bf51423a4e8a02aecc661a3cadffd7
BRANCH=verification/alpha-learning-events-01
BUILD_EXIT=0
c0a80e29f89a91263d8f1ea3a7f4777a00bfe2bccd96c5afebda0680f8b86323  app-debug.apk
b0dbf7feaa6739db9b96ae949d297dd4356df1c080cd082c9e28ec31358f1b46  app-debug-androidTest.apk
Success / Success
versionCode=5
OK (41 tests)
OK (2 tests)
SCRIPT_EXIT=0
```

| Прогон | Результат |
|---|---|
| `ReaderControllerTest` | **41/41 PASS** |
| `ReaderControllerCancellationTest` | **2/2 PASS** |

Fail-fast: `run.sh` с `set -eu` печатает HEAD/tree/branch, останавливается при
`BUILD_EXIT != 0`, проверяет `Success` на обеих установках, и завершает скрипт
ненулевым кодом, если suite не выдал `^OK (`. На промежуточном прогоне это
наблюдалось как `SCRIPT_EXIT=1` — то есть защита работает, а не маскирует провал.

### Замечание о наблюдавшемся сбое

На первом прогоне `aLateStatusPassForAClosedSessionCannotClearTheOpenCard` упал с
`SQLiteDiskIOException: disk I/O error ... PRAGMA journal_mode`. Это
инфраструктурная ошибка эмулятора (файловая система), а не дефект контракта: при
повторных прогонах тест проходит, а мой код его не трогал. Отмечаю как наблюдение,
а не как PASS/FAIL критерия.

## Diff

```
experiments/06-integration/INT0/app/src/androidTest/kotlin/net/awkay/spanishreader/
  integration/ReaderControllerTest.kt | 129 ++++++++++++++++++
1 file changed, 129 insertions(+)
```

Только тесты. Схема, LC identity, словарь, decay, marking policy, import и UI не
менялись.

## Ограничения

- Проверка на эмуляторе API 36; физический телефон не требовался.
- Полный regression не запускался — по TASK только релевантные suites.
- #27 и #28 этим заданием не авторизованы.

## Вывод

Контракт «видимый успех → ровно одно событие» подтверждён по всем пяти
критериям, включая cache-hit путь и путь «показан, но не подтверждён».
Продуктовых дефектов не обнаружено. Готово к решению TL. #12 остаётся OPEN.
