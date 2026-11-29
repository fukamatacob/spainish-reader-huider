# Текущее состояние Spanish Reader

Обновлено: 29 ноября 2026 г. (PRIVATE-GITHUB-BOOTSTRAP R1).
Предыдущая запись от 27 ноября сохранена в Git-истории; это не переписывание
исторических результатов, а синхронизация индекса с фактическим кодом,
checkpoint-документами и выполненными тестами.

## Кратко

- Продуктовое направление: **Spanish → English**, SPEC v0.22. Русский
  эксперимент INT1 остаётся архивом и не является текущим требованием.
- Активная работа: **INT1**, worktree
  `worktrees/int1-language-core`, ветка `task/int1-language-core`.
- Замороженный APK 0.3.1 собран с checkpoint `62ffc75`; APK не
  пересобирался. Последний проверенный source checkpoint production/harness:
  `2448da9` (LINGUISTIC-HARNESS R3.1 **ACCEPTED** по source review). Snapshot
  R1 documentation/infra changes идут отдельно; их точный SHA фиксируется в
  `SNAPSHOT-MANIFEST.json` приватного bootstrap.
- R3.1 source review принят; independent benchmark по-прежнему **BLOCKED**:
  нет verified/reviewed gold, mapping и blind holdout.
- Внутренний APK: `reader-huider-en-0.3.1-int1-dprep.apk`, versionCode `4`,
  versionName `0.3.1-int1`, SHA-256
  `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e`.
- 0.3.0 физически проверена на S25 Plus частично (`DEVICE TESTED — PARTIAL`).
  0.3.1 разрешена к физическому D-test, но результат ещё не получен; статус
  **pending**. INT1 **не завершён**. Scope 0.3.2 согласован, сборка 0.3.2
  **не начиналась**.
- APK-era тесты в прогоне 29.11: **95 JVM + 54 Android = 149/149 PASS**.
  R3.1 harness/core прогон 29.11: **100/100 PASS** (0 failed, 0 skipped).
  Это технические результаты тестов, не подтверждение продуктовых требований.
- PoC 07 (WSD) одобрен только как documentation roadmap и **не начат**.
- English Pack — внутренний ресурс с неразрешёнными лицензиями/provenance;
  распространение APK/пакета заблокировано отдельно.
- Приватный GitHub-репозиторий `fukamatacob/spainish-reader-huider-dev`
  создан 29.11.2026, visibility **PRIVATE**. Первый checkpoint
  `6575ece` (tree `bbe60a1`) отправлен в `review/bootstrap-43a24c0` и
  независимо проверен; GitHub сделал эту ветку default, `main` не создана.
  Публичный репозиторий не изменялся. Следующие push запрещены до ACCEPTED
  Guard v2. Перенос старых данных, APK, словарей, пользовательских текстов и
  полной истории в приватный репозиторий запрещён.
- Канонический development clone: `worktrees/private-dev`, создан от
  approved remote root `6575ece`; старые коммиты не присоединены. Guard v2.1
  (exact allowlist, sidecar/guard integrity, HTTPS/SSH-only, linked-worktree
  path, проверка всех новых коммитов/refs) ожидает независимого review;
  следующие push до ACCEPTED запрещены.

## Очередь и фактические checkpoints

| ID | Фактическое состояние | Доказательство |
|---|---|---|
| PoC 01 | Локальный checkpoint донора, не опубликован и не является общим принятым результатом | ветка `poc/01-donor-build`, `cac94de` |
| PoC 02 | Локальный checkpoint словаря; variant A используется read-only, данные не в Git | ветка `poc/02-dictionary`, `7696d52`; `experiments/02-dictionary/` |
| PoC 03 | Локальный эксперимент contextual NLP; в INT1 не интегрирован | ветка `poc/03-contextual-nlp`, `52aeaa8` |
| PoC 04 | Локальный Reader/geometry harness; не слит с INT1 | ветка `poc/04-reader`, `56f2b17` |
| PoC 05 | Интеграции A–E; локальный checkpoint вошёл в INT0/INT1 | ветка `poc/05-integrations`, `00d11dc` |
| INT0 | Вертикальный срез V3; `DEVICE TESTED — PARTIAL`; независимый R4 был BLOCKED по квоте | ветка `task/integration-00-vertical-slice`, `dcf9ec8`; `INT0/CHECKPOINT-B-D.md` |
| INT1 | 0.3.1 собран; P1/P2 исправлены; физический D-test pending; R3.1 harness source review ACCEPTED, product/APK review отсутствует | APK checkpoint `62ffc75`; R3.1 source `2448da9`; `INT1/D-TEST-0.3.1.md` |
| PoC 07 | Documentation roadmap approved; **not started** | `docs/ROADMAP-POC07-WSD.md` |

Локальные PoC-ветки не опубликованы. Текущий INT1 HEAD содержит `poc/05` и
`integration-00`, но не последние коммиты `poc/01`–`poc/04`; это отдельные
эксперименты, а не потерянная работа.

## Что фактически реализовано

Модули: `:core`, `:app`, `:llm`, `:secure`.

