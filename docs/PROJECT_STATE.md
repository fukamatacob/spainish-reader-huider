# Текущее состояние Spanish Reader

Обновлено: 30 ноября 2026 г., после независимого ревью LEXICAL-CANDIDATE-FREEZE-01 Phase 0 и уточнения мобильных приоритетов.
Действующий план: Roadmap v2; SPEC v0.22 без изменений.

Предыдущие записи сохранены в Git-истории. Это индекс фактического состояния, а
не переписывание исторических результатов и не product acceptance.

## Актуальный исследовательский checkpoint и следующее действие

- Последний принятый research HEAD: `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`, tree `d89b9b8f3b21c427233b43342f39e37ce08b0819`, ветка `research/aligner-compact-01`. ALIGNER-COMPACT-01 / EVIDENCE-R1 — **ACCEPTED AS DEVELOPMENT EVIDENCE; CHECKPOINT VERIFIED**. MWE-SOURCE-UNIT-02 `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb` остаётся принятым baseline.
- Канонический индекс и журнал решений: `work/roadmap-v2-docs` (читать актуальный remote HEAD этой существующей ветки перед каждым новым заданием и восстановлением контекста; исторические копии в worktree не являются текущим состоянием). Эта синхронизация основана на последнем принятом research checkpoint, не меняет его SHA.
- Кандидаты для подготовки 07.5: основной **Bergamot + U-LONGEST + SimAlign ArgMax (8-layer ONNX dynamic INT8)**; comparator **Bergamot Native + U-LONGEST**. Full/truncated FP32 — контроль эквивалентности, не дополнительный contestant. Не production approval. Final freeze и blind evaluation ещё не разрешены.
- **ALIGNER-COMPACT-01 — ACCEPTED AS DEVELOPMENT EVIDENCE; EVIDENCE-R1 CHECKPOINT VERIFIED.** Public HEAD `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`, parent `70dbf630d9b7a1bfe2843a45280c898815fe3061`, tree `d89b9b8f3b21c427233b43342f39e37ce08b0819`. 11/11 reviewed blobs verified, +966/-33, no merge. Original/corrected 3,200/3,200 functional outputs, 1,600/1,600 independently reconstructed alignments, 800/800 genuine vector files, repeat 4/4; Phase A both sides exact, Phase B functional parity. INT8 ArgMax U-LONGEST 80/98 correct, 80/89 selective. Physical weights not independently inspected, full 14 tests not independently rerun. 07.4 closed for current diagnostics; no further model search/optimization authorized.
- **IKHOU-RECOVERY-01 — CLOSED / REJECTED FOR PROJECT** по финальному независимому review отдельного исследования, принятому к общему индексу 30.11.2026. R04 ACCEPTED AS NEGATIVE EXPERIMENT; model NOT RECOVERED, root cause UNKNOWN. R04 0/40, recovery total 0/120 generations on the same 10 diagnostic inputs (not an independent 120-case accuracy estimate). Reported local-only checkpoint `c158b2c49f1c0f6f243812c57e856e3c385ea2f4`, tree `ad9d9980215e97cdf5412b9e52450e1c09d69120`; Git object not independently accessible. Final review attachment SHA-256 independently checked: `98f0c3c90506a012add38902fcbb82f91b15c7b6ca1e6bc0ff3a416db5913470`. No R05, MLC, further inference or integration authorized; preserve local evidence, no push. Stop session/watcher per coordinator handoff; actual stop not yet verified. Main path unchanged.
- Ранний Android feasibility spike — **PROPOSED**, отдельная проверка риска по уточнённым приоритетам владельца; scope ниже, ожидает утверждения исполнения. Не меняет 07.5 и не закрывает Phase V.
- Production architecture, human-verified accuracy, Android feasibility — **NOT ESTABLISHED / NOT APPROVED**. APK и SPEC не менялись.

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
  `work/roadmap-v2-docs`: историческая версия `ee24cdb` вошла в
  `research/lexical-eval-freeze-01-r1` через `c72d754`; R2 принят для
  development experiments. LANG-ARCH-AUDIT-01 R1 остаётся отдельным
  **BLOCKED / DECOUPLED**, не блокирует desktop development.
- Приватный `fukamatacob/spainish-reader-huider-dev` сохранён как исторический;
  PRIVATE-GUARD и checkpoint-синхронизация больше не развиваются.
- 0.3.2 **не начата**. Никакая тестовая APK не объявляется принятой.
- Текущий `SimpleContextRanker`/`ContextualSenseSelector` — исторический
  baseline; word-specific WSD заморожен до сравнительного исследования готовых
  технологий.

