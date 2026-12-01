# Журнал технических решений

Дата создания: 27 ноября 2026 г.
Основание: [SPEC.md](../SPEC.md), [POC_PLAN.md](POC_PLAN.md). Это журнал
результатов экспериментов, а не утверждение, что эксперименты выполнены.

> **POST-AUDIT-01 — 29.11.2026.** Таблица ниже сохранена как исходная запись
> 27.11.2026 со статусами `NOT RUN`; она не переписывается. Фактические
> статусы после локальных экспериментов и INT1 0.3.1 приведены в разделе
> «Текущие статусы». Запись не означает owner approval, независимое ревью или
> разрешение на распространение данных.

## PUBLIC-REPO-SYNC-01 — 30.11.2026

**Основание:** решение владельца от 29.11.2026 о едином публичном репозитории,
стандартном Git workflow, push после каждой итерации, актуальной документации и
независимом holdout вне доступа OpenCode.

**Решение:**

- Публичный `https://github.com/fukamatacob/spainish-reader-huider` — основной
  рабочий репозиторий актуальных исходников, тестов, скриптов и документации.
- Приватный `fukamatacob/spainish-reader-huider-dev` сохранён как исторический;
  новые checkpoint-синхронизации в него не развиваются.
- Обычный цикл: task → implementation → commit + push в рабочую ветку → отчёт →
  независимый review → решение владельца → следующий task.
- Push в рабочую ветку не означает ACCEPTED или merge. Merge в `main`, смена
  default branch и изменение GitHub settings — отдельное решение владельца.
- Документация обновляется вместе с изменениями; устаревшие сведения о GitHub,
  APK и D-test исправляются.
- PRIVATE-GUARD и специальные механизмы checkpoint-синхронизации больше не
  развиваются. Их файлы удалены из актуального tip миграционным коммитом;
  исторические коммиты сохраняют их для аудита. Новые guard-механизмы не
  создаются.
- Development/regression тесты доступны исполнителю. Blind holdout и gold
  находятся вне доступа OpenCode; исполнитель не ищет и не публикует их.
- Новые инфраструктурные задачи не начинаются без продуктового обоснования.

**Фактическое состояние на момент записи:**

- `main` публичного репозитория: `7bc85d2a94e4fff2b53b1439523ade6391170071` —
  не изменён; история несвязана с новой рабочей веткой.
- Новая рабочая ветка: `work/public-repo-sync-01`; точный head фиксируется в
  отчёте PUBLIC-REPO-SYNC-01.
- UX-D 0.3.1 R1 source review: **ACCEPTED** (`f73220a`).
- UX-DEVICE-BUILD-01 source/build metadata: **ACCEPTED** (`4772bb5`).
- APK `0.3.1-ux1-int1`: собрана, SHA-256
  `36ffeb99e39314d2851fe7fd453d386cf09948c586e0071e41479b5bb5c19847`;
  **не принята**. Independent APK review **BLOCKED** отсутствием бинарника у
  reviewer; физический D-test не выполнялся.
- Старая APK 0.3.1 (`d92f01b2...f9871e`, versionCode 4) остаётся неизменной и
  **не принятой**; её физический D-test не завершён.
- 0.3.2 **не начата**.

**Ограничения:** APK, English Pack, expressions, form index, dictionary DB,
пользовательские тексты, holdout/gold, screenshots и logs не публикуются.
Лицензии/provenance English Pack не разрешены. Публичный `main` имеет старую
историю; merge/default branch требует отдельного решения владельца.

## LANG-ARCH-AUDIT-01 — 30.11.2026

**Основание:** стратегия лингвистического движка, утверждённая владельцем
29.11.2026. Это аудит существующего кода и исторических PoC, не реализация
нового алгоритма.

