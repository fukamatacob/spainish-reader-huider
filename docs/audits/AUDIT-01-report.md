# AUDIT-01 — фактическое состояние проекта и процесса разработки

**Дата аудита:** 29.11.2026  
**HEAD:** `458306c08d0eae494d66c62284cd7654b052f420`  
**Ветка:** `task/int1-language-core`  
**Worktree:** чистый (`git status` пуст)  
**Актуальный APK:** `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.1-int1-dprep.apk`  
**SHA-256 APK:** `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e`  
**versionCode / versionName:** `4` / `0.3.1-int1`

Аудит выполнялся только чтением. Код, тесты, документация, APK и PoC 02 не изменялись. Тестовые прогоны создали только ignored build-output; worktree остался чистым. Push, fetch, merge, reset и live-запросы не выполнялись.

## 1. Фактическое состояние проекта

| Параметр | Факт |
|---|---|
| Источник приложения | `experiments/06-integration/INT0` в текущем worktree |
| Модули | `:core`, `:app`, `:llm`, `:secure` |
| Языковое ядро | TSV English Pack + expressions + form index; `DelimitedLanguagePack`, `LocalLanguageCore`, `FormIndex` |
| User DB | SQLite v1, `USER_DB_VERSION = 1`; схема и helper не менялись с 0.3.0 |
| Reader | Compose, popover/Word Card, History, highlight, reading progress |
| AI | DeepSeek только по explicit action; offline preflight и Android Keystore |
| Последний APK | 0.3.1, 26 215 690 bytes |
| Статус INT1 | **DEVICE TESTED — PARTIAL**; физический D-test 0.3.1 **AUTHORIZED, PENDING** |
| Тесты в этом аудите | **149/149 PASS** на AVD Android 16 |
| Независимый code review INT1 | **не найден** |
| Независимый лингвистический gold | **не найден** |

APK 0.3.1 соответствует code checkpoint `62ffc75`. Разница `62ffc75..HEAD` — только три документа: `docs/ROADMAP-POC07-WSD.md`, `INT1/BACKLOG-ENGLISH-PACK.md`, `INT1/D-TEST-0.3.1.md`; исходники после сборки не менялись.

Фактическая реализация заметно опережает центральные документы состояния: в `docs/PROJECT_STATE.md` все PoC указаны как `NOT STARTED`, в `docs/TECHNICAL_DECISIONS.md` все строки — `NOT RUN`, а `docs/ARCHITECTURE.md` утверждает, что фактическая реализация не подтверждена.

## 2. Git и локальные ветки

### Remote и расхождение

- Remote: `https://github.com/fukamatacob/spainish-reader-huider.git`
- `origin/main`: `7bc85d2` (2026-11-27)
- `task/int1-language-core`: `458306c`, **137 коммитов ahead**, **0 behind** `origin/main`
- upstream у текущей ветки отсутствует
- локальная `main`: `43290a6`, **behind origin/main на 8**
- база INT1 `dcf9ec8` **не является предком `origin/main`**
- INT1-диапазон: `dcf9ec8..HEAD` — **32 коммита**
- локальных тегов нет
- remote-tracking ref только `origin/main`; отдельной review/INT1-ветки на remote нет. `git fetch` не выполнялся, поэтому remote-tracking может быть устаревшим.

### Локальные ветки

| Ветка | HEAD | Tracking / примечание |
|---|---|---|
| `main` | `43290a6` | behind `origin/main` 8 |
| `poc/01-donor-build` | `cac94de` | 2 коммита не в HEAD; worktree `main/` |
| `poc/02-dictionary` | `7696d52` | ahead `origin/main` 1; 1 коммит не в HEAD |
| `poc/03-contextual-nlp` | `52aeaa8` | 3 коммита не в HEAD |
| `poc/04-reader` | `56f2b17` | ahead `origin/main` 1; 1 коммит не в HEAD |
| `poc/05-integrations` | `00d11dc` | ahead `origin/main` 73; входит в HEAD |
| `task/integration-00-vertical-slice` | `dcf9ec8` | входит в HEAD |
| `task/int1-language-core` | `458306c` | текущая, без upstream |

Это не потерянные ветки: PoC 01–04 сохранены локально, но их последние коммиты не входят в текущий INT1 HEAD. `poc/05` и `integration-00` входят.

### Worktrees и незакоммиченное

- Всего **70 worktrees**: основной `main`, текущий INT1, `int1-old-fix-comparison`, `integration-00`, PoC 02–05 и **62 review-worktree**.
- Текущий worktree чистый.
- `int1-old-fix-comparison` (detached `79ead55`) содержит untracked `FinalUnseenEvaluationTest.kt`; файл **побайтно совпадает** с уже отслеживаемой версией в текущем HEAD. Уникальная работа не потеряна.
- `poc-05` содержит только `.DS_Store`.
- Review-worktree содержат untracked `REVIEW*.md` и evidence-каталоги — это ожидаемые артефакты ревью, не production-код.
- В `main`, `integration-00`, `poc-02`, `poc-03`, `poc-04` незакоммиченного production-кода нет.

