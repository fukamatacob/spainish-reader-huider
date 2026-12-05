# Текущее состояние Spanish Reader

## Вход в новую сессию

Актуальное назначение и статус — в [GitHub Issues](https://github.com/fukamatacob/spainish-reader-huider/issues).
Общие указания — в [AGENTS](../AGENTS.md). Ниже — проверенные checkpoints
и исторические результаты в границах соответствующей проверки.

### Checkpoints и ссылки для входа

| Область | Issue и checkpoint |
|---|---|
| Governance, ежедневный workflow | [#87](https://github.com/fukamatacob/spainish-reader-huider/issues/87) и [#88](https://github.com/fukamatacob/spainish-reader-huider/issues/88) — ACCEPTED. Принятые checkpoints: G03-R1 [`02562c11`](https://github.com/fukamatacob/spainish-reader-huider/commit/02562c11f8ee8b66128a6b73b14064fcc994224d), G04-R1 [`4aa0450b`](https://github.com/fukamatacob/spainish-reader-huider/commit/4aa0450bf226abfc99d720be4913fc1891638fe1), G05 [`08213ec2`](https://github.com/fukamatacob/spainish-reader-huider/commit/08213ec2dd3a75552cf0de87d6afeec906dbe24c) (tree `e5edb00b9506acc0d709bb95871fedf3e8fc5746`). Назначение, база и оперативное состояние G06 — [#95](https://github.com/fukamatacob/spainish-reader-huider/issues/95). |
| Language Core: контракт и benchmark | **#100** — ACCEPTED 6/6, SPECIFICATION CONTENT APPROVED. Code `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb` / tree `ef9e28c6e01ce96797dcb67bfebf010862ac1b1f`; governance `81642bcab220655850088575bc4734e89b6eb55f` / tree `9896a4fbcece3581e2a7465eea821bd7c6687026`. Архив `LANGUAGE-CORE-CONTRACT-01-FINAL-TL.zip` 76 129 B, SHA-256 `bd0c3337bb91b64953e1520f1ad12a92c87ae2bab3331955aa97d8b49ddc95bc`; source hashes: spec `4546055…59fa`, scenarios `cb38109…b85f`. Установлено: [LANGUAGE_CORE_SPEC.md](LANGUAGE_CORE_SPEC.md), [LANGUAGE_CORE_ACCEPTANCE.md](LANGUAGE_CORE_ACCEPTANCE.md), [ADR-022](TECHNICAL_DECISIONS.md#adr-022). A01–A10 — FUTURE / NOT VERIFIED. **#99** — ACCEPTED, но benchmark методологически ограничен: PRELIMINARY DEV / AI ANNOTATED / AI ADJUDICATED / CLEAN ROOM NOT CERTIFIED / MODEL IDENTITY UNKNOWN. SEMDEV-120: 120 случаев, знаменатель 114 YES / 5 NO / 1 AMBIGUOUS, 22 расширенные единицы. Human gate отсутствует; predictions алгоритмов не оценивались; strict accuracy по benchmark не измерена. **#98** — ACCEPTED только как readiness: матрица соответствия, ADAPT/REUSE решения и порог подготовлены; семантического результата нет. Реализация архитектуры, E02 и Alpha не авторизованы; назначения — [#101](https://github.com/fukamatacob/spainish-reader-huider/issues/101) (документальная синхронизация) и [#102](https://github.com/fukamatacob/spainish-reader-huider/issues/102) (E02, waiting start gate). |
| Нормативный вход в архитектуру | Утверждённые [LANGUAGE_CORE_SPEC.md](LANGUAGE_CORE_SPEC.md), [LANGUAGE_CORE_ACCEPTANCE.md](LANGUAGE_CORE_ACCEPTANCE.md) и [ADR-022](TECHNICAL_DECISIONS.md#adr-022). Спецификация нормативна для последующих TASK; реализация не авторизована, сценарии A01–A10 не проверены. |
| Native projection и независимая регрессия | [#69](https://github.com/fukamatacob/spainish-reader-huider/issues/69) — функциональное доказательство на `7c961b8962c9c88cf5dfee2065482148637c5093`. Назначение регрессии, её checkpoints и критерии — [#70](https://github.com/fukamatacob/spainish-reader-huider/issues/70), ACCEPTED как предварительное scoped evidence. Параллельность #71 и #88 завершена с приёмкой G05; разрешение для G06 и #71 зафиксировано в [#95](https://github.com/fukamatacob/spainish-reader-huider/issues/95). |
| Связанные обязательства | [#85](https://github.com/fukamatacob/spainish-reader-huider/issues/85) — первоисточник внешнего review. [#86](https://github.com/fukamatacob/spainish-reader-huider/issues/86) — штатная воспроизводимая сборка диагностического APK. |
| PoC 07, независимая оценка и production choice | [#75](https://github.com/fukamatacob/spainish-reader-huider/issues/75) и [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76). Контракты [ADR-017](TECHNICAL_DECISIONS.md#adr-017) и [ADR-020](TECHNICAL_DECISIONS.md#adr-020). |
| Проверки UX 0.3.1 | [#58](https://github.com/fukamatacob/spainish-reader-huider/issues/58) — проверка бинарника. [#59](https://github.com/fukamatacob/spainish-reader-huider/issues/59) — физический D-test. |
| Публичная история и распространение | [#45](https://github.com/fukamatacob/spainish-reader-huider/issues/45) — решение о публичном main. [#79](https://github.com/fukamatacob/spainish-reader-huider/issues/79) — лицензии и provenance. |
| Публикация историй PoC 02/03 | [#46](https://github.com/fukamatacob/spainish-reader-huider/issues/46). Отдельная линия R1, вне критического пути development smoke. |
| Alpha: различные сохранённые контексты Vocabulary | [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27) `AUD-VOCABULARY`, срез R02 — **ACCEPTED WITH LIMITATIONS**. **Принятый checkpoint Alpha [`8b92b9c`](https://github.com/fukamatacob/spainish-reader-huider/commit/8b92b9c4cb56a41959bf31c37d8932f7399e4edb), tree `c75ff819167e0979a64fa35beedd6dba83f2f60c`**; evidence `ee61411a59f47d01a2097a2eefd7bfc24c16ccff` / tree `abe9d73dacdb0a0c58e8ca5be4efad7a7b5feafe`; ветка `fix/alpha-vocabulary-context-identity-01`. Карточка слова считает различные сохранённые контексты, а не lookup-события: ключ — типизированный `SentenceIdentity(documentId, blockId, blockTextHash, sentenceStartUtf16, sentenceEndUtf16)`, границы выводятся существующим `SentenceSegmenter` на валидированном блоке, hash события сверяется с сохранённым hash блока до сегментации. Дедупликация до лимита 200, представитель группы — самое новое событие, при равенстве младший `eventId`. Метаданные и текст блока кешируются вместе по полной паре `(documentId, blockId)` с явным sentinel для отсутствующего блока (`containsKey`, не nullable `getOrPut`), границы — один раз на span; число блочных чтений на фикстуре 415 событий равно 205, а не 415. Непроверяемые события считаются отдельно как `unverifiedLookupEventCount` и не сливаются в distinct total по тексту. Число различных контекстов показывается в карточке независимо от лимита усечения. Тесты: 21 JVM + 38 Android, без пропусков; негативные прогоны со старым ключом кеша падают в обоих направлениях обхода (`expected:<21> but was:<63>` и `expected:<63> but was:<21>`). Ограничения: идентичность позиционная по текущему сегментатору, а не лингвистическая оценка; производительность на очень большой истории не ограничена лимитом показа и отдельно не измерялась; политика удаления источников не определена; INT1 остаётся непринятым prerequisite. UI-мутация с удалением счётчика подтверждена только положительным Compose-тестом, отдельного сырого лога в коммите нет. #27 остаётся OPEN до приёмки R01. |
| Alpha: крах импорта TXT при длинном черновике | [#133](https://github.com/fukamatacob/spainish-reader-huider/issues/133) `ALPHA-TXT-IMPORT-CRASH-01` — **ACCEPTED WITH LIMITATIONS**, P1. **Принятый checkpoint Alpha [`c00fb57`](https://github.com/fukamatacob/spainish-reader-huider/commit/c00fb5713ee770340675f5fdaa56c0fd6421554b), tree `7eb012823576d4957f4be4f1ab8538d82a76a07f`**; evidence `51410c207a1742edfcef76a3f323559fd59fb7b4` / tree `97335d8fe408bfe3cdf430df4e31d054eacde80c`; ветка `fix/alpha-txt-import-crash-01`. Причина установлена: редактор импорта укладывал весь черновик в один layout, и выше 262 143 px (`Constraints`, 2^18−1) measure падал с `IllegalArgumentException`; порог наступал уже на 75–100 тыс. символов примерно при 5% действующего лимита, независимо от кодировки и числа абзацев. Исправление — `maxLines = 24` в `OutlinedTextField` (`ImportScreen.kt`), высота поля ограничена, весь текст доступен через прокрутку и сохраняется без усечения; единственное продуктовое изменение. Тесты: новый `ImportLargeDraftTest` 3/3 и существующие import-suite 31/31; baseline без фикса — 3/3 FAIL с исходным исключением. Ручная приёмка на реальном SAF: `source_text` совпадает с источником посимвольно (1 620 040 символов), 2 501 блок, снимок в `noBackupFilesDir` восстановлен целиком, `font_scale 1.5` без краха. Ограничения: первый тест сравнивает длину `EditableText`, а не полное равенство; проверка порядка блоков сама по себе не доказывает отсутствие пропусков; ручные проверки редактирования и прокрутки подтверждают лишь отсутствие краха; равенство снимка и повторное открытие не доказывают холодное восстановление процесса; CP1251 остаётся неподдерживаемой (используется CP1252 fallback с явным предупреждением); проверки на устройстве владельца не было; причинность SIGSEGV в `libhwui` не установлена; автосохранение при крахе не вводилось. Merge в main, релиз и публикация невозможны без отдельного решения TL. |
| Alpha: черновик импорта между запусками | [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20) `AUD-IMPORT-UX` — **ACCEPTED WITH LIMITATIONS**. Принято на checkpoint [`65c22fc`](https://github.com/fukamatacob/spainish-reader-huider/commit/65c22fc553f62728d91e49484b906fc1d76738fa), tree `32cb18757a6b745e6e997763fd0a014d5ecd5e0d`; ветка `development/alpha-import-draft-persistence-01`. Один приватный версионированный снимок черновика через `AtomicFile` в `noBackupFilesDir`, восстановление при следующем входе, достижимые из Library retry/discard, владение снимком по поколению. Тесты: Store + UI 35/35, import regression 16/16 — 51 успешный статус. Ограничения: черновик гарантируется после явного выхода, а не после каждого изменения; между commit и очисткой сохраняется окно межхранилищной неатомарности; при неудачной замене старый файл может сохраниться; очередь URI после discard остаётся неблокирующим замечанием. #20 остаётся OPEN по копиям дубликатов и остальному scope. |

## Исторические сведения и доказательства

Снимки от 30 ноября и 1 декабря 2026 г. и более ранние checkpoints.
Статусы в таблицах относятся к конкретному этапу и области проверки.
Предыдущие версии сохранены в Git.

### Сводка исторических checkpoints

- Направление: **Spanish → English**, SPEC v0.22. Русский эксперимент INT1
  остаётся архивом, не текущим требованием.
- Канонический публичный репозиторий:
  `https://github.com/fukamatacob/spainish-reader-huider`.
- Публичный `main` на момент миграции: `7bc85d2a94e4fff2b53b1439523ade6391170071`
  (старая, несвязанная история; не изменялась).
- Публичная рабочая ветка миграции: `work/public-repo-sync-01` — независимо
  **ACCEPTED**.
- Проверенный audit checkpoint: `audit/language-core-01` на
  `73a17053500bc125bbfac6ef96aa7750a40a0b32` (tree
  `9aea6fd2022195996212065515e573ca94dd9dd3`). Документальная ветка
  `work/roadmap-v2-docs` — `ee24cdb`; merge выполнен в
  `research/lexical-eval-freeze-01-r1` (`c72d754`), R2 продолжается в
  `research/lexical-eval-freeze-01-r2`. R1 остаётся отдельным **BLOCKED** и не
  входит в критический путь dict-xs/Bergamot.
- Приватный `fukamatacob/spainish-reader-huider-dev` сохранён как исторический;
  PRIVATE-GUARD и checkpoint-синхронизация больше не развиваются.
- 0.3.2 **не начата**. Никакая тестовая APK не объявляется принятой.
- Текущий `SimpleContextRanker`/`ContextualSenseSelector` — исторический
  baseline; word-specific WSD заморожен до сравнительного исследования готовых
  технологий.
- Лингвистический эксперимент `LEXICAL-BLIND-EVAL-01` **закрыт**: исполнение
  900 результатов принято, предварительная сравнительная оценка завершена.
  Кандидаты: A Native — основной, B SimAlign INT8 — альтернативный,
  C SimAlign FP32 — исключён. Производственная архитектура **не утверждена**;
  полноценная независимая оценка **BLOCKED** (нет человеческой проверки gold).
  Исторические desktop-эксперименты dict-xs/Bergamot на development-наборе
  выполнены и приняты ранее; новых desktop-прогонов не требуется.

## LANGUAGE CORE v1 — FROZEN (2026-12-06)

Владелец провёл практическое тестирование на Samsung Galaxy S25 Plus. Итог:
**Language Core v1 заморожен целиком**, разработка переходит в продуктовую фазу.

### Пользовательская оценка владельца

| Вопрос | Результат |
|---|---|
| Работает ли ядро на реальном телефоне | да |
| Достаточна ли скорость для чтения | да, по наблюдению владельца |
| Удобен ли автоматический перевод одним нажатием | да |
| Помогает ли контекстный перевод пониманию | да, по наблюдению владельца |
| Нужно ли срочно менять алгоритмы | оснований нет |
| Есть ли проблема интерфейса | да — popover раздут, занимает пол экрана |

Это оценка пригодности, не формальная оценка лингвистической точности.

### Решение TL

- Править popover **не в экспериментальной ветке**, а при объединении с Alpha.
- Модель popover: только контекстный перевод; словарный — при его отсутствии.
  Полная карточка: контекст, словарные значения, грамматика, инструменты обучения.
- Экспериментальную ветку отдельно больше не развивать.

### Статус направлений

| Направление | Статус |
|---|---|
| Разработка алгоритмического ядра v1 | **ЗАВЕРШЕНА** |
| Портирование на Android | **ЗАВЕРШЕНО** |
| Экспериментальная интеграция | **ЗАВЕРШЕНА** |
| Практическая проверка владельцем | **ПРОЙДЕНА С ЗАМЕЧАНИЯМИ** |
| Объединение с Alpha | предстоит |
| Интеграция с системой обучения | предстоит |
| Оптимизация интерфейса | предстоит |
| Независимая итоговая оценка языкового качества | предстоит |
| Production acceptance | предстоит |

### Что составляет Language Core v1

Bergamot (локальный нейросетевой перевод предложений), SimAlign INT8
(сопоставление слов), U-LONGEST (обнаружение многословных выражений),
Anchored (восстановление неполных соответствий и расширение контекстного
перевода), единый доменный контракт Language Core, интеграция с Reader и
обычным словарём, автоматический контекстный перевод при нажатии.

Checkpoints: `b577c6f` (UX-01 source), `150af7d` (evidence), `a9b4e9e`
(документальный), research-тег `lc-research-anchored-v1` = `c6ab0c5`.

Возвращаться к алгоритмам — только когда накопятся данные для определения
систематических проблем и измерения эффекта конкретных улучшений.

## LC-READER-UX-01 — автоматический контекстный перевод в Reader

| Поле | Значение |
|---|---|
| Статус | **ACCEPTED WITH LIMITATIONS** (TL, #136) |
| Ветка | `work/lc-reader-ux-01` |
| Source checkpoint | `b577c6ff6b256a9dd16a020b8cc182ffcb9a603d` |
| Evidence checkpoint | `150af7d75706a40cfe166e5b9921b8fa00338da3` |
| База | `64251f7109fe99e1c3066a5a31dd72e49f1da8f2` |
| Issue | [#136](https://github.com/fukamatacob/spainish-reader-huider/issues/136) — CLOSED |
| Принятая APK | `artifacts/lc-reader-ux-01/reader-huider-anchored-0.3.1-ux1-int1-arm64-debug.apk`, 478 807 742 B, SHA-256 `2d4ffb497cf1d50e268fc027b09da505b18adeb65b895ae85fb52f4360c1fb51` |
| applicationId | `net.awkay.spanishreader.integration.anchored` |
| Дифференциал | 19 файлов, +1546/−119 |

**Что принято:** обычный тап сам запускает один Anchored-запрос через
существующие request, валидатор, provider, ограниченную очередь и resident
runtime. Раскрытие полной карточки не повторяет inference, ручная кнопка
удалена. Контекстный перевод показывается первым в popover и вверху полной
карточки; словарь остаётся отдельным блоком и различим по происхождению.
Многословная единица подсвечивается по валидированным block-local UTF-16
offsets. Реальный English pack восстановлен из существующей локальной копии
без добавления в Git. Контекстный результат остаётся read-only: новых строк в
User DB нет.

**Проверки:** JVM experimental 248 / 0 failures / 1 skipped; JVM ordinary
app/core/llm/secure 188/109/3/29, 0 failures; instrumented targeted 36 и 15,
0 failures; обычная APK 26 642 703 B без экспериментальных entry;
`assembleRelease` эксперимента отсутствует; research-тег `c6ab0c5` и ветка
`ac4badd` не изменены.

**Ограничения приёмки:**

- геометрия и компактность popover требуют доработки;
- словарный блок перегружен;
- контекстный перевод остаётся read-only;
- полный Android test suite нестабилен (211 тестов, перемежающиеся падения
  несвязанных ActivityScenario/DB-teardown; воспроизводятся и на базе);
- независимой оценки языкового качества нет.

**Следующий этап:** практическое использование сборки владельцем; следующее
техническое задание формируется по недостаткам, найденным при обычном чтении.
Исследовательское ядро и алгоритмы **FROZEN**. Production adoption **NOT
AUTHORIZED**.

## ALPHA-LC-INTEGRATION-01 — единая Alpha и Language Core v1

| Поле | Значение |
|---|---|
| Статус | **READY FOR TL REVIEW** (#137) |
| Ветка | `development/alpha-lc-integration-01` |
| Merge | `159819553bc42a4684b5f6f5983ab04acf3d9f45`, tree `18b83ff6a06a7e7719b7087ebaa05aef90ee0215` |
| Родители | Alpha `4580d3ba82ea77bf38bfbd3804adb17672adb37f`; Language Core v1 `71903a03b11f9164a962d0b4bbdcdd6d58fa0090` |
| Issue | [#137](https://github.com/fukamatacob/spainish-reader-huider/issues/137) |
| Тестовая APK | `artifacts/alpha-lc-integration-01/reader-huider-alpha-lc-integration-0.3.1-ux1-int1-arm64-debug.apk`, 478 840 510 B, SHA-256 `70686913e5614a784ffb6d60ed143c3701f6a9a0198896734e49043c5438d110` |
| applicationId | `net.awkay.spanishreader.integration.anchored` |

Объединены принятая продуктовая Alpha и замороженный Language Core v1.
ReaderController основан на Alpha-lifecycle; автоматический контекстный
перевод перенесён в него, инвалидируется при `freezeForExit` и закрытии
Reader, не входит в очередь durable-записей и не ждёт устаревший native
вызов на UI thread; runtime не освобождается при переходе между документами.
Language Core подключён в обеих точках создания Reader: обычное открытие и
открытие сохранённого Vocabulary context; пассивный контекст lookup не
запускает.

Quick popover приведён к утверждённой компактной модели: один основной
перевод (48–56 dp для одной строки, не более двух строк и 96 dp, полный текст
в карточке), кнопка раскрытия сохраняет 48 dp. Anchored OK показывает только
контекстный перевод; Loading, ABSTAIN, ERROR и UNAVAILABLE используют
компактный словарный fallback; при AMBIGUOUS показывается только первый
ранжированный вариант, выбор остаётся в полной карточке.

Граница History/Vocabulary: popover только с Anchored не подтверждает
скрытый словарный кандидат; показанный fallback и полная карточка сохраняют
прежнее visibility-based acknowledgement; AMBIGUOUS не становится RESOLVED
без выбора; контекстный результат read-only и не создаёт записей.

Проверки: JVM Alpha+LC 248/109/3/29 без падений; Android ordinary Reader 61,
navigation/import/draft 58, encounters 23; Android experimental targeted 23
(engine smoke, lifecycle, compact presentation) и 28 (Vocabulary/Resume/Import).
Алгоритмические файлы идентичны `71903a0`. Обычная сборка 26 659 087 B без
экспериментальных entry; `assembleRelease` эксперимента отсутствует.
Известная нестабильность полного пакета в одном процессе и одного
import-теста в смешанном прогоне воспроизводится на базовой линии.

Ограничения: независимой оценки языкового качества нет; интеграция Anchored
с обучением — следующий отдельный этап; production adoption не авторизована.

## LC-READER-EXPERIMENTAL-01 — Anchored внутри Reader Huider

| Поле | Значение |
|---|---|
| Статус | **ACCEPTED WITH LIMITATIONS** (TL, #132) |
| Ветка | `work/lc-reader-experimental-01` |
| Продуктовая база | `f890dfd2c2352fa2cb50d04535fc5931b2960495` (tree `e3f9c61d`) |
| Принятый checkpoint | `4b440a20edcf9a3abca8732162dc34cfb676cc19` (tree `7f66cbca`) |
| Нормативная реализация | `f9c8e29b178ab76af0c44dce332886c73f7f2fa3` (#131) |
| Research-тег | `lc-research-anchored-v1` = `c6ab0c5` — не изменён |
| Issue | [#132](https://github.com/fukamatacob/spainish-reader-huider/issues/132) — CLOSED |
| Экспериментальная APK | локально `INT0/app/build/outputs/apk/debug/app-debug.apk`, 473 741 440 B, не публикуется |
| Обычная APK | 21 576 401 B, 0 элементов движка |
| Приватные записи | `experiments/06-integration/INT0/artifacts/lc-reader-experimental-01/` (gitignored) |
| Агрегат | `experiments/06-integration/INT0/evidence/lc-reader-experimental-01/summary.json` |

**Что принято:** Anchored Language Core подключён к реальному Reader Huider как
вторая реализация `LexicalLookupPort`. U-LONGEST восстановлен и работает на
поставляемом inventory. Запрос валидируется до inference. Непрерывная единица
возвращается одним span. Очередь ограничена одной выполняющейся и одной
ожидающей операцией. Lease покрывает загрузку и исполнение. Результат не
записывается в History/Vocabulary/User DB.

**Проверки на устройстве:** шесть назначенных случаев через `ReaderController`
с реальным `ReaderToken`; расширение span подтверждено на обоих случаях
SEMDEV-03 (SD03-0012 «of» → «of the», SD03-0026 «caused» → «exposed caused»);
JVM replay на захваченных intermediates совпадает по всем структурным полям;
246 JVM-тестов, 0 провалов; обычная сборка 188 тестов, 0 провалов.

**Практические характеристики:** холодная инициализация 7,71 с; медиана
прогретого запроса 66 мс; runtime assets 466 МБ; память после загрузки
≈ 832 МБ. Основное ограничение UX — первоначальная загрузка моделей.

**Ограничения приёмки:**

- TL самостоятельно не запускал Android и JVM-тесты; один capture проверен
  независимым вычислением.
- Сосуществование с настоящим English pack не проверено — на эмуляторе пакет
  отсутствует, coexistence проверен управляемой legacy-реализацией.
- Языковое качество и производительность на физическом устройстве не
  оценивались. Расширенный перевод SD03-0026 выглядит сомнительно, но алгоритм
  по одному известному случаю не меняется.
- `assumeTrue` в JVM replay может молча пропустить сравнение без capture; при
  приёмочном запуске отсутствие capture должно означать незавершённую проверку.

**Следующий этап:** практическое тестирование на Samsung S25 Plus — **READY FOR
OWNER APPROVAL**. Установка только после разрешения владельца, отдельным
приложением, без замены текущего Reader Huider. Production adoption **NOT
AUTHORIZED**.

## ANDROID-FEASIBILITY-01 — диагностическая APK

| Поле | Значение |
|---|---|
| Статус | **FUNCTIONAL VERIFICATION HANDOFF — ожидает review; owner practical-performance acceptance recorded separately** |
| Baseline | `1f865ef2ce824f31abf2c929e941ced1cc32a3cd` / tree `650907361f9c7087a57546fd5794f86f73da46e6` |
| Branch / worktree | `research/android-feasibility-01` / `worktrees/android-feasibility-01` |
| App ID | `net.awkay.spanishreader.diagnostic` (не production) |
| APK | `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-diagnostic-0.1.0-android-feasibility-01.apk`; SHA-256 `e6dba1f79c781d71f2b357dcdec0de0f80b3d0b89a42a1300781cc0ac7f8f45e` |
| Baseline protocol | Owner-adjusted ANDROID-FEASIBILITY-01; performance benchmarking cancelled by 2026-12-01 functional-verification task |
| Native | Bergamot `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`; NDK `28.2.13676358`; CMake `3.31.6`; arm64-v8a, 16 KB-page aligned |
| Configurations | A = Native + U-LONGEST; B-INT8 = + SimAlign INT8; B-FP32 = + SimAlign FP32 |
| Emulator export | `experiments/06-integration/ANDROID-FEASIBILITY-01/handoff/ANDROID-FEASIBILITY-01-EMULATOR-EXPORT.zip`; SHA-256 `68d58f933c6ba83c03552427ebcd9941dfd7a77f3376d0a9c9bdb1869bfffe8a` |

Historical emulator performance run (ARM64 API 36, `emulator-5554`): three
process-cold sessions, one 30-case warm run, one 17-case parity run and one
10-minute reading session per configuration. These performance measurements are
superseded by the technical lead's cancellation and are not functional evidence.

- Parity: **51/51 functional** (17/17 for each configuration); B-INT8 raw
  word-pair arrays matched 16/17, B-FP32 17/17, A uses native matrix extraction.
  The single B-INT8 raw-pair difference (`GEN-0097`) does not change status,
  selected span or primary translation.
- Warm p50/p95 total: A 49/103 ms; B-INT8 83/251 ms; B-FP32 135/277 ms.
- Cold init (first process / subsequent processes): A 937/536/505 ms;
  B-INT8 4484/2407/1609 ms; B-FP32 5351/2622/1781 ms. These are process-cold,
  not filesystem-cold, and are not physical-device results.
- Reading: A 46 taps / 0 errors; B-INT8 52 / 0; B-FP32 52 / 0; each ~600 s.
  PSS/`VmHWM`, frame/jank, thermal and battery indicators are in the export;
  unavailable values are marked unavailable.
- APK install/export/restart persistence/offline behavior verified on the
  emulator. The APK is local-only and is not published.

### Functional verification (2026-12-01)

- Android implementation checkpoint: `267b41ad535ae003198f119892aed2a9eb9c965a`
  / tree `01301f9086679a5ac412ac6d5c056587e891784c`.
- Owner-reported APK (practical performance only):
  `44ff12f24132f300f4ee5afc78f42a478782f91727a033ada7d95f6222b560a7`.
  Current arm64-only owner diagnostic APK:
  `e6dba1f79c781d71f2b357dcdec0de0f80b3d0b89a42a1300781cc0ac7f8f45e`.
- 104 cases (100 development + 4 synthetic), all three configurations, real
  Android inference: A **102/104** functional desktop parity; B-INT8 **103/104**;
  B-FP32 **103/104**. Selection/source offsets 104/104 for all.
- Individual differences: A `GEN-0023` MT, `GEN-0045` span/primary,
  `GEN-0069` MT/span; B-INT8/B-FP32 `GEN-0023` MT and `GEN-0069` MT/span.
  B-INT8 raw pairs 95/104; B-FP32 103/104. All differences are listed in the
  handoff; no aggregate substitution.
- Pairwise Android prediction differences: A/B-INT8 35, B-INT8/B-FP32 1
  (`GEN-0019`, matches desktop model difference), A/B-FP32 36.
- Tests: accepted Python suites 35+14+15 PASS; JVM tokenizer 441/441; no
  diagnostic Android instrumentation test sources existed; in-app 104-case
  parity harness used.
- Discovered harness defect **VERIFY-HARNESS-NPE-01**: malformed/empty parity
  case aborts the B/C harness with NPE after `Pipeline.process` returns ERROR.
  Reported, not silently fixed.
- Owner acceptance is practical-performance acceptance only, recorded by the
  technical lead, not independently verified and not functional evidence.

### FV-FIX-01 (2026-12-01)

- Review base: `a1a4bc427408fcdf75a3162a3e3ebb293cc4d5ef`.
- Android implementation fix commit: `a8a285450961f74fe14c7660842ec13f34abb6ae`
  / tree `0eac0e441b11dec03db2af19cc7517e22f815603`.
- Post-fix APK (104 cases): SHA-256
  `dbecbfbd5abcab67b03779b4b2131b9efc3163f15ecc39f5fb0b19499a407d0e`;
  edge/negative APK (114 cases): SHA-256
  `b80084f3c7344da5b3f23e5ff309dbe7c779f2512922d6b90281e83f17e16a1c`.
- Error contract: input/UTF-16 validation before substring; explicit A/B
  candidates initialized before early failure; candidate-level ERROR cleared of
  stale span/primary/reason; Native survives SimAlign failure; parity harness
  continues after failures. `VERIFY-HARNESS-NPE-01` closed.
- JNI: standard UTF-8 conversion (not Modified UTF-8), strict surrogate
  handling, explicit `source_text` equality check; supplementary/combining
  tests pass.
- Identity: mobile U-inventory projection SHA-256
  `3f5f94e3faca733fa25f7d586c461cdec842fca2f434d68192ce1532c0c4a18e` from
  accepted `inventory-U.json` SHA-256
  `89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae`
  (the earlier `07bf…` field was the 2.1 GB source DB, not the inventory JSON).
  The app verifies projection and manifest before use; `reference/project_inventory.py`
  reproduces it deterministically.
- Normalization: Android ICU full Unicode casefold after NFC, replacing the
  incomplete toLowerCase/replacement approximation.
- Build: `build_android.sh` path/SDK resolution fixed; pinned top-level commit and
  recorded submodule gitlinks are verified before building.
- Verification: 104-case A/B/C post-fix predictions are **identical** to the
  accepted current Android predictions (312/312 rows; 0 differences). Desktop
  parity remains A 102/104, B-INT8 103/104, B-FP32 103/104 with the known
  platform differences. Negative/edge suite 114 cases x 3 completed; no harness
  NPE; empty/invalid/surrogate-split inputs ERROR; B/C over-limit BPE fail
  closed while A stays OK; valid request after rejection OK.
- No performance testing added. Owner practical-performance acceptance remains
  separate and is not functional evidence.

### LEXICAL-BLIND-EVAL-01 execution readiness (2026-12-01)

- Accepted repo checkpoint: `f0dce073f463a100da23e2ebf2045a3ff0e4a7b8`.
- Accepted implementation checkpoint: `a8a285450961f74fe14c7660842ec13f34abb6ae`.
- Minimal input-only runner commit: `75a7cf27ca824a72653a606e0b0f5832163c0c5a`
  / tree `322bde2bf66f343a884a42663f107ff481cfd055` (only `MainActivity.java`,
  +155 lines).
- Frozen runner APK: SHA-256
  `7b28cf9c9d1bb3d27d444e7565ce8eb067448f06d9f658a6891e1c179c3f4bba`;
  package `net.awkay.spanishreader.diagnostic`; arm64-v8a.
- Input-only JSONL accepts exactly `case_id`, `sentence`,
  `tap.surface/start_utf16/end_utf16`; no expected outputs, references, labels
  or gold. Extra keys are rejected.
- Mapping: A → A; B-INT8 Candidate B → B; B-FP32 Candidate B → C. Native output
  is not substituted on SimAlign abstention/error; candidate-level fields stay
  explicit.
- Synthetic smoke: 4 accepted synthetic cases × 3 configurations = 12 records;
  all matched accepted Android records. Export ZIP:
  `…/handoff/lexical-blind-eval-01/synthetic-smoke-export.zip`, SHA-256
  `7c1eb0c7ebbefc4683f6a376b05377a45e4795c4bd79ccaa3023bba2a0e0c04c`.
- Evaluator runs the frozen APK, opens their private input via Android document
  picker, runs A/B/C and returns only the exported ZIP. The development agent
  does not receive the private input or gold.
- No blind dataset, gold, extra inference, tuning, candidate selection or
  performance testing was performed.

### LEXICAL-BLIND-EVAL-01 INPUT-FIX-01 (2026-12-01)

- Review base `08c470f01d9a285e1ebc4f38790c6b5f5913c19a`; input-only runner base
  `75a7cf27ca824a72653a606e0b0f5832163c0c5a`.
- Input-fix commit `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb` / tree
  `ef9e28c6e01ce96797dcb67bfebf010862ac1b1f`; 2 files, +190/−43.
- Frozen input-fix APK SHA-256
  `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`.
- The complete input file is validated before `ensureLoaded`/inference: strict
  standard UTF-8, exact keys/types, non-blank unique IDs, UTF-16 bounds and
  surrogate boundaries, exact tap surface, original-byte SHA-256. Any error
  rejects the whole batch with line diagnostics and zero inference.
- Candidate error counting uses `candidates.A` for A and `candidates.B` for
  B-INT8/B-FP32; top-level status is not used.
- Targeted invalid batches (surface, blank/duplicate ID, type, extra key,
  UTF-16 range, invalid UTF-8, surrogate split) were rejected with no
  measurements/results or model assets created. One targeted over-limit B-INT8
  case had top OK, Native A OK, SimAlign B ERROR, session errors=1.
- Four synthetic cases × A/B/C: 12/12 matched accepted Android records; export
  ZIP SHA-256 `1892eb16e77d0015736259b7f041066ba10bf57f2ef6ee4ee9ce8f41eb62c2f0`.
- `Export.java` inventory source hash corrected to
  `89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae`.
- Evaluator docs require clean install, private input/gold outside development
  access, and full export sent directly to the independent evaluator/lead.
- No 104/114 reruns, blind/gold access, performance testing or production changes.

- **Accepted 2026-12-01 by the technical lead.** Readiness and INPUT-FIX-01 are
  **ACCEPTED**; all three candidates remain frozen and eligible for independent
  linguistic evaluation. Accepted HEAD
  `a5b4e81b5a092b913871f56a84f9c325227bf8ed`; runner implementation
  `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb`; frozen APK SHA-256
  `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`.
  The exact APK is preserved at
  `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-input-fix.apk` and is
  not published publicly. No rebuild, duplicate or replacement is authorized.
  The technical lead owns the next evaluation stage; no private evaluation
  input, gold or prediction exports were accessed.

Technical constraints: the APK is ~1.0 GB because it embeds both accepted ONNX
models; the `cmdline-tools/latest` SDK directory was repaired minimally after a
`ClassNotFoundException`; no production app, model weights, tokenizer,
extraction algorithm or Android app integration was changed. Owner physical
testing on Galaxy S25 Plus is **not** authorized until independent review of
this first handoff.

### LEXICAL-BLIND-EVAL-01 CLOSEOUT (2026-12-01)

Эксперимент закрыт техническим руководителем; документальное обновление
разрешено. Исходные предложения, эталоны и предсказания в документацию и
репозиторий не включаются.

**Техническое исполнение — ACCEPTED.**

- Замороженная APK SHA-256
  `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`;
  package `net.awkay.spanishreader.diagnostic`; эмулятор `emulator-5554`,
  sdk_gphone64_arm64, Android 16 / API 36, arm64-v8a.
- Вход `HBE-300-input.jsonl`: 52 469 байт, SHA-256
  `5e9f5766f388572f1ed3fe9e0b0d1456ebf09d86279128148d4ec9c650d2b225`,
  300 уникальных случаев, координаты UTF-16 проверены.
- Данные приложения очищены (`pm clear`) до прогона; старые результаты
  сохранены вне приложения.
- Archive evidence: `HBE-300-EXECUTION-EVIDENCE.zip`, SHA-256
  `b572bc2928408ef1adf3229a8cd7dbe1b0ab57e1312e54edbbf65bfad4fafa92`;
  900 candidate-level записей, 0 технических ошибок.

**Результаты прогона (candidate-level status):**

| Конфигурация | Candidates | Записей | OK | ABSTAIN | ERROR |
|---|---|---:|---:|---:|---:|
| A — Bergamot Native + U-LONGEST | `candidates.A` | 300 | 291 | 9 | 0 |
| B — SimAlign INT8 ArgMax | `candidates.B` | 300 | 248 | 52 | 0 |
| C — SimAlign FP32 ArgMax | `candidates.B` | 300 | 248 | 52 | 0 |

Полный машинный перевод предложения совпал у всех трёх конфигураций во всех
300 случаях; различия возникают только на извлечении контекстного перевода.
INT8 и FP32 совпали по статусу и тексту в 290/300.

**Предварительная сравнительная оценка — COMPLETED (не финальная).**

Согласованное подмножество 150 случаев (блоки 02–04; после исправления одной
ошибки подсчёта):

| Кандидат | Полностью правильные | Частично | Неправильно | Отказ | Точность выданных |
|---|---:|---:|---:|---:|---:|
| A Native | 111 (74,0%) | 14 | 21 | 4 | 76,03% |
| B INT8 | 104 (69,3%) | 7 | 17 | 22 | 81,25% |
| C FP32 | 103 (68,7%) | 7 | 17 | 23 | 81,10% |

Знаменатель — 150 для каждого кандидата. Точность среди выданных ответов
считается от числа не-ABSTAIN: A 111/146, B 104/128, C 103/127.

Смешанная оценка всех 300 случаев (150 согласованных + 150 исходных
AI-разметок, поэтому предварительная): A 216/72,0%, B 201/67,0%,
C 200/66,7%; неправильные 45/30/30; отказы 9/52/52.

**Полноценная независимая оценка качества — BLOCKED.** Ограничения:
150 согласованных AI-эталонов и 150 несогласованных, человеческая проверка не
проводилась. Итоговый gold не сохранялся полностью по вине технического
руководителя; восстановление выполнено только из существующих файлов, задним
числом эталоны не создавались.

**Методология и допуск (решение владельца).** Оценивалась предварительно
замороженная реализация. Входная input-only выборка была **разрешена к
раскрытию техническому оператору** на этапе исполнения: без неё прогон
невозможен. Gold оставался **закрытым** для оператора на всём этапе: оператор
не запрашивал, не читал и не восстанавливал эталонные ответы. Это **не
полностью изолированный blind holdout**: независимость оценки опирается на
разделение ролей (оператор исполнения ≠ оценивающий), а не на физическую
изоляцию входных данных. Повторное использование этого корпуса как нового
закрытого holdout **запрещено**.

**Восстановление эталонов — ACCEPTED.** Доступно 210 случаев:
`HBE-block01-gold-draft.jsonl` (`ede032ed…cd53`, 60, статус
`AI_DRAFT_UNREVIEWED`), `HBE-block02-gold-reviewed.jsonl` (`500677db…1432`,
30), `HBE-block03-gold-reviewed.jsonl` (`8a36c919…f586`, 60),
`HBE-block04-gold-reviewed.jsonl` (`85e8884b…f25a`, 60). Блок
`HBE-0211..0300` (90 случаев) отсутствует: в переписке упомянут
`HBE-block05-gold-draft.jsonl` (33 338 байт, `cf6ae257…`), но файл не был
приложен. Дальнейшее восстановление прекращено.

**Решение по кандидатам:**

| Кандидат | Решение |
|---|---|
| A — Bergamot Native | Основной кандидат |
| B — SimAlign INT8 | Альтернативный кандидат |
| C — SimAlign FP32 | Исключён из приоритетного исследования |

Финальная производственная архитектура **не утверждена**. Большее число
правильных ответов у Native не признано победой: одновременно больше
неправильных. FP32 не показал преимуществ, оправдывающих ресурсы.

**Ключевой технический вывод:** ошибки делятся на (1) семантические ошибки
самого Bergamot, которые выравнивание не исправит, и (2) ошибки извлечения при
корректном MT. Разделение этих классов исследовали на ранее полученных 900 результатах
без новых прогонов, датасетов или изменений APK.

**Диагностика ошибок MT vs извлечения (агрегировано, 2026-12-01).** Пост-фактум
анализ 120 случаев, где хотя бы один кандидат не дал полностью правильный
перевод (смешанная AI-разметка; классификация выполнена техническим
руководителем после получения предсказаний; первичные оценки не менялись):
подходящий contiguous перевод уже есть в MT — 74 (61,7%), потеря значения
самим Bergamot — 34 (28,3%), неявный/распределённый перевод — 6 (5,0%),
неоднозначные — 6 (5,0%). Вывод: улучшение извлечения перспективнее немедленной
замены переводчика.

Отдельный дефект Native: в 17 из 291 выданных ответов границы извлечённого
фрагмента проходят внутри английского слова; у SimAlign INT8/FP32 таких случаев
0/248. Из этих 17: 12 неправильных, 1 частично правильный, 4 правильных.
Причина на уровне кода не установлена.

Ретроспективный потенциал комбинации A+B: хотя бы один правильный в 236/300
(78,7%), но политики автоматического выбора ответа нет; это не ожидаемая
точность гибрида.

На момент closeout предложено read-only исследование проекции английских
токенов/субтокенов Native в лексический span и выбор диапазона; затем отдельно
избыточные отказы SimAlign и границы устойчивых выражений. Изменения
реализации на момент записи не разрешались до установления системной причины. Покейсовая
разметка и приватные артефакты разработчику не передаются.

## Checkpoint сборки UX 0.3.1

| Поле | Значение |
|---|---|
| Source HEAD | `4772bb5204bc44c4683f6ee1ad5e17e1ee5cca58` |
| Source tree | `62b30d20837655baeefffcc29c885bdd1e131462` |
| Parent | `f73220a1f541e1f433d7b6e5ec0d93389114cc77` |
| Branch | `build/ux-031-ux1` |
| Worktree | `ReaderHuider/worktrees/ux-device-build-01` |
| Public working branch | `work/public-repo-sync-01` (ACCEPTED) |
| Audit baseline | `6f8a65c6fedc7f62b65ab9bacdf73ff89c1d1928` / tree `e7d4ebd…` |
| Audit branch / worktree | `audit/language-core-01` / `worktrees/audit-language-core-01` |
| Lexical-eval base | `0d7a28db094d1c87d72c39d96621c20ad15a3e19` / tree `9482d434c4f1a54a155f221e5bf9f368714391bf` |
| Lexical-eval branch / worktree | `research/lexical-eval-freeze-01-r2` / `worktrees/lexical-eval-freeze-01-r2` |
| Roadmap v2 docs | `ee24cdb`; merged in `c72d754` |
| Lexical-eval v2 data checkpoint | `c9eefaecbaadd5a03efac62bae27d65281f9f4ec` / tree `1f0aa650afe29b8b529d09bc0add3f4e9457ccf2` |
| R2 contract checkpoint | `3e2cc3d0ece64c5729e7db166423962c5e58b620` / tree `3d4285b285534f2097b6f9654021e3c77e429ebc` |

`4772bb5` — build metadata commit для тестовой APK `0.3.1-ux1-int1`
(`versionCode 5`). Source/build metadata приняты; независимая приёмка APK
**BLOCKED**, потому что бинарник не был передан reviewer. Физический D-test
владельца не выполнялся.

## Lexical evaluation development freeze

| Поле | Значение |
|---|---|
| Task | LEXICAL-EVAL-FREEZE-01-R2 |
| Dataset | `lexical-eval-dev-v2` — input **ACCEPTED FOR SMOKE**, unchanged |
| Data checkpoint | `c9eefaecbaadd5a03efac62bae27d65281f9f4ec` / tree `1f0aa650afe29b8b529d09bc0add3f4e9457ccf2` |
| R2 contract checkpoint | `3e2cc3d0ece64c5729e7db166423962c5e58b620` / tree `3d4285b285534f2097b6f9654021e3c77e429ebc` |
| Supersedes | `lexical-eval-dev-v1` — historical, `experiments/06-integration/LEXICAL-EVAL/v1/` |
| Cases | 120 occurrences: 109 single-word, 11 MWE; 97 unique sentences |
| Modes | 115 `tap_only`, 5 `given_span`; 6 tap-only MWE, 5 given-span MWE |
| Input SHA-256 | `55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725` |
| Gold draft | `74450ec93e76db250ffeff97337c743d953a333190ff41bc98a09b44e3af195d`; status **UNREVIEWED** |
| Historical v2 manifest | `e340a92640596e9fe7a20262f7d68977960acca83a01708220334ff37ffcdcb7`; preserved unchanged |
| Prediction contract v3 manifest | `7c438dfd3749ea68dfda2d0f1d0c59d82eb90b82798ba8611a07c4d40ec981f3` |
| Roadmap v2 merge | `c72d754` from `work/roadmap-v2-docs` `ee24cdb` |
| Source | Pedro Antonio de Alarcón, *El sombrero de tres picos* (1874), Spanish Wikisource; public-domain work, transcription CC BY-SA 4.0 |
| Status | **DATASET ACCEPTED FOR SMOKE; PREDICTION CONTRACT V3 READY FOR R2 REVIEW** |

R1 review outcome: Roadmap merge **ACCEPTED**, development v2 input **ACCEPTED
FOR SMOKE**, prediction/scoring contract **CHANGES REQUESTED**. R2 preserves the
v2 input/gold and corrects only the prediction/scoring contract:

- predicted English MT text/hash, raw alignment/HTML and extracted English spans
  are preserved even when English gold is absent;
- English alignment quality is `NOT_EVALUATED`, independent of whether a
  prediction span exists;
- predictions carry evidence only; `EXACT`/`PARTIAL`/`MISSING` are owned by the
  independent scoring schema;
- semantic validation enforces experiment/method, input-mode/source-kind,
  `OK` primary, offset bounds, span consistency, N/A reasons and no fabricated
  English spans for dict-xs/dictionary baseline;
- the leading-combining-mark regression check is restored in validator v3.

Gold — development draft, not verified gold and not a blind holdout. No
dict-xs, Bergamot, dictionary baseline or other model was run; Language Core,
Reader, User DB and WSD were not changed. R1 remains **BLOCKED** and decoupled.

Отчёт R2: `experiments/06-integration/LEXICAL-EVAL/v2/R2-REPORT.md`; review:
`.../v2/REVIEW-R2.md`; контракт: `.../v2/PREDICTIONS.md`; метрики:
`.../v2/METRICS.md`.

## Исторический снимок результатов

| Область | Зафиксированный результат | Evidence / ограничение |
|---|---|---|
| UX-D 0.3.1 R1 | Source review **ACCEPTED** | `f73220a`, tree `a4fe049`; 164 checks в R1 |
| UX-DEVICE-BUILD-01 | Source/build metadata **ACCEPTED** | `4772bb5`; APK `0.3.1-ux1-int1` |
| Тестовая APK `0.3.1-ux1-int1` | **NOT ACCEPTED** | Independent APK review **BLOCKED**: binary not supplied; physical D-test not run |
| Старая APK 0.3.1 | **NOT ACCEPTED** | `d92f01b2...f9871e`, versionCode 4; физический D-test pending/not performed |
| INT1 | **DEVICE TESTED — PARTIAL** | Old 0.3.1 D-test не завершён; product/APK review отсутствует |
| 0.3.2 | **NOT STARTED** | Scope-документ существует; реализация не начиналась |
| PoC 07 (lexical translation) | **EXECUTION ACCEPTED; PRELIMINARY EVAL COMPLETE; QUALITY ACCEPTANCE BLOCKED** | [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md); HBE-300: Bergamot Native, SimAlign INT8 и SimAlign FP32. Dict-xs измерялся отдельно на development-данных |
| Public repo migration | **ACCEPTED** | PUBLIC-REPO-SYNC-01; main не изменён |
| Language Core audit | Основной аудит завершён; **R1 BLOCKED** | LANG-ARCH-AUDIT-01, вариант A; исторические PoC 02/03 и лицензии ещё не приняты; не блокирует dev smoke dict-xs/Bergamot |
| Lexical eval v2 | **ACCEPTED FOR SMOKE; R2 CONTRACT READY FOR REVIEW** | LEXICAL-EVAL-FREEZE-01-R2; data checkpoint `c9eefae`; 109 single + 11 MWE; 115 tap-only + 5 given-span; gold `UNREVIEWED` |
| Prediction contract v3 | **READY FOR INDEPENDENT R2 REVIEW** | prediction/scoring split; predicted English spans preserved; 32 tests; input/gold unchanged |
| Lexical eval v1 | **HISTORICAL / CHANGES REQUESTED** | LEXICAL-EVAL-FREEZE-01 checkpoint `57eb430`; preserved unchanged under `v1/`; not for new experiments |
| ANDROID-FEASIBILITY-01 | **ACCEPTED** | FV-FIX-01 accepted; fix commit `a8a2854`; 104-case post-fix predictions identical to accepted Android; negative/edge suite complete; owner performance acceptance separate |
| LEXICAL-BLIND-EVAL-01 | **CLOSED — EXECUTION ACCEPTED; QUALITY EVAL BLOCKED** | 900 результатов принято; предварительная оценка 150 согласованных + 150 несогласованных AI-эталонов; gold recovery 210/300; финальная архитектура не утверждена |

## Технический прогон UX 0.3.1

На `4772bb5`, emulator `reader-poc01-s25` / Android 16, airplane mode:

```text
JVM:      core 86, app 19, llm 3, secure 29       = 137
Android:  core 21, app 39, secure 11              = 71
Итого:    208 tests, 0 failed, 0 skipped
```

`app` включает `ReaderControllerTest` 26, `RealPackReaderPathTest` 4,
`IntegrationFlowTest` 7, `ImportValidationTest` 2. Это технический результат,
не product acceptance.

В LANG-ARCH-AUDIT-01 на `6f8a65c` без ignored assets перезапущены
`:core:testDebugUnitTest` **86/86** и `:app:testDebugUnitTest` **19/19**
(105/105). Это selector/contract regression, не языковое качество. Real-pack
Android tests в audit checkout не перезапускались.

В LEXICAL-EVAL-FREEZE-01-R2 dataset validator v3: `OK`, distribution
120/109/11/115/5, `offset_selftest=PASS`; 32 positive/negative tests pass;
prediction CLI sample `OK`. Input/gold hashes не изменились. Модели не
запускались. Это проверка контрактов и данных, не языковое качество.

## Что реализовано

Модули: `:core`, `:app`, `:llm`, `:secure`.

- `:core` — Language Core, TSV English Pack, expressions, source-backed
  form→lemma/POS index, `WordAnalysis(Resolved | Ambiguous | Missing | Error)`,
  rule-based contextual selector, User DB v1, Reader domain.
- `:app` — Compose Reader, quick popover/Word Card, History, learning highlight,
  reading progress, offline preflight для explicit DeepSeek.
- `:llm` — DeepSeek client и mock contract.
- `:secure` — Android Keystore и secure LLM session.

UX R1 исправления: AMBIGUOUS highlight, выбор кандидата в bubble, session-bound
selection, доступ к FullCard через `More`, прокручиваемый длинный AI-ответ,
offline preflight без Loading/HTTP.

Language Core audit: текущий селектор использует expression/exact/folded lookup,
form-index fallback, word-specific правила и `ContextualSenseSelector`; это
rule-based historical baseline. Аудит: [LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md).
Ни один готовый NLP/WSD engine не выбран.

Архитектура: [docs/ARCHITECTURE.md](ARCHITECTURE.md). Старые документы
`experiments/06-integration/INT1/ARCHITECTURE.md` и `ACCEPTANCE.md` —
исторические, не действующий English contract.

## APK и данные

| Поле | Старая 0.3.1 | UX test build |
|---|---|---|
| Path (local, not in Git) | `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.1-int1-dprep.apk` | `ReaderHuider/artifacts/UX-DEVICE-BUILD-01/reader-huider-en-0.3.1-ux1-int1-dprep.apk` |
| SHA-256 | `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e` | `36ffeb99e39314d2851fe7fd453d386cf09948c586e0071e41479b5bb5c19847` |
| versionCode / versionName | `4` / `0.3.1-int1` | `5` / `0.3.1-ux1-int1` |
| Status | not accepted; D-test pending | not accepted; independent APK review blocked |

Актуальные правила обмена рабочими материалами и ограничения доступа —
в [регламенте](DEVELOPMENT_WORKFLOW.md#обмен-материалами).

## Снимок миграции GitHub и правила публикации

- `main` публичного репозитория не перезаписывался и не force-push-ился.
- Audit-ветка `audit/language-core-01` опубликована отдельно от `main` в ходе миграции.
- Публичный `main` и новая история **несвязаны**. Автоматический merge
  запрещён; смена default branch/слияние — решение владельца.
- Приватный репозиторий сохранён; он не является основным рабочим remote.
- Старые guard/snapshot-механизмы удалены из актуального tip; в истории Git
  они остаются как исторические артефакты. Новые guard-механизмы не создаются.
- В публичную ветку не входят APK, внешние словари/пакеты, blind holdout/gold,
  персональные тексты, секреты и старые PoC-ветки, не входящие в проверенную
  историю.

## Ограничения зафиксированных проверок

- Нет независимого human-reviewed лингвистического корпуса и проверенного blinded holdout; English labels — agent drafts. Будущий blind holdout/gold должен находиться вне доступа OpenCode; реальный изолированный evaluator ещё не подтверждён.
- 257/895 (~29%) Ambiguous и 635 Resolved — outcome counts, не доказательство
  правильности переводов.
- English C targets не были независимо pre-registered.
- Лицензии/provenance English Pack не разрешены; APK/данные не распространять.
- INT1 product/APK не имеет независимого code review; принят только R3.1
  source review harness/scorer и UX R1 source review.
- Старая 0.3.1 физически не проверена; live DeepSeek, API 26 и реальные
  измерения на S25 Plus не подтверждены.
- Тестовая APK `0.3.1-ux1-int1` не передана независимому reviewer; binary
  acceptance отсутствует.
- Публичный `main` содержит старую историю; решение о default branch, merge или
  замене main ещё не принято.
- Текущий Language Core содержит word-specific ветки, совпадающие с известными
  regression-примерами; generalization и WSD-качество не доказаны. Word-specific
  развитие заморожено.
- PoC 02/03 — исторические PARTIAL/NEEDS MORE EVIDENCE; их метрики получены на
  provisional synthetic corpus и не являются независимым подтверждением.
- Сравнения готовых кандидатов задокументированы для development и
  HBE-300. Production-решение требует gates [ADR-020](TECHNICAL_DECISIONS.md#adr-020).
  Раскрытые случаи допускаются только в разрешённой регрессии.
- Физический телефон не используется для массовой лингвистической оценки.
- Lexical eval v2 — 120 occurrences (109 single-word, 11 MWE) из одного
  литературного произведения XIX века; 97 уникальных предложений, 31 тип
  однословных целей, преимущественно существительные. Это smoke/development
  набор, не сбалансированный корпус и не доказательство финальной архитектуры.
  Gold draft `UNREVIEWED`, не blind holdout; accuracy до независимого review —
  provisional.
- LANG-ARCH-AUDIT-01 R1 publication остаётся **BLOCKED**: исходная история
  PoC 02/03 содержит производные dictionary snippets и historical gold/holdout;
  нужно отдельное owner/legal решение. R1 отделён от критического пути
  dict-xs/Bergamot и не блокирует development smoke.

## Обновление записи

При изменении проверенного checkpoint актуализируй входные ссылки и границы
проверки. Оперативные результаты, блокеры и решения остаются в Issue.
