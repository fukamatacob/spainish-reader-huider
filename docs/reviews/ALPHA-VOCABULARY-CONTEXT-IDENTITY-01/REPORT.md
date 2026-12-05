# REPORT — ALPHA-VOCABULARY-CONTEXT-IDENTITY-01

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL REVIEW / GO](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7427185619)
- Base: `c78cf51b25018506cec586ec2017a00eba7aaede` / tree `21cf63161b29f24713868963b019c9679d44f77b`
- Ветка: `fix/alpha-vocabulary-context-identity-01`
- Принятый продуктовый checkpoint остаётся `c00fb57` до приёмки этого среза
- Статус: **READY_FOR_TL — R02 закрыт, R01 не реализовывался**

Восстановлен контракт SPEC §11.2: карточка показывает число **различных**
сохранённых контекстов, а не число событий.

## 1. Что было не так

`vocabularyDetail` отдавал по строке на каждое `lookup_event`, а
`storedContextCount` считал `COUNT(*)`. Три нажатия по одному слову в одном
предложении давали три контекста. Диагностический пробник фиксировал это как
`PROBE|lookup_events=3|storedContexts=3|distinctSentences=1`.

## 2. Реализация

Ключ идентичности — типизированный кортеж, ровно как требует TASK:

```
SentenceIdentity(documentId, blockId, blockTextHash, sentenceStartUtf16, sentenceEndUtf16)
```

- границы предложения вычисляет существующий `SentenceSegmenter.boundsAt` на
  валидированном тексте сохранённого блока и смещениях токена из события;
- обрезанный `context_sentence` и сам token span как ключ **не** используются;
- проверка адресуемости выполняется существующим гейтом
  `EncounterIdentity.matchesBlock`, без дублирующей эвристики;
- представитель группы — самый новый `occurred_at`, при равенстве младший
  `eventId` (порядок `ORDER BY occurred_at DESC, id ASC`), поэтому
  representative `eventId`/`surfaceForm`/фрагмент/название источника остаются
  валидными адресами;
- дедупликация выполняется **до** лимита 200; `totalContextCount`,
  `distinctContexts` и `vocabularyContextCount` считаются из одного прохода;
- блоки читаются один раз на `(documentId, blockId)` через существующий
  chunk-safe `readTextChunked` и переиспользуются — N+1 на событие нет;
- запись по-прежнему вне main thread: чтение идёт через существующий
  `VocabularyLoader` в `Dispatchers.IO`.

Ничего не удаляется физически и лексическая идентичность не меняется.
`encounterCount`, `forms`, `lastEncounterAt` и маркировка не тронуты.

### Недоступный источник

Если блок отсутствует, сохранённый hash блока не совпадает с hash события или
смещения выходят за границы текста, координаты не выдумываются и такие строки
**не** сливаются по тексту. Они считаются отдельно:

- `VocabularyDetail.unavailableContextCount` — число таких событий;
- они не входят в `totalContextCount`;
- карточка показывает честную строку, только когда счётчик больше нуля:

> «N saved contexts could not be located in the stored text and are not counted above.»

История и снимки сохраняются. Политика удаления источника не менялась.

## 3. UI

Изменения минимальны и только в существующих формулировках:

- подпись лимита: «Showing the latest 200 of N **distinct** saved contexts.»;
- новая строка о недоступных контекстах, появляется лишь при N > 0
  (`testTag("vocabulary-context-unavailable")`).

Ни новой навигации, ни счётчика обращений на контекст, ни переработанной
карточки. Заодно исправлен docstring `VocabularyDetailScreen`, который неверно
утверждал, что pin/known недоступны и что переход в Reader отсутствует «здесь» —
pin/known в этом файле есть; формулировка про Reader теперь говорит, что это
отдельный зависимый срез.

## 4. Критерий → тест → результат

| Требование TASK | Проверка | Результат |
|---|---|---|
| 3 события → 1 различный контекст, представитель самый новый, история цела | `VocabularyDuplicateContextProbeTest` (нормативная регрессия) | **PASS** |
| 205 действительно различных мест + 210 новых дублей, точный total и последние 200 уникальных ключей | `theDisplayCapKeepsTheLatestDistinctContextsAndTheTrueTotal` | **PASS** |
| Повтор слова в одном предложении | `repeatedWordInsideOneSentenceIsStillOneContext` | **PASS** |
| Одинаковый текст в разных позициях одного блока | `sameSentenceTextAtDistinctPositionsCountsSeparately` | **PASS** |
| Одинаковый текст в разных документах | `theSameSentenceInDifferentDocumentsCountsSeparately` | **PASS** |
| Детерминированный tie по event id | `distinctTiesAreBrokenByEventIdForAStableOrder` | **PASS** |
| Недоступный/устаревший источник не сливается и считается отдельно | `unverifiableContextsAreCountedSeparatelyAndNeverMergedByText` | **PASS** |
| Карточка показывает различное total | `theCardCountsRepeatedLookupsOfOneSentenceAsOneDistinctContext` (UI) | **PASS** |
| Типизированный ключ, `identity` заполнена | тот же набор (проверяется `distinctContexts.map { identity }`) | **PASS** |
| Существующие promotion/uncommitted исключения | `ambiguousEventDoesNotBecomeASavedUnitUntilPromotion`, `uncommittedEventDoesNotAffectTheDisplayedCollection` | **PASS** |
| Проверка hash/range | `unverifiableContextsAreCountedSeparately…` (подмена hash) | **PASS** |