### Последние 20 коммитов

```text
458306c 2026-11-29 docs(int1): record historical form-index threshold probe
5b77560 2026-11-29 docs(int1): separate pack coverage backlog from PoC 07
d65890d 2026-11-29 docs(int1): record 0.3.1 checkpoint SHA
62ffc75 2026-11-29 fix(int1): primary-only History, source-backed forms, offline diagnostics
ea3fd4c 2026-11-29 docs: record 0.3.0 device-test RCA and minimal fix plan
af14b21 2026-11-29 docs: record INT1 closure criterion and PoC 07 acceptance conditions
e1f1db0 2026-11-29 docs: roadmap PoC 07 WSD and 0.3.0 D-test sheet
fe03970 2026-11-29 INT1: fix contextual lemma/sense selection and build 0.3.0
8f744fa 2026-11-29 WIP: contextual selection, card alternatives and offline preflight
79ead55 2026-11-28 INT1: diagnose local homograph selection and propose fix plan
ffb9faa 2026-11-28 INT1: measure ordinary-text coverage and verify V3 update preservation
d2f6749 2026-11-28 INT1: document D APK asset reproducibility
4c7b318 2026-11-28 INT1: identify 24/24 as 05B Android, not INT1 core
d1a231b 2026-11-28 INT1: record stable D APK handoff path
20e9b17 2026-11-28 INT1: prepare English-only D APK and document pack selection
2715208 2026-11-28 INT1: clarify holdout rerun was test-only
b1c8cf2 2026-11-28 INT1: record strict candidate recall in English audits
f8bffdd 2026-11-28 INT1: filter proper-noun expressions and add unseen holdout 2
a251e8d 2026-11-28 INT1: record D preparation and coverage tool
c8b86e2 2026-11-28 INT1: meet C English selection targets with real expressions
```

### Unreachable objects

`git fsck --unreachable --no-reflogs` нашёл 4 unreachable commit:

- 3 старых дубля PoC 01 от 27.11;
- `6fe7ab6` — INT0 physical S25 report/anchor evidence от 28.11.

Содержимое физического отчёта присутствует в текущей истории через другие коммиты; уникальная потерянная задача не обнаружена. Blob-ы с APK, английским паком, моделями или ключами среди unreachable не найдены.

## 3. Состояние документации

Все перечисленные обязательные файлы существуют. Отсутствует только каталог `docs/tasks/`, на который ссылается `docs/DEVELOPMENT_WORKFLOW.md:31`.

| Документ | Состояние | Расхождение / доказательство |
|---|---|---|
| `AGENTS.md` | актуален как процесс | Сам по себе корректен, но ссылается на устаревший `PROJECT_STATE`; правила про секреты/эмулятор/телефон — строки 20–28 |
| `CLAUDE.md` | актуален | Импортирует `AGENTS.md`, отдельной копии нет |
| `SPEC.md` | направление актуально: v0.22, Spanish → English | §17.1 всё ещё содержит v0.20-фразу «Эксперименты не начаты» (`SPEC.md:750`); v0.21/v0.22 записи корректны |
| `docs/PROJECT_STATE.md` | **устарел** | датирован 27.11; все PoC `NOT STARTED`, база v0.20, локальное состояние «не подтверждено» (строки 3–4, 20–26), хотя есть 137 коммитов и APK 0.3.1 |
| `docs/DEVELOPMENT_WORKFLOW.md` | актуален как регламент | процесс review/checkpoint описан; `docs/tasks/` отсутствует |
| `docs/TECHNICAL_DECISIONS.md` | **устарел** | все 01–05E — `NOT RUN` (строки 8–16), хотя PoC 02–05 и INT0/INT1 реализованы; журнал не обновлён |
| `docs/POC_PLAN.md` | план актуален, статус устарел | v1.0, «ни один эксперимент не считается выполненным» (строки 3–4); 07 в план не добавлен; gate 01–05 не обновлён результатами |
| `docs/ARCHITECTURE.md` | **устарел** | «фактическая продуктовая реализация пока не подтверждена» (строки 3, 9–10), хотя модули и APK существуют |
| `docs/ROADMAP-POC07-WSD.md` | актуален как proposal | approved documentation, not started; gate сформулирован по 0.3.0; 0.3.1 ещё pending |
| `INT1/README.md` | **противоречив** | сверху «B2 complete, C is next», ниже C/D уже описаны; D только 0.3.0; ordinary 240/20; в конце «C2: wire provisional pack» (строки 3–5, 26–31, 109–113). Отдельно «Russian is primary» (строка 73) против SPEC v0.22 |
| `INT1/ACCEPTANCE.md` | исторический русский contract | rubric и gates говорят о Russian meaning (строки 17–20, 61–62, 121–123); English replacement в документе отсутствует |
| `INT1/ARCHITECTURE.md` | исторический русский/SQLite | «first offline Spanish–Russian Language Core» (строка 12), Russian meanings (22), SQLite pack (60); фактический English TSV/form-index не описан |
| `INT1/PACK-SELECTION.md` | актуален и честен | прямо фиксирует corpus-targeted pack, включение dev/holdout targets и inflated recall (строки 16–20, 66–82) |
| `INT1/ENGLISH-PACK.md` | актуален для C, но не для 0.3.1 | не упоминает form index 11.65 MB и 0.3.1; описывает pack/expressions только |
| `INT1/CHECKPOINT-C-EN.md` | устарел по метрикам | 87/13 и 44/22 (строки 18–24, 72–77); фактический audit — 88/12, в `FIX-RESULT.md:74` уже 88/12 |
| `INT1/FIX-RESULT.md` | исторический 0.3.0, но согласован с results | 88/12, 44/44, 22/22; текущий 0.3.1 имеет другие counts |
| `INT1/TEST-COUNT-AUDIT.md` | **устарел** | 44/44 core, 22/22 instrumentation (строки 7–9, 70–84); фактически core 47, app Android 26, всего Android 54 |
| `INT1/D-BUILD.md` | исторический 0.3.0 | корректно описывает только 0.3.0; 0.3.1 вынесен в `D-TEST-0.3.1.md` |
| `INT1/D-TEST-0.3.0.md` | исторический | PARTIAL; правильно ссылается на 0.3.1 |
| `INT1/D-TEST-0.3.1.md` | актуальный D-документ, но с ошибками счёта | 46/46 core vs фактические 47; 26/26 — только `:app`, не все Android-модули; 257/3 воспроизведено, но tracked `results/ordinary-text-audit.txt` всё ещё 240/20 |
| `INT0/README.md` | исторический INT0 | описывает V3 и старый implementation commit; не является текущим состоянием INT1 |
| `INT0/BACKLOG.md` | **противоречит SPEC v0.22** | строка 70: «quality **Russian** meanings (Russian is primary; English is optional)»; INT1 acceptance ниже также про русский |
| `docs/templates/TASK.md`, `HANDOFF.md`, `REVIEW.md` | актуальны | шаблоны процесса; REVIEW требует independent code reading, не только отчёт |
| `ReaderHuider/README.md` (вне Git) | **устарел** | утверждает активный PoC 05, HEAD `c1a1f855`, 34 review-worktree; фактически INT1, 70 worktrees и 62 review-dir |