**Baseline:** `6f8a65c6fedc7f62b65ab9bacdf73ff89c1d1928` / tree
`e7d4ebdb4f503f8524df94b8041b1871fe2ebfee`, ветка
`audit/language-core-01`. Kotlin-код, алгоритмы, User DB schema, словари,
модели и зависимости не менялись.

**Фактические выводы:**

- Текущий Language Core — rule-based pipeline: токенизация, exact/folded TSV
  lookup, source-backed form→lemma/POS fallback, expressions, затем
  `SimpleContextRanker` и `ContextualSenseSelector`.
- `SimpleContextRanker` содержит word-specific ветки для `banco`, `como/cómo`,
  `bajo`, `llama`, `fui`, `guagua`, `no`, `tranquilo`, `ventana`, `abuela`,
  `quejas`, `sí`, `ya`, `por`, `muy`, `hay`, `nada`, `nadie`, `ni`,
  `mientras`, `mucho`, `a`. Они имеют приоритет над общим селектором.
- `LocalLanguageCoreTest` проверяет многие из этих веток на тех же
  предложениях, которые задают cues; это regression harness, не независимое
  доказательство WSD-качества. Часть веток (`quejas`, `sí`, `ya`, `por`,
  `muy`, `hay`, `nada`, `nadie`, `ni`, `mientras`, `mucho`, `a`) не имеет
  прямого текущего unit-теста.
- English Pack — corpus-targeted subset: 18,291 forms, 80,244 meaning rows,
  9,023 expressions; dev/holdout target words включены в selection. Candidate
  recall на этих наборах замкнут и потенциально завышен.
- PoC 02 (`7696d52…`, tree `84d5a22…`): локальная SQLite DB 2,159,194,112 B,
  SHA-256 `07bf8e49…aedc9`; 347-token provisional synthetic corpus; normal
  top-1 UPOS 89.04%, holdout lemma 85.19%; источники Kaikki/Wiktionary +
  Doozan, лицензии не разрешены; public/DB не распространять.
- PoC 03 (`52aeaa8…`, tree `091b1d2…`): OpenNLP 2.5.4 (Apache-2.0) на Mac и
  Android emulator после `XmlUtil` patch; UDPipe 1.3.1 (MPL-2.0) на Mac,
  Spanish GSD model CC BY-NC-SA 4.0; Android UDPipe не собран. Hybrid POS
  улучшает 347-token synthetic corpus, но окончательный engine не выбран.
- Исторические holdout-наборы (`holdout-en.tsv`, `holdout-en-2.tsv`) —
  former disclosed/agent-draft, теперь regression; independent holdout/gold
  отсутствует и недоступен исполнителю.

**Обязательные решения:**

1. Дальнейшее развитие word-specific WSD заморожено.
2. Существующий селектор — исторический baseline для сравнения.
3. Готовые NLP/WSD-технологии исследуются до выбора новой архитектуры.
4. PoC 02/03 audit предшествует PoC 07; PoC 07 не начат.
5. Бывшие раскрытые holdout-наборы относятся к regression.
6. Независимый holdout/gold недоступен исполнителю.
7. Физический телефон не используется для массовой лингвистической оценки.
8. Никакая готовая технология не выбрана до сравнительных измерений.

Подробный отчёт: [LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md).

## LEXICAL-EVAL-FREEZE-01 — 30.11.2026

**Статус:** HISTORICAL v1; CHANGES REQUESTED. Superseded by
`LEXICAL-EVAL-FREEZE-01-R1`; v1 сохраняется без изменений.

**Основание:** подготовить общий development-вход для `DICT-XS-DESKTOP-01` и
`BERGAMOT-DESKTOP-01` до запуска моделей, с проверяемыми offsets, отдельным
gold draft и единым форматом результатов.

**Baseline:** `73a17053500bc125bbfac6ef96aa7750a40a0b32` / tree
`9aea6fd2022195996212065515e573ca94dd9dd3`, ветка
`research/lexical-eval-freeze-01`.

**Решение:**

