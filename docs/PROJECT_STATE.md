# Текущее состояние Spanish Reader

Обновлено: 30 ноября 2026 г. (Roadmap v2, документация; код не изменён).

Предыдущие записи сохранены в Git-истории. Это индекс фактического состояния, а
не переписывание исторических результатов и не product acceptance.

## Кратко

- Направление: **Spanish → English**, SPEC v0.22. Русский эксперимент INT1
  остаётся архивом, не текущим требованием.
- Канонический публичный репозиторий:
  `https://github.com/fukamatacob/spainish-reader-huider`.
- Публичный `main` на момент миграции: `7bc85d2a94e4fff2b53b1439523ade6391170071`
  (старая, несвязанная история; не изменялась).
- Публичная рабочая ветка миграции: `work/public-repo-sync-01` — независимо
  **ACCEPTED**.
- Проверенный audit checkpoint: `audit/language-core-01` на `73a17053500bc125bbfac6ef96aa7750a40a0b32` (tree `9aea6fd2022195996212065515e573ca94dd9dd3`). Документальная ветка `work/roadmap-v2-docs` основана на нём; её точный HEAD определяется Git. Локальный worktree не проверен.
- Приватный `fukamatacob/spainish-reader-huider-dev` сохранён как исторический;
  PRIVATE-GUARD и checkpoint-синхронизация больше не развиваются.
- 0.3.2 **не начата**. Никакая тестовая APK не объявляется принятой.
- Текущий `SimpleContextRanker`/`ContextualSenseSelector` — исторический
  baseline; word-specific WSD заморожен до сравнительного исследования готовых
  технологий.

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

`4772bb5` — build metadata commit для тестовой APK `0.3.1-ux1-int1`
(`versionCode 5`). Source/build metadata приняты; независимая приёмка APK
**BLOCKED**, потому что бинарник не был передан reviewer. Физический D-test
владельца не выполнялся.

## Статусы

| Область | Фактический статус | Evidence / ограничение |
|---|---|---|
| UX-D 0.3.1 R1 | Source review **ACCEPTED** | `f73220a`, tree `a4fe049`; 164 checks в R1 |
| UX-DEVICE-BUILD-01 | Source/build metadata **ACCEPTED** | `4772bb5`; APK `0.3.1-ux1-int1` |
| Тестовая APK `0.3.1-ux1-int1` | **NOT ACCEPTED** | Independent APK review **BLOCKED**: binary not supplied; physical D-test not run |
| Старая APK 0.3.1 | **NOT ACCEPTED** | `d92f01b2...f9871e`, versionCode 4; физический D-test pending/not performed |
| INT1 | **DEVICE TESTED — PARTIAL** | Old 0.3.1 D-test не завершён; product/APK review отсутствует |
| 0.3.2 | **NOT STARTED** | Scope-документ существует; реализация не начиналась |
| PoC 07 (lexical translation) | **DOCUMENTED ONLY / NOT STARTED** | [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md); обзор завершён, inference не запускался |
| Public repo migration | **ACCEPTED** | PUBLIC-REPO-SYNC-01; main не изменён |
| Language Core audit | Основной аудит завершён; **R1 OPEN** | LANG-ARCH-AUDIT-01, вариант A; исторические PoC 02/03 и лицензии ещё не приняты |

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
- Готовые NLP/WSD-технологии ещё не сравнивались в новом едином эксперименте;
  архитектура не выбрана. Former disclosed holdouts — только regression;
  independent holdout/gold недоступен исполнителю.
- Физический телефон не используется для массовой лингвистической оценки.

## Следующие gates

1. **LANG-ARCH-AUDIT-01 R1 (вариант A):** проверить лицензии и опубликовать только разрешённые оригинальные истории PoC 02/03; независимо проверить Git-объекты и evidence. Основной аудит не повторять.
2. **LEXICAL-EVAL-FREEZE-01:** после решения R1 зафиксировать input/scoring schema и development pilot 07.1; без inference. Roadmap уже опубликован данной документальной итерацией.
3. **PoC 07:** после приёмки 07.1 — DICT-XS-DESKTOP-01 и BERGAMOT-DESKTOP-01 в изолированных ветках; нейтральный baseline отдельно при доступности PoC 02. Независимые smoke при блокере R1 требуют явного решения. См. [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md).
4. **APK binary review:** передать бинарник согласованным каналом; до этого
   APK acceptance **BLOCKED**.
5. **Physical D-test:** владелец отдельно проверяет согласованные UX-сценарии
   на S25 Plus; device acceptance не заявляется и не используется для массовой
   лингвистической оценки.
6. **Public main / default branch:** владелец выбирает merge/replace/default
   branch; force-push в main запрещён.
7. **Distribution:** отдельное решение по лицензиям/provenance English Pack.
8. **Language quality:** независимый корпус, human review и blind holdout вне
   доступа OpenCode.

## Обновление записи

При handoff/review записывай дату, задачу, harness/модель, worktree, ветку,
проверенный SHA, dirty/clean, артефакты, ссылки на evidence, блокеры и следующее
действие. Не копируй секреты, личные тексты, содержимое чатов и большие данные.
Состояние `main`, локальных веток и remote различай. При противоречии факты
кода/тестов и утверждённая SPEC выше исторического отчёта; расхождение
фиксируй, а не исправляй молча.