Отдельно: `docs/TECHNICAL_AUDIT.md` — исторический аудит донора, AGENTS прямо предупреждает не считать его текущей SPEC. Это корректно.

## 4. Матрица исполнения договорённостей

Статусы: `DOCUMENTED`, `IMPLEMENTED`, `PARTIAL`, `NOT IMPLEMENTED`, `UNKNOWN`. Документирование и реализация оценены отдельно.

| # | Договорённость | Документирование | Реализация | Доказательства |
|---:|---|---|---|---|
| 1 | Запрет подгонки алгоритмов под известные примеры | **PARTIAL** | **PARTIAL** | Holdout-правила: `HOLDOUT.md:7–9`, `HOLDOUT-2-C.md:3–11`, `PACK-SELECTION.md:66–82`. Но `SimpleContextRanker.kt:52–230` содержит отдельные ветки для `banco`, `llama`, `guagua`, `ventana`, `abuela`, `quejas`, `fui`, `como`, `bajo` и др., совпадающих с corpus targets. Тесты `LocalLanguageCoreTest` проверяют именно эти ветки. Прямого доказательства умысла нет, но generalization не доказана |
| 2 | Разделение development / regression / independent holdout | **DOCUMENTED** | **PARTIAL** | `CORPUS-EN.md:9–10`, `HOLDOUT-2-C.md:7–11`, `PACK-SELECTION.md:16–20`. Есть 100 dev, 30 old holdout, 30 holdout-2, ordinary text. Но holdout-2 создан агентом и лежит в worktree; old holdout использован для expression fixes (`HOLDOUT-2-C.md:47–56`) |
| 3 | Независимая выборка недоступна исполнителю при разработке | **PARTIAL** | **NOT IMPLEMENTED** | `POC_PLAN.md:42` требует отдельный holdout; `CORPUS-EN.md:3` признаёт agent-draft labels. `holdout-en.tsv` и `holdout-en-2.tsv` доступны агенту в worktree; blinding/owner-held set отсутствует |
| 4 | Исключение известных примеров из независимой оценки | **DOCUMENTED** | **PARTIAL** | `ROADMAP-POC07-WSD.md:119–135` требует исключить known WSD inputs из independent holdout. Но `holdout-en.tsv` содержит `vino`, `banco`, `llama`, `fui`, `guagua`; `holdout-en-2.tsv` — `vino`, `banco`, `llama`, `bajo`, `como`. Это известные corpus/challenge targets |
| 5 | Переход от частных эвристик к WSD research в PoC 07 | **DOCUMENTED** | **NOT IMPLEMENTED** | `ROADMAP-POC07-WSD.md:3–5` — approved documentation, **not started**; кода/эксперимента PoC 07 нет |
| 6 | Эмулятор как основной стенд функционального тестирования | **PARTIAL** | **PARTIAL** | `AGENTS.md:22` различает Mac/эмулятор/телефон/live; `POC_PLAN.md:11` запрещает подменять замеры телефона эмулятором. Все Compose/Android-тесты гоняются на AVD; физический D-test остаётся отдельным |
| 7 | Минимизация ручного тестирования владельцем | **PARTIAL** | **PARTIAL** | Автоматизация покрывает Reader/Card/History/offline policy (`ReaderControllerTest`, `RealPackReaderPathTest`, `IntegrationFlowTest`), но `D-TEST-0.3.1.md:163–190` — 9 ручных шагов; финальный S25-прогон остаётся за владельцем |
| 8 | Независимое code review, не только отчёты | **DOCUMENTED** | **PARTIAL** | `DEVELOPMENT_WORKFLOW.md:42–51, 74–75, 85`; `templates/REVIEW.md` требует читать код и воспроизводить проверки. INT0 имеет Codex R1–R3; R4 **BLOCKED** квотой (`INT0/CHECKPOINT-B-D.md:5–7`, `REVIEW-INT0-D-R4.md`). Для INT1 отдельного code review нет |
| 9 | Обязательное документирование архитектуры/методологии | **DOCUMENTED** | **PARTIAL** | `DEVELOPMENT_WORKFLOW.md:20–32`; `TECHNICAL_DECISIONS.md` шаблон. Фактически центральные `PROJECT_STATE`, `TECHNICAL_DECISIONS`, `ARCHITECTURE` не обновлены; INT1 ARCHITECTURE/ACCEPTANCE остались русскими историческими |
| 10 | Проверяемые критерии завершения каждой задачи | **DOCUMENTED** | **PARTIAL** | `ACCEPTANCE.md` (русские gates), `D-TEST-0.3.1.md:193–209` (closure criterion), `POC_PLAN.md:70–74`. Но English C targets зафиксированы только в `CHECKPOINT-C-EN.md:16–27` после результатов; отдельного pre-registered English acceptance нет |
| 11 | Актуальные исходники доступны внешнему ревью | **DOCUMENTED** | **PARTIAL** | `DEVELOPMENT_WORKFLOW.md:8, 66`; source в Git, но 137 коммитов не опубликованы, task-ветка без upstream; pack/form-index/APK — ignored, внешний ревьюер не воспроизведёт сборку без переданных артефактов |
| 12 | Запрет считать задачу завершённой по самоотчёту | **DOCUMENTED** | **PARTIAL** | `DEVELOPMENT_WORKFLOW.md:51, 75`; `AGENTS.md:22`; INT1 статус оставлен **PARTIAL**, физический D-test pending. Но C acceptance и emulator PASS заявлены исполнителем; независимого verdict по INT1 нет |

