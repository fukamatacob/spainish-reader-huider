# Журнал технических решений

Дата создания: 27 ноября 2026 г.
Основание: [SPEC.md](../SPEC.md), [POC_PLAN.md](POC_PLAN.md). Это журнал решений и evidence; факт выполнения, независимая приёмка и product approval различаются. Актуальный статус — в последних записях и PROJECT_STATE.md на remote `work/roadmap-v2-docs`. Исторические записи ниже описывают состояние на дату записи, не текущие поручения.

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

## Исторические статусы после POST-AUDIT-01 (29.11.2026)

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

## POС07 development review closure — 30.11.2026

**Основание:** независимые технические и семантические review в основной ветке проекта; точные публичные checkpoints и aggregate metrics в PROJECT_STATE.md. Исторические записи выше не удаляются, но их «не начат», «ready for review» и «следующее» superseded следующими решениями. Все решения — технические исследовательские, не owner product approval.

### R2 / 07.1 — ACCEPTED FOR DEVELOPMENT EXPERIMENTS

HEAD `daf9b2b7e34b357b6c679514012f121025a2b23b`, tree `6e220dfc401526f0ec93cdf0c75cc90154b07dfc`. R2 принят после независимой проверки 16 prediction tests; общие схемы не считать завершённым production scorer. Residual validation gaps: ERROR/null MT, alignment matrix index checks, alternate spans, model-input hashes, mixed IDs/hashes, MWE span when no English. Не запускать R3 только для этих исторических gaps; проверять локальные adapter schemas и фактические hashes/evidence. R1 публикации историй PoC02/03 остаётся BLOCKED / DECOUPLED; 07.2C нейтральный baseline не закрыт. 07.2A/B разрешены на frozen dev v2; scorer-owned correctness, не OK/Resolved.

### 07.2A — DICT-XS-DESKTOP-01

