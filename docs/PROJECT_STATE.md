# Текущее состояние Spanish Reader

Обновлено: 4 декабря 2026 г. (SEMDEV-03 Stage A принят, Stage C принят, Stage B ожидает аннотации; Recovery REJECTED FOR PROMOTION; Roadmap v2; LEXICAL-EVAL-FREEZE-01-R2; production-код не изменён).

Предыдущие записи сохранены в Git-истории. Это индекс фактического состояния, а
не переписывание исторических результатов и не product acceptance.

**Где смотреть актуальный статус.** Настоящий документ — единственный источник
текущего состояния задачи. Файлы `README.md` и `evidence/summary.json` внутри
замороженных research-веток (`research/anchored-target-span-01` и другие)
фиксируют состояние на момент сдачи работы и намеренно не обновляются после
приёмки: правка принятого checkpoint изменила бы воспроизводимую запись. Поэтому
статус `READY FOR REVIEW` внутри такой ветки означает «сдано на ревью», а не
«ревью не пройдено»; фактический итог — в таблицах ниже.

**Ветки несовместимы по namespace — это намеренно.** `research/anchored-independent-dev-01`
принимает только `SD03-0001…SD03-0240`. Если подать ему baseline SEMDEV-02, он
отвергнет вход сообщением `case ID 'SD02-0001' is out of sequence at row 1`.
Это правильное поведение новой идентичности, а не сбой. Для воспроизведения
принятых результатов SEMDEV-02 нужно работать в ветке
`research/anchored-target-span-01` (`29aff2b`) или
`research/recovery-independent-dev-01`: проверено, что там replay побайтно
воспроизводит эталон `0f1e88ff…`.

**Проверено фактическим запуском:** при подмене файла runner сначала сверяет
SHA-256 входа (`input SHA-256 differs`), затем количество записей, и только
потом порядок `case_id`. Поэтому произвольный изменённый файл отвергается
раньше, чем начинается разбор; сообщение `out of sequence` появится только на
файле с правильным хешем и неверным порядком — то есть в реальном Stage D оно
означало бы действительную проблему, а не подмену данных.

## Кратко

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
| RECOVERY-INDEPENDENT-DEV-01 | **COMPLETE — Recovery REJECTED FOR PROMOTION** | Stage D handoff `7ccd4e3` на чекпоинте `0e15c9d`; SEMDEV-02 240 входов; semantic stage E выполнен TL; #124 и #125 закрыты |
| ANCHORED-TARGET-SPAN-01 | **R1 ACCEPTED; алгоритм FROZEN — eligible for independent validation** | Checkpoint `29aff2b`; #126 и #127 закрыты; semantic screening 7/7 PASS, CORRECT 175 → **186**, strict 76,42 % → **81,22 %**, регрессии **1**, новых INCORRECT **0**, OK→ABSTAIN **0**; внедрение в продукт NOT AUTHORIZED |
| SEMDEV-03 | **Stage A ACCEPTED WITH LIMITATIONS; Stage B PENDING (owner action required)** | Подготовлено TL без задачи OpenCode; `input.jsonl` `00c31085…`; 240 случаев, 205 документов, 0 пересечений; независимая проверка координатором NOT REQUIRED; inference и интеграция NOT AUTHORIZED |

### ANCHORED-TARGET-SPAN-01 — завершённый эксперимент (FROZEN)

Структурно ограниченное расширение уже существующего целевого span вместо
глобального восстановления связей. Если baseline не OK — результат не
изменяется. Допускаются только рёбра, чей source-конец входит в выбранные
исходные индексы и чей target-конец попадает в максимальную последовательную
лексическую компоненту, содержащую исходный целевой span. Все исходные
alignment-рёбра сохраняются. Переход `OK → ABSTAIN/ERROR` трактуется как
нарушение инварианта реализации, а не как повод для fallback.

Данные: сохранённое доказательство SEMDEV-02 (`59e77036…`), 240 случаев, без
нового inference. SEMDEV-02 здесь — development screening, не независимая
валидация.

Критерии приёмки (зафиксированы TL до исполнения): прирост CORRECT ≥7 из 229;
регрессии CORRECT ≤2; новые INCORRECT ≤2; ordinary не хуже; новых
неподдержанных NO и необоснованных AMBIGUOUS — 0; переходов
`OK → ABSTAIN/ERROR` — 0.

**Результат semantic screening (development, не независимая валидация):**

| Метрика | Baseline | Global Recovery | Anchored |
|---|---:|---:|---:|
| CORRECT | 175 | 182 | **186** |
| PARTIAL | 14 | 5 | 6 |
| INCORRECT | 15 | 12 | 12 |
| ABSTAIN | 25 | 30 | 25 |
| Strict accuracy | 76,42 % | 79,48 % | **81,22 %** |
| Coverage | 89,08 % | 86,90 % | **89,08 %** |
| Selective accuracy | 85,78 % | 91,46 % | 91,18 % |