## 5. Состояние тестовой инфраструктуры

### Фактический прогон в этом аудите

Команды (offline, JDK 21, AVD `reader-poc01-s25`, Android 16):

```bash
INT1_EN_PACK=... INT1_EN_EXPRESSIONS=... INT1_EN_FORMS=... \
INT1_CORPUS_EN=... INT1_ORDINARY_TEXT=... \
./gradlew --offline --no-daemon \
  :core:testDebugUnitTest :app:testDebugUnitTest \
  :llm:testDebugUnitTest :secure:testDebugUnitTest

./gradlew --offline --no-daemon \
  :core:connectedDebugAndroidTest \
  :app:connectedDebugAndroidTest \
  :secure:connectedDebugAndroidTest
```

| Модуль | JVM | Android | Результат |
|---|---:|---:|---|
| `:core` | 47 | 17 | PASS |
| `:app` | 16 | 26 | PASS |
| `:llm` | 3 | — | PASS |
| `:secure` | 29 | 11 | PASS |
| **Всего** | **95** | **54** | **149/149 PASS** |

Это расходится с `D-TEST-0.3.1.md:36`, где указано `46/46 core` и `26/26 instrumentation`:

- core фактически 47, а не 46;
- 26 — это только `:app`; ещё 17 core-Android и 11 secure-Android не входят в заявленный счёт;
- `TEST-COUNT-AUDIT.md` устарел: 44/22.

Без внешнего pack/corpus 14 core-тестов используют `assumeTrue` и пропускаются; активных остаётся 33. Это значит, что чистый checkout без ignored assets не проверяет реальное языковое качество.

### Что проверяют наборы