## Исторические checkpoints приложения и evaluation contract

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
| Исторический Roadmap v2 docs | `ee24cdb`; merged in `c72d754`; актуальный индекс — remote `work/roadmap-v2-docs` |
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
| Status | **ACCEPTED FOR DEVELOPMENT EXPERIMENTS**; R2 reviewed HEAD `daf9b2b7e34b357b6c679514012f121025a2b23b`; не финальный scorer |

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

На момент R2 inference не выполнялся. После независимого review R2 разрешены
07.2A/B и последующие development experiments; результаты ниже. Gold draft
сохранён неизменным, последующая независимая model-reviewed разметка — provisional,
не human-verified и не blind. R1 остаётся BLOCKED / DECOUPLED.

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
| PoC 07 (lexical translation) | **07.3 PROVISIONAL COMPLETED; 07.4 CLOSED; 07.5 PREPARATION** | [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md); blind execution BLOCKED until freeze, isolation, bilingual review and preregistration |
| Public repo migration | **ACCEPTED** | PUBLIC-REPO-SYNC-01; main не изменён |
| Language Core audit | Основной аудит завершён; **R1 BLOCKED** | LANG-ARCH-AUDIT-01, вариант A; исторические PoC 02/03 и лицензии ещё не приняты; не блокирует dev smoke dict-xs/Bergamot |
| Lexical eval v2 | **ACCEPTED FOR DEVELOPMENT** | R2 reviewed; original draft gold `UNREVIEWED`; subsequent review provisional |
| Prediction contract v3 | **ACCEPTED FOR DEVELOPMENT EXPERIMENTS** | R2; остаточные ограничения validator, local experiment adapters; не production contract acceptance |
| Lexical eval v1 | **HISTORICAL / CHANGES REQUESTED** | LEXICAL-EVAL-FREEZE-01 checkpoint `57eb430`; preserved unchanged under `v1/`; not for new experiments |

## Исторические технические прогоны приложения и контракта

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
Для production ни один готовый engine ещё не утверждён; исследовательские кандидаты указаны в актуальном checkpoint выше.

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
- Готовые технологии сравнены на двух открытых development-наборах; результаты
  ниже. Production архитектура не выбрана. Former disclosed holdouts — только
  regression; independent holdout/gold недоступен исполнителю.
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

## Принятые исследования PoC 07 (актуальный индекс)

Все checkpoints ниже подтверждены на public remote; статусы — решения независимого reviewer, не статусы PASS из отчётов исполнителя. Полные закрытые reviewer annotations/scores и ограниченные по лицензии данные остаются локальными; в журнале только агрегаты и ссылки.