- Зафиксирован `lexical-eval-dev-v1`: 120 target occurrences (110 single-word,
  10 MWE), 97 уникальных предложений из public-domain испанского текста
  (Pedro Antonio de Alarcón, *El sombrero de tres picos*, 1874, Spanish
  Wikisource; произведение public domain, transcription CC BY-SA 4.0).
- Gold вынесен в отдельный `dev-gold-draft.jsonl`; все записи и alignment
  имеют `review_status: UNREVIEWED`. Это development draft, не verified gold и
  не blind holdout.
- Принят единый engine-neutral prediction schema для dict-xs и Bergamot:
  case/engine/input hashes, raw output, primary/alternatives, status
  (`OK`/`ABSTAIN`/`NO_DIRECT_TRANSLATION`/`ERROR`/`INVALID`), latency/RAM,
  отдельный alignment status.
- Метрики разделяют translation и alignment: top-1 acceptable lexical accuracy,
  top-k coverage, MWE accuracy, invalid/error/abstention/no-direct buckets,
  latency/RAM. Headline denominators фиксированы (120/110/10); accuracy против
  `UNREVIEWED` gold — provisional.
- Добавлен минимальный validator: UTF-16 offsets, exact target slices,
  surrogates/combining marks/emoji selftests, уникальные `case_id`/spans,
  input/gold separation и manifest hashes. Это не универсальный evaluation
  framework.
- Freeze hashes: input
  `d6af69dd9ecb7d201142583f3c2169c6e64056007969bfb31424511d7000f320`,
  gold `cd30259983e77fd3082ff7d7dc4e76f56424a0cded867f86e2a8c6b42f8a0ded`,
  manifest `7d16cf82d7e7eb6a492a1ed18295db902422dd87065166894fe20a80b1e31c46`.
  Любое изменение cases/offsets/source selection/gold требует нового version ID
  и отдельного решения.
- Initial freeze checkpoint: `2acc8712b8753a7af9ee2f498be3038b67f4da1a`
  / tree `fb8c3a92937830dd8b549a81f8129a236df99bdb`.
- Validator-hardening checkpoint: `5eeb70e3090d5b0c4a274f343cad6f2ae031d279`
  / tree `5a77085844c00e1a35b82f80e0963f0d2171fb79`.

**Ограничения:** dict-xs, Bergamot и иные модели не запускались; Language Core,
Reader, User DB и WSD не изменялись. Набор не сбалансирован по senses/POS и не
является независимым blind holdout. Старые disclosed holdout/regression наборы
не использовались как источник. LANG-ARCH-AUDIT-01 R1 publication остаётся
**BLOCKED** по licence/derived data и не блокирует этот freeze.

**Следующее:** независимый lexical-eval review по
`experiments/06-integration/LEXICAL-EVAL/v1/REVIEW.md`; только после него —
`DICT-XS-DESKTOP-01` и `BERGAMOT-DESKTOP-01`.

## LEXICAL-EVAL-FREEZE-01-R1 — 30.11.2026

**Основание:** LEXICAL-EVAL-FREEZE-01 checkpoint `57eb430` — **CHANGES
REQUESTED**; ROADMAP-V2-DOCS `ee24cdb` — **ACCEPTED**. `LANG-ARCH-AUDIT-01 R1`
остаётся **BLOCKED** и отделяется от критического пути dict-xs/Bergamot.

**Baseline:** `57eb4305da787c1599d4b41fe3de64305da0b9e5` / tree
`caad438bdaed8262ffc4ae05046808e72d7e44f9`; документальная ветка
`work/roadmap-v2-docs` `ee24cdb` объединена merge-коммитом `c72d754`.
Data checkpoint: `c9eefaecbaadd5a03efac62bae27d65281f9f4ec` / tree
`1f0aa650afe29b8b529d09bc0add3f4e9457ccf2`.

**Решение:**