- `ReaderCoreTest` (8), `TxtImporterTest` (5) — документы, токенизация, импорт.
- `LocalLanguageCoreTest` (20) — синтетические паки и правила селектора.
- `RealPackSelectionTest` (8) — 12 известных regression-контекстов + `videos`, accent fold, artillery park.
- `EnglishPackAuditTest` (1) — 100-item dev corpus, печатает метрики; **не assert-ит качество**.
- `NaturalSelectionEvaluationTest`, `FreshNaturalEvaluationTest`, `FinalUnseenEvaluationTest` (по 1) — по 12 кейсов, только печатают Correct/Wrong/Ambiguous/Missing; ассертов на правильность нет.
- `OrdinaryTextAuditTest` (1) — 895 токенов, только counts.
- `HomographDiagnosisTest` (1) — диагностика.
- `ReaderControllerTest` (13), `RealPackReaderPathTest` (4), `IntegrationFlowTest` (7), `ImportValidationTest` (2) — Reader/Card/History/highlight/import/offline.
- `UserRepositoryTest` (17) — User DB, History, progress, миграционные ограничения.
- `Secure*` (29 JVM + 11 Android) — Keystore, секреты, сессии.
- `LlmMockContractTest` (3) — mock LLM.

### Тестовые данные и независимость

| Набор | Размер | Статус |
|---|---:|---|
| `corpus-en.tsv` | 100 | development, agent-draft English labels |
| `holdout-en.tsv` | 30 | старый holdout; использован для двух expression fixes; теперь diagnostic |
| `holdout-en-2.tsv` | 30 | создан после C-правил, но **до** 0.3.0 selector; agent-draft, доступен исполнителю |
| `corpus.tsv` / `holdout.tsv` | 100 / 30 | русский архив, historical |
| ordinary text | 895 токенов | owner-provided текст, не gold |
| synthetic `LocalLanguageCoreTest` | 20 тестов | известные примеры, проверяют конкретные ветки |

**Настоящей blinded/owner-held выборки нет.** `holdout-en.tsv` и `holdout-en-2.tsv` лежат в worktree; исполнитель их создал и видит. `PACK-SELECTION.md:18–20, 66–82` прямо признаёт, что target-слова dev/holdout включены в пак, поэтому candidate recall замкнут и потенциально завышен. `HOLDOUT-2-C.md:7–11` признаёт, что old holdout уже был испорчен диагностикой; holdout-2 — единственная поздняя проверка, но не независимая в смысле недоступности.

### JVM / эмулятор / физический телефон

- **JVM:** парсинг пака, form index, селектор, offline policy, error messages, импорт, модели Reader, User DB — только на Android (SQLite).
- **Android-эмулятор:** Compose Reader/Card, popover/Back/X/outside, History/highlight, import, offline injection, User DB constraints, Keystore. Именно здесь проходит основной functional gate.
- **Физический S25 Plus:** Samsung airplane mode/Wi-Fi/telephony behavior, реальный DNS/route до DeepSeek, фактическая геометрия касания/шрифты/поворот, реальная производительность и peak memory, установка поверх 0.3.0 с сохранением данных, долгая сессия. Это не заменяется AVD.

### Автоматизация D-test

Уже есть:

- Compose-тесты `IntegrationFlowTest`, `ReaderControllerTest`, `RealPackReaderPathTest`;
- `UserRepositoryTest` для DB/History;
- `OfflinePolicyTest` / `LlmErrorPresenterTest`;
- `device-smoke/verify_official_set.py` и `push_and_install.sh`;
- `research/build_english_pack.py`, `english_audit.py`, `coverage_probe.py`;
- Gradle-команды для всех модулей.

Но `device-smoke` привязан к SHA V3 `2e64f912…` и отказывается работать с эмулятором; для 0.3.1 его нужно обновлять. Существующий D-test 0.3.1 можно автоматизировать на AVD на 6–7 из 9 шагов: install/update, sample import, known words, History/highlight, `videos`, offline policy. Реальный S25 network stack и финальная приёмка остаются ручными.

### Критические непокрытые сценарии

- независимая человеческая семантическая оценка 635 Resolved;
- blinded holdout, недоступный исполнителю;
- реальный DeepSeek success/timeout (live не разрешён);
- физический airplane mode и Samsung Wi-Fi behavior;
- API 26/migration на старом Android;
- лицензионная пригодность English Pack;
- полный 0.3.1 D-test на S25;
- integrated gate всех модулей (в отчётах 0.3.1 его не было, хотя в этом аудите он пройден).

## 6. Риски подгонки алгоритмов

### Установленные факты

