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
- TaskTracker — обязательная часть задания. При прямом назначении TL без
  координатора исполнитель синхронизирует связанную Issue и существующую
  карточку [GitHub Project Reader Huider #1](https://github.com/users/fukamatacob/projects/1)
  при начале работы, передаче на ревью, блокере и после решения TL. Используй
  действующие статусы и метки по [регламенту](docs/DEVELOPMENT_WORKFLOW.md);
  проверяй фактическое состояние после обновления. Не создавай дубликаты,
  не закрывай обязательство и не ставь Done без решения TL. Если доступа к
  Project нет, сообщи об ограничении, не выдавай обновление Issue за обновление
  карточки Project и не запрашивай новые полномочия самостоятельно.
- Для текущего продукта собирай единственную ARM64 APK с Language Core v1
  по [команде сборки](docs/DEVELOPMENT_WORKFLOW.md#сборка-reader-huider).
  Старый Android Handoff CLI для ordinary относится к историческим checkpoints.