- v1 сохранён как historical под `experiments/06-integration/LEXICAL-EVAL/v1/`;
  текущий набор — `lexical-eval-dev-v2`.
- v2: 120 occurrences — 109 single-word + 11 MWE; 115 `tap_only` + 5
  `given_span`; 6 tap-only MWE и 5 given-span MWE. `LEF-0114` переклассифицирован
  из `mundo` в MWE `Todo el mundo` с tap `mundo` и gold `everyone`/`everybody`.
- `tap_only` input содержит только sentence + tap; gold MWE span не подаётся.
  `given_span` — oracle-span режим с известными границами выражения. Режимы не
  смешиваются в одной метрике.
- Alignment разделён на supplied source span, discovered Spanish MWE span и
  English target span. dict-xs и dictionary baseline используют явное
  `NOT_APPLICABLE`; Bergamot native alignment и HTML projection — отдельные
  experiment ID/методы. English target span пока `NOT_ANNOTATED`, поэтому
  English-span alignment — `NOT_EVALUATED`, не 0%.
- Prediction schema v2 принимает `DICT-XS-DESKTOP-01`,
  `BERGAMOT-NATIVE-ALIGNMENT`, `BERGAMOT-HTML-PROJECTION`,
  `DICTIONARY-BASELINE-01`; добавлены `input_mode`, `model_input_sha256` и
  явные alignment status/N/A поля.
- Validator v2 проверяет записи по published JSON Schema (Draft 2020-12),
  фактические 109/11 и 115/5, offsets, tap/given-span separation, gold MWE
  boundaries и manifest hashes. Manifest distribution выводится из записей и
  перепроверяется; 13 negative/positive tests покрывают wrong counts, missing
  fields, invalid offsets, duplicate IDs, schema violation, MWE boundary
  mismatch, mode leakage и manifest mismatch.
- Ограничение репрезентативности зафиксировано: одно произведение XIX века,
  31 тип однословных целей, преимущественно существительные; набор пригоден для
  smoke/development, но не для окончательной архитектуры. Scope не расширялся.

**Ограничения:** dict-xs, Bergamot, dictionary baseline и иные модели не
запускались; Language Core, Android, User DB и WSD не изменялись; обучения и
fine-tuning не было. Gold `UNREVIEWED`, не blind holdout. R1 BLOCKED не
блокирует development smoke.

**Следующее:** независимый lexical-eval R1 review по
`experiments/06-integration/LEXICAL-EVAL/v2/REVIEW.md`; затем
`DICT-XS-DESKTOP-01`, `BERGAMOT-NATIVE-ALIGNMENT`,
`BERGAMOT-HTML-PROJECTION` и `DICTIONARY-BASELINE-01` по общему frozen input.

## LEXICAL-EVAL-FREEZE-01-R2 — 30.11.2026

**Основание:** независимый review `LEXICAL-EVAL-FREEZE-01-R1`: Roadmap merge —
**ACCEPTED**, development v2 input — **ACCEPTED FOR SMOKE**, prediction/scoring
contract — **CHANGES REQUESTED**. `LANG-ARCH-AUDIT-01 R1` остаётся **BLOCKED /
DECOUPLED**.

**Baseline:** `0d7a28db094d1c87d72c39d96621c20ad15a3e19` / tree
`9482d434c4f1a54a155f221e5bf9f368714391bf`.
R2 contract checkpoint: `3e2cc3d0ece64c5729e7db166423962c5e58b620` / tree
`3d4285b285534f2097b6f9654021e3c77e429ebc`.

**Решение:**

- Development v2 input/gold/cases/modes/source/provenance не менялись. Input
  SHA-256 `55745bd…`, gold `74450ec…`, historical manifest `e340a92…`
  сохранены; v1 остаётся historical.
- Prediction contract версионирован отдельно как v3; v2 schema/manifest
  сохранены как исторические. Новый `prediction-contract-v3.manifest.json`
  фиксирует schema/scoring/validator/test/docs hashes.