1. `SimpleContextRanker.kt:52–230` содержит явные ветки для конкретных слов: `banco`, `como/cómo`, `bajo`, `llama`, `fui`, `guagua`, `no`, `tranquilo`, `ventana`, `abuela`, `quejas`, `sí`, `ya`, `por`, `muy`, `hay`, `nada`, `nadie`, `ni`, `mientras`, `mucho`, `a`.
2. Многие из этих слов входят в `corpus-en.tsv`/`corpus.tsv` и в challenge set `POC_PLAN.md:42`.
3. `LocalLanguageCoreTest` использует синтетический пак и проверяет именно эти ветки; это unit-тесты правил, а не независимая проверка поведения.
4. `PACK-SELECTION.md:18–20` включает target-слова development и holdout в English Pack; `:66–82` прямо говорит, что recall на этих наборах замкнут и потенциально завышен.
5. `holdout-en.tsv` использован для обнаружения/исправления двух expression-багов (`HOLDOUT-2-C.md:47–56`); после этого он diagnostic, не independent.
6. `holdout-en-2.tsv` создан агентом после C-правил, но **до** коммита 0.3.0 selector `fe03970`; файл был доступен при разработке 0.3.0. Доказательств его использования для настройки нет, но независимость недоказуема.
7. `NaturalSelectionEvaluationTest`, `FreshNaturalEvaluationTest`, `FinalUnseenEvaluationTest` используют одни и те же шесть семейств (`vino`, `mujer`, `música`, `familia`, `parque`, `juntos`), по 12 кейсов; тесты только печатают результаты, не assert-ят их.
8. `EnglishPackAuditTest:171–175` считает совпадение через `actual.contains(wanted)`, то есть возможен мягкий/подстрочный зачёт; labels — agent-draft.
9. `ContextualSenseSelector.kt:509–546` содержит семантические списки `PERSON_WORDS`/`RELATION_WORDS`/`TECHNICAL_WORDS`, включая `wife`, `musician`, `family`, `artillery`, `ammo`; это общие классы, но они явно сформированы вокруг проверяемых случаев. Комментарии упоминают `música` и `parque de artillería`.

### Что не доказано

- Нет доказательства намеренной утечки тестов или «читерства»; документы сами раскрывают corpus-targeted pack и диагностический статус old holdout.
- Нет доказательства, что все word-specific ветки являются подгонкой; часть из них — разумные общие правила для закрытых классов и типовых конструкций.
- Нет доказательства, что `vino → venir` реализован специальным правилом; `FIX-RESULT.md:22` утверждает обратное, и `SimpleContextRanker` не содержит ветки `vino`.
- Нет доказательства, что holdout-2 использовался для настройки 0.3.0. Установлено только, что он был доступен.

### Оценка

Риск подгонки **высокий для языковых claims** и **средний для engineering fixes**:

- History/highlight/form-index/offline — проверяются независимыми по смыслу тестами и DB constraints; риск ниже.
- 100% precision на 100-item corpus и 27/27 на holdout-2 нельзя считать обобщением: пак замкнут на target-слова, labels agent-draft, holdout не blinded, тесты качества не assert-ят.
- `LocalLanguageCoreTest` и word-specific rules — это regression harness, а не доказательство WSD-качества. Это подтверждает необходимость PoC 07.

## 7. Незавершённые и потенциально потерянные задачи

### Блокирующие

1. **Физический D-test 0.3.1** — authorized, pending. INT1 остаётся `DEVICE TESTED — PARTIAL`.
2. **Независимый code review INT1** — не выполнялся. INT0 R4 был BLOCKED по квоте; INT1 не имеет отдельного review.
3. **Синхронизация центральных документов** — `PROJECT_STATE`, `TECHNICAL_DECISIONS`, `ARCHITECTURE` не отражают фактическое состояние.
4. **Лицензии/provenance English Pack** — distribution не разрешена; APK содержит производные данные.

### Важные, не блокирующие code review

5. **0.3.1 raw evidence**: tracked `results/ordinary-text-audit.txt` всё ещё 240/20; в D-TEST указано 257/3. Нужен сохранённый raw result.
6. **English acceptance**: `ACCEPTANCE.md` остался русским; English C targets зафиксированы только в `CHECKPOINT-C-EN.md` после результатов. Нужен pre-registered English contract.
7. **Blinded holdout**: отсутствует; holdout-2 доступен исполнителю и создан им.
8. **Тестовый scope**: D-TEST считает 26 app-Android, но не 17 core-Android и 11 secure-Android; `TEST-COUNT-AUDIT` устарел.
9. **PoC 07** — documentation only, not started. Это ожидаемо, не потеря.
10. **Pack backlog** — future coverage on independent corpus; не начинать вручную.

### Ветки/артефакты

- PoC 01–04 имеют коммиты, не входящие в INT1 HEAD; они сохранены локально, но не опубликованы. Это не потеря, а отдельные эксперименты.
- `int1-old-fix-comparison` содержит untracked `FinalUnseenEvaluationTest.kt`, идентичный текущему; уникальной работы нет.
- Unreachable commits — дубли PoC 01 и один superseded INT0 report; уникальной задачи не найдено.
- Root `ReaderHuider/README.md` и review-count устарели; `docs/tasks/` отсутствует.

## 8. Расхождения между документацией и реализацией

По убыванию серьёзности:

