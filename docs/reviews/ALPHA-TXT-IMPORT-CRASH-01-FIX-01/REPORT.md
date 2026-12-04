# REPORT — ALPHA-TXT-IMPORT-CRASH-01-FIX-01

- Issue: [#133](https://github.com/fukamatacob/spainish-reader-huider/issues/133)
- TASK: [TL TASK — FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/133#issuecomment-7425211355)
- База: принятый продукт `65c22fc553f62728d91e49484b906fc1d76738fa`
- HEAD прогона: `6d86a4b92d763c8560fe6b9b297a7c70f351d22c`
- Tree: `c0ec9d38610f8986649e7238bd5e5609151f2544`
- Ветка: `fix/alpha-txt-import-crash-01`
- Статус: **READY_FOR_REVIEW**

Применено архитектурное решение TL: `maxLines = 24` в `ImportScreen.kt`.
Больше в продуктовом коде ничего не менялось.

## 1. Изменение

`experiments/06-integration/INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt`,
поле «Spanish text»:

```kotlin
OutlinedTextField(
    value = text,
    onValueChange = onTextChange,
    label = { Text("Spanish text") },
    enabled = !frozen && !preparing,
    minLines = 12,
    maxLines = 24,          // ← единственное продуктовое изменение
    modifier = Modifier.fillMaxWidth().testTag("import-text"),
)
```

Ограничивается видимая высота поля, а не объём документа: `value` по-прежнему
содержит весь черновик, остальное доступно внутренней прокруткой.

Не изменялись: лимиты импорта (5 MiB / 2 000 000 UTF-16 / 10 000 блоков),
схема, парсер, `core/`, Language Core, Reader. Автосохранение при крахе не
добавлялось — TL исключил его из этого фикса.

Фактическое подтверждение, что высота действительно ограничена: в редакторе с
загруженным файлом 1,6 МБ поле имеет высоту **1 327 px**; до фикса этот же
черновик требовал **4 350 345 px**.

## 2. Регрессионный тест

`app/src/androidTest/kotlin/net/awkay/spanishreader/integration/ImportLargeDraftTest.kt`,
три теста. Черновик — ~120 000 UTF-16 units (внутри лимита 2 000 000), что
далеко за порогом ≈1 630 отрисованных строк.

| Тест | Что проверяет |
|---|---|
| `aLargeValidDraftOpensTheEditorWithoutExceedingTheConstraintLimit` | открытие без исключения; текст в поле не усечён; текст в ViewModel совпадает |
| `aLargeDraftCommitsWithoutTruncationAndStoresTheWholeText` | полный путь до БД: `source_text` равен источнику посимвольно, `word_count` верен, блоки идут в порядке источника |
| `aLargeDraftSurvivesLeaveAndReopenWithTheWholeText` | снимок пишется в **noBackupFilesDir**, после повторного входа черновик восстановлен целиком |

Важная деталь: `waitForIdle()` не рисует и не воспроизводит падение. Тест
вызывает `captureToImage()`, чтобы пройти через `dispatchDraw → measureAndLayout`,
то есть через ту же фазу, где падало устройство.

### Тест доказан в обе стороны

Прогон без фикса выполнен на отдельной сборке того же коммита, где откачен
**только** блок `maxLines` (6 строк). Словари скопированы и в неё, поэтому
единственное отличие от сборки с фиксом — отсутствие фикса; это видно в логе:
`SOURCE_ONLY_DIFF: ImportScreen.kt | 6 ------`.

| Сборка | APK, прочитанный с устройства | Результат |
|---|---|---|
| Без фикса | `83a97ecfe5c86957e8a79079f9e7c86a3e02e65de6e0839d90fd38ef2a939d18` | **FAIL, 3 из 3** — `IllegalArgumentException: Can't represent a width of 974 and height of 315111 in Constraints` |
| С `maxLines = 24` | `a1b1b2b63b951545231d0d609922fc5e46cb6d18169b3e06c0f16efa3fb54343` | **PASS** — `OK (3 tests)` |

Сырые логи:

- без фикса: [`raw/baseline/ImportLargeDraftTest-no-fix.txt`](raw/baseline/ImportLargeDraftTest-no-fix.txt) —
  `Tests run: 3, Failures: 3`, три статуса `-2`, `height of 315111`;
- сборка и установка этой baseline: [`raw/baseline/build-install-no-fix.txt`](raw/baseline/build-install-no-fix.txt) —
  `BINDING=installed-apk-equals-build`;
- с фиксом: [`raw/ImportLargeDraftTest.txt`](raw/ImportLargeDraftTest.txt) — `OK (3 tests)`;
- общая сборка/установка/прогоны: [`raw/build-install-tests.txt`](raw/build-install-tests.txt).

Скрипт, которым получена baseline: [`run-baseline-no-fix.sh`](run-baseline-no-fix.sh).
Он откатывает фикс во временном worktree, поэтому продуктовое дерево не
изменяется; в конце возвращает на устройство сборку с фиксом.

## 3. Приёмка по восьми критериям TL

Все проверки — на реальном SAF picker и на установленной сборке. Полный лог:
[`raw/manual-acceptance.txt`](raw/manual-acceptance.txt).

| № | Критерий | Проверка | Результат |
|---|---|---|---|
| 1 | Оригинальный испанский TXT | Открыт через picker | **PASS** — `02_espanol_largo_utf8.txt · UTF_8`, поле 1 327 px вместо 4 350 345 |
| 2 | Оригинальный Windows-1251 | Открыт, предупреждение о кодировке | **PASS** — `WINDOWS_1252 · Invalid UTF-8; decoded as Windows-1252 with explicit fallback policy. Encoding is ambiguous.` ([лог](raw/cp1251.txt)) |
| 3 | Огромный абзац без переносов | Файл 637 529 символов, 0 переводов строки | **PASS** — открыт, без краха |
| 4 | Редактирование и прокрутка | Ввод символов + два свайпа внутри поля | **PASS** — процесс жив, крашей нет |
| 5 | Выход и повторное открытие | Снимок в `noBackupFilesDir`, затем reopen | **PASS** — снимок 3 380 442 B, его `text` равен источнику (1 620 040 символов) |
| 6 | Сохранение длинного документа | `Save for later`, затем сверка БД | **PASS** — `source_text` = источник посимвольно, `word_count` 300 006, все 2501 блок в порядке |
| 7 | Увеличенный системный шрифт | `font_scale 1.5` | **PASS** — открывается, действия доступны |
| 8 | Короткий TXT и отмена выбора | `short.txt`, затем отмена в picker | **PASS** — текст точный, возврат в Library |

### Критерий 6 проверен по тексту, а не по размеру

`verify-stored-text.py` сравнивает `documents.source_text` с исходным файлом
посимвольно и проходит блоками по источнику, проверяя порядок. Результат:

```
PASS|documents.source_text equals the source exactly (1620040 chars)
PASS|word_count matches the source (300006)
PASS|all 2501 blocks appear in the source in order
```

То же для снимка черновика (`verify-snapshot.py`):

```
PASS|snapshot text equals the source exactly (1620040 chars)
```

## 4. Исправление недостатка evidence из диагностики

TL указал: отчёт проверял отсутствие снимка в `files/`, хотя хранилище —
`noBackupFilesDir`. Проверка была недействительной.

В этом прогоне путь правильный и явный:
`/data/data/<pkg>/no_backup/import-draft.json`. Проверка c5 читает файл
именно оттуда, сверяет его размер и **содержимое** с источником. Тест
`aLargeDraftSurvivesLeaveAndReopenWithTheWholeText` дополнительно утверждает
существование файла по этому пути.

## 5. Прогоны

| Прогон | Команда | Результат |
|---|---|---|
| Новый тест | `ImportLargeDraftTest` | **OK (3 tests)** |
| **Тот же тест без фикса** | `run-baseline-no-fix.sh` | **FAIL, 3 из 3**, `height of 315111` |
| Существующие import-suite | `ImportEditorTest`, `ImportLifecycleTest`, `ImportPreviewLifecycleTest`, `ImportDraftPersistenceUiTest` | **OK (31 tests)** |
| Ручная приёмка | `run-acceptance.sh` | **16/16 PASS, failures=0** |
| Windows-1251 отдельно | `check-cp1251.sh` | **PASS** |

Полный сквозной лог сборки, установки и прогонов:
[`raw/build-install-tests.txt`](raw/build-install-tests.txt).

### Один флейк эмулятора, зафиксирован честно

При первом комбинированном прогоне четырёх suite процесс упал с
**SIGSEGV в системном `libhwui`** (`BaseRenderNodeAnimator::pushStaging` в
RenderThread), ни одного кадра из кода приложения. Инструментальный прогон
оборвался на `ImportLifecycleTest.systemBackLeaves...`.

Проверка на воспроизводимость:

- `ImportLifecycleTest` отдельно — 2/2 прогона **OK (5 tests)**;
- тот же комбинированный набор — 2/2 прогона **OK (31 tests)**;
- `Fatal signal 11` в logcat после повторов — **0**.

Классифицировано как флейк системного рендерера эмулятора. Разбор и стек:
[`sigsegv-renderthread.txt`](sigsegv-renderthread.txt). В чистый итоговый
прогон он не входит.

## 6. Привязка evidence

Контракт идентификации прежний: сборка не бит-воспроизводима (различается
только порядок записей в zip, payload идентичен), поэтому хеш APK читается
**с устройства**, а версия определяется `HEAD` + payload.

```
HEAD=6d86a4b92d763c8560fe6b9b297a7c70f351d22c
TREE=c0ec9d38610f8986649e7238bd5e5609151f2544
BUILD_APK_SHA=a1b1b2b63b951545231d0d609922fc5e46cb6d18169b3e06c0f16efa3fb54343
BUILD_TEST_APK_SHA=6f399475c35b03b17ce7a381da3f966fbbf30886dc70b1e8250b704aa29bd953
INSTALLED_APK_SHA=a1b1b2b63b951545231d0d609922fc5e46cb6d18169b3e06c0f16efa3fb54343
BINDING=installed-apk-equals-build
```

Устройство: `handoff-alpha`, `sdk_gphone64_arm64`, API 36, arm64-v8a,
1080×2340, density 420, `font_scale` 1.0 (и 1.5 для критерия 7),
fingerprint `google/sdk_gphone64_arm64/emu64a:16/BE2A.250530.026.F3/13894323:userdebug/dev-keys`.

## 7. Фикстуры

Оригинальные файлы владельца не публикуются, только хеши:

```
fa7dc8d741bdef4755ad5e3fbdd5d2c81425021f8c6a93c5e8e7fde1f087dc1d  02_espanol_largo_utf8.txt  1 685 040 B
752e64277b23a6612266fc9eabb776e0e644399ff27f7dbc4f094cb15b21209d  04_sinteticheskij_windows1251.txt  892 913 B
baeccd68dc649cbdb4643a26916701ce38c684ac0fb7c5e06cd843b59fe5a3d7  short.txt  50 B
```

Синтетический `one-paragraph-700k.txt` (637 529 символов, 0 переводов
строки) создан локально; генерация и хеши описаны в диагностическом отчёте
[`docs/reviews/ALPHA-TXT-IMPORT-CRASH-01/fixtures.txt`](../ALPHA-TXT-IMPORT-CRASH-01/fixtures.txt).
Словари для сборки взяты из соседнего worktree и остались gitignored —
`git status` их не показывает.

## 8. Ограничения

Автосохранение при аварийном завершении процесса **не** добавлялось: по
контракту снимок пишется при явном выходе из редактора, восстановление
после краха — за пределами этого фикса (решение TL).

Полный regression не прогонялся — TASK требует только релевантные прогоны.
Физический телефон не использовался.

## 9. Diff

| Файл | Изменение |
|---|---|
| `ImportScreen.kt` | `maxLines = 24` у поля «Spanish text» |
| `ImportLargeDraftTest.kt` | новый тест, 3 случая |
| `docs/reviews/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/` | отчёт, скрипты, сырые логи (включая baseline без фикса) |

Не изменялись: лимиты импорта, схема, парсер, `core/`, LC, Reader,
`AppViewModel`, `ImportDraftStore`.

## 10. Закрытие замечания независимой проверки

**Замечание.** Отчёт утверждал «FAIL, 3 из 3», но
`raw/ImportLargeDraftTest.txt` — это прогон **с** фиксом: в нём три статуса
`0` и `OK (3 tests)`. Сырого лога без фикса в evidence не было.

Замечание верное. Причина: baseline-прогон выполнялся вручную и остался в
`/tmp`, а в публикацию попал только прогон с фиксом.

**Исправление.** Прогон без фикса повторён и опубликован с привязкой:

- [`raw/baseline/ImportLargeDraftTest-no-fix.txt`](raw/baseline/ImportLargeDraftTest-no-fix.txt) —
  `Tests run: 3, Failures: 3`, три статуса `INSTRUMENTATION_STATUS_CODE: -2`,
  девять вхождений `height of 315111`;
- [`raw/baseline/build-install-no-fix.txt`](raw/baseline/build-install-no-fix.txt) —
  `NO_FIX_BUILD_APK_SHA` = `NO_FIX_INSTALLED_APK_SHA` =
  `83a97ecf…`, `BINDING=installed-apk-equals-build`, `EXPECTED_FAILURE_CONFIRMED`;
- [`run-baseline-no-fix.sh`](run-baseline-no-fix.sh) — воспроизводимый скрипт.

Условия прогона строгие: он выполнен во временном worktree на том же коммите,
откачен **только** блок `maxLines` (в логе `SOURCE_ONLY_DIFF: … | 6 ------`),
словари скопированы, поэтому иных отличий от сборки с фиксом нет. Продуктовое
дерево не менялось: после прогона на устройство возвращена сборка с фиксом
(`RESTORED_APK_SHA=a1b1b2b6…`).

Формулировки в отчёте приведены к фактическим: «3 из 3» теперь подкреплено
сырым логом, а не только текстом.