- Bergamot prediction сохраняет exact MT text + SHA-256, raw alignment/HTML,
  extracted English spans, coordinate system и offset conversion. Predicted
  `target_en_span` не обнуляется из-за отсутствия English gold.
- English alignment quality в текущем v2 — `NOT_EVALUATED`; это scoring state,
  независимый от наличия prediction. English gold не создавался.
- Predictions — evidence-only: `EXACT`/`PARTIAL`/`MISSING` для MWE и English
  alignment вычисляет независимый scorer по `scoring-v1.schema.json`.
- Semantic validator проверяет experiment ID ↔ method, `input_mode` ↔
  `source_kind`, `OK` → non-null primary, offset order/bounds, extracted vs
  alignment spans, machine-translation hash, `na_reason`, отсутствие фиктивных
  English spans у dict-xs/dictionary baseline и разделение evidence/scoring.
- Restored leading combining-mark check в `tools/validate_dev_set_v3.py`;
  старый v2 validator оставлен историческим. 32 positive/negative tests
  проходят; prediction CLI sample проходит.
- Contract manifest:
  `7c438dfd3749ea68dfda2d0f1d0c59d82eb90b82798ba8611a07c4d40ec981f3`.

**Ограничения:** dict-xs, Bergamot и dictionary baseline не запускались;
Android/Language Core/User DB/SPEC не менялись; обучение/fine-tuning не
выполнялись; blind holdout не создавался. v2 input уже accepted for smoke, но
prediction contract до R2 review не финальный.

**Следующее:** независимый R2 review по
`experiments/06-integration/LEXICAL-EVAL/v2/REVIEW-R2.md`; после приёмки —
параллельные dict-xs и Bergamot native/HTML, raw predictions, память/время,
ошибки и независимый scorer.

## LEXICAL-BLIND-EVAL-01 — 01.12.2026

**Основание:** завершение замороженного лингвистического эксперимента и
решение технического руководителя о closeout. Разрешено только документальное
обновление; исходные предложения, эталоны и предсказания не публикуются.

**Baseline:** repository checkpoint
`e2c429e4216d01e76a5394e938c7be4cfb33cb21` / tree
`f78a266bed978f529ecfc1c0d11c1477aa258127`. Замороженная реализация
`2cd640810fa6f1552f3e43ba5aae07af2b2d54cb`; APK SHA-256
`ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`.

**Решение:**

- Кандидаты A (Bergamot Native + U-LONGEST), B (SimAlign INT8 ArgMax) и
  C (SimAlign FP32 ArgMax) остаются замороженными; реализация и модели не
  меняются.
- Техническое исполнение 300 случаев × 3 конфигурации = 900
  candidate-level результатов **ACCEPTED**. 0 технических ошибок; статусы
  считались по выбранному кандидату, не по top-level pipeline.
- A — основной кандидат; B — альтернативный; C — **исключён** из
  приоритетного исследования: FP32 не дал преимущества над INT8 при больших
  ресурсах.
- Финальная производственная архитектура **не утверждена**: большее число
  правильных ответов Native не признано победой, поскольку одновременно больше
  неправильных; статистическая неопределённость сохраняется.
- Полноценная независимая оценка качества **BLOCKED**: gold — 150
  согласованных AI-эталонов и 150 несогласованных AI-эталонов, человеческой
  проверки нет. Итоговый gold не был полностью сохранён; восстановление
  выполнено только из существующих файлов (210/300), block05 (90 случаев) не
  приложен и не реконструировался.
- Метрики фиксируются как предварительные. Согласованное подмножество 150
  случаев, знаменатель 150 на кандидата: A 111 CORRECT / 14 PARTIAL /
  21 INCORRECT / 4 ABSTAIN (74,0% от всех, 76,03% от выданных 146);
  B 104 / 7 / 17 / 22 (69,3%, 81,25% от 128);
  C 103 / 7 / 17 / 23 (68,7%, 81,10% от 127).
  Смешанная оценка 300 случаев: A 216 (72,0%), B 201 (67,0%), C 200 (66,7%);
  неправильные 45/30/30; отказы 9/52/52.