1. **`PROJECT_STATE` vs реальность.** Все PoC `NOT STARTED`, база v0.20, «локальное состояние не подтверждено»; фактически 137 коммитов, PoC 01–05, INT0, INT1, APK 0.3.1.  
2. **`TECHNICAL_DECISIONS` vs реальность.** Все 01–05E `NOT RUN`; фактически есть реализации и тесты.  
3. **`ARCHITECTURE` vs реальность.** «Реализация не подтверждена»; фактически есть 4 модуля, Language Core, User DB v1, Reader, offline LLM, APK.  
4. **`INT1/README` внутренне противоречив.** «C is next» и одновременно C/D описаны; «Russian is primary» против SPEC v0.22; D только 0.3.0; ordinary 240/20; Next — C2, хотя C/D уже сделаны.  
5. **`INT1/ACCEPTANCE` и `INT1/ARCHITECTURE` — русские исторические документы.** Они помечены historical note, но README ссылается на них как на актуальные checkpoint-документы; English acceptance/architecture отсутствуют.  
6. **`INT0/BACKLOG.md:70`** требует «quality Russian meanings (Russian is primary)», что прямо противоречит SPEC v0.22 и текущему English Pack.  
7. **`CHECKPOINT-C-EN` vs `FIX-RESULT`/results.** 87/13 и 44/22 против 88/12; текущий audit воспроизводит 88/12.  
8. **`TEST-COUNT-AUDIT` и `D-TEST-0.3.1` vs фактический прогон.** 44/22 и 46/26/16 против 47 core, 26 app, 17 core-Android, 11 secure-Android; фактический total 149/149.  
9. **0.3.1 evidence vs D-TEST.** D-TEST заявляет 257/3, но tracked `results/ordinary-text-audit.txt` содержит 240/20 от 0.3.0.  
10. **`SPEC.md:750` и `POC_PLAN.md:3–4`** всё ещё говорят «эксперименты не начаты», хотя это исторические формулировки v0.20, а v0.22 уже принята.  
11. **Root README** утверждает активный PoC 05, HEAD `c1a1f855`, 34 review-worktree; фактически INT1, `458306c`, 70 worktrees/62 review.  
12. **`device-smoke` scripts** привязаны к V3 SHA `2e64f912…` и не подходят для 0.3.1; это осознанно исторический пакет, но автоматизация D-test для 0.3.1 отсутствует.

## 9. Готовность к независимому code review

### Что предоставлять

- **Code checkpoint:** `62ffc75` — P1/P2 fixes и APK 0.3.1.
- **Текущий HEAD:** `458306c` — только документация после сборки.
- **INT1 range:** `dcf9ec8..458306c`, 32 коммита.
- **Полный branch range:** `origin/main..HEAD`, 137 коммитов; `origin/main` = `7bc85d2`.
- База `dcf9ec8` **не опубликована** и не является предком `origin/main`; ветка, собранная только из INT1-коммитов поверх старого main, не будет воспроизводимой.

### Безопасный вариант публикации

1. Получить явное разрешение владельца на публикацию review-ветки.
2. Создать ветку от точного HEAD, например `review/int1-0.3.1-458306c`, без rebase/squash.
3. Push только tracked source/docs; **не добавлять** ignored English Pack, form index, expressions, APK, Russian archive, owner TXT.
4. В `REVIEW.md`/manifest указать: диапазон `dcf9ec8..458306c`, SHA APK, SHA/размер внешних assets, команды сборки и то, что assets передаются отдельным разрешённым каналом.
5. Если публичный GitHub нежелателен — передать `git bundle` или приватный архив с тем же HEAD; не публиковать APK и pack.
6. Reviewer должен сначала прочитать код и воспроизвести тесты, затем сравнить с отчётами; REVIEW не заменяет owner approval.

### Риски публикации

Проверено:

- в Git нет APK/AAB/моделей/English Pack/Russian pack; packs/form-index/expressions ignored;
- в истории нет blob > ~385 KB; крупнейшие — screenshots и baseline JSONL;
- tracked secret-like файлы — только `SecretEnvelope`/`synthetic-secrets.json` (тестовый fixture), реальных ключей по pattern-поиску не найдено;
- `local.properties`, `.env`, keystore, private keys не отслеживаются;
- лицензионно-неразрешённые assets отсутствуют в Git, но APK с ними существует вне Git — **не публиковать APK**;
- репозиторий публичный: публикация review-ветки откроет все 137 коммитов и внутренние документы PoC 01–05, поэтому нужно отдельное разрешение.

### Вердикт по готовности

- **К предварительному code review:** готово; код и тесты доступны, 149/149 PASS.
- **К финальному acceptance review:** не готово; центральные документы устарели, English acceptance не pre-registered, independent holdout отсутствует, INT1 не имеет независимого verdict, физический D-test pending.
- **К распространению:** не готово; лицензии/provenance English Pack не разрешены.

## 10. Рекомендации и блокеры

### Блокеры

1. Физический S25 Plus D-test 0.3.1 и отчёт владельца.
2. Независимый code review INT1; R4 INT0 остаётся BLOCKED.
3. Синхронизация `PROJECT_STATE`, `TECHNICAL_DECISIONS`, `ARCHITECTURE` и INT1-документов.
4. Лицензионное решение по English Pack/APK.
5. Отсутствие blinded/human-reviewed holdout для языковых claims.

### Рекомендации по порядку