Все 7 критериев PASS: прирост +11, регрессии 1, новые INCORRECT 0, ordinary +6,
нули по NO/AMBIGUOUS, ноль переходов статуса. Технически 208 OK / 32 ABSTAIN /
0 ERROR в обеих конфигурациях, допущено 27 рёбер в 25 строках.

Алгоритм заморожен. R1 (#127) исправлен и принят: `upstream_failure`
проверяется до любых success-полей, `failure_case()` делегирует принятому R2
`_failure_evidence`; 151 тест исполнен TL независимо, паритет 240 решений
подтверждён побайтово (`0f1e88ff…`). Принятый checkpoint —
`29aff2bb536b05619160c52310b86553a9c476f5`, ветка
`research/anchored-target-span-01`.

**Артефакты приёмки** (все сохранены в `~/Downloads/HBE-300-run/private-evidence/`):

| Артефакт | Размер | SHA-256 |
|---|---:|---|
| `ANCHORED-TARGET-SPAN-01-R1-EVIDENCE.zip` | 153 736 B | `fb9d5263…` |
| `ANCHORED-TARGET-SPAN-01-R1-SOURCE.zip` | 31 176 B | `c02e584d…` |
| `ANCHORED-INDEPENDENT-DEV-01-SOURCE.zip` | 86 940 B | `ed39b932…` |

Независимая валидация — следующий этап. Выборка уже сформирована TL и
зафиксирована как SEMDEV-03 Stage A (см. ниже). Inference не запускается до
приёмки входного замороженного набора и эталонной разметки. Интеграция в
продукт не авторизована. Baseline Mutual ArgMax + U-LONGEST сохраняется до
независимых результатов.

**Терминология (уточнение TL):** ACCEPTED относится к технической реализации
R1 и завершённому эксперименту, а не к выбору алгоритма для продукта.
Алгоритм — **FROZEN / ELIGIBLE FOR INDEPENDENT VALIDATION**; семантическое
качество — development screening 81,22 %; внедрение — **NOT AUTHORIZED**.

### SEMDEV-03 — независимая выборка

| Параметр | Значение |
|---|---|
| Статус Stage A | **ACCEPTED WITH LIMITATIONS** (подготовлено TL, независимая проверка координатором NOT REQUIRED) |
| Статус Stage B | **PENDING — требует действия владельца** (два чистых чата, архив из Library, возврат результатов; процедура ниже) |
| Корпус | 14 287 предложений AnCora |
| Исключено документов train | 310; реестр предложений 780 |
| Новая выборка | 240 случаев, 205 уникальных документов |
| Пересечения с предыдущими | 0 предложений, 0 документов |
| Детерминированность | PASS (два запуска) |
| `input.jsonl` SHA-256 | `00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc` |
| `SEMDEV-03-STAGE-A-INPUT.zip` | 81 614 B, 13/13 сумм |

Распределение сохранено: ordinary 160, ADP/SCONJ/CCONJ 20, AUX/PRON 20,
MWT_VERB_AUX_PRON 20, fixed/compound 20. Отличия от SEMDEV-02 — только новый
seed `RH-SEMDEV-03` и расширенный список исключений.

**Критерии независимой валидации (зафиксированы до предсказаний):** прирост
CORRECT ≥3 п.п.; регрессии CORRECT ≤2; новые INCORRECT ≤2; ordinary не хуже;
новых неподдержанных NO и необоснованных AMBIGUOUS — 0; новых технических
отказов — 0. Абсолютный минимум дополнительных CORRECT определится после
фиксации числа YES по формуле округления вверх 3 % от знаменателя.

Эталонную разметку TL выполняет сам: два независимых AI-прохода в отдельных
чатах без доступа к истории проекта и результатам алгоритмов, затем
собственная лингвистическая проверка. **OpenCode в аннотации не участвует.**
Inference и интеграция не авторизованы.

### Архитектурное решение по checkpoint SEMDEV-03

TL **APPROVED** отдельный checkpoint с единой замороженной конфигурацией
идентичности. Существующий runner не превращается в универсальный
конфигурируемый инструмент.

| Параметр | Значение |
|---|---|
| Dataset | SEMDEV-03 |
| Case prefix | `SD03-` |
| Count | 240 |
| Input SHA-256 | `00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc` |
| База | `29aff2bb536b05619160c52310b86553a9c476f5` |
| Новая ветка | `research/anchored-independent-dev-01` |

Запрещено: произвольный input hash через CLI, автоматическое принятие
идентичности входного файла, отключение проверок для совместимости.
Исторический checkpoint SEMDEV-02 остаётся неизменным.

**Основание:** идентичность используется не только при чтении входов, но и при
построении runtime manifest, проверке порядка записей, контроле полноты baseline
и формировании paired evidence. В `run_semdev.py` `expected_hash` и `count`
вычисляются при определении `load_cases`, поэтому подмена глобальных переменных
после импорта недостаточна. Всего 42 упоминания `SD02` в коде и 39 в тестах —
адаптация является одной ограниченной задачей идентичности, а не новым циклом
разработки алгоритма.

Локализация констант, проверенная координатором: `run_semdev.py:34-35` содержит
`INPUT_SHA256` и `COUNT`, но **не** имеет `CASE_ID_PREFIX` — префикс `"SD02-"`
проверяется там литералом на строке 269. `replay_candidate.py:38-40` и
`anchored_span.py:55-57` содержат полный набор из трёх констант.

**Требования к заданию:** все 151 существующий тест с согласованной адаптацией
fixtures; отклонение SEMDEV-02, неправильного SHA, количества, префикса,
порядка и дубликатов `case_id`; отклонение несовместимого runtime manifest;
неизменность алгоритмических функций, ERROR-контракта и baseline-first gate;
полный синтетический цикл runner → sealed baseline → Anchored replay.

Для inference потребуется только `input.jsonl` (56 425 B); полный архив,
манифест отбора и пакет аннотации не нужны. Порционная передача Stage D с Mac в
чат не доказывает работоспособность обратного направления.

Порядок работ, установленный TL:

| Этап | Владелец | Статус |
|---|---|---|
| Stage B — эталонная разметка и фиксация gold | TL | ожидает аннотаций |
| **Stage C — адаптация идентичности и тесты** | **OpenCode** | **ACCEPTED WITH LIMITATIONS, `1c46dc6`, #128 и #129 закрыты**; 186 тестов, 72/73 функций побайтно идентичны |
| Независимая приёмка Stage B и C | TL | — |
| Stage D — единый inference + Anchored replay | — | только по отдельному GO; preflight на Mac обязателен |

**Mac preflight — PASS (локально, координатор):** на принятом checkpoint
`1c46dc6` `check_environment()` OK, `validate_manifest(manifest_identity())` OK,
идентичность SEMDEV-03 / `SD03-` / 240 активна, авторизация
`semdev03-authorized`, **20/20 runtime pins** верифицированы по SHA-256 и
размеру. Модели не загружались, ONNX-сессия не создавалась, inference не
запускался. Это закрывает ограничение приёмки Stage C в части физических байтов
Mac-ассетов; в документации TL ограничение независимой проверки сохраняется,
поскольку байты проверены на стороне координатора.

Осталось два условия до Stage D: эталонная разметка Stage B и передача
замороженного `input.jsonl`. Подготовительных задач на стороне OpenCode больше
нет; искусственно занимать исполнителя дополнительными проверками не требуется.

**Канал передачи входов — согласован и проверен.** TL решил передавать только
сжатый `input.jsonl` (gzip + Base64, три части, ~25 140 символов), без манифеста
отбора, эталона и вердиктов; формат JSONL не меняется. Координатор проверил канал
на реальных данных: `input.jsonl` SEMDEV-02 (57 289 B) прошёл gzip → base64 →
обратное декодирование с побайтным восстановлением исходного SHA-256. Приём:
склейка частей, декодирование, распаковка, проверка размера 56 425 B и SHA-256
`00c31085…`; файл попадает в `artifacts/ANCHORED-INDEPENDENT-DEV-01/stage-d-input/`
(каталог создан, покрыт `.gitignore`) только при полном совпадении.

**Точные команды Stage D для SEMDEV-03** (проверены по фактическому `--help`;
пути указаны для worktree `anchored-independent-dev-01`):

```sh
PY="/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/aligner-compact-01/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/.venv-onnx/bin/python"
WORKTREE="/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/anchored-independent-dev-01"
PRIVATE="$WORKTREE/artifacts/ANCHORED-INDEPENDENT-DEV-01"

# 1. runtime manifest строится самим модулем
"$PY" -B -c 'import sys; sys.path.insert(0, "'"$WORKTREE"'/experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01"); import run_semdev as r; open("'"$PRIVATE"'/runtime-manifest.json","wb").write(r.json_bytes(r.manifest_identity()))'

# 2. baseline: один Bergamot-батч, ярлык только semdev03-authorized
"$PY" -B "$WORKTREE/experiments/06-integration/LEXICAL-EVAL/recovery-independent-dev-01/run_semdev.py" \
  --input "$PRIVATE/stage-d-input/input.jsonl" \
  --manifest "$PRIVATE/runtime-manifest.json" \
  --output "$PRIVATE/stage-d-run1" \
  --execution-mode semdev03-authorized

# 3. anchored replay, model-free
"$PY" -B "$WORKTREE/experiments/06-integration/LEXICAL-EVAL/anchored-target-span-01/anchored_span.py" \
  --records "$PRIVATE/stage-d-run1/records.jsonl" \
  --tensors "$PRIVATE/stage-d-run1/tensors" \
  --output "$PRIVATE/replay1"
```

Выходные каталоги обязаны быть новыми прямыми потомками `$PRIVATE` — replay
отвергает любой другой путь. Запуск не начинать без отдельного GO TL.

Приоритет TL: сначала Stage B — передача `SEMDEV-03-STAGE-B-ANNOTATION-PACKET.zip`
двум независимым аннотаторам через отдельные чаты, прикрепляя архив напрямую из
Library. Передача входов исполнителю — после фиксации эталона.

**Блокер Stage B требует действия владельца.** TL подтвердил, что сам не может
создать два изолированных чата, прикрепить архив и запустить аннотаторов — это
ограничение его среды. Участие координатора исключено: регламент запрещает
участие OpenCode в процедуре Stage B, а два прохода должны быть независимы друг
от друга, тогда как координатор уже знает технические результаты эксперимента.

**Инструкция владельцу (от TL):**

1. Открыть два отдельных временных чата **вне проекта** Reader Huider — чтобы
   исключить доступ к истории и памяти проекта.
2. Прикрепить в каждый `SEMDEV-03-STAGE-B-ANNOTATION-PACKET.zip` из Library.
3. Передать обоим одинаковый промпт: изучить архив, выполнить `TASK.md` в полном
   объёме с соблюдением лингвистического контракта и формата, самостоятельно
   оценить все 240 случаев, не использовать сведения из других диалогов и
   внешние эталоны, подготовить полный архив результатов по `TASK.md`.
4. Передать оба архива результатов в рабочий чат.

Дословный текст промпта для копирования в оба чата:

```text
Изучи приложенный архив. Выполни задание TASK.md в полном объёме, строго соблюдая
лингвистический контракт и формат выходных данных.

Самостоятельно оцени все 240 случаев. Не используй сведения из других диалогов,
предыдущих экспериментов или внешние эталонные аннотации.

Подготовь полный архив результатов в соответствии с требованиями TASK.md.
```

Предпочтительно две разные модели (например, ChatGPT и Claude) — это снижает
зависимость разметки от особенностей одной модели, хотя не гарантирует
объективность. После получения результатов TL проводит окончательную проверку
всех 240 случаев, разрешает расхождения и фиксирует эталон.

Stage C выполняется параллельно Stage B: техническая адаптация не требует
реальных предложений, эталона или результатов моделей. Передача реального
`input.jsonl` пока не решена, но техническую адаптацию она не блокирует.

**Stage C — вердикт TL:** основная архитектура **ACCEPTED**, текущая реализация
**CHANGES REQUESTED**, R1 авторизован (#129). Дефект: во всех трёх модулях
`_load_identity()` возвращает найденный в `sys.modules` объект без проверки
происхождения, хотя `semdev03_identity.py:110` уже содержит `verify_location()`
и использует его внутри себя. Тест
`test_a_foreign_profile_module_is_not_silently_accepted` проверяет только
тождество объектов, а не отклонение постороннего. Тест порядка вызывает
`load_cases()` напрямую, а не `main()`, и потому не доказывает порядок в CLI;
сам порядок в коде корректен.

Подтверждено TL: 105 pipeline + 46 adapter + 30 identity = **181** тест.
Документальные коммиты в соседнем worktree допустимы, откат не требуется.

Ограничения, зафиксированные TL: выборка сформирована им же и воспроизведена
дважды, но не проверена отдельным независимым исполнителем; источник остаётся
прежним (новостной AnCora); неизвестные исторические наборы не позволяют
заявлять абсолютное отсутствие пересечений. TL принял Stage A как
**ACCEPTED WITH LIMITATIONS**, отдельная проверка координатором признана
NOT REQUIRED и не превращается в блокирующий этап.

Независимая проверка со стороны координатора оказалась технически невозможной:
архивы SEMDEV-03 приложены к чату, но не скачиваются в сессию (клик Download
не создаёт файл, backend отвечает 401), а воспроизведение sampler требует JDK
для оригинального `ReaderTokenizer`, которого в системе нет. Проверенный канал
передачи бинарных данных — порционная передача частями, сработавшая для архива
Stage D. Этот вопрос остаётся открытым для передачи входов аннотаторам и
исполнителю, но не для аудита sampler.

## RECOVERY-INDEPENDENT-DEV-01 — итог Stage D/E

| Поле | Значение |
|---|---|
| Execution checkpoint | `0e15c9d5756ecf56baf4278b8a5726090ab5692d` / tree `da249ff53ef75d1e37f69f6014d4000581a0b534` |
| Handoff commit | `7ccd4e33c6b6a71e13fa23991efc007123db7a5d` (только README + text-free агрегат) |
| Branch / worktree | `research/recovery-independent-dev-01` / `worktrees/recovery-independent-dev-01` |
| Вход | `SEMDEV-02-STAGE-A-INPUT.zip` `784a5def…`; `input.jsonl` `67ef077b…`; 240 записей SD02-0001…0240 |
| Baseline | Mutual ArgMax + U-LONGEST: 208 OK / 32 ABSTAIN / 0 ERROR |
| Candidate | + fixed Recovery: 203 OK / 37 ABSTAIN / 0 ERROR |
| Технические изменения | 432 добавленных ребра в 186 строках; 27 отклонённых целей; 9 изменённых статусов; 33 изменённых primary |
| Execution | 1 батч Bergamot, 240/240 переводов, 240/240 ONNX, 0 warmup, 0 retry, 0 inference в replay |
| Baseline seal | 248/248; replay seal 2/2; 240 NPZ |
| Приватный архив Stage D | `RECOVERY-INDEPENDENT-DEV-01-STAGE-D-EVIDENCE.zip`, 94 336 525 B, `59e77036…`, 265 файлов |
| Приватный архив ревью TL | `SEMDEV-02-STAGE-D-TL-PRIVATE.zip`, 72 578 B, `76ada49b…`, 17/17 сумм (остаётся у TL) |
| Публичный агрегат | `evidence-d/summary.json` |

**Семантическая оценка (229 случаев YES, один AI-проход TL, не blind holdout):**

| Метрика | Baseline | Recovery |
|---|---:|---:|
| CORRECT | 175 | 182 |
| PARTIAL | 14 | 5 |
| INCORRECT | 15 | 12 |
| ABSTAIN | 25 | 30 |
| Strict accuracy | 76,42 % | 79,48 % |
| Coverage | 89,08 % | 86,90 % |
| Selective accuracy | 85,78 % | 91,46 % |

**Пороги:** чистый прирост +7 (≥7) PASS; новые INCORRECT 1 (≤2) PASS; ordinary
+2 PASS; новые неподдержанные NO 0 и необоснованные AMBIGUOUS 0 PASS;
**регрессии CORRECT 6 при лимите ≤2 — FAIL**. Все шесть условий обязательны.

**Причина регрессий:** все семь переходов `OK→ABSTAIN` вызваны новыми
релевантными рёбрами, создающими лексические разрывы
(`DISCONTIGUOUS_TARGET_ALIGNMENT`); шесть из них были ранее правильными.

**Решение TL:** Recovery **REJECTED FOR PROMOTION**; Mutual ArgMax и
U-LONGEST остаются действующим исследовательским baseline. Интеграция в
продукт не авторизована. Подгонка под SEMDEV-02 (fallback на старый перевод,
ослабление проверки разрывов, тюнинг порогов) запрещена. Новых инженерных
заданий не назначено.

**Ограничения оценки:** один AI-проход семантической разметки, известная
методология, узнаваемые повторяющиеся контексты, без человеческой валидации;
это development-оценка, не blind holdout. Техническое расхождение Mac/Linux —
только поле `max_cosine`, максимум 3,58e-7 в 157 строках; решений не меняет.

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

### SEMDEV-03 Stage C / R1 — последний прогон направления

На принятом checkpoint `1c46dc6` (ветка `research/anchored-independent-dev-01`),
pinned venv, Python 3.11.14, без загрузки моделей:

```text
test_run_semdev                 17 OK
test_replay_candidate           35 OK
test_runner_error_integration   11 OK
test_anchored_span              31 OK
test_failure_rows               11 OK
test_identity                   35 OK
test_adapter (unchanged)        46 OK
Итого                          186 OK, exit 0
```

Синтетический сквозной цикл runner → sealed baseline → Anchored replay:
240 строк, порядок `SD03-0001…SD03-0240` точный, baseline 233 OK / 0 ABSTAIN /
7 ERROR, replay 233 success / 7 upstream failures, anchored 233/0/7, changed
status 0, новых abstentions 0, failed-строки сохранены и не перезапускались,
`onnxruntime` не импортировался.

Mac preflight на том же checkpoint: `check_environment()` OK,
`validate_manifest(manifest_identity())` OK, идентичность SEMDEV-03 / `SD03-` /
240, авторизация `semdev03-authorized`, **20/20 runtime pins** верифицированы по
SHA-256 и размеру. Модели не загружались, ONNX-сессия не создавалась.

Это проверка контрактов идентичности и синтетических путей, **не** реальное
исполнение моделей и не лингвистическое качество. Реальный inference на Mac для
SEMDEV-03 ещё не выполнялся ни разу.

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

### Research-код направления main (не production)

Изолированные исследовательские модули под `experiments/06-integration/LEXICAL-EVAL/`,
принятые TL и не входящие в продуктовую сборку.

**Важно про расположение:** эти файлы лежат в ветках `research/anchored-independent-dev-01`
и `research/anchored-target-span-01`, а не в ветке, где ведётся этот документ
(`research/recovery-independent-dev-01` — здесь только документация). Проверять
наличие модулей нужно в соответствующем worktree:

| Модуль | Ветка / worktree |
|---|---|
| `semdev03_identity.py` | `anchored-independent-dev-01` |
| `recovery-independent-dev-01/run_semdev.py` | `recovery-independent-dev-01`, `anchored-independent-dev-01` |
| `recovery-independent-dev-01/replay_candidate.py` | `recovery-independent-dev-01`, `anchored-independent-dev-01` |
| `anchored-target-span-01/anchored_span.py` | `anchored-target-span-01`, `anchored-independent-dev-01` |

**Требование к расположению worktree.** Модули разрешают зависимости
относительно родительского каталога worktree: `run_semdev.py` ожидает рядом
`bergamot-desktop-01`, `aligner-compact-01`, `simalign-desktop-01` и
`mwe-source-unit-01`. Проверено на свежем клоне: вне этой структуры
`test_identity.py` даёт 21 тест и 3 ошибки (`simalign_core.py` и
`bergamot-desktop-01` не найдены), а в штатном расположении — **35 тестов, OK**.
Поэтому клон в произвольный каталог нельзя считать рабочим: worktree обязан
лежать рядом с перечисленными. Это свойство принятого кода, а не дефект Stage C.

**Арифметика тестов по этапам (проверена по журналам).** Числа 109, 151 и 186
легко перепутать, потому что этапы накладываются:

| Этап | Состав | Итого |
|---|---|---:|
| R2 (`recovery-independent-dev-01`) | adapter 46, run_semdev 17, replay 35, runner-error 11 | **109** |
| R1 (`anchored-target-span-01`) | adapter 46, anchored 31, failure-rows 11, replay 63 | **151** |
| Stage C (`anchored-independent-dev-01`) | R1-состав плюс identity 35 и run_semdev 17 | **186** |

`combined-tests.txt` в R2 — это не отдельный набор, а те же 63 (17 + 35 + 11),
поэтому при подсчёте учитывается один раз.

**Проверка отсутствия ML-зависимостей.** Импорт `anchored_span` с добавленными
путями не загружает `onnxruntime`, `onnx` или `torch` — проверено по
`sys.modules` после импорта. Это подтверждает заявление из синтетического
прогона и означает, что replay физически не может обратиться к модели: модели
нет в памяти процесса.

**Пробел в опубликованном evidence.** В `anchored-target-span-01/evidence/`
лежат журналы на 151 тест (adapter 46, anchored 31, failure-rows 11, replay 63),
тогда как принято 186. Недостающие 35 — это `test_identity.py`; его журнала нет
ни в ветке, ни в приватном overlay ZIP, и по истории Git он никогда не
создавался. Арифметика сходится (151 + 35 = 186), прогоны подтверждены
координатором и TL, поэтому это пробел в артефактах, а не расхождение в
результатах. Закрыть при следующем касании ветки: добавить
`evidence/tests-identity.txt`.

**Сверка алгоритма между ветками.** Файл `anchored_span.py` существует в двух
ветках и различается по байтам, но различие строго локализовано: AST-сравнение
показывает 14 общих функций, из которых **0 различаются**, и две добавленные —
`_identity_origin` и `_load_identity` (проверка происхождения профиля в
Stage C / R1). Алгоритмическая часть — построение компоненты, фильтрация по
выбранным source, слияние рёбер — побайтно одинакова в обеих ветках.

| Артефакт | Роль |
|---|---|
| `semdev03_identity.py` | единственный статический профиль идентичности SEMDEV-03 (`SD03-`, 240, input hash, приватный корень, ярлык авторизации, обе схемы); загружается тремя модулями по явному пути под фиксированным именем, origin проверяется в каждом загрузчике |
| `recovery-independent-dev-01/run_semdev.py` | замороженный orchestration runner: один Bergamot-батч, U-LONGEST, Mutual ArgMax, sealed baseline, лимиты запросов и ONNX-вызовов |
| `recovery-independent-dev-01/replay_candidate.py` | model-free paired replay с двухфазным baseline-first гейтом |
| `anchored-target-span-01/anchored_span.py` | структурно ограниченное расширение целевого span: только рёбра от выбранных source-индексов и только внутри максимальной непрерывной лексической компоненты, содержащей исходный span |

Все модули работают только с сохранёнными векторами; ни один не загружает
модели при импорте или в тестах. Продуктовый код, APK и Language Core ими не
затрагиваются.

## APK и данные

| Поле | Старая 0.3.1 | UX test build |
|---|---|---|
| Path (local, not in Git) | `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.1-int1-dprep.apk` | `ReaderHuider/artifacts/UX-DEVICE-BUILD-01/reader-huider-en-0.3.1-ux1-int1-dprep.apk` |
| SHA-256 | `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e` | `36ffeb99e39314d2851fe7fd453d386cf09948c586e0071e41479b5bb5c19847` |
| versionCode / versionName | `4` / `0.3.1-int1` | `5` / `0.3.1-ux1-int1` |
| Status | not accepted; D-test pending | not accepted; independent APK review blocked |

APK, English Pack, expressions, form index, dictionary DB, пользовательские
тексты, screenshots, logs и test XML не входят в Git. English Pack — внутренний
ресурс с неразрешёнными лицензиями/provenance; распространение запрещено до
отдельного решения.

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

### Правила публикации для направления main

- Рабочие ветки направления: `research/recovery-independent-dev-01`,
  `research/anchored-target-span-01`, `research/anchored-independent-dev-01`.
  Все три опубликованы; `main` не затрагивался.
- В ветках лежат только исходники, тесты, README и text-free агрегаты
  (`evidence/summary.json` с хешами и счётчиками). Проверено: ни одного
  `.jsonl`, `.npz` или `.zip` с данными в этих каталогах нет.
- Приватное — предложения, MT-выход, primary-переводы, векторы, тензоры,
  paired-записи, эталон Stage B и вердикты — хранится вне Git:
  `~/Downloads/HBE-300-run/private-evidence/`. Каталог `artifacts/` внутри
  worktree покрыт `.gitignore` и не является постоянным хранилищем.
- Stage B и Stage D требуют явной проверки публикуемого содержимого перед
  push: приватный paired-выход не должен попасть в ветку ни в каком виде.
- Публикация `input.jsonl` или архива аннотации в репозиторий запрещена при
  любом канале передачи.
- Защита проверена фактически, а не только объявлена: пробный `.jsonl`,
  положенный в `artifacts/ANCHORED-INDEPENDENT-DEV-01/stage-d-input/`, не
  попадает ни в `git status`, ни в `git add -A`; `git check-ignore` указывает на
  правило `.gitignore:35` (`/artifacts/`). При этом `artifacts/` — рабочая, а не
  постоянная копия: итоговые доказательства всё равно сохраняются в
  `~/Downloads/HBE-300-run/private-evidence/`.
- История Git проверена на приватные данные (`git log --all --diff-filter=A`).
  В ветках направления приватных текстов нет ни в HEAD, ни в удалённых коммитах.
  Два `evidence/*.jsonl` из `semdev-unowned-target-recovery-01/` проверены
  программно: только хеши, индексы, UTF-16 смещения и статусы, ни одного
  текстового поля. Крупные `.jsonl` (1–2.7 МБ) в истории относятся к
  `bergamot-desktop-01` и `simalign-desktop-01`, то есть к работе до этого
  направления, и не входят в его каталоги.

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

### Ограничения SEMDEV-03 и Anchored Target Span

- **SEMDEV-03 Stage A принят с ограничением:** отбор и его воспроизведение
  выполнены одним техническим руководителем, без внешнего независимого запуска.
  Независимая проверка координатором признана NOT REQUIRED и не является
  блокирующим этапом, но отсутствие внешней проверки зафиксировано.
- **Источник SEMDEV-03 тот же** — новостной корпус UD Spanish-AnCora. Это не
  проверка обобщения на другой жанр или источник текстов; пересечения с
  неизвестными историческими наборами нельзя исключить, поскольку их реестр
  неполон.
- **Семантическая оценка Anchored — development screening,** один AI-проход TL
  по 273 различным ответам без человеческой валидации и без второго независимого
  прохода. Результат 81,22 % strict accuracy получен на уже изученном SEMDEV-02,
  кандидат сформулирован после анализа его ошибок. Это не независимая валидация
  и не основание для внедрения в продукт.
- **Ограничение приёмки Stage C:** три теста требуют физических Mac runtime
  assets и не были исполнены TL независимо; их логика проверена синтетическими
  ресурсами. Со стороны координатора все 20 пинов верифицированы на Mac
  (`check_environment` и `validate_manifest` — OK), но это проверка байтов, а не
  независимое исполнение тестов TL.
- **Реальный inference на Mac не проводился ни разу** для SEMDEV-03. Все
  прогоны на этом этапе — синтетические, с provider doubles. Соответствие
  фактического исполнения моделей ожидаемым идентичностям ещё предстоит
  подтвердить в Stage D.
- **Передача входных данных не решена организационно:** файлы из чата не
  скачиваются, использоваться должен проверенный канал gzip+Base64; передача
  через открытый чат означает, что приватный текст проходит через историю
  разговора.

## Следующие gates

0. **SEMDEV-03 Stage B — эталонная разметка (текущий блокер).** Требует действия владельца: открыть два чистых чата вне проекта Reader Huider, прикрепить в каждый `SEMDEV-03-STAGE-B-ANNOTATION-PACKET.zip` из Library, передать одинаковый промпт на выполнение `TASK.md` и вернуть оба архива результатов. Предпочтительно две разные модели. TL проводит adjudication и фиксирует эталон. **Без этого Stage D невозможен.** Процедура и промпт зафиксированы в разделе SEMDEV-03.
0a. **Передача замороженного `input.jsonl` исполнителю.** После фиксации эталона — только gzip+Base64, три части, проверка размера 56 425 B и SHA-256 `00c31085…`; канал проверен на реальных данных.
0b. **Stage D — единственный сравнительный прогон.** Только по отдельному GO TL, после приёмки эталона и входов, с обязательным штатным preflight на Mac. Inference и интеграция в продукт **NOT AUTHORIZED**.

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

При handoff/review записывай дату, задачу, harness/модель, worktree, ветку,
проверенный SHA, dirty/clean, артефакты, ссылки на evidence, блокеры и следующее
действие. Не копируй секреты, личные тексты, содержимое чатов и большие данные.
Состояние `main`, локальных веток и remote различай. При противоречии факты
кода/тестов и утверждённая SPEC выше исторического отчёта; расхождение
фиксируй, а не исправляй молча.

### Запись handoff по направлению main — 4 декабря 2026

| Поле | Значение |
|---|---|
| Задачи | `RECOVERY-INDEPENDENT-DEV-01` (#121, #122, #124, #125), `ANCHORED-TARGET-SPAN-01` (#126, #127), `ANCHORED-INDEPENDENT-DEV-01` Stage C (#128, #129) |
| Модель/harness | Bergamot en-es INT8, SimAlign INT8, pinned venv Python 3.11.14; синтетические прогоны без загрузки моделей |
| Worktree / ветки | `recovery-independent-dev-01` (`research/recovery-independent-dev-01`), `anchored-target-span-01` (`research/anchored-target-span-01`), `anchored-independent-dev-01` (`research/anchored-independent-dev-01`) |
| Проверенные SHA | `0e15c9d` (R2), `29aff2b` (Anchored R1), `1c46dc6` (Stage C / R1) |
| Состояние деревьев | все три clean; `docs/DEVELOPMENT_WORKFLOW.md` в `recovery-independent-dev-01` — известная незакоммиченная модификация (одна строка: добавлена роль «Координатор обеспечивает взаимодействие TL и исполнителя и ведёт существующий TaskTracker»), не относится к задаче и по указанию TL не трогается |
| Remote | все три ветки запушены, локальный HEAD совпадает с origin |
| Артефакты | `RECOVERY-INDEPENDENT-DEV-01-STAGE-D-EVIDENCE.zip`, `ANCHORED-TARGET-SPAN-01-EVIDENCE.zip`, `ANCHORED-TARGET-SPAN-01-R1-EVIDENCE.zip`, `ANCHORED-INDEPENDENT-DEV-01-SOURCE.zip` — в `~/Downloads/HBE-300-run/private-evidence/` |
| Evidence в репозитории | text-free агрегаты `evidence/*.json` и журналы тестов; приватных данных нет |
| Блокер | SEMDEV-03 Stage B: аннотацию может запустить только владелец (два чистых чата вне проекта, пакет из Library, возврат результатов) |
| Следующее действие | после фиксации эталона — передать `input.jsonl` каналом gzip+Base64, затем Stage D по отдельному GO TL |

Расхождений между кодом, тестами и утверждённой SPEC по этому направлению не
обнаружено: 186 тестов проходят, паритет SEMDEV-02 воспроизводится побайтово,
алгоритмические функции не изменены относительно принятых checkpoint.