- **Методология и допуск (решение владельца).** Оценивалась предварительно
  замороженная реализация. Входная input-only выборка была **разрешена к
  раскрытию техническому оператору** на этапе исполнения — без неё прогон
  невозможен. Gold оставался **закрытым** для оператора: он не запрашивался,
  не читался и не восстанавливался на этапе исполнения. Это **не полностью
  изолированный blind holdout**: независимость обеспечивается разделением
  ролей, а не физической изоляцией входа. Повторное использование корпуса как
  нового закрытого holdout **запрещено**.

**Технический вывод:** ошибки разделяются на семантические ошибки самого
Bergamot (выравнивание их не исправляет) и ошибки извлечения при корректном
MT. Следующее направление — классифицировать эти классы на уже полученных 900
результатах; новые прогоны, датасеты, изменения APK и участие владельца не
требуются.

**Ограничения:** результаты получены на эмуляторе, не на физическом
устройстве; лингвистическая правильность не оценивалась исполнителем;
использование корпуса как полноценного закрытого holdout запрещено.

## Исходная запись 27.11.2026

| ID | Вопрос | Исходное направление | Статус проверки | Решение |
|---|---|---|---|---|
| 01 | Донор, сборка и перенос | Новый проект, выборочный перенос | NOT RUN | Перечень переносимых модулей не утверждён |
| 02 | Словарь, ETL, SQLite | Kaikki + Doozan, локальная база | NOT RUN | Снимки, схема, объём и лицензии требуют проверки |
| 03 | Контекстный NLP | OpenNLP 2.x / UDPipe 1, Apertium резерв | NOT RUN | Движок и модель не выбраны |
| 04 | Reader, жесты, геометрия | Jetpack Compose, Terra Bento | NOT RUN | Реализация и проверка устройства отсутствуют |
| 05A | TXT / Markdown | Донор / CommonMark | NOT RUN | Версии и адаптеры не проверены |
| 05B | EPUB | Readium | NOT RUN | Версии и адаптеры не проверены |
| 05C | URL | Klead + HTTP client | NOT RUN | Качество извлечения не проверено |
| 05D | LLM | Клиенты донора; DeepSeek, OpenRouter | NOT RUN | Mock и live проверки не выполнены |
| 05E | TTS и секреты | Android TTS / Keystore | NOT RUN | Устройство не проверено |

## Текущие статусы после POST-AUDIT-01

Это локальные checkpoints и evidence, а не финальное принятие. Решение владельца
по каждому пункту отдельно не зафиксировано. Таблица ниже фиксирует состояние
на 29.11.2026, до UX-D R1, UX-DEVICE-BUILD-01, PUBLIC-REPO-SYNC-01 и
LANG-ARCH-AUDIT-01; актуальные статусы — в разделах выше.

| ID | Фактический статус | Evidence | Ограничение / следующее действие |
|---|---|---|---|
| 01 | LOCAL CHECKPOINT | ветка `poc/01-donor-build`, `cac94de` | не опубликован; независимое принятие не заявлено |
| 02 | LOCAL CHECKPOINT | ветка `poc/02-dictionary`, `7696d52`; variant A read-only | данные внешние/ignored; лицензии не разрешены; не распространять |
| 03 | LOCAL CHECKPOINT | ветка `poc/03-contextual-nlp`, `52aeaa8` | эксперимент не интегрирован в INT1; WSD-выводы не приняты |
| 04 | LOCAL CHECKPOINT | ветка `poc/04-reader`, `56f2b17` | harness не слит с INT1; физическая геометрия проверяется отдельно |
| 05A–05E | LOCAL CHECKPOINT / PARTIAL | ветка `poc/05-integrations`, `00d11dc`; INT0/INT1 | live DeepSeek не проверялся; R4 INT0 BLOCKED; TTS/устройство не закрыты отдельным review |
| INT0 | DEVICE TESTED — PARTIAL | `task/integration-00-vertical-slice`, `dcf9ec8`; `INT0/CHECKPOINT-B-D.md` | V3 PASS/FAIL пункты известны; независимый R4 не получен |
| INT1 | PARTIAL, 0.3.1 pending | код `62ffc75`, документы `458306c`; APK 0.3.1; 149/149 | физический D-test не выполнен; independent code review отсутствует; P1/P2 engineering evidence есть |
| PoC 07 | DOCUMENTED ONLY | `docs/ROADMAP-POC07-WSD.md` | **не начат**; отдельное назначение технического руководителя |

