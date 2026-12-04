# Инструкции для агентов Reader Huider

- Задание, критерии, решения и статус бери из связанной
  [GitHub Issue](https://github.com/fukamatacob/spainish-reader-huider/issues).
  [PROJECT_STATE](docs/PROJECT_STATE.md) даёт контекст и ссылки на checkpoints.
- [Общий регламент](docs/DEVELOPMENT_WORKFLOW.md) задаёт рабочий цикл,
  правила Git, обмена материалами и независимой проверки.
- Применяй [SPEC](SPEC.md), [Design System](docs/DESIGN_SYSTEM.md),
  [архитектуру](docs/ARCHITECTURE.md), [ADR](docs/TECHNICAL_DECISIONS.md)
  и [Roadmap](docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md) по своей задаче.
- Сверь назначенную ветку, worktree и базу. При расхождении сообщи
  координатору. Работай в границах поручения. Технический выбор и следующую
  задачу определяет TL.
- Для Language Core старый selector остаётся историческим baseline.
  Новые правила для отдельных слов и production fallback на него не входят
  в действующий план. Закрытый holdout и gold находятся вне доступа исполнителя.
