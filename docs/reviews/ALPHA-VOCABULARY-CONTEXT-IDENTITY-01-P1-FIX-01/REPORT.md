# REPORT — ALPHA-VOCABULARY-CONTEXT-IDENTITY-01 / P1-FIX-01

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7428095283)
- Base: `e02c79a1e2df325dba3b5d6d2c965d8d3e3d89fb` / tree `6c6d5496e253f8f00b2498993d6e2cc4f3dfd2b1`
- Ветка: `fix/alpha-vocabulary-context-identity-01`
- Продуктовый фикс: **`21178c4f4c2e38b6f859111c6b38747cd6516969`** / tree `e321a28a73cc2be85de61d46d8b3842c76516c81`
- Статус: **READY_FOR_TL**

Закрыт ровно один остаточный пункт R02. R01 (context → Reader) не
реализовывался. Checkpoint `c00fb57` не меняется.

## 1. Что было не так

Замечание TL подтверждено в коде. `readVocabularyContexts` кешировал текст
блока, но запрос метаданных блока выполнялся **внутри** цикла по событиям:

```kotlin
val text = blockTexts.getOrPut(blockKey) { ... }
val blockRow = runCatching {
    db.rawQuery("SELECT ordinal, block_text_hash FROM document_blocks ...")
}.getOrNull()
```

Для 415 событий это 415 запросов метаданных при 205 уникальных блоках. Две
дополнительные проблемы того же места:

- `null` в `getOrPut` пересчитывался заново, поэтому отсутствующий или
  нечитаемый блок заставлял повторять чтение на каждом событии;
- `SentenceSegmenter.boundsAt` заново сканировал один и тот же token span.

## 2. Исправление

### 2.1 Один кеш на блок

`readBlockSource(documentId, blockId)` читает метаданные и chunk-safe текст
**вместе** и вызывается один раз на `(documentId, blockId)`:

```kotlin
private fun readBlockSource(documentId: String, blockId: String): BlockSource? {
    val metadata = db.rawQuery(
        "SELECT ordinal, block_text_hash FROM document_blocks " +
            "WHERE document_id = ? AND block_id = ?", ...
    ).use { row -> if (!row.moveToFirst()) null else row.getInt(0) to row.getString(1) }
        ?: return null
    val text = readTextChunked(...)
    return BlockSource(ordinal = metadata.first, blockTextHash = metadata.second, text = text)
}
```

Отсутствие кешируется через `containsKey`, а не через nullable `getOrPut`.
Это принципиально: Kotlin `getOrPut` считает сохранённый `null` отсутствием и
пересчитывает значение, поэтому `Map<K, V?>` с `getOrPut` **не является** кешем
отрицательного результата.

```kotlin
val block = if (blocks.containsKey(blockKey)) {
    blocks[blockKey]
} else {
    readBlockSource(context.documentId, blockId).also { blocks[blockKey] = it }
}
```

Та же схема применена к кешу границ: невалидный span кешируется как `null` и
больше не сегментируется повторно.

### 2.2 Границы предложения считаются один раз на span

`mutableMapOf<Triple<String, Int, Int>, SentenceBounds?>` кеширует результат
`boundsAt` для одинаковых `(documentId, tokenStart, tokenEnd)` в рамках одного
чтения. Валидность результата проверяется один раз тем же контрактом, что и
раньше: непустое предложение и обе границы на code-point boundary.

### 2.3 Hash проверяется до сегментации

Порядок операций изменён: сначала сравнивается hash события с **закешированным
сохранённым** hash блока, и только потом выполняется сегментация. Устаревшие
координаты больше не попадают в `boundsAt`.

### 2.4 Ошибки БД не маскируются

`runCatching` вокруг чтения блоков убран. `readBlockSource` возвращает `null`
только когда строки блока действительно нет; любая другая ошибка чтения
пробрасывается и попадает в существующий error path `VocabularyLoader`
(`Read failed: ...`). Неожиданная ошибка БД больше не выглядит как отсутствующая
история.

### 2.5 Честное имя счётчика

`unavailableContextCount` переименован в `unverifiedLookupEventCount`, потому что
инкрементируется на каждое **событие**, а не на контекст. Текст карточки теперь:

> «N lookups could not be verified against the stored text and are not included in
> the distinct count above.»

`testTag` переименован в `vocabulary-context-unverified`.

### 2.6 Дублирующийся комментарий

Удалён: обе строки «One chunk-safe read per block, reused for every event in it»
исчезли вместе с переписанным блоком.

## 3. Тесты, усиленные по требованию TL