Baseline `9137011972a6028fc39de1ff9052b4d4d9ff73ab`; R1 Phase A `92fe9dc80818a579427b8d557c21035ccfd12938`, closure `f24d7a6efc793a7bb1feacbd1b191332f35f2cd3` ([review](https://github.com/fukamatacob/spainish-reader-huider/blob/f24d7a6efc793a7bb1feacbd1b191332f35f2cd3/experiments/06-integration/LEXICAL-EVAL/dict-xs-desktop-01-r1/REVIEW.md)).
Pinned model revision `6313038489e2352c27323383ad3211a58cf174b0`. Initial run strict exact 2/120 against draft gold, observed nonsensical/mixed-language outputs; official illustrative example not reproduced, three tokenization paths give identical 134 token IDs. CPU FP32 deviation remains unresolved. **ACCEPTED AS NEGATIVE EXPERIMENT**; Phase A accepted, Phase B cancelled, candidate deprioritized, not proven universally defective. Separate IKHOU-RECOVERY research reopens anomaly/root-cause investigation, not production integration or retraction of observed negative evidence. Its latest R04 result/SHA not established here; record separate verified decision if supplied. No R05 authorization from this journal.

### 07.2B / 07.3 — Bergamot and SimAlign desktop references

Bergamot `0fb5b289960ed2b9a7792ce4523491af9a8844c9`, upstream `9271618ebbdc5d21ac4dc4df9e72beb7ce644774`; model es-en base-memory, weights 31,561,787 B, SHA-256 `4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033`. Native and HTML extraction from same alignment, not independent engines. Independent extraction reproduction 240/240; native/HTML insufficient as sole word translator. MPL-2.0 engine/repository evidence, model-specific redistribution rights not finally established.
SimAlign `993103065936721fb641ab5bf52dd601677c9b40`, upstream `ca1932a3655e54880f6f92b73c59100c171c31da` (MIT), mBERT revision `3f076fdb1ab68d5b2880cb87a0886f315b8146f8`, weights SHA-256 `876f584f15ebf14887dec17539c114bb99a032e96b9e72507a51c41e205337fc` (Apache-2.0 model card; separate licence file absent). CPU FP32, layer 8, BPE, ai, distortion 0, 8 threads; contiguous lexical spans/abstention, no source discovery. Both ACCEPTED AS DEVELOPMENT EVIDENCE; no independent neural rerun.
Literary semantic review provisional: Native/HTML/ArgMax/IterMax 66/70/99/101 of 120; exact boundaries 62/57/96/96; selective 58.4/63.6/90.8/89.4%. 114 available spans, six unavailable. ArgMax conservative reference vs IterMax higher coverage. Do not generalize; reviewer previously saw outputs. 07.3 provisional completed; generalization gate required. See [Bergamot](https://github.com/fukamatacob/spainish-reader-huider/blob/0fb5b289960ed2b9a7792ce4523491af9a8844c9/experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01/REPORT.md), [SimAlign](https://github.com/fukamatacob/spainish-reader-huider/blob/993103065936721fb641ab5bf52dd601677c9b40/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/REPORT.md).

### GENERALIZATION-01 — A / A2 / B

A `e347317cd6f4e41ec54d57b4c344060dbe1596c5`: valid blocker, three UD pronoun lemmas under cap 2 cannot fill 10 slots. A2 `01d174a6bfa6047f68945f7748a0057b35a6deec`: surface cap 2 only for standalone clitics, exclude Foreign=Yes, all fixed endpoints excluded from single strata, complete materialization. A2 accepted for development, 120/100, 8×10 single-word + 20 paired MWE; full source-dependent rebuild not independently run. UD metadata is selection metadata, not human gold. Two diagnostic MWE pairs excluded before inference; no replacement.
B `0e148bdc80c9ad2f74916a877682333b2f9d7577`, tree `2be3757ad17a6743ad7d1c6d1761614be1218f1c`; pre-GO `5e8f9f8`, results `0169471`. Freeze MT-only handoff before English spans; prediction archive only after reference freeze. Independent extraction 480/480; 10/10 tests; first-run validator and semantic hashes verified, second full series not supplied. 116 applicable: 69/69/81/84 correct; selective 68.3/69.0/82.7/78.5%; exact span 64/64/78/79 of 106 available. Paired MWE given-span 15/16/16/16 vs tap 4/4/3/8 of 18. **ACCEPTED AS DEVELOPMENT EVIDENCE**, generalization provisional completed. Bergamot RETAIN; SimAlign RETAIN AS REFERENCE; additional aligners deferred; source unit selection priority. UD underlying sentence rights unresolved, full modern corpus-derived inputs/MT/predictions and review annotations local-only. See [B report](https://github.com/fukamatacob/spainish-reader-huider/blob/0e148bdc80c9ad2f74916a877682333b2f9d7577/experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark/REPORT-B.md).

### MWE-SOURCE-UNIT-01 — dictionary span candidates

HEAD `ab735b64196c907b072e165094a797dcd2b6a637`, tree `c841a73b2e180d918988f38534c426bd764fb875`. Full historical SQLite read-only inventory E/F/U, no target-driven compact pack. NFC/casefold, exact contiguous full-token match containing tap, preserve accent/punctuation, no morphology expansion. E 4,001 sequences, F 92,340, U 92,365; F/U same spans on 100 cases. Exact candidate recall E 2/18, F/U 17/18; UNIQUE 15/18, LONGEST 16/18. 14 wider constructions diagnostic post-prediction, 3/14 recall; 66 conditional negatives, 1 false expansion. Independent 300 candidate and 600 selector matches; full DB extraction not independently rerun. **ACCEPTED AS DEVELOPMENT EVIDENCE**; retain U and two selectors; defer new neural detector/morphological matching until end-to-end benefit assessed. [Report](https://github.com/fukamatacob/spainish-reader-huider/blob/ab735b64196c907b072e165094a797dcd2b6a637/experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/REPORT.md).

### MWE-SOURCE-UNIT-02 — source expansion end-to-end

HEAD `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb`, tree `ad593dfd667b889d3d2865e68303533700a4cc2a`, branch `research/mwe-source-unit-01`. Corrected R2 handoff ZIP SHA-256 `96187d424a55b732b4e72ab4b3841e4ab4ca49228e1abbdb1ee563231d158782`. Source policy manifest `b1618374db9b2633732b92205ddd5a620064c0630885b7e5f74ad2be796db113`. 100 original taps, U-UNIQUE 21 expansions, U-LONGEST 23, same frozen MT. Reuse Native/SimAlign alignments; only 23 new HTML requests ×2; 1,200 extraction records. Independent extraction 1,200/1,200, baseline parity 400/400, both HTML raw repeats identical, MT 46/46; tests 18/18. Final run2 JSONLs absent; three E2E tests do not cover every requested negative case. Packaging R2 46/46 hashes. **ACCEPTED AS DEVELOPMENT EVIDENCE**.
On unchanged frozen English reference (98 applicable taps): baseline 54/53/65/68, UNIQUE 65/65/78/76, LONGEST 65/65/79/77 (Native/HTML/ArgMax/IterMax). ArgMax LONGEST 80.6% semantic, 89.8% selective, 14 gains/0 losses; exact boundary 73/89 available. Wider construction diagnostic separate (3/4 SimAlign, 1/4 Native/HTML), not mixed into headline. 16/18 MWE translations for ArgMax LONGEST, equal count to oracle given-span; not casewise equivalence or independent generalization.
**Decision:** retain U-LONGEST and Bergamot + ArgMax as leading quality reference; Native + LONGEST cheap comparator; IterMax/additional aligners/new MWE detectors deferred. No further word-specific tuning. No mobile or production approval. [Report](https://github.com/fukamatacob/spainish-reader-huider/blob/5b0cb681091a9aea1ab90b25c2c183dc490a2dfb/experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/end-to-end/REPORT.md).

### ALIGNER-COMPACT-01 — authorized, no result yet

Base `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb`; dedicated branch/worktree `research/aligner-compact-01` / `worktrees/aligner-compact-01`. Reduce existing mBERT inference, not another model search. A: exact retained blocks needed for hidden_states[8], FP32 alignment and extraction parity all 100 cases; B: truncated FP32 ONNX opset 17, dynamic axes, CPU, same parity; C: one dynamic QInt8 per-channel constant-weight MatMul candidate, only if A/B pass. Use frozen 100 tap-only cases, original tap and U-LONGEST, unchanged MT/tokenization/pooling/alignment/extraction, no tuning/gold/new weights/Android. Report complete bundle/runtime sizes, cold/warm latency, RSS, repeat evidence; INT8 linguistic quality to be independently reviewed. On parity failure stop; no autonomous repairs/alternative quantizations. This is diagnostic 07.4 feasibility, not final 07.6 selection or Phase V Android deployment. Actual execution and SHA not established at this sync.

## Documentation synchronization — 30.11.2026

Owner identified stale common state/decision index. Restore existing workflow, not a new infrastructure project. Update only PROJECT_STATE.md and TECHNICAL_DECISIONS.md after each independent review, before next dependent task. Coordinator verifies remote content, exact accepted checkpoint, local/remote distinction, evidence/limitations, decisions and pending action. Read current versions from existing `work/roadmap-v2-docs` even in old worktrees; keep task base and research histories unchanged. If documentation sync fails, disclose blocker; do not silently proceed with stale status. No roadmap/SPEC rewrite, new docs/tools, merge to main, default branch change or disclosure of local-only data. Current sync based on `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb`; document-only commit SHA is resolved from Git after creation. Owner's workflow correction is approved; all product/redistribution decisions remain pending unless already explicitly approved.

## IKHOU-RECOVERY-01 — final closure, 30.11.2026

**Decision:** R04 ACCEPTED AS NEGATIVE EXPERIMENT; current ikhou/dict-xs candidate **REJECTED FOR PROJECT**. Supersedes earlier deprioritized/pending recovery status, not the historical desktop negative evidence. Recovery NOT RECOVERED; root cause UNKNOWN. Separate diagnostic branch, no change to main-project architecture or roadmap.

Evidence: final independent review (separate research reviewer) `r04/REVIEW.md`, 10,280 bytes, SHA-256 `98f0c3c90506a012add38902fcbb82f91b15c7b6ca1e6bc0ff3a416db5913470`; attachment size and hash independently verified by main coordinator. Local-only final checkpoint reported `c158b2c49f1c0f6f243812c57e856e3c385ea2f4`, parent `ac27d0043168518062febeafe4e8c29c30888f01`, tree `ad9d9980215e97cdf5412b9e52450e1c09d69120`, branch `research/ikhou-recovery-01`. Coordinator checkpoint attachment SHA-256 `25ea9d0c16f371a9d06273659a854227b0e40ab2c8533a02c05241da3f36e04a`. Reported 12 new R04 files, +7,175 lines, 11/11 checksums; pre-existing untracked R03 ONNX/node_modules retained. No push/merge/rebase/reset. Local Git objects/raw R04 bundle/model weights not independently inspected by main coordinator in this sync; separate review documents its checks and limitations. Remote branch absent at verification. Review's earlier checkpoint PENDING superseded by subsequent local commit report only, not remote verification.

- R01 0/40 (delimiter/sampling); R02-A tokenizer checks, no generations; R02-B 0/20 (runtime version); R03-P 0/10 (FP32 greedy); R03-O 0/10 (published ONNX INT8, weight derivation not proven); R04 0/40 (CPU FP32/BF16 × implicit/explicit all-ones attention mask). Total 0/120 repeated generations on ten inputs, not 120 independent cases, not production accuracy. R04 frozen gate 9/10 with required elementary and polysemy cases failed in each configuration (0/10). BF16 changes two outputs without correcting them; explicit mask no effect in tested unpadded single-input setup. No causal proof of defective weights/training; untested combinations remain, no justification for more project resources.
- Model revision `6313038489e2352c27323383ad3211a58cf174b0`; R04 recorded local weights SHA-256 `25f923a300baec24466e307c9b80615131caee3a727ce7f26399fd6805372223` (do not conflate file/hash with earlier desktop artifact). Scope: reject tested candidate for Reader Huider, not universal claim. No R05, MLC, integration, conversion, prompt tuning, retraining or blind evaluation. Reopen only on materially new evidence and explicit technical decision. Preserve local artifacts; no publication of research data or weights. Coordinator plans session/watcher stop; not independently observed.
- Main research continues previously authorized ALIGNER-COMPACT-01 (reported in progress; remote checkpoint not yet available). MWE02 acceptance, base, scope, criteria and Roadmap v2 unchanged. No new dependent task authorized.

## ALIGNER-COMPACT-01 — preliminary independent review (30.11.2026)

Public HEAD `70dbf630d9b7a1bfe2843a45280c898815fe3061`, tree `249db827e991e68e9bec1c10c43aec3fbdbd5f32`; [report](https://github.com/fukamatacob/spainish-reader-huider/blob/70dbf630d9b7a1bfe2843a45280c898815fe3061/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/REPORT.md). **REVIEW BLOCKED — INCOMPLETE EVIDENCE HANDOFF**; no rejection of experiment or request to rerun inference. Source review confirms eight retained encoder blocks, original SimAlign matching/extraction, ONNX opset 17, one dynamic QInt8 per-channel MatMul configuration. Summary archive and original MWE02-R2 inputs independently verified; 76 internal hashes, 17 source/lock blobs, 100 cases, 200 selected spans, 50 FP32 changed-pair hashes vs B, five original prediction payloads vs MWE02. Full new raw records/actual vectors and weights missing; reported 8/8 tests, 1,600 validation and repeat results not independently rerun. Unit test self-comparison of tensor list is tautological; repeat comparator iterates first-run vectors without independently requiring exact second-run file set; verify actual data rather than refactor historical experiment. Manifest statements not substitute for model-file verification. FP32 parity is functional on development only, not general proof. Conditional INT8 linguistic score from reported deltas: 80/98 ArgMax U-LONGEST, selective 80/89, compared with accepted FP32 79/98 and 79/88; require complete outputs to verify. No threshold change, no new optimization or architecture selection. ONNX measured slower/heavier than truncated PyTorch on Mac; FP32 embedding table dominates INT8 file. Android feasibility unknown.

**Authorized administrative completion:** `ALIGNER-COMPACT-01-HANDOFF-R1`, base `70dbf630d9b7a1bfe2843a45280c898815fe3061`, existing branch/worktree. Coordinator packages unchanged raw artifacts for all eight runs (all prediction JSONL, raw alignments, actual model input JSONL, run manifests, vectors) with original hashes and per-archive SHA256SUMS into local-only parts under upload limit. No new inference, weights upload, source changes, commit or push required. Raw run inventory 856 entries; preserve original paths and check full coverage. Full large weights remain local, no independent rehash or graph inspection claimed. Next gate: independent functional parity, repeat and INT8 scoring, then document final decision before next dependent research. Roadmap/SPEC unchanged.

## ALIGNER-COMPACT-01 — actual raw handoff review / evidence correction (30.11.2026)

**CHANGES REQUESTED**, base `70dbf630d9b7a1bfe2843a45280c898815fe3061`. 7/8 archives available and checked: 749/856 original files, all checksums/CRC matched. Missing INT8 run2 and aggregate index. Independently reconstructed 2,800 extraction outputs, all match; 600 FP32 pair sets from three run1 configurations match accepted B (and their repeats); 1,200 FP32 run1 extraction outputs match MWE02. Actual FP32 repeats checked; INT8 run1 50/200 differing pair sets, 40/100 cases, exactly five changed extractions. Frozen score confirmed (not conditional on reported change list): ArgMax LONGEST 80/98, selective 80/89, boundary 74/89 available; FP32 79/98, 79/88, 73/89. IterMax LONGEST 76/98 vs 77/98. This remains model-reviewed development quality. INT8 repeat not independently verified.

**Defect:** [compact_aligner.py:192–198](https://github.com/fukamatacob/spainish-reader-huider/blob/70dbf630d9b7a1bfe2843a45280c898815fe3061/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/compact_aligner.py#L192-L198) sets `outputs = loader.last_outputs[0]` and slices both source and target from it. 700/700 actual NPZs show identical source/target common prefixes. The underlying loader returns both batch rows to SimAlign; this is a confirmed evidence-capture defect, not demonstrated inference corruption. All claims of target tensor equivalence/target repeat identity are invalid. Source tensor equality full/truncated and source numerical delta ONNX independently checked. Correct capture uses row 0 for source, row 1 for target, each excluding special tokens/padding. Do not recover target tensors from old files: absent. **Authorized repair only** `ALIGNER-COMPACT-01-EVIDENCE-R1`: same branch/worktree; preserve original models/files and checkpoint; fix capture and add meaningful distinct-row test, validate dimensions/masks, compare both genuine sides and repeat file sets. Re-execute same four configurations twice solely to obtain correct evidence; identical frozen model hashes, input IDs/masks, same raw pairs and predictions against corresponding original runs required, any discrepancy preserved and BLOCKED. No further quantization or new inference configuration. Transfer split local-only raw evidence, no weights/public text. Original missing archive/index still required for original repeat verification. No change to Roadmap, SPEC, acceptance rules, or product decision.

### ALIGNER-COMPACT-01 — original HANDOFF-R1 closure, 30.11.2026

8/8 archives, 856/856 original inventory entries, aggregate index, archive sizes/hashes and ZIP CRC independently verified. Inventory SHA-256 `49619f3435ba3bd246a33a9da739d9ba1b6b76b72b39a2097498e091c85a32c0`. INT8 run2 archive SHA-256 `bf085eaef6b24b77a5585481eee2f8b4be4a79f24279e87ede1c4de35bad8f6a`. Independent re-extraction 3,200/3,200; all four actual functional repeats identical, all saved arrays repeat identically but target capture invalid in 800/800 NPZ. Frozen scores unchanged (INT8 ArgMax LONGEST 80/98; selective 80/89). Previous partial-handoff limitation resolved, not the capture defect. HANDOFF-R1 CLOSED; ALIGNER-COMPACT-01 remains CHANGES REQUESTED. Existing EVIDENCE-R1 authorization effective; no additional research or architecture change. Model weights not independently inspected. Prior partial review entries retained as history.

### ALIGNER-COMPACT-01-EVIDENCE-R1 — independent artifact acceptance, 30.11.2026

Corrected archive SHA-256 `cc732c188c7744561544f6fe74a267f1d210f73f81470ab805d37c208d38ecc6`; three part hashes and ZIP CRC verified. Original manifest 865/865 entries checked against existing original archives/reports; corrected manifest 868/868 checked (856 run files + 12 reports). Actual supplied patch applied cleanly to the five original modified files, whose Git blob hashes match the public baseline. All 11 resulting files byte-identical to packaged corrected sources/reports; Python parsed. Only capture/validation/repeat/check tooling changes, not inference algorithm. Corrected source/target counts, masks, FP32 dtype, finite values, actual token IDs and frozen BPE maps checked. All 800 genuine paired vectors rechecked, zero shared prefixes; original source arrays exactly unchanged; all 1,600 alignment sets independently replayed from vectors using cosine similarity, mutual ArgMax and upstream IterMax(max_count=2, alpha=.9) BPE-to-word maps. 3,200 functional predictions identical to originals; frozen scoring reproduced. Both sides exact for layer truncation, ONNX FP32 max abs differences source 1.52587890625e-05, target 1.33514404296875e-05; no functional mismatch; all four corrected repeat pairs exact. Three actual capture/save tests independently executed via isolated original function/class definitions; 14/14 full suite reported, not rerun (missing Transformers/ONNX dependencies). Physical weight files not supplied; model identity is verified recorded hashes only. Actual original packaged container b7c2af0... not supplied as one ZIP, original member bytes checked independently via prior 8 archives. **ACCEPTED AS DEVELOPMENT EVIDENCE**; EVIDENCE-R1 corrected Git SHA pending (local uncommitted patch). Prior CHANGES REQUESTED resolved on artifact level. No further inference needed. Administrative commit only, no dependent task until checkpoint verified. INT8 ArgMax + LONGEST retained for further decision, Native cheap comparator; no product/Android acceptance; no generalization beyond dev sample.

Reviewed post-patch Git blobs (expected exact checkpoint contents):

| File | Git blob SHA |
|---|---|
| EVIDENCE-R1.json | `20369597517fccc13c6ca80230cb30de69e29e8f` |
| EVIDENCE-R1.md | `d8be5c7551bd0d75aaa63ee3f6bd21a80e22933f` |
| build_evidence_manifests.py | `9c80cbf647efe25e28c8e37d6ba00b1308c145e3` |
| compact_aligner.py | `b7b615c7f5272997155e470b07893156dde6a97e` |
| compare_evidence_r1.py | `f22ad619d51fd733a96219e15fa3bf3c51d9c5ce` |
| compare_phase_a.py | `517104423d18c620ab64d431946d0ee0979d9dbb` |
| compare_phase_b.py | `68f62c2c6047c48e30a0ffc9ee324a69a53b5e28` |
| compare_repeat.py | `6b689dd987b5d284fb35d612116f26e61419f2de` |
| test_compact.py | `c2abfaa139f6a49c6217bac812acda94cd9f3f41` |
| validate_evidence_r1.py | `8fe479732a02cf2db51de240dc183b97c0c7ab03` |
| verify_evidence_models.py | `595272c0cff01067905d824e45e74620e9a94aae` |

## ALIGNER-COMPACT-01 final Git closeout / 07.5 preparation — 30.11.2026

**ACCEPTED AS DEVELOPMENT EVIDENCE / CHECKPOINT VERIFIED**. Remote `research/aligner-compact-01` HEAD `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`, tree `d89b9b8f3b21c427233b43342f39e37ce08b0819`, sole parent `70dbf630d9b7a1bfe2843a45280c898815fe3061`. Independent Git compare: one commit, 11 expected files, +966/-33. All reviewed blobs match; coordinator corrected prior 39-character transcription error in `compare_phase_a.py` hash (missing e), actual SHA `517104423d18c620ab64d431946d0ee0979d9dbb` independently computed from reviewed archive SHA-256 `cc732c188c7744561544f6fe74a267f1d210f73f81470ab805d37c208d38ecc6` and matches remote. No source discrepancy. Local clean status reported, not remotely inspectable. Publication scan reported; exact approved blob identities and scoped diff independently verified. Main unchanged. No new inference; prior artifact acceptance limitations stand.

**Decision:** 07.4 diagnostics closed. Retain two candidates for 07.5 preparation: Bergamot Native + U-LONGEST (cheap comparator), Bergamot + U-LONGEST + 8-layer ONNX dynamic INT8 SimAlign ArgMax (leading quality candidate); FP32 only parity reference. No new model search/quantization or word-specific tuning. Development results on same 98 applicable taps: 65/98 (Native), 80/98 (INT8); selective 65/91 vs 80/89. Human-verified quality and mobile feasibility not established. 07.2C neutral dictionary baseline remains separately BLOCKED / DECOUPLED; not silently declared complete.

**07.5 readiness:** reviewed `prepare_inputs.py` constructs only frozen 100-case bundle; `run_config.py` requires exactly 100 cases and consumes precomputed MT/source spans. Not a general end-to-end blind evaluator. Current reviewer environment lacks ONNX Runtime, Transformers and tokenizers; actual model files not independently accessible; no direct independent Mac access. Isolated evaluator and bilingual human gold review not yet demonstrated. Final numerical acceptance criteria, corpus design/size and model-selection protocol not preregistered; no blind inputs released. **Authorize only LEXICAL-CANDIDATE-FREEZE-01 Phase 0** at `97af91bf35e88bf40cfc1958b29fe93e86cddaf8` (branch `research/lexical-candidate-freeze-01`): minimal reusable end-to-end runner with existing algorithms and external paths, exact asset/config/dependency manifest, synthetic contract tests and independent review. No new inference during Phase 0; after independent review, open dev parity required before final freeze. Do not introduce new infrastructure, data/weights publication, scoring changes or blind access for executor. No new production or Android task. Final freeze and blind execution remain BLOCKED; 07.6 awaits evidence. Owner decisions on resources/quality acceptance remain separate.

## LEXICAL-CANDIDATE-FREEZE-01 Phase 0 review — 30.11.2026

**CHANGES REQUESTED / Phase 1 NO GO**. Submitted public HEAD `f40820b5598a0e6b98634134bce08aefd3b7b66d`, tree `9c08704fb4e3fdfb5dcb7472bea2728ece6a275a`, sole parent `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`; branch `research/lexical-candidate-freeze-01`. Independent Git comparison 9 new files in authorized directory; applied provided diff and verified 9/9 Git blobs, 7/7 SHA256SUMS, REPORT and public identities byte-identical; ran 13/13 synthetic tests successfully. Public manifest SHA-256 `7fec809086b84393d3b95c1060eb78fe59f3f5ae1ab13a2a0a72e26fa5864627`, 13 listed assets 567,113,573 B (reported bundle, not full independent physical verification); verified actual previous U inventory `89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae` and replayed new ULongestSelector with accepted MWE core on 100 cases: 100/100 matching span/status/count/tap flag. No model inference; local real spec/preflight/full runtime/assets not supplied or independently reproduced. Accepted research HEAD remains compact checkpoint. Worktree clean/no inference reported, not remotely established.

Blocking findings: F01 verify_freeze trusts caller-supplied spec hash/size, does not bind to reviewed public identities; reproduced asset replacement plus changed spec accepted. F02 compact_common inserts sibling worktree code and .simalign-src in sys.path; manifest hashes different checkout paths; missing code silently omitted, installed versions recorded not enforced, tokenizer loaded by parent directory rather than verified actual file set. F03 adapter bypasses accepted run_case BPE max-length/no-truncation/actual input guards; inherited tokenizer truncation=True, long input not tested; capture actual IDs/masks/types and BPE mapping using existing helpers. F04 reproduced bool offset accepted, valid boundary following combining sequence rejected, empty OK accepted, out-of-range OK aborts entire evaluate. Preserve per-candidate ERROR, complete records, correct status counts; avoid output overwriting input/assets. Existing probe protocol uses tab-separated case IDs, so encode transport IDs or explicitly validate supported IDs before subprocess; avoid reserved warmup collisions and document actual probe behavior. Use pinned probe and accepted algorithms; do not make HTML a new candidate or introduce fallback. Check exact config path substitution and actual runtime inputs. No proof of change to model quality.

**Authorized R1 only:** same branch/worktree from submitted HEAD, changes restricted to lexical-candidate-freeze-01 orchestration, tests and manifest/report; compare real assets against trusted reviewed identities, externalize/verify exact imported dependency sources without implicit sibling dependency; check runtime and lock, tokenizer directory identity, original BPE limits and masks, preserve raw evidence; fix demonstrated validation defects, safe output separation. Add negative tests reproducing failures using synthetic assets/backends; no new model, inventory, inference, blind/gold, scoring thresholds, Android or new infrastructure. Update manifest for new code only; underlying accepted asset hashes unchanged. Independent R1 review before Phase 1. 07.4 closed; 07.5 preparation in progress; 07.6 pending; 07.2C separately blocked. No product approval.

## Ранняя проверка mobile feasibility — предложение к исполнению (30.11.2026)

Owner clarified product priorities: (1) tap-to-ready-translation latency, (2) responsive/smooth reading UI, (3) RAM/stability/energy/thermal behavior, (4) installed model size. Lexical quality is an independent constraint; do not trade it away merely to save storage. No size-only optimization target. Minimal sufficient test tooling; no general NLP evaluation platform.

Roadmap v2 unchanged. Proposed independent `ANDROID-FEASIBILITY-01` spike (not full Phase V, not product integration), in separate branch/worktree from accepted `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`; **PROPOSED — pending owner approval of early parallel execution**, no code/inference authorized by this entry. Existing 07.5 preparation and Phase 0 R1 repair continue unchanged, Phase 1 NO GO. Keep distinct worktrees and do not share mutable harness or run competing performance measurements. Blind execution remains BLOCKED.

Scope if approved: one local-only minimal ARM64 Android test Activity with sample text/tap/popover, reused existing build/toolchain and accepted adapters wherever feasible, background worker, one active candidate/session at a time; no production reader changes. Three configurations: Bergamot Native + U-LONGEST; same Bergamot + U-LONGEST + existing 8-layer ONNX FP32 ArgMax; same + existing ONNX dynamic INT8 ArgMax. FP32 becomes a mobile comparator only; prior 07.5 shortlist not silently changed. CPU EP first, preserve accepted Bergamot model/vocab/shortlist/config, source inventory, tokenizer, alignment/extraction semantics and exact weight hashes. Small automated mechanical parity on development inputs (actual MT, source policy, token IDs, alignment/extraction, UTF-16), not linguistic quality testing on phone. Block on unsupported build/runtime/asset or functional mismatch, no silent replacement. Build locally for owner-approved S25 Plus, no publication. Use same paths/models/configuration per comparison, serial runs, no competing load. Measure actual end-to-end tap-to-ready-popover first draw (proxy, not hardware-present timestamp), cold process/startup/model load/first tap separately, warmed model with uncached sentence, MT/selection/align/extraction timings, p50/p95/count/range, frame timing during reading/scroll, combined process RAM (PSS and RSS separately), crashes/OOM, thermal status and sustained reading behavior. Battery/power figures only if reliable device measurement available; otherwise explicitly unmeasured. Use ADB/platform metrics and simple JSONL/CSV, no new test platform. Same representative short/medium/long dev sentences, no blind data, actual MT and source matching in measured path, no precomputed answers. Fixed initial thread settings, report device/OS/power/refresh conditions; no parameter sweep. Short practical manual UX session by owner after automated run. Stop after evidence sufficient for choice or explicit blocker; no automatic acceleration/optimization iteration. No new models, quantization, caching/prefetch implementation, product APK release or architecture adoption. Existing model reuse (warm resident session) is not result caching. Evaluate possible sentence-level prefetch/cache only conceptually after measured need; future keys must include text/context and model/config/inventory identities, prioritize taps and cancel stale work, bounded resource use. If needed, separate bounded follow-up after review. Exact thresholds for UX and final selection are not frozen by this proposal; user comfort and quality constraints govern decision. Final Phase V ARM64 parity/licensing/UX gate remains required after 07.6/IV.
