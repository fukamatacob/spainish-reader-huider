# REPORT — ALPHA-TXT-IMPORT-CRASH-01

- Issue: [#133](https://github.com/fukamatacob/spainish-reader-huider/issues/133)
- TASK: назначение TL по инциденту P1 (issue #20)
- База: принятый продукт `65c22fc553f62728d91e49484b906fc1d76738fa`,
  HEAD документации на старте `f890dfd2c2352fa2cb50d04535fc5931b2960495`
- Прогон доказательств выполнен на HEAD `73cab1f86260a619fb105f32f9df43ca8567e90b`
  (родитель коммита с этим отчётом; коммит добавляет только `docs/reviews`)
- Worktree: `alpha-txt-import-crash-01`, ветка `diagnostics/alpha-txt-import-crash-01`
- Статус: **READY_FOR_TL — воспроизведено и диагностировано, продуктовый фикс НЕ применён**

Диагностика и воспроизведение. Продуктовый код не изменён: `git diff` пуст.
Предложенный фикс и регрессионный тест приложены как артефакты и не входят в дерево.

## 1. Сборка и устройство

| Поле | Значение |
|---|---|
| Продукт | `65c22fc553f62728d91e49484b906fc1d76738fa` |
| Worktree HEAD | `73cab1f86260a619fb105f32f9df43ca8567e90b` |
| Tree | `71f324b7c15bcae2f1ed0939e3e6ea0f8c39b935` |
| APK привязанного прогона | `5d5b27f9…` — хеш прочитан **с устройства** (`pm path` → `sha256sum`) |
| versionCode | 5 (`minSdk=26`, `targetSdk=36`) |
| Устройство | эмулятор `handoff-alpha`, `sdk_gphone64_arm64`, API 36, arm64-v8a |
| Экран | 1080×2340, density 420, `font_scale=1.0` |
| Fingerprint | `google/sdk_gphone64_arm64/emu64a:16/BE2A.250530.026.F3/13894323:userdebug/dev-keys` |

Привязка: [`raw/build-install-crash-binding.txt`](raw/build-install-crash-binding.txt)
содержит `HEAD`, `TREE`, `BUILD_APK_SHA`, `Success` установки,
`INSTALLED_APK_SHA` и `BINDING=installed-apk-equals-build`, после чего в том
же логе идёт матрица крахов.

**Про хеш APK.** Gradle-сборка здесь не бит-воспроизводима: одинаковый код
даёт разные SHA-256, потому что различается только порядок записей в zip;
распакованное содержимое идентично побайтово. Поэтому единственный хеш нельзя
использовать как идентификатор сборки — в отчёте он всегда берётся с
устройства, а идентификатор версии — это `HEAD` + неизменность payload.
Разбор и таблица «какой APK где использовался»:
[`fixtures.txt`](fixtures.txt), разделы 1–2.

Ранее в этом отчёте стоял `57f792a6…` — хеш повторной сборки той же ревизии,
полученный в первой сессии. Он **не был привязан логом**, поэтому заменён на
привязанный `5d5b27f9…`. Payload у них одинаковый, так что результаты
эквивалентны.

## 2. Воспроизведение

Путь реальный: приложение → «Load TXT» → системный SAF picker → выбор файла.
Никаких тестовых входов, подмены ViewModel или прямых вызовов не использовалось.
Полная матрица прогона: [`case-matrix.txt`](case-matrix.txt), привязанный
прогон: [`raw/build-install-crash-binding.txt`](raw/build-install-crash-binding.txt).

| Файл | Размер | Результат | Высота в ошибке |
|---|---|---|---|
| `02_espanol_largo_utf8.txt` | 1 685 040 B / 1 620 040 UTF-16 | **CRASH** | 4 350 345 |
| `04_sinteticheskij_windows1251.txt` | 892 913 B, UTF-8 невалиден с байта 21 | **CRASH** | 3 132 606 |
| `short.txt` | ~50 B | OK, точный текст, `short.txt · UTF_8` | — |
| отмена в picker | — | OK, возврат в Library | — |
| `mid-50k.txt` | 50 013 символов / 1 099 строк | OK | — |
| `mid-70k.txt` | 69 999 символов / 1 543 строки | OK | — |
| `mid-75k.txt` | 75 022 символа / 1 656 строк | **CRASH** | 266 043 |
| `mid-80k.txt` | 80 002 символа / 1 771 строка | **CRASH** | 284 748 |
| `mid-110k.txt` | 110 006 символов / 2 423 строки | **CRASH** | 392 193 |
| `mid-120k.txt` | 120 037 символов / 2 667 строк | **CRASH** | 429 081 |
| `one-paragraph-700k.txt` | 637 529 символов, **без переводов строки** | **CRASH** | 1 638 990 |

Оба целевых фикстура воспроизведены повторно на привязанной сборке
`5d5b27f9…`; высоты совпадают с первым прогоном до пикселя
([`raw/build-install-crash-binding.txt`](raw/build-install-crash-binding.txt)).
Это детерминированно, не гонка.

Крах происходит **после** успешного чтения, декодирования и парсинга: файл уже
в редакторе, падает первый measure/layout. Фаза — **preview/compose**, не
picker, не read, не decode, не commit.

## 3. Причина

Стек идентичен для всех падений:

```
java.lang.IllegalArgumentException: Can't represent a width of 974 and height of 4350345 in Constraints
    at androidx.compose.ui.unit.ConstraintsKt.throwInvalidConstraintException(Constraints.kt:401)
    at androidx.compose.ui.unit.ConstraintsKt.createConstraints(Constraints.kt:425)
    at androidx.compose.material3.OutlinedTextFieldMeasurePolicy.measure-3p2s80s(OutlinedTextField.kt:976)
    ...
    at androidx.compose.ui.platform.AndroidComposeView.dispatchDraw(AndroidComposeView.android.kt:2224)
    at android.view.View.draw(View.java:25097)
```

Источник — `ImportScreen.kt:202-209` (полный стек:
[`crash-large-utf8.txt`](crash-large-utf8.txt),
[`crash-cp1251.txt`](crash-cp1251.txt)):

```kotlin
OutlinedTextField(
    value = text,
    onValueChange = onTextChange,
    label = { Text("Spanish text") },
    enabled = !frozen && !preparing,
    minLines = 12,
    modifier = Modifier.fillMaxWidth().testTag("import-text"),
)
```

У поля нет верхней границы и нет внутреннего ограничения высоты. Оно лежит
внутри `Column` с `verticalScroll`, поэтому measure получает неограниченную
высоту и многострочный `BasicTextField` укладывает **весь** черновик в один
layout: высота = число отрисованных строк × lineHeight.

Compose пакует ширину и высоту в упакованный `Constraints` с бюджетом 31 бит:
`bitsNeedForSize(width) + bitsNeedForSize(height) <= 31`. При 18 битах на
измерение максимум равен `2^18 - 1 = 262 143 px`. Когда суммарная высота
переходит этот порог, `createConstraints` бросает исключение. Это **не**
переполнение `Int` (4,35 млн ≪ 2,1 млрд) и **не** OOM.

Проверено по байткоду `ui-unit` из состава Compose BOM `2026.09.00`:
`createConstraints` содержит `bipush 18` и вызов
`throwInvalidConstraintException`, а `bitsNeedForSizeUnchecked` имеет
ступени `8191 / 32767 / 65535 / 262143`. Порог подтверждён эмпирически:
70k символов (1 543 строки) проходят, 75k (1 656 строк) падают.

При `bodyLarge` (20 sp / lineHeight 33 sp) и density 420 высота одной
отрисованной строки ≈ 43 px, то есть потолок — примерно **1 630 визуальных
строк**. Сколько это в символах, зависит от переносов: в измеренных файлах
одна исходная строка занимает ≈ 161 px (около 3,7 визуальных строк), поэтому
порог наступает на **75–100 тыс. символов**. Для целевого фикстура
наблюдаемое отношение — 2,685 px на UTF-16 unit, то есть ≈ 98 тыс. символов.

### Что это значит по тяжести

- Краш **не** связан с кодировкой: оба фикстура падают одинаково, включая
  валидный UTF-8.
- Оба фикстура **внутри** действующих лимитов (5 MiB / 2 000 000 UTF-16).
  То есть приложение отклоняет то, что само объявляет допустимым.
- Порог наступает примерно на **5% лимита по символам** (~75–100 тыс. из
  2 млн). Это не экзотический край: «длинный, но валидный» TXT ломает
  приложение.- Краш **не** зависит от числа абзацев: файл `one-paragraph-700k.txt` без
  единого перевода строки падает с высотой 1 638 990.
- Процесс умирает целиком (`APP_NOT_RUNNING`, launcher сверху), без ANR и без
  диалога восстановления.

## 4. Ложного успеха и усечения нет

После падения на обоих фикстурах:

- `documents = 0`, `document_blocks = 0`, `reading_progress = 0`,
  `lookup_events = 0` (снято из `int0-user.db` + WAL);
- в `files/` нет снимка черновика — сохраняется только `profileInstalled`;
- Library пуста, документа нет;
- перезапуск дважды подряд: приложение живо, повторного краша нет —
  цикл падений исключён, потому что черновик не был сохранён до падения.

Обратная сторона: черновик сохраняется только в `leaveImportEditor()`
(`AppViewModel.kt:948-975`), поэтому при крахе пользователь теряет **и
импорт, и уже введённый текст**. Для P1 это важно: потеря не только сессии,
но и работы.

## 5. Предложенный минимальный фикс (НЕ применён)

Файл: `experiments/06-integration/INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt`.
Патч: [`proposed-fix.patch`](proposed-fix.patch).

```diff
                 enabled = !frozen && !preparing,
                 minLines = 12,
+                maxLines = 24,
                 modifier = Modifier.fillMaxWidth().testTag("import-text"),
```

`maxLines` заставляет `BasicTextField` укладывать только видимые строки, а
остальное прокручивать внутри поля. Высота поля становится ограниченной
независимо от длины черновика, а `value`/`onValueChange` продолжают работать
с полным текстом: сохраняется и коммитится весь черновик, не окно.

Что фикс **не** делает:

- не меняет лимиты импорта (5 MiB / 2 000 000 UTF-16 / 10 000 блоков);
- не трогает схему, парсер, дедупликацию, LC и Reader;
- не вводит `catch (Throwable)` и не маскирует OOM;
- не меняет границы preview (`PREVIEW_PARAGRAPH_LIMIT` / `PREVIEW_PARAGRAPH_CHARS`).

### Проверка фикса (временная, затем откатана)

Фикс проверен на реальном SAF-пути и на эмуляторе:

| Сценарий | С фиксом |
|---|---|
| `02_espanol_largo_utf8.txt` (1,6 МБ) | загружается, `… · UTF_8`, процесс жив |
| `04_sinteticheskij_windows1251.txt` | загружается (fallback Windows-1252, ожидаемый mojibake), процесс жив |
| `one-paragraph-700k.txt` (637k, без переносов) | загружается, процесс жив |
| `mid-120k.txt` | загружается, процесс жив |

### Альтернатива, также проверенная

`Modifier.heightIn(max = 480.dp)` на том же поле даёт тот же результат: тест
проходит, оба целевых фикстура и `one-paragraph-700k.txt` загружаются без
краха. Оба варианта допустимы; `maxLines` выбран как более явный для
текстового поля и не зависящий от density. Выбор — за TL.

## 6. Регрессионный тест (НЕ добавлен в дерево)

Исходник: [`source/ImportLargeDraftTest.kt`](source/ImportLargeDraftTest.kt).
Тест создаёт черновик ~120 000 UTF-16 units (внутри лимита 2 000 000),
открывает реальный редактор Paste, вставляет текст и проверяет три вещи:

1. редактор остался на экране;
2. `EditableText` содержит ровно тот же текст (нет усечения);
3. `viewModel().importDraft?.text` совпадает (в парсер уйдёт весь черновик).

Важная деталь: `ComposeTestRule.waitForIdle()` **не рисует** и не
воспроизводит краш. Тест вызывает `captureToImage()` на `import-editor`,
чтобы пройти через `dispatchDraw → measureAndLayout`, то есть через ту же
фазу, где падает устройство.

### Доказательство, что тест ловит дефект

Сырые логи прогонов (полные выводы `am instrument`, без правок):

| Сборка | Лог | Результат |
|---|---|---|
| База, продуктовый diff пуст | [`raw/regression-baseline.txt`](raw/regression-baseline.txt) | **FAIL** — `IllegalArgumentException: Can't represent a width of 974 and height of 315111 in Constraints`, `Tests run: 1, Failures: 1` |
| С `maxLines = 24` | [`raw/regression-maxlines.txt`](raw/regression-maxlines.txt) | **PASS** — `OK (1 test)` |
| С `heightIn(max = 480.dp)` | [`raw/regression-heightin.txt`](raw/regression-heightin.txt) | **PASS** — `OK (1 test)` |

Сборка, установка и хеши для этих трёх прогонов:
[`raw/regression-run.txt`](raw/regression-run.txt). В нём для каждого прогона
записаны `HEAD`, `TREE`, `BUILD_APK_SHA`, `Success`, хеш установленного APK
(`INSTALLED_APK_SHA`, `MAXLINES_INSTALLED_APK_SHA`, `HEIGHTIN_INSTALLED_APK_SHA`),
а в конце — `PRODUCT_DIFF_AFTER_*` пустой, то есть фикс откачен.

Тест не просто «зелёный рядом с фиксом»: он падает ровно тем исключением,
что и продакшн, и проходит от любого из двух предложенных исправлений.

## 7. Проверки

| Проверка | Результат |
|---|---|
| `git diff` продуктового кода | пусто |
| `git status` | чисто (отчёт закоммичен отдельно от продукта) |
| Сборка baseline | `:app:assembleDebug` OK, `BUILD_APK_SHA=5d5b27f9…` |
| Установка | `Success`, `INSTALLED_APK_SHA=5d5b27f9…`, `BINDING=installed-apk-equals-build` |
| APK без ассетов `c0a80e29…` | в качестве сборки воспроизведения **не** использовался |
| Сборка androidTest | `:app:assembleDebugAndroidTest` OK |
| Регрессионный тест на базе | FAIL с `height of 315111` ([лог](raw/regression-baseline.txt)) |
| Регрессионный тест с `maxLines` | PASS, `OK (1 test)` ([лог](raw/regression-maxlines.txt)) |
| Регрессионный тест с `heightIn` | PASS, `OK (1 test)` ([лог](raw/regression-heightin.txt)) |
| SAF-путь | реальный picker, без тестовых входов |
| Повторное воспроизведение | высоты совпали до пикселя |

Хеши целевых фикстур (сверены перед прогоном, есть в
[`raw/build-install-crash-binding.txt`](raw/build-install-crash-binding.txt)):

```
fa7dc8d741bdef4755ad5e3fbdd5d2c81425021f8c6a93c5e8e7fde1f087dc1d  02_espanol_largo_utf8.txt
752e64277b23a6612266fc9eabb776e0e644399ff27f7dbc4f094cb15b21209d  04_sinteticheskij_windows1251.txt
baeccd68dc649cbdb4643a26916701ce38c684ac0fb7c5e06cd843b59fe5a3d7  short.txt
```

Фикстуры владельца и логи остаются в `artifacts/ALPHA-TXT-IMPORT-CRASH-01/`
(gitignored) и в репозиторий не попадают. Синтетические фикстуры
(`mid-*.txt`, `one-paragraph-700k.txt`) не публикуются; публикуются их хеши,
метрики и детерминированный генератор —
[`generate-fixtures.py`](generate-fixtures.py), см. раздел 5
[`fixtures.txt`](fixtures.txt).

## 8. Что нужно от TL

Задание ограничивает GO диагностикой, поэтому продуктовый фикс не применён.
Нужно решение по трём пунктам:

1. **Принять направление фикса**: `maxLines` (предпочтительно, не зависит от
   density) или `heightIn(max = …dp)`.
2. **Подтвердить критерий приёмки**: черновик внутри лимитов импорта должен
   открываться без краха и без усечения. Если продукт хочет вместо этого
   отклонять большие файлы с понятной ошибкой, это другое требование — тогда
   лимит по символам должен быть снижен до реально отрисовываемого объёма, а
   это продуктовое решение владельца.
3. **Решить судьбу смежного дефекта**: при крахе теряется уже введённый
   черновик, потому что снимок пишется только на выходе из редактора. Это
   отдельная задача, в этот фикс не входит.

Отдельно стоит учесть: порог ~75–100 тыс. символов означает, что проблема
проявится на любой достаточно длинной статье или книге, а не только на
«слишком большом» файле.

## 9. Закрытие пробелов независимой сверки

### 9.1 Привязка сборки

Было: в отчёте стоял APK `57f792a6…`, но в сохранённых артефактах лежали
`4364eaf0…` и `2e55c2c3…`, а `57f792a6` не подтверждался ни одним логом.

Стало:

- прогон крахов выполнен заново, и в одном логе
  [`raw/build-install-crash-binding.txt`](raw/build-install-crash-binding.txt)
  записаны `HEAD`, `TREE`, `BUILD_APK_SHA`, `Success` установки и
  `INSTALLED_APK_SHA`, прочитанный **с устройства**;
- `BINDING=installed-apk-equals-build` подтверждает, что установлен именно
  собранный APK;
- вся матрица крахов в том же логе идёт после этой привязки.

Причина расхождения хешей объяснена, а не замазана: сборка не
бит-воспроизводима, различается только zip-порядок, payload идентичен.
Разбор: [`fixtures.txt`](fixtures.txt), раздел 1. Таблица «какой APK где
использовался»: там же, раздел 2.

### 9.2 Сырые логи регрессионного теста

Было: утверждение «FAIL с height of 315111, PASS с двумя фиксами» существовало
только текстом.

Стало: полные выводы `am instrument` в [`raw/`](raw/):

- `regression-baseline.txt` — FAIL, `IllegalArgumentException: Can't represent
  a width of 974 and height of 315111 in Constraints`, `Tests run: 1,
  Failures: 1`;
- `regression-maxlines.txt` — `OK (1 test)`;
- `regression-heightin.txt` — `OK (1 test)`;
- `regression-run.txt` — сборка, установка, хеши APK для всех трёх прогонов и
  пустой `PRODUCT_DIFF_AFTER`, подтверждающий откат.

### 9.3 Синтетические фикстуры

Добавлены хеши, метрики и детерминированный генератор:
[`fixtures.txt`](fixtures.txt) раздел 5, [`generate-fixtures.py`](generate-fixtures.py).
Генератор проверен: повторный запуск даёт побайтово те же 10 файлов.
Сами файлы не публикуются.

### 9.4 Что осталось неизменным

Продуктовый фикс не применён. Лимиты импорта (5 MiB / 2 000 000 UTF-16 /
10 000 блоков), схема, парсер, LC и Reader не менялись. Дерево содержит только
`docs/reviews/ALPHA-TXT-IMPORT-CRASH-01/`; `git diff` по продукту пуст.
Фикстуры владельца не публиковались.