### Что означает INT1 0.3.1

- P1 History переведён на primary-only для direct `RESOLVED`; альтернативы
  остаются в карточке, а не в History.
- Добавлен source-backed form→lemma/POS index для форм, чьи лексемы уже есть в
  English Pack; `videos → video`, accentless aliases только для однозначных
  ключей.
- Offline preflight/диагностика проверены на эмуляторе; физический S25 Plus
  остаётся обязательным.
- 149/149 — технический прогон, не product acceptance. English C targets не
  были независимо pre-registered; 257/895 Ambiguous и 635 Resolved не являются
  доказательством качества перевода.
- English Pack лицензии/provenance не разрешены; APK не распространять.

## Запись по результату эксперимента

- ID / дата / ответственный:
- Commit, версии и ссылки на отчёт/сырые результаты:
- Окружение (Mac / эмулятор / устройство / live API):
- Статус PASS / PARTIAL / FAIL / BLOCKED:
- Фактические результаты, метрики, ограничения:
- Рассмотренные варианты:
- Рекомендация ADOPT / ADAPT / REJECT / NEEDS MORE EVIDENCE:
- Решение владельца: pending / approved / rejected (дата и ссылка):
- Последствия для SPEC и следующих задач:

Не менять статус на PASS без выполненной проверки; отдельно отмечать отсутствие
устройства, ключа или валидированного корпуса. Не подменять одобрение владельца
рекомендацией агента. Не перезаписывать историю ранее утверждённых решений;
добавлять новую запись при пересмотре.

## ROADMAP-V2-DOCS — 30.11.2026

Владелец согласовал направление и синхронизацию документации. [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md) заменяет будущую направленность исторического WSD roadmap; записи выше сохранены. Исходный checkpoint `73a17053500bc125bbfac6ef96aa7750a40a0b32`. SPEC v0.22, код, данные, APK и настройки GitHub не меняются.

- Selector заморожен как historical baseline, не production fallback. Приоритет готовым моделям и библиотекам; контекстный перевод — основная цель, морфология, MWE и словарные альтернативы — отдельные требования.
- Первые кандидаты: dict-xs, Bergamot (alignment и HTML projection), нейтральный dictionary baseline. Ни один не выбран для продукта; inference не выполнен. Дополнительные кандидаты — только по диагностике.
- R1 вариант A остаётся **BLOCKED** и отделён от критического пути dict-xs/Bergamot: разрешена публикация неизменённых историй PoC 02/03 только после проверки лицензий и состава истории. LEXICAL-EVAL-FREEZE-01-R1 выполняется отдельно; 120 target occurrences — ориентир development pilot. Smoke/dev/regression/blind разделены, given-span отдельно от tap-only. Пороги качества и изоляция blind evaluator ещё не утверждены/подтверждены. Independent quality acceptance без них BLOCKED.
- Desktop → независимое сравнение → решение 07.6 → полная лингвистическая архитектура → Android deployment → Alpha. Никаких новых word-specific rules, обязательных новых инфраструктурных проектов или массовых проверок перевода на телефоне.