| Требование TL | Что сделано |
|---|---|
| Реальный tie внутри одной единицы | `aTieInsideOneGroupPicksTheLowestEventIdAndStaysStable`: одна единица, два различных предложения, три события с одинаковым `occurred_at`; проверяется, что представитель группы с двумя событиями — её младший id, что строки упорядочены по возрастанию id и что повторное чтение даёт те же id |
| Фактические последние 200 ключей | `theDisplayCapKeepsTheLatestDistinctContextsAndTheTrueTotal` теперь сравнивает множества `blockId`: окно равно ровно `blocks.takeLast(200)`, а исключены ровно `blocks.take(5)` |
| Одинаковый текст в разных позициях **внутри одного блока** | новый `equalSentenceTextAtTwoPositionsInsideOneBlockCountsSeparately`: один блок, одинаковое предложение дважды, одна `blockId`, два разных `sentenceStartUtf16` |
| Проверка отсутствия запросов на каждое событие | в фикстуре на 415 событий счётчик `blockSourceReadsForTest` после сброса показывает **ровно 205** чтений — по одному на блок, не на событие |
| Существующие stale/raw тесты | сохранены без изменений по смыслу |

### Доказательство, что новые проверки ловят дефект

Обе усиленные проверки прогнаны на намеренно сломанном коде (scratch, затем
откачено):

| Внесённая поломка | Результат |
|---|---|
| `ORDER BY ... e.id DESC` вместо `ASC` | tie-тест **FAIL**: `inside one group the representative is the lowest event id expected:<...> but was:<...>` |
| `readBlockSource` вызван внутри цикла (N+1) | тест лимита **FAIL**: `one block read per distinct block, not per event expected:<205> but was:<415>` |
| возврат nullable `getOrPut` вместо `containsKey` | тест missing-блока **FAIL**: `the missing block is queried once, not per event expected:<1> but was:<3>` |

## 4. Прогоны

На чистом закоммиченном `aab2879`, дерево чистое до и после прогона.

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, 0 skipped |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, 0 skipped |
| `VocabularyRepositoryTest` (Android) | **22/22 PASS** |
| `VocabularyNavigationTest` (Android) | **13/13 PASS** |
| `VocabularyDuplicateContextProbeTest` (Android) | **1/1 PASS** |

Сырые логи: [`raw/final-run.txt`](raw/final-run.txt),
[`raw/VocabularyRepositoryTest.txt`](raw/VocabularyRepositoryTest.txt),
[`raw/VocabularyNavigationTest.txt`](raw/VocabularyNavigationTest.txt),
[`raw/VocabularyDuplicateContextProbeTest.txt`](raw/VocabularyDuplicateContextProbeTest.txt).

Повторный полный negative/baseline прогон не выполнялся: TL признал его
достаточным, а группировка не менялась.

## 5. Привязка

```
HEAD=21178c4f4c2e38b6f859111c6b38747cd6516969
TREE=e321a28a73cc2be85de61d46d8b3842c76516c81
BUILD_APK_SHA=9afc3171b91a3afb831a6396b3dbd79bad53e2daad5887a584bf899c81c57e15
BUILD_TEST_APK_SHA=05eb81f0f4720f020fc1962a6a897319d9fad28fa49558f6bd611e7f11fa0a10
INSTALLED_APK_SHA=9afc3171b91a3afb831a6396b3dbd79bad53e2daad5887a584bf899c81c57e15
BINDING=installed-apk-equals-build
```

Хеш APK прочитан с устройства (`pm path` → `sha256sum`). Сборка не
бит-воспроизводима (различается только zip-порядок), поэтому версия
определяется `HEAD` + payload. В логе явно записаны `PRODUCT_DIFF` и `STATUS`,
оба пустые.

Устройство: `handoff-alpha`, `sdk_gphone64_arm64`, API 36, arm64-v8a,
1080×2340, density 420, `font_scale` 1.0.

## 6. Diff

| Файл | Изменение |
|---|---|
| `UserRepository.kt` | `readBlockSource` с метаданными и текстом вместе; кеш `BlockSource?` на блок; кеш границ на span; hash сравнивается до сегментации; `runCatching` убран; тестовый счётчик чтений |
| `VocabularyModels.kt` | `unavailableContextCount` → `unverifiedLookupEventCount` с честным описанием |
| `VocabularyDetailScreen.kt` | текст про «lookups», новый `testTag` |
| `VocabularyRepositoryTest.kt` | реальный tie, фактические 200 ключей, одинаковый текст внутри одного блока, проверка 205 блочных чтений |
| `VocabularyDuplicateContextProbeTest.kt` | переименование поля |

Схема, миграции, парсер, Language Core, Reader, навигация и лимиты не менялись.
Группировка, порядок и pre-cap дедупликация сохранены.

## 7. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- Счётчик `blockSourceReadsForTest` — единственный добавленный тестовый seam.
  Он инкрементируется в `readBlockSource` и в проде не читается; это точечная
  проверка через существующий подход (как `beforeWriteForTest` в
  `ImportDraftStore`), а не фреймворк инструментирования SQL.
- «Недоступность» по-прежнему означает отсутствующий блок, устаревший hash или
  выход за границы. Политика удаления источника не менялась.
- R01 не авторизован до приёмки R02 и в этом срезе не открывался.

#27 остаётся **OPEN**, WIP=1. Merge, релиз и смена checkpoint не выполнялись.