## 5. Прогоны

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, 0 skipped |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, 0 skipped |
| `VocabularyRepositoryTest` (Android) | **20/20 PASS** |
| `VocabularyNavigationTest` (Android) | **13/13 PASS** |
| `VocabularyDuplicateContextProbeTest` (Android) | **1/1 PASS** |

Сырые логи: [`raw/final-run.txt`](raw/final-run.txt),
[`raw/VocabularyRepositoryTest.txt`](raw/VocabularyRepositoryTest.txt),
[`raw/VocabularyNavigationTest.txt`](raw/VocabularyNavigationTest.txt),
[`raw/VocabularyDuplicateContextProbeTest.txt`](raw/VocabularyDuplicateContextProbeTest.txt).

## 6. Падение нормативной регрессии на базовом поведении

Фикс и тесты лежат в одном коммите, поэтому «чистый base» не может выполнить
новые тесты. Вместо этого откачен **только** projection в отдельном временном
worktree на том же коммите, тесты оставлены новыми — это и есть проверяемый
вопрос: ловит ли регрессия старое поведение.

| Suite на откаченном projection | Результат |
|---|---|
| `VocabularyRepositoryTest` | **FAIL, 7 из 20** |
| `VocabularyNavigationTest` | **FAIL, 1 из 13** |
| `VocabularyDuplicateContextProbeTest` | **FAIL, 1 из 1** |

Ключевые падения:

```
three events, one distinct context expected:<1> but was:<3>
the true distinct total ignores duplicates and the cap expected:<205> but was:<415>
stale rows are not counted as distinct expected:<0> but was:<1>
both occurrences share one sentence expected:<1> but was:<2>
```

Сырые логи: [`raw/baseline/`](raw/baseline/), скрипт:
[`run-baseline.sh`](run-baseline.sh). Сборка baseline привязана:
`BASELINE_INSTALLED_APK_SHA=a4bd0850…`, `BINDING=installed-apk-equals-build`.

## 7. Привязка evidence

```
HEAD=6deee57f578ee948bbb829361a4ac91d4a425444
TREE=20d203eccf58f73569749c22243473afca822402
BUILD_APK_SHA=f2a9ac7e3017a0cfb721d4254584634a890096c6daae7061ce254e189dc20527
BUILD_TEST_APK_SHA=2c2865934d9f02c85a46ee3eaccdeed2c364bfeaefbaf39d62c9164052834f88
INSTALLED_APK_SHA=f2a9ac7e3017a0cfb721d4254584634a890096c6daae7061ce254e189dc20527
BINDING=installed-apk-equals-build
```

Хеш APK прочитан с устройства (`pm path` → `sha256sum`). Сборка не
бит-воспроизводима (различается только zip-порядок), поэтому версия
определяется `HEAD` + payload, а не одним хешем.

Устройство: `handoff-alpha`, `sdk_gphone64_arm64`, API 36, arm64-v8a,
1080×2340, density 420, `font_scale` 1.0.

## 8. Инвариант, который теперь выполняется

Для одного `lexical_unit_id`:

```
distinctContexts.size            == min(totalContextCount, 200)
distinctContexts[i].identity     != distinctContexts[j].identity   (i != j)
totalContextCount                == |{typed sentence keys of eligible events}|
vocabularyContextCount(id)       == totalContextCount
unavailableContextCount          == eligible events without a verifiable key
totalContextCount + unavailable  <= eligible event count
```

`eligible` — то же, что и раньше: `display_committed = 1`, `resolution =
'RESOLVED'`, точный `lexical_unit_id`. Формулы не менялись.

## 9. Diff

| Файл | Изменение |
|---|---|
| `VocabularyModels.kt` | `SentenceIdentity`, `VocabularyContextGroup`, поля `distinctContexts` и `unavailableContextCount` |
| `UserRepository.kt` | `readVocabularyContexts`: один проход, группировка по типизированному ключу, кэш блоков, проверка hash/range; `vocabularyContextCount` из того же прохода |
| `VocabularyDetailScreen.kt` | формулировка «distinct» и строка о недоступных; исправлен docstring |
| `VocabularyRepositoryTest.kt` | ложный тест лимита заменён на 7 нормативных |
| `VocabularyNavigationTest.kt` | UI-проверка различного total |
| `VocabularyDuplicateContextProbeTest.kt` | пробник превращён в нормативную регрессию |

Схема, миграции, парсер, Language Core, Reader и лимиты импорта не менялись.
R01 (context → Reader) не реализовывался.

## 10. Ограничения

- Проверка выполнена на эмуляторе, не на устройстве владельца.
- В `distinctContexts` поле `identity` всегда заполнено: строка без проверенного
  ключа в этот список не попадает. Оно объявлено nullable только для того, чтобы
  читатель модели не мог случайно разыменовать ключ, которого нет у
  baseline-совместимой записи из плоского `contexts`.
- Сценарий удалённого источника не проверялся как продуктовый: схема не
  позволяет удалить документ при наличии событий (`ON DELETE RESTRICT`), поэтому
  «недоступность» здесь — это отсутствующий блок, устаревший hash или выход за
  границы. Реальная политика удаления остаётся за TL.
- R01 и #28 в этом срезе не открывались.

#27 остаётся **OPEN**. Merge, релиз и смена checkpoint не выполнялись.