- `:core` — Language Core, TSV English Pack, expressions, source-backed
  form→lemma/POS index, `WordAnalysis(Resolved | Ambiguous | Missing | Error)`,
  rule-based `ContextualSenseSelector`, User DB v1, Reader domain;
- `:app` — Compose Reader, popover/Word Card, History, learning highlight,
  reading progress, offline preflight для explicit DeepSeek;
- `:llm` — DeepSeek client и mock contract;
- `:secure` — Android Keystore и secure LLM session.

Фактическая архитектура и границы описаны в
[docs/ARCHITECTURE.md](ARCHITECTURE.md). Исторические русские
`INT1/ARCHITECTURE.md` и `INT1/ACCEPTANCE.md` не являются действующим English
contract.

## APK и происхождение

| Поле | Значение |
|---|---|
| Path | `ReaderHuider/artifacts/INT1/reader-huider-en-0.3.1-int1-dprep.apk` |
| SHA-256 | `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e` |
| versionCode / versionName | `4` / `0.3.1-int1` |
| Size | 26,215,690 bytes |
| Build | `:app:assembleDebug`, debug signer |
| Code checkpoint | `62ffc75` |
| Source after build | only documentation (`458306c` and later POST-AUDIT edits) |

APK и English Pack не входят в Git. 0.3.1 — внутренний тестовый билд, не
распространяемый артефакт.

## Тесты и доказательства

Фактический прогон 29.11.2026 на AVD `reader-poc01-s25`, Android 16:

| Модуль | JVM | Android |
|---|---:|---:|
| `:core` | 47 | 17 |
| `:app` | 16 | 26 |
| `:llm` | 3 | — |
| `:secure` | 29 | 11 |
| **Итого** | **95** | **54** |

Все 149 прошли. Детали и ограничения:
[INT1/TEST-EVIDENCE-0.3.1.md](../experiments/06-integration/INT1/TEST-EVIDENCE-0.3.1.md).

Важно: 149/149 не означает готовность продукта. Часть English Pack evaluation
тестов только печатает Correct/Wrong/Ambiguous/Missing без assertions; без
внешних данных core даёт 13 skipped + 34 executed, причём один executed-тест
делает ранний `return`. Итого 14 core-тестов не проверяют реальные внешние
данные. Ordinary-text
0.3.1: `635 Resolved / 257 Ambiguous / 3 Missing`, при этом 635 Resolved — не
доказательство правильности 635 переводов.

## Известные ограничения

- Нет независимого human-reviewed лингвистического корпуса и blinded holdout;
  English labels — agent drafts. 257/895 (~29%) Ambiguous остаются ограничением
  для утверждений о качестве.
- English C targets не были независимо pre-registered; их нельзя выдавать за
  заранее утверждённый acceptance contract.
- Лицензии/provenance English Pack не разрешены; APK/данные нельзя
  распространять до отдельного решения.
- INT1 product/APK не имеет независимого code review; принят только R3.1
  source review harness/scorer. INT0 R4 остался BLOCKED.
- R3.1 independent benchmark BLOCKED: нет verified/reviewed gold, source-anchor
  mapping и blind holdout.
- 0.3.1 физически не проверена; live DeepSeek, API 26 и реальные измерения на
  S25 Plus не подтверждены.
- Приватный GitHub создан, но первый source push ещё не выполнен; default
  branch и защита `main` не считаются настроенными до фактического создания
  ветки.
- `docs/PROJECT_STATE.md` и `docs/TECHNICAL_DECISIONS.md` до POST-AUDIT-01 были
  устаревшими; эта запись исправляет состояние, но не заменяет независимую
  проверку.

## Следующие gates

1. **Guard v2.1 review:** проверить exact policy, sidecar/guard integrity,
   transport, worktree path, history/object checks, negative tests, Actions
   check и canonical history; до ACCEPTED push не выполнять.
2. **Canonical checkpoint push:** после ACCEPTED отправить проверенный
   `worktrees/private-dev` checkpoint в private `review/*` или `task/*`;
   проверить remote visibility, SHA, tree, refs и default branch.
3. **Device acceptance 0.3.1:** физический D-test без технических регрессий
   (History, highlight, формы, offline, Reader/position, обновление).
4. **Engineering Validation Complete:** Device acceptance + независимое code
   review без блокирующих замечаний + документы и проверяемые evidence
   приведены в соответствие с кодом.
5. **Distribution:** отдельное решение по лицензиям/provenance English Pack.
6. **Language quality:** независимый лингвистический корпус и человеческая
   разметка; до этого — только provisional/PoC 07.
7. **PoC 07:** отдельное назначение; не начинать в рамках INT1.

## Обновление записи

При handoff/review записывать дату, задачу, harness/модель, worktree, ветку,
проверенный SHA, dirty/clean, артефакты, ссылки на evidence, блокеры и
следующее действие. Не копировать секреты, личные тексты, содержимое чатов и
большие данные. Состояние `main`, локальных веток и remote различать. При
противоречии факты кода/тестов и утверждённая SPEC выше исторического отчёта;
расхождение фиксировать, а не исправлять молча.