1. **Сначала документация:** координатору обновить центральные документы по фактам этого аудита; пометить `INT1/ACCEPTANCE.md`, `INT1/ARCHITECTURE.md`, `INT0/BACKLOG.md` как historical/archived; исправить counts и 0.3.1 raw evidence. Это не входит в текущий аудит и не выполнено.
2. **Затем физический D-test 0.3.1** по 9 шагам; не менять код/APK до результата.
3. **Параллельно подготовить review:** ветка/бандл от `458306c`, диапазон `dcf9ec8..458306c`, manifest внешних assets, без APK/pack.
4. **После D-test:** решить, закрывать ли INT1 как Engineering Validation Complete; языковое качество не закрывать — 257/895 (~29%) Ambiguous и возможные ошибки среди 635 Resolved остаются PoC 07.
5. **Для PoC 07:** не добавлять новые word-specific правила; сделать отдельный development/independent corpus, human review, blinded holdout, исключить известные cases.
6. **В CI/gate:** гонять все модули (`core`, `app`, `llm`, `secure`, Android), а не только app; сохранять raw results.

## Команды, использованные в аудите

```bash
git rev-parse --abbrev-ref HEAD
git rev-parse HEAD
git status --porcelain=v2 --branch
git remote -v
git branch -a -vv
git worktree list --porcelain
git rev-list --left-right --count origin/main...HEAD
git rev-list --left-right --count main...origin/main
git merge-base origin/main HEAD
git log -20 --date=short --pretty='%h %ad %s'
git log --oneline HEAD..<branch>
git fsck --unreachable --no-reflogs
git rev-list --objects --all | git cat-file --batch-check=...
git diff --stat 62ffc75..HEAD
./gradlew --offline --no-daemon ... (все JVM и Android-модули)
```

Окружение тестов: JDK 21, Gradle offline, Android SDK, AVD `reader-poc01-s25`, Android 16, ARM64 emulator; внешние ignored assets English Pack предоставлены.

## Изученные файлы

- Корень: `AGENTS.md`, `CLAUDE.md`, `SPEC.md`.
- `docs/`: `PROJECT_STATE.md`, `DEVELOPMENT_WORKFLOW.md`, `TECHNICAL_DECISIONS.md`, `POC_PLAN.md`, `ARCHITECTURE.md`, `ROADMAP-POC07-WSD.md`, `templates/REVIEW.md`, `templates/TASK.md`, `templates/HANDOFF.md`.
- INT1: `README.md`, `ACCEPTANCE.md`, `ARCHITECTURE.md`, `LANGUAGE-DIRECTION-CORRECTION.md`, `PACK-SELECTION.md`, `ENGLISH-PACK.md`, `CORPUS-EN.md`, `HOLDOUT.md`, `HOLDOUT-2-C.md`, `CHECKPOINT-C-EN.md`, `TEST-COUNT-AUDIT.md`, `FIX-RESULT.md`, `D-BUILD.md`, `D-TEST-0.3.0.md`, `D-TEST-0.3.1.md`, `RCA-DTEST-0.3.0.md`, `FIX-PLAN.md`, `BACKLOG-ENGLISH-PACK.md`, `results/*`.
- INT0: `README.md`, `BACKLOG.md`, `CHECKPOINT-B-D.md`, `REVIEW-INT0-A-R9.md`, `device-smoke/README.md`, `device-smoke/verify_official_set.py`, `device-smoke/push_and_install.sh`.
- Код: `AppContainer.kt`, `ReaderController.kt`, `ReaderScreen.kt`, `LlmCoordinator.kt`, `NetworkStatus.kt`, `OfflinePolicy.kt`, `SimpleContextRanker.kt`, `ContextualSenseSelector.kt`, `DelimitedLanguagePack.kt`, `FormIndex.kt`, `LanguageModels.kt`, `UserDatabase.kt`, `UserRepository.kt`.
- Тесты: `ReaderCoreTest`, `TxtImporterTest`, `LocalLanguageCoreTest`, `RealPackSelectionTest`, `EnglishPackAuditTest`, `OrdinaryTextAuditTest`, `Natural/Fresh/Final` evaluation tests, `ReaderControllerTest`, `RealPackReaderPathTest`, `IntegrationFlowTest`, `ImportValidationTest`, `UserRepositoryTest`, `OfflinePolicyTest`, `LlmErrorPresenterTest`, secure tests.
- Артефакты/ревью: APK 0.3.1, `reviews/ReaderHuider-int1-*`, `reviews/ReaderHuider-review-int0-d-r4-final`.

## Ограничения аудита

- Только чтение; код, тесты, документация, APK и PoC 02 не изменялись.
- Физический S25 Plus не использовался; выводы о нём основаны на документах/коде, а не на новом прогоне.
- `git fetch` не выполнялся: состояние remote-tracking может быть устаревшим.
- Live DeepSeek/платные запросы не выполнялись.
- Независимая лингвистическая проверка не проводилась.
- Runtime-проверка обновления 0.3.0 → 0.3.1 в этом аудите не перезапускалась; подтверждено только отсутствие изменений схемы/helper с 0.3.0 и наличие отчёта D-TEST.
- Тестовые прогоны выполнены на AVD, не на S25 Plus.
- Аудит не устраняет найденные расхождения; исправления должны быть отдельным заданием технического руководителя.