| Roadmap / task | Решение | Проверенный SHA / evidence |
|---|---|---|
| 07.0 audit / migration | ACCEPTED (основной аудит); historical publication R1 BLOCKED / DECOUPLED | `73a17053500bc125bbfac6ef96aa7750a40a0b32` |
| 07.1 freeze v1 → R1 → R2 | v1 historical; R2 ACCEPTED FOR DEVELOPMENT EXPERIMENTS | `daf9b2b7e34b357b6c679514012f121025a2b23b` ([R2](https://github.com/fukamatacob/spainish-reader-huider/blob/daf9b2b7e34b357b6c679514012f121025a2b23b/experiments/06-integration/LEXICAL-EVAL/v2/R2-REPORT.md)) |
| 07.2A DICT-XS-DESKTOP-01 / R1 | ACCEPTED AS NEGATIVE EXPERIMENT; R1 Phase A accepted, B cancelled; deprioritized, root cause unresolved | `9137011972a6028fc39de1ff9052b4d4d9ff73ab`, closure `f24d7a6efc793a7bb1feacbd1b191332f35f2cd3` ([closure](https://github.com/fukamatacob/spainish-reader-huider/blob/f24d7a6efc793a7bb1feacbd1b191332f35f2cd3/experiments/06-integration/LEXICAL-EVAL/dict-xs-desktop-01-r1/REVIEW.md)) |
| 07.2A follow-up IKHOU-RECOVERY-01 | CLOSED; REJECTED FOR PROJECT; R04 negative accepted; root cause UNKNOWN | local-only reported `c158b2c49f1c0f6f243812c57e856e3c385ea2f4`; verified review attachment hash above; no public Git verification |
| 07.2B BERGAMOT-DESKTOP-01 | ACCEPTED AS DEVELOPMENT EVIDENCE | `0fb5b289960ed2b9a7792ce4523491af9a8844c9` ([report](https://github.com/fukamatacob/spainish-reader-huider/blob/0fb5b289960ed2b9a7792ce4523491af9a8844c9/experiments/06-integration/LEXICAL-EVAL/bergamot-desktop-01/REPORT.md)) |
| 07.2C neutral dictionary baseline | BLOCKED pending source/ETL review and R1; MWE inventory diagnostic does not close this baseline | PoC 02 local DB, no independent full DB rebuild |
| 07.3 SIMALIGN-DESKTOP-01 | ACCEPTED AS DEVELOPMENT EVIDENCE; literary comparison provisional completed | `993103065936721fb641ab5bf52dd601677c9b40` ([report](https://github.com/fukamatacob/spainish-reader-huider/blob/993103065936721fb641ab5bf52dd601677c9b40/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01/REPORT.md)) |
| GENERALIZATION-01-A / A2 | A closed valid blocker (lemma cap); A2 ACCEPTED FOR DEVELOPMENT | `e347317cd6f4e41ec54d57b4c344060dbe1596c5`, `01d174a6bfa6047f68945f7748a0057b35a6deec` ([A2](https://github.com/fukamatacob/spainish-reader-huider/blob/01d174a6bfa6047f68945f7748a0057b35a6deec/experiments/06-integration/LEXICAL-EVAL/generalization-01/REPORT-A2.md)) |
| GENERALIZATION-01-B | ACCEPTED AS DEVELOPMENT EVIDENCE; generalization provisional completed | `0e148bdc80c9ad2f74916a877682333b2f9d7577` ([report](https://github.com/fukamatacob/spainish-reader-huider/blob/0e148bdc80c9ad2f74916a877682333b2f9d7577/experiments/06-integration/LEXICAL-EVAL/generalization-01/benchmark/REPORT-B.md)) |
| 07.4 MWE-SOURCE-UNIT-01 | ACCEPTED AS DEVELOPMENT EVIDENCE | `ab735b64196c907b072e165094a797dcd2b6a637` ([report](https://github.com/fukamatacob/spainish-reader-huider/blob/ab735b64196c907b072e165094a797dcd2b6a637/experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/REPORT.md)) |
| 07.4 MWE-SOURCE-UNIT-02 | ACCEPTED AS DEVELOPMENT EVIDENCE | `5b0cb681091a9aea1ab90b25c2c183dc490a2dfb` ([report](https://github.com/fukamatacob/spainish-reader-huider/blob/5b0cb681091a9aea1ab90b25c2c183dc490a2dfb/experiments/06-integration/LEXICAL-EVAL/mwe-source-unit-01/end-to-end/REPORT.md)) |
| 07.4 ALIGNER-COMPACT-01 | ACCEPTED AS DEVELOPMENT EVIDENCE; EVIDENCE-R1 CHECKPOINT VERIFIED | `97af91bf35e88bf40cfc1958b29fe93e86cddaf8` ([evidence](https://github.com/fukamatacob/spainish-reader-huider/blob/97af91bf35e88bf40cfc1958b29fe93e86cddaf8/experiments/06-integration/LEXICAL-EVAL/aligner-compact-01/EVIDENCE-R1.md)) |
| 07.5 / 07.6 | 07.5 Phase 0 CHANGES REQUESTED; Phase 1 NO GO; blind execution BLOCKED; 07.6 PENDING | verified submitted HEAD `f40820b5598a0e6b98634134bce08aefd3b7b66d`; bounded orchestration correction R1 authorized |

### Сравнительные метрики (независимая provisional model-reviewed scoring)

| Dataset / policy | N | Native | HTML | ArgMax | IterMax |
|---|---:|---:|---:|---:|---:|
| Literary v2, original modes | 120 | 66 | 70 | 99 | 101 |
| Modern generalization B, all applicable modes | 116 | 69 | 69 | 81 | 84 |
| Modern tap-only, baseline | 98 | 54 | 53 | 65 | 68 |
| Modern tap-only, U-UNIQUE | 98 | 65 | 65 | 78 | 76 |
| Modern tap-only, U-LONGEST | 98 | 65 | 65 | 79 | 77 |

- Literary: one 19th-century source, mostly nouns; prior predictions visible to reviewer, not blind. Generalization: UD Spanish-GSD 2.18 pinned commit `6364fa8cf5420ff7156e6b383d25936d759c68a3`; 120 records / 100 unique sentences, 80 single-word + 20 paired MWE. Input SHA-256 `50b2cacdbc4bee72a4eb0a94b6b16e1684686ff36e527772ae63b35cd7a4521e`; frozen MT `597930444f1dd237074b18d28813de4c74e248f54fdfe080c09a6cf8ea07435b`. English reference frozen before predictions, SHA-256 `4d8e805ec9b7ac52062ccc3f3a98c66bf3125dce8d227421f1f9b5367879ee22`; reviewer-only. Four records/two MWE pairs diagnostic; 116 overall, 98 tap-only applicable. Not a LatAm A2 representative corpus or blind holdout.
- B: given-span MWE correct Native/HTML/ArgMax/IterMax 15/16/16/16 out of 18, tap-only 4/4/3/8. MWE discovery absent in B.
- MWE01: read-only full PoC02 SQLite, reported hash `07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9`, 2,159,194,112 B. Exact token sequence matching, no generated morphology. E 2/18 exact candidate recall; F/U 17/18; U UNIQUE 15/18, LONGEST 16/18 exact source span. Wider construction diagnostic after outputs: candidate recall 3/14; not a confirmatory result. Independent match reproduction 300/300 and selectors 600/600; DB export completeness and full repeat not independently rerun.
- MWE02: 1,200 outputs, independent extraction 1,200/1,200; baseline parity 400/400; raw HTML repeats identical and frozen MT identity 46/46, final run2 files not supplied. ArgMax LONGEST 79/98 (80.6%), selective 79/88 (89.8%), 14 gains/0 losses relative to baseline, 9 wrong emitted, 10 abstentions (5 appropriate), exact boundaries 73/89 available. Native LONGEST 65/98 (66.3%); IterMax LONGEST 77/98 (78.6%), selective 77/92 (83.7%). No production generalization claim. U-LONGEST is leading policy, not universally validated.
- Desktop resource evidence: mBERT full bundle 717,256,259 B, B p95 ~300 ms and RSS ~664 MiB; Bergamot B p95 ~55 ms/RSS ~348 MiB in separate processes. MWE U search p95 ~0.084 ms, exported inventory ~91 MB with provenance; peak RSS ~1.19 GiB includes all three inventories. Do not add independent process p95/RSS or infer Android metrics.
- Independent reviews verified source/extraction and raw evidence, not fresh neural inference. B second full run absent; MWE02 both raw HTML runs supplied, final run2 absent; human review and actual isolated holdout still missing.

## Следующие gates

1. **07.5 PREPARATION — LEXICAL-CANDIDATE-FREEZE-01-R1**: CHANGES REQUESTED on Phase 0 HEAD `f40820b5598a0e6b98634134bce08aefd3b7b66d`, tree `9c08704fb4e3fdfb5dcb7472bea2728ece6a275a`, parent accepted compact `97af91bf35e88bf40cfc1958b29fe93e86cddaf8`. Same branch/worktree, only new runner directory. Bind local paths to reviewed manifest identities; verify actual imported code/upstream and locked runtime, tokenizer file resolution; restore existing BPE length/input guards; strict input/output and failure isolation; preserve actual alignment/model-input evidence. Synthetic tests only, no neural inference or changes to accepted algorithms/assets. Phase 1 NO GO until independent review. Blind remains BLOCKED.
2. **07.5 / 07.6** — complete open-development end-to-end parity after Phase 0 review; independently verify runtime/assets, freeze exact code/model/data/config/preprocessing/scoring/candidate roster and criteria before accessing blind input. Independent bilingual human review and real evaluator isolation required; thresholds, holdout source/size and selection policy not yet preregistered. Current reviewer environment lacks ONNX Runtime/Transformers/tokenizers and physical weights; no direct Mac execution. Blind execution BLOCKED until requirements met. Do not tune on blind; final ADOPT/ADAPT/REJECT/NEEDS MORE EVIDENCE only after required evidence.
3. **Phase IV** — завершение Language Core architecture (морфология, нейтральный dictionary baseline, alternatives, MWE/конструкции, abstention/result policy). Ничего из этого не объявлено production accepted. Новые задачи только по диагностике и после review.
4. **Phase V/VI/VII** — Android ARM64 parity/offline resource measurements, затем UX/device/Alpha и distribution по действующему Roadmap. APK binary review BLOCKED; физический D-test не используется для оценки перевода. Лицензии/публикация данных и выбор main/default branch — отдельное решение владельца.
5. **Независимые остатки:** LANG-ARCH-AUDIT-01 R1 publication/licences BLOCKED / DECOUPLED; IKHOU-RECOVERY закрыт, кандидат REJECTED FOR PROJECT; отдельное исследование не возобновлять без materially new evidence и решения руководителя. Не повторять закрытые gates и не запускать новые эксперименты без авторизации.

## Обновление записи

При handoff/review записывай дату, задачу, harness/модель, worktree, ветку,
проверенный SHA, dirty/clean, артефакты, ссылки на evidence, блокеры и следующее
действие. Не копируй секреты, личные тексты, содержимое чатов и большие данные.
Состояние `main`, локальных веток и remote различай. При противоречии факты
кода/тестов и утверждённая SPEC выше исторического отчёта; расхождение
фиксируй, а не исправляй молча.

**Обязательное применение существующего регламента (решение владельца 30.11.2026):** после каждого независимого review координатор фиксирует проверенный SHA, статус, метрики, ограничения и следующий разрешённый шаг здесь, а решения — в TECHNICAL_DECISIONS.md, в существующей документальной ветке. Перед выдачей следующего зависимого задания проверяется, что оба файла действительно обновлены и доступны на remote; при невозможности записи это явный blocker документации, а не повод объявлять синхронизацию выполненной. При открытии старого worktree читать эти два файла по актуальному remote ref; не reset/rebase рабочих веток, не менять frozen base SHA, не создавать отдельные guard/инструменты. Roadmap, SPEC и исторические отчёты не пересматриваются этой процедурой. 

### ALIGNER-COMPACT-01 — preliminary review, 30.11.2026

Summary archive SHA-256 `4f9548ad74ca66b05d7045a4f8a5bf3d928c7d72f22120889f470de775d67124`; 76/76 internal hashes, 7/7 attached reports, 17/17 source/lock Git blob hashes, 16 Python syntax checks, 100/100 frozen inputs and 200/200 selected spans against earlier accepted references verified. MWE02-R2 archive hash verified independently. All 50 reported changed-pair FP32 hashes match accepted B raw pairs; all five reported changed predictions' FP32 status/span/translation/reason match accepted MWE02. No independent new inference or full validator/test rerun. Raw runs (856 file hash entries; actual bytes absent) and derived model weights unavailable. Full parity, complete change list, tensor equality, and repeat comparison remain reported, not independently reproduced.

Reported layer truncation retains eight blocks and embeddings; 133 tensors equal, phase A/B 200/200 pair and 400/400 extraction parity. ONNX FP32 max recorded vector difference 1.52587890625e-05. Dynamic QInt8 model 426,358,088 B; bundle 429,316,297 B vs full 717,256,259 B (40.1% reduction); FP32 word embeddings 367,248,384 B (~86% of quantized graph). Desktop p95 alignment ranges (ms): full 204.638–248.035; truncated 170.942–185.674; ONNX FP32 295.112–306.588; INT8 263.614–285.910. RSS recorded in KiB, not MiB. No Android claims. Conditional linguistic delta from five supplied records on unchanged frozen gold: ArgMax tap +2, U-LONGEST +1; IterMax tap -1, U-LONGEST -1. If change list complete, ArgMax U-LONGEST 80/98 correct, 80/89 selective (89.9%) vs FP32 79/98, 79/88. Conditional only, not a full independently scored INT8 run. No final adoption decision. Further compression deferred pending handoff review.

### ALIGNER-COMPACT-01 — handoff R1 review, 30.11.2026

Inventory SHA-256 `49619f3435ba3bd246a33a9da739d9ba1b6b76b72b39a2097498e091c85a32c0`. Seven actual archives verified against archive hashes, internal sums, original inventory and ZIP CRC: 749/856 entries, no duplicates. INT8 run2 and index absent. 2,800 predictions independently reconstructed from recorded pairs and frozen token tables; 7×100 model input records identical; per-array input hashes/masks/lengths checked. Three actual FP32 repeat pairs semantically identical; recorded source vectors exact across repeats. Full/truncated source max diff 0; full/ONNX FP32 source max diff 1.52587890625e-05. All 700 target arrays reproduce source prefix (nine same-length cases per run exactly equal); invalid target vector evidence, not independent target parity. INT8 run1 exactly 50 changed pair sets over 200, 40 cases, five changed extraction records. Independent scoring on unchanged gold: ArgMax tap 67/98, LONGEST 80/98, IterMax tap 67/98, LONGEST 76/98; ArgMax LONGEST exact 74/89 available, 80/89 selective, 9 wrong emitted, 9 abstentions of which 5 appropriate. Prior FP32 score unchanged. No new model execution by reviewer. Physical weights unavailable. **CHANGES REQUESTED**; repair evidence recording, not alignment algorithm. Historical preliminary BLOCKED status superseded by this finding.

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
