# Текущее состояние Spanish Reader

Обновлено: 4 декабря 2026 г. (LC-ANDROID-ANCHORED-01 ACCEPTED WITH LIMITATIONS; SEMDEV-03 Stage A–E COMPLETE; Anchored DEVELOPMENT VALIDATED / FROZEN; production-код не изменён).

Предыдущие записи сохранены в Git-истории. Это индекс фактического состояния, а
не переписывание исторических результатов и не product acceptance.

## Кратко

Актуальное назначение и статус — в [GitHub Issues](https://github.com/fukamatacob/spainish-reader-huider/issues).
Общие указания — в [AGENTS](../AGENTS.md). Ниже — checkpoints и исторические
результаты в границах соответствующей проверки.

### SEMDEV-03 и Anchored Target Span — итог

| Поле | Значение |
|---|---|
| Задача | `ANCHORED-INDEPENDENT-DEV-01` (#126–#130) |
| Ветка | `research/anchored-independent-dev-01` |
| Авторизованный checkpoint | `1c46dc607259b89ad7057fd63bd75c75634a4e5e` |
| Исполненный checkpoint | `3e3b7a69e9873e06fa33152dfe9069788f0d9dbc` |
| Handoff Stage D | `96718603728c0a1fa016eaa96a4b23ede6ead895` (text-free агрегат) |
| Вход | `input.jsonl` 56 425 B, `00c31085…`, 240 записей `SD03-0001…SD03-0240` |
| Замороженный эталон | YES 232 / NO 5 / AMBIGUOUS 2 / UNSCORABLE 1 |
| Технический результат | baseline 217 OK / 23 ABSTAIN / 0 ERROR; candidate идентично; changed status 0; changed primary 24; рёбра 391→26→25 |
| Inference | 1 батч Bergamot, 240 запросов, 240 ONNX `session.run`, warmup 0, retry 0 |
| Семантика (232 YES) | CORRECT 173→**181**, strict 74,57 %→**78,02 %**, selective 82,78 %→**86,60 %** |
| Критерии | **7/7 PASS** (прирост +8 при пороге ≥7; регрессии 2 при лимите ≤2) |
| Приватный архив Stage D | 92 235 772 B, `b076508c…`, 265 файлов |
| Приватный архив ревью TL | 98 059 B, `7cc06f93…`, Library |

**Решение TL:** Anchored — **DEVELOPMENT VALIDATED / FROZEN**, предпочтительная
desktop-конфигурация. Интеграция в продукт **NOT AUTHORIZED**.

**Ограничения:** один AI-проход семантической оценки, не человеческая валидация
и не сертифицированный blind holdout; оба эталонных прохода — одна модельная
семья, во втором был доступ к метаданным проекта; проверка на новых документах
того же корпуса, не на другом жанре; фактическое исполнение на Mac независимо не
повторялось. Один прежний комментарий раскрыл частное решение эталонной
разметки — повторять его в передачах нельзя.

### Фиксация Language Core перед экспериментальной Android-интеграцией

Решение владельца от 2026-12-04: сохранить исследовательский checkpoint неизменным,
вести дальнейшую экспериментальную Android-интеграцию в отдельной ветке,
не дублировать исследовательские артефакты и не повторять эксперименты.

- Итоговый исследовательский commit: [`c6ab0c51b49d97c405e4e54f41bfaa372df5bed5`](https://github.com/fukamatacob/spainish-reader-huider/commit/c6ab0c51b49d97c405e4e54f41bfaa372df5bed5).
  Отличие от принятого handoff `96718603728c0a1fa016eaa96a4b23ede6ead895` —
  только итоговая запись PROJECT_STATE.md. Код соответствует `1c46dc607259b89ad7057fd63bd75c75634a4e5e`.
- Именованный тег: [`lc-research-anchored-v1`](https://github.com/fukamatacob/spainish-reader-huider/tree/lc-research-anchored-v1),
  **цель — именно `c6ab0c51b49d97c405e4e54f41bfaa372df5bed5`**.
  **Тег создан и проверен:** локальный `git tag` указывает на
  `c6ab0c51b49d97c405e4e54f41bfaa372df5bed5`, push выполнен без force,
  `git ls-remote --tags origin refs/tags/lc-research-anchored-v1` возвращает тот
  же SHA. Переключение worktree и изменения исходников не выполнялись.
- [#130 — CLOSED](https://github.com/fukamatacob/spainish-reader-huider/issues/130);
  [решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/130#issuecomment-7416467238):
  Stage D ACCEPTED WITH LIMITATIONS, Stage E PASSED; Anchored DEVELOPMENT VALIDATED / FROZEN.
  SEMDEV-02: 175→186/229 CORRECT (+4,80 п.п., screening).
  SEMDEV-03: 173→181/232 CORRECT (+3,45 п.п., independent development validation),
  10 улучшений до CORRECT, 2 регрессии, 1 новый INCORRECT, 7/7 gates PASS;
  217 OK / 23 ABSTAIN / 0 ERROR в обеих конфигурациях.
  Это не финальная human-reviewed оценка или product acceptance.

#### Существующие места хранения (не публиковать содержимое)

Артефакты не переупаковывались. TL повторно проверил SHA-256 существующих файлов
и внутренние пломбы A/B/C/E; три части D проверены потоково без создания нового
архива. Library содержит соответствующие файлы указанного размера. В публичном
Git сохраняются только исходники и агрегаты; доступ к закрытым B/E — владелец/TL,
не исполнитель.

| Материал | Существующее расположение | SHA-256 / размер |
|---|---|---|
| Stage A | Personal Library `/SEMDEV-03-STAGE-A-INPUT.zip` | `e3197c3bd0cc49c76098f594f0ff64988a7908adfd159f635c72f6cd98171b76`, 81 614 B |
| Stage B frozen reference (TL private) | Personal Library `/SEMDEV-03-STAGE-B-TL-ADJUDICATED(1).zip` (не прежняя версия без суффикса) | `c429c5877e70921dd6675f7d37e1ec97272dbdf4452c6d50dc74200ff98694ff`, 213 582 B |
| Stage C source overlay | Personal Library `/Reader Huider/ANCHORED-INDEPENDENT-DEV-01-SOURCE.zip` | `ed39b932d6dc2798511b6466150ee87afcc2107a695428b19fb3f80275c5ae10`, 86 940 B |
| Stage C TL review | Personal Library `/ANCHORED-INDEPENDENT-DEV-01-STAGE-C-TL-REVIEW.zip` | `f2372ff247b34982d6d177d690f27cf6a7a81b08bdf12a73589d04c740cc4fde`, 16 121 B |
| Stage D native inference + tensors + replay | Существующий приватный Mac архив `ANCHORED-INDEPENDENT-DEV-01-STAGE-D-EVIDENCE.zip`; также Personal Library `/Reader Huider/STAGE-D-EVIDENCE.zip.paa`, `.pab`, `.pac` (в этом порядке) | `b076508c472aafed312e30ce06fcc59cd1f239275cdbe8f08d0c4a4109b29857`, 92 235 772 B в сборе |
| Stage E verdicts and TL replay (private) | Personal Library `/SEMDEV-03-STAGE-E-TL-PRIVATE.zip` | `7cc06f930d159bc702644da0a8b694251f4766946e542d14a92eae7348b06e76`, 98 059 B |
| Stage E aggregate | Personal Library `/Reader Huider/SEMDEV-03-STAGE-E-TL-AGGREGATE.md` и #130 | Только агрегаты |

На Mac исходные рабочие данные Stage D находятся в существующем ignored
`worktrees/anchored-independent-dev-01/artifacts/ANCHORED-INDEPENDENT-DEV-01/`
(`stage-d-input/`, `stage-d-run1/`, `stage-d-anchored1/`).
Расположение и идентичности runtime assets определяются принятым
[`run_semdev.py` / PINS](https://github.com/fukamatacob/spainish-reader-huider/blob/1c46dc607259b89ad7057fd63bd75c75634a4e5e/experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01/run_semdev.py)
и runtime manifest внутри Stage D: sibling worktrees `bergamot-desktop-01`
(probe, config, model/shortlist/vocab), `aligner-compact-01` (INT8 ONNX,
tokenizer bundle, venv), `simalign-desktop-01` (core/upstream) и
`mwe-source-unit-01` (inventory-U.json). Сохранять существующие ресурсы по
этим путям; не удалять при cleanup. Фактические Mac bytes подтверждены
локальным preflight Stage D (20/20 pins); TL повторно не имеет прямого доступа
к файловой системе Mac. Текущая проверка подтверждает переданные файлы и
Library, а не новый физический аудит Mac. Не нужен дополнительный архив или
новый inference.

**Дальнейшая работа:** экспериментальная Android-интеграция —
отдельная ветка `work/lc-android-anchored-experimental-01`, исходная база —
итоговый исследовательский commit (допустим исключительно документальный
потомок с этой записью); не менять исследовательскую ветку и тег после фиксации.
Это разрешение на экспериментальное направление, не приёмка Android-реализации
и не production integration. Roadmap 07.5 (свежий закрытый holdout и независимая
двуязычная проверка) остаётся PENDING; JVM/Android parity и ресурсная валидация
отдельны. Новые inference и тюнинг исследования не авторизованы.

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

## LC-ANDROID-ANCHORED-01 — Anchored на Android-стенде

| Поле | Значение |
|---|---|
| Статус | **ACCEPTED WITH LIMITATIONS** (TL, #131) |
| Ветка | `work/lc-android-anchored-experimental-01` |
| Base commit | `ac4badd1794a8c82e88f7bc75a209568e3ed5063` |
| Принятый checkpoint | `f9c8e29b178ab76af0c44dce332886c73f7f2fa3` (tree `6fae23e0`) |
| Research-тег | `lc-research-anchored-v1` = `c6ab0c5` — не изменён |
| Issue | [#131](https://github.com/fukamatacob/spainish-reader-huider/issues/131) — CLOSED |
| Компоненты | `AnchoredTargetSpan` (чистый JVM), `TargetSpanExtraction`, `SimilarityComputation`, `MutualArgMax`, `AnchoredCandidateRouting`, режим `B-INT8-ANCHORED` |
| JVM-тесты | 71 component + 51 pipeline route + 7 numerics = **129 assertions, 0 failed** |
| Same-matrix replay | 240/240, 3314 поля, 0 расхождений |
| Same-vector replay | 240/240 decisions, 240/240 ArgMax links |
| Негативные проверки | **9/9** |
| Android smoke | SYN-001…003 `OK/OK`, SYN-004 `OK/ABSTAIN` (`DISCONTIGUOUS_TARGET_ALIGNMENT`) |
| Приватные записи | `experiments/06-integration/ANDROID-FEASIBILITY-01/artifacts/lc-android-anchored-01-r2/` (gitignored) |
| Text-free агрегат | `experiments/06-integration/ANDROID-FEASIBILITY-01/evidence/lc-android-anchored-01-r2/summary.json` |

**Что принято:** экспериментальный Android-стенд с Anchored post-processing на
существующей INT8-модели, без изменения production `:core`, `:app` и Reader UI.
Реализация прошла R01–R07: сохранение ERROR/ABSTAIN baseline, отсутствие
повторной токенизации, genuine same-matrix replay, корректная маршрутизация
кандидата, единый extractor, double-точность similarity, сохранение контракта
экспорта и изоляция ошибок токенизации.

**Ограничения приёмки:**

- Счётчики inference подтверждены структурой кода (`Pipeline.java`: один
  `nativeTranslate`, один `align`), но не инструментальными измерениями.
- Фактическое расширение span на Android в smoke-случаях не наблюдалось: во всех
  четырёх случаях `admitted_edges` пуст, `component` из одного слова.
- JVM и Android тесты TL самостоятельно не запускал; same-matrix и same-vector
  приняты по отчёту, Python-эталон воспроизведён независимо (4080/4080 полей).
- Утверждений об улучшении языкового качества на Android не делается.

**Следующий этап:** экспериментальное подключение Language Core к Reader Huider
без замены механизма переводов по умолчанию. Production adoption **NOT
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

Technical constraints: the APK is ~1.0 GB because it embeds both accepted ONNX
models; the `cmdline-tools/latest` SDK directory was repaired minimally after a
`ClassNotFoundException`; no production app, model weights, tokenizer,
extraction algorithm or Android app integration was changed. Owner physical
testing on Galaxy S25 Plus is **not** authorized until independent review of
this first handoff.

## Текущий исходный checkpoint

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

## Статусы

| Область | Фактический статус | Evidence / ограничение |
|---|---|---|
| UX-D 0.3.1 R1 | Source review **ACCEPTED** | `f73220a`, tree `a4fe049`; 164 checks в R1 |
| UX-DEVICE-BUILD-01 | Source/build metadata **ACCEPTED** | `4772bb5`; APK `0.3.1-ux1-int1` |
| Тестовая APK `0.3.1-ux1-int1` | **NOT ACCEPTED** | Independent APK review **BLOCKED**: binary not supplied; physical D-test not run |
| Старая APK 0.3.1 | **NOT ACCEPTED** | `d92f01b2...f9871e`, versionCode 4; физический D-test pending/not performed |
| INT1 | **DEVICE TESTED — PARTIAL** | Old 0.3.1 D-test не завершён; product/APK review отсутствует |
| 0.3.2 | **NOT STARTED** | Scope-документ существует; реализация не начиналась |
| PoC 07 (lexical translation) | **07.1 DATASET ACCEPTED FOR SMOKE; R2 CONTRACT REVIEW PENDING / NO INFERENCE** | [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md); development v2 frozen; dict-xs/Bergamot baseline не запускались |
| Public repo migration | **ACCEPTED** | PUBLIC-REPO-SYNC-01; main не изменён |
| Language Core audit | Основной аудит завершён; **R1 BLOCKED** | LANG-ARCH-AUDIT-01, вариант A; исторические PoC 02/03 и лицензии ещё не приняты; не блокирует dev smoke dict-xs/Bergamot |
| Lexical eval v2 | **ACCEPTED FOR SMOKE; R2 CONTRACT READY FOR REVIEW** | LEXICAL-EVAL-FREEZE-01-R2; data checkpoint `c9eefae`; 109 single + 11 MWE; 115 tap-only + 5 given-span; gold `UNREVIEWED` |
| Prediction contract v3 | **READY FOR INDEPENDENT R2 REVIEW** | prediction/scoring split; predicted English spans preserved; 32 tests; input/gold unchanged |
| Lexical eval v1 | **HISTORICAL / CHANGES REQUESTED** | LEXICAL-EVAL-FREEZE-01 checkpoint `57eb430`; preserved unchanged under `v1/`; not for new experiments |
| ANDROID-FEASIBILITY-01 | **ACCEPTED** | FV-FIX-01 accepted; fix commit `a8a2854`; 104-case post-fix predictions identical to accepted Android; negative/edge suite complete; owner performance acceptance separate |
| LEXICAL-BLIND-EVAL-01 | **EXECUTION READY — REVIEW REQUIRED** | Frozen input-only runner `75a7cf2`; APK `7b28cf9c…`; 4-case synthetic smoke 12/12 matched; no blind/gold access |

## Последний технический прогон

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

## GitHub и публикация

- `main` публичного репозитория не перезаписывался и не force-push-ился.
- Текущая audit-ветка `audit/language-core-01` публикуется отдельно от `main`;
  default branch не меняется.
- Публичный `main` и новая история **несвязаны**. Автоматический merge
  запрещён; смена default branch/слияние — решение владельца.
- Приватный репозиторий сохранён; он не является основным рабочим remote.
- Старые guard/snapshot-механизмы удалены из актуального tip; в истории Git
  они остаются как исторические артефакты. Новые guard-механизмы не создаются.
- В публичную ветку не входят APK, внешние словари/пакеты, blind holdout/gold,
  персональные тексты, секреты и старые PoC-ветки, не входящие в проверенную
  историю.

## Известные ограничения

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
- Готовые NLP/WSD-технологии ещё не сравнивались в новом едином эксперименте;
  архитектура не выбрана. Former disclosed holdouts — только regression;
  independent holdout/gold недоступен исполнителю.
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

## Следующие gates

1. **LANG-ARCH-AUDIT-01 R1 (вариант A):** проверить лицензии и опубликовать только разрешённые оригинальные истории PoC 02/03. Статус **BLOCKED**; не блокирует независимый development smoke dict-xs/Bergamot и не входит в их критический путь.
2. **Independent R2 contract review:** проверить prediction v3/scoring v1, сохранение predicted English evidence, semantic validation, combining-mark regression и неизменность input/gold; v1 — исторический. Dataset v2 уже accepted for smoke.
3. **DICT-XS / BERGAMOT desktop experiments:** запускать после R2 review, на одном input hash и раздельных метриках `tap_only`/`given_span`; сохранять raw MT/alignment evidence; нейтральный baseline — отдельно при доступности PoC 02.
4. **PoC 07:** после приёмки контрактов — изолированные desktop-эксперименты; независимые smoke при блокере R1 требуют явного решения. См. [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md).
5. **APK binary review:** передать бинарник согласованным каналом; до этого
   APK acceptance **BLOCKED**.
6. **Physical D-test:** владелец отдельно проверяет согласованные UX-сценарии
   на S25 Plus; device acceptance не заявляется и не используется для массовой
   лингвистической оценки.
7. **Public main / default branch:** владелец выбирает merge/replace/default
   branch; force-push в main запрещён.
8. **Distribution:** отдельное решение по лицензиям/provenance English Pack.
9. **Language quality:** независимый корпус, human review и blind holdout вне
   доступа OpenCode.

## Обновление записи

При изменении проверенного checkpoint актуализируй входные ссылки и границы
проверки. Оперативные результаты, блокеры и решения остаются в Issue.
