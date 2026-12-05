# REPORT — ALPHA-VOCABULARY-CONTEXT-IDENTITY-01 / P1-FIX-02

- Issue: [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27)
- TASK: [TL REVIEW — CHANGES REQUESTED / GO P1-FIX-02](https://github.com/fukamatacob/spainish-reader-huider/issues/27#issuecomment-7428567736)
- Base: `d78c57df87f7aec60ab86a7f3f794b7e2e8c373a` / tree `cd7c4ef42b9dcf976302b4c3ee0c6fb33df92a4e`
- Ветка: `fix/alpha-vocabulary-context-identity-01`
- Продуктовый фикс: **`8b92b9c4cb56a41959bf31c37d8932f7399e4edb`** / tree `c75ff819167e0979a64fa35beedd6dba83f2f60c`
- Статус: **READY_FOR_TL**

Исправлены ровно три замечания. R01 не реализовывался, checkpoint `c00fb57`
не менялся.

## 1. Коллизия ключа кеша bounds (блокирующая)

### Что было

```kotlin
val blockKey = context.documentId to blockId
val spanKey = Triple(blockKey.first, tokenStart, tokenEnd)   // blockId отсутствует
```

`blockKey.first` — это `documentId`. В ключе не было `blockId`, поэтому два
разных блока одного документа с одинаковыми смещениями токена получали один
кеш-элемент: второй блок переиспользовал границы предложения первого. Это
создавало ложную verified-идентичность с координатами чужого предложения,
потенциально выходящими за границы более короткого блока.

### Что стало

```kotlin
val bounds = mutableMapOf<Triple<Pair<String, String>, Int, Int>, SentenceBounds?>()
...
val spanKey = Triple(blockKey, tokenStart, tokenEnd)
```

Ключ содержит полную пару `(documentId, blockId)` плюс `start`/`end`. Hash-gate
и sentinel через `containsKey` сохранены; новой архитектуры нет.

## 2. Фикстура «одинаковый текст в одном блоке»

Было `"La ventana está abierta y la puerta cerrada. La ventana está abierta."` —
два **разных** предложения. Стало
`"La ventana está abierta. La ventana está abierta."`, и тест теперь явно
утверждает, что тексты предложений идентичны, а отличаются только смещения.

## 3. Счётчик не был виден при ≤200

Было: `totalContextCount` показывался только внутри
`if (total > contexts.size)`. Стало: число выводится всегда в метаданных секции
(`testTag("vocabulary-context-total")`), а строка про окно показывается только
при реальном усечении. Формулировка:

```
N distinct contexts        // всегда
Showing the latest 200 of N distinct saved contexts.   // только при cap
```

Нового дизайна нет: это существующая секция и существующая типографика.

## 4. Регрессии

| Тест | Что утверждает |
|---|---|
| `equalTokenOffsetsInTwoBlocksDoNotShareSentenceBounds` | два блока одного документа, одна единица, **равные token offsets**, разная длина предложений, самое новое событие в длинном блоке; точные `sentenceStart`/`sentenceEnd` для **обоих** блоков, отсутствие выхода за границы, корректный представитель, сырые счётчики |
| `equalTokenOffsetsInTwoBlocksAreStableWhenTheLongBlockIsOlder` | та же фикстура в обратном порядке обхода (короткий блок новее и читается первым) |
| `theDisplayCapKeepsTheLatestDistinctContextsAndTheTrueTotal` | добавлены точные bounds представителя в cap-фикстуре |
| `equalSentenceTextAtTwoPositionsInsideOneBlockCountsSeparately` | фикстура исправлена на действительно одинаковые предложения |
| `theCardCountsRepeatedLookupsOfOneSentenceAsOneDistinctContext` | утверждает фактическое число из `vocabulary-context-total` и lookup count независимо; проверяет, что строки про cap нет ниже лимита |

### Доказательство негативом

| Поломка | Результат |
|---|---|
| Старый ключ `Triple(blockKey.first, …)`, длинный блок новее | **FAIL**: `short sentence end expected:<21> but was:<63>` |
| Старый ключ, короткий блок новее (обратный обход) | **FAIL**: `the long block must keep its own sentence end expected:<63> but was:<21>` |
| Убрать всегда видимый счётчик из UI | **FAIL**: `Failed: assertExists.` |

Сырые логи: [`raw/cache-collision-old-key.txt`](raw/cache-collision-old-key.txt),
[`raw/cache-collision-old-key-reverse.txt`](raw/cache-collision-old-key-reverse.txt).

## 5. Прогоны на чистом `8b92b9c`

| Прогон | Результат |
|---|---|
| `VocabularyProjectionTest` (JVM) | **13/13 PASS**, 0 skipped |
| `VocabularyLoaderTest` (JVM) | **8/8 PASS**, 0 skipped |
| `VocabularyRepositoryTest` (Android) | **24/24 PASS** |
| `VocabularyNavigationTest` (Android) | **13/13 PASS** |
| `VocabularyDuplicateContextProbeTest` (Android) | **1/1 PASS** |

Полный лог: [`raw/final-run.txt`](raw/final-run.txt). `PRODUCT_DIFF` пуст, а
`STATUS` содержит только ещё не закоммиченный каталог этого отчёта — продуктовых
изменений на момент прогона не было. После коммита дерево чистое.

## 6. Привязка

```
HEAD=8b92b9c4cb56a41959bf31c37d8932f7399e4edb
TREE=c75ff819167e0979a64fa35beedd6dba83f2f60c
BUILD_APK_SHA=edac063aab235fa7069ebd39f98dda701d3760370a2dd61cc385c1b54550064a
BUILD_TEST_APK_SHA=e2400ef5a6de7b980d18ccae37d530678fc9262f80e38d7326660e5ad3da7949
INSTALLED_APK_SHA=edac063aab235fa7069ebd39f98dda701d3760370a2dd61cc385c1b54550064a
BINDING=installed-apk-equals-build
```

Хеш прочитан с устройства (`pm path` → `sha256sum`). Сборка не
бит-воспроизводима, поэтому версия определяется `HEAD` + payload.

Устройство: `handoff-alpha`, `sdk_gphone64_arm64`, API 36, arm64-v8a,
1080×2340, density 420, `font_scale` 1.0.

## 7. Diff

| Файл | Изменение |
|---|---|
| `UserRepository.kt` | ключ кеша bounds включает полную пару `(documentId, blockId)` |
| `VocabularyDetailScreen.kt` | distinct total показывается всегда; строка про cap — только при усечении |
| `VocabularyRepositoryTest.kt` | две регрессии на коллизию (прямой и обратный порядок), точные bounds в cap-фикстуре, исправленная фикстура одинакового текста, scoped helper сырых событий |
| `VocabularyNavigationTest.kt` | UI-проверка числа и lookup count независимо |

Схема, LC, Reader, навигация, маркировка и лимиты не менялись.

## 8. Ограничения

Проверка на эмуляторе, не на устройстве владельца. Полный повтор мутационного
прогона не делался — только точечный негатив по коллизии кеша, как и просил TL.
Политика удаления источника не менялась. R01 не авторизован до приёмки R02.

#27 остаётся **OPEN**, WIP=1. Merge, релиз и смена checkpoint не выполнялись.
