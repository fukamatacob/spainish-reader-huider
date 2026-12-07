# Реестр архитектурных решений Spanish Reader

Этот реестр фиксирует принятые архитектурные контракты и основания их
изменения. [SPEC](../SPEC.md) задаёт требования продукта,
[ARCHITECTURE](ARCHITECTURE.md) описывает фактическую реализацию, а
[GitHub Issues](https://github.com/fukamatacob/spainish-reader-huider/issues)
содержат оперативное состояние работ. [Исторический журнал](#журнал-технических-решений)
сохранён ниже в исходном виде. Его даты, оценки и формулировки относятся к
соответствующим этапам. [Записи координационной ветки от 30 ноября](https://github.com/fukamatacob/spainish-reader-huider/blob/4c2dee4e2edbfa1c7619a468686aafc6427f2a38/docs/TECHNICAL_DECISIONS.md#L337-L409)
сохраняют отдельную историю development reviews и исправления evidence.

## Как читать и изменять реестр

- `ACCEPTED` действует в указанной области. Архитектурный контракт, требование
  SPEC, решение об исследовании и приёмка конкретного checkpoint имеют разные
  полномочия. Успешный тест, review исходников и наличие APK сами по себе
  подтверждают только проверенный предмет.
- `PROPOSED / NEEDS VERIFICATION` сохраняет предложение и недостающее основание.
  `REJECTED` фиксирует отказ в указанной области. `SUPERSEDED` сохраняет
  прежнюю запись и указывает, что её заменило.
- ID и якоря постоянны. Изменение принятой ADR оформляется отдельным
  предложением с новым ID, контекстом, альтернативами, ограничениями,
  проверяемыми доказательствами и указанием заменяемых записей. Технический
  руководитель проверяет и фиксирует решение в пределах своих полномочий.
  Существенное изменение архитектуры требует отдельного решения владельца.
  После решения записать дату, полномочия, источник и область применения.
  При замещении связать обе записи, сохранив прежний текст и основание принятия.
  [Действующий регламент](DEVELOPMENT_WORKFLOW.md#5-ежедневный-цикл-и-приёмка).
- **Конфликт задачи с действующей ADR.** Если выполнение задачи требует
  нарушения действующей ADR, исполнитель останавливает спорную часть
  реализации, регистрирует предложение об изменении и передаёт вопрос
  техническому руководителю. Новое поручение само по себе не отменяет
  действующую ADR.
- Связывай применимую ADR и Issue постоянными ссылками. Исторический
  статус ADR не заменяет фактическое состояние Issue. Общие рабочие
  процедуры определяет [регламент](DEVELOPMENT_WORKFLOW.md).


## Индекс действующих архитектурных контрактов

| ADR | Контракт и область |
|---|---|
| [ADR-001](#adr-001) | Нативный Android, выборочный перенос и отсутствие обязательного сервера |
| [ADR-006](#adr-006) | Офлайн-словарь и морфология, граница выбора runtime и пакета |
| [ADR-007](#adr-007) | Адаптеры форматов и общая Document Model |
| [ADR-008](#adr-008) | Разделение пользовательских, языковых и кешированных данных |
| [ADR-009](#adr-009) | Границы целевого Language Core и заморозка прежнего selector |
| [ADR-022](#adr-022) | Заменяемый Language Core: доменный контракт, координаты, идентичность пользовательских данных, кеш и ресурсы |
| [ADR-010](#adr-010) | LLM по запросу, независимые профили и защищённые секреты |
| [ADR-011](#adr-011) | Android TextToSpeech как целевой механизм произношения (голос и интеграция — NEEDS VERIFICATION) |

Действующие правила, ограничивающие архитектурные решения —
[ADR-012](#adr-012) (репозиторий и распространение) и [ADR-017](#adr-017)
(независимая оценка и сохранение evidence).

## Соответствие G01 D01–D21

| G01 | Постоянная запись | Категория | Disposition |
|---|---|---|---|
| D01 | [ADR-001](#adr-001) | Архитектура | ACCEPTED |
| D02 | [ADR-002](#adr-002) | Продуктовое требование | ACCEPTED по SPEC |
| D03 | [ADR-003](#adr-003) | Продуктовое требование | ACCEPTED по SPEC |
| D04 | [ADR-004](#adr-004) | Архитектурное предложение | PROPOSED / NEEDS VERIFICATION |
| D05 | [ADR-005](#adr-005) | Контракт прототипа | ACCEPTED в scope INT0 Checkpoint A |
| D06 | [ADR-006](#adr-006) | Архитектура и граница продуктового требования | ACCEPTED в части офлайн-контракта |
| D07 | [ADR-007](#adr-007) | Архитектура | ACCEPTED в части модели и конвейера |
| D08 | [ADR-008](#adr-008) | Архитектура | ACCEPTED в части границ хранения и идентичности |
| D09 | [ADR-009](#adr-009) | Архитектурное ограничение и исследовательское направление | ACCEPTED |
| D10 | [ADR-010](#adr-010) | Архитектура | ACCEPTED в части политики LLM и секретов |
| D11 | [ADR-011](#adr-011) | Архитектурное решение | ACCEPTED: Android TextToSpeech как целевой механизм; NEEDS VERIFICATION: голос, офлайн, качество, интеграция |
| D12 | [ADR-012](#adr-012) | Управление проектом | ACCEPTED |
| D13 | [ADR-013](#adr-013) | Исследовательский контракт | ACCEPTED для development |
| D14 | [ADR-014](#adr-014) | Экспериментальный вывод | REJECTED для проверенного кандидата в проекте |
| D15 | [ADR-015](#adr-015) | Исследовательское решение | ACCEPTED в research scope |
| D16 | [ADR-016](#adr-016) | Исследовательское решение | ACCEPTED в research scope |
| D17 | [ADR-017](#adr-017) | Правила оценки и scoped execution | ACCEPTED в указанных областях; правила доступа к данным и изоляции holdout закреплены |
| D18 | [ADR-018](#adr-018) | Scoped implementation acceptance | ACCEPTED в diagnostic scope |
| D19 | [ADR-019](#adr-019) | Scoped implementation acceptance | ACCEPTED для source и Android diagnostic functional verification |
| D20 | [ADR-020](#adr-020) | Будущее архитектурное решение | PROPOSED / NEEDS VERIFICATION, выбор открыт |
| D21 | [ADR-021](#adr-021) | Историческое исследовательское предложение | SUPERSEDED → [ADR-009](#adr-009) |

## Записи и основания

<a id="adr-001"></a>
### ADR-001 — Native Android и выборочный перенос

- **Статус и область** — ACCEPTED, архитектура приложения.
- **Контекст** — проекту нужны локальное чтение и совместимый с донором Kotlin/JVM-домен.
- **Решение** — отдельное приложение Android на Kotlin и Jetpack Compose.
  Домен по возможности остаётся независимым от Android и Compose. Переносить
  проверенные компоненты донора выборочно. Для личного приложения допустим
  прямой API с пользовательским ключом, обязательный backend отсутствует.
- **Обоснование** — совместимый стек позволяет проверить перенос без
  портирования, а новый проект сохраняет согласованную модель чтения.
- **Альтернативы** — исходная PWA отменена этим решением. Полный форк донора
  не выбран. iOS/web вне MVP. Отдельный gateway допустим при обоснованной
  серверной функции или общем секрете.
- **Ограничения** — состав переноса, донорский SHA, лицензии, notices,
  версии и структура Gradle уточняются по проверкам. Конкретный tokenizer —
  [ADR-004](#adr-004).
- **Источники** — [SPEC §§ 12.1–12.2](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L449-L505), [SPEC §§ 14–15](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L636-L674).
- **Связанные Issues по G02** — [#1](https://github.com/fukamatacob/spainish-reader-huider/issues/1), [#29](https://github.com/fukamatacob/spainish-reader-huider/issues/29), [#39](https://github.com/fukamatacob/spainish-reader-huider/issues/39), [#41](https://github.com/fukamatacob/spainish-reader-huider/issues/41), [#43](https://github.com/fukamatacob/spainish-reader-huider/issues/43), [#44](https://github.com/fukamatacob/spainish-reader-huider/issues/44), [#78](https://github.com/fukamatacob/spainish-reader-huider/issues/78).
- **Замещающая ADR** — отсутствует.

<a id="adr-002"></a>
### ADR-002 — Spanish → English

- **Статус и область** — ACCEPTED, продуктовое требование.
- **Контекст** — Russian-primary был временным направлением INT1.
- **Решение** — испанский исходный текст, английский язык перевода и пояснений по
  SPEC. Язык интерфейса задаётся отдельно. Russian-primary и его rubric
  сохранены как история INT1, заменены для текущего задания этой записью.
- **Обоснование** — SPEC v0.22 восстанавливает исходное направление. Это
  определяет язык ожидаемого результата и пригодность прошлых измерений.
- **Альтернативы** — Russian-primary; локализация интерфейса как независимый выбор.
- **Ограничения** — для English quality gate нужны заранее согласованные
  критерии и независимая оценка. Русские метрики исторические.
- **Источники** — [SPEC § 1](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L16-L28), [история SPEC](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L766-L780),
  [коррекция INT1](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/experiments/06-integration/INT1/LANGUAGE-DIRECTION-CORRECTION.md#L1-L30).
- **Связанные Issues по G02** — [#1](https://github.com/fukamatacob/spainish-reader-huider/issues/1), [#15](https://github.com/fukamatacob/spainish-reader-huider/issues/15), [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56), [#57](https://github.com/fukamatacob/spainish-reader-huider/issues/57).
- **Замещающая ADR** — отсутствует.

<a id="adr-003"></a>
### ADR-003 — Reader UX, Terra Bento и Learning

- **Статус и область** — ACCEPTED, продуктовые требования и дизайн.
- **Контекст** — основное действие читателя — чтение; обучение добровольно.
- **Решение** — нейтральное чтение с quick popover и полной карточкой. Отдельно
  хранить успешные события, явный учебный статус и вычисляемую маркировку.
  Применять Terra Bento и этапы релиза из SPEC.
- **Обоснование** — обращение к переводу и квалифицированная повторная встреча
  дают сведения о взаимодействии, а явные изменения состояния остаются
  под контролем пользователя.
- **Альтернативы** — ручная-only маркировка и обязательная классификация слов
  рассматривались ранее; обе заменены правилами SPEC §§ 8, 11, 16.
- **Ограничения** — геометрия, жесты, доступность и квалификация встречи требуют
  проверок. Persisted-семантика связана с [ADR-008](#adr-008).
- **Источники** — [SPEC §§ 3–4](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L57-L127), [SPEC § 8](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L204-L267),
  [SPEC § 11](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L410-L445), [SPEC §§ 15–16](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L670-L729),
  [DESIGN_SYSTEM](DESIGN_SYSTEM.md).
- **Связанные Issues по G02** — [#2](https://github.com/fukamatacob/spainish-reader-huider/issues/2), [#3](https://github.com/fukamatacob/spainish-reader-huider/issues/3), [#4](https://github.com/fukamatacob/spainish-reader-huider/issues/4), [#5](https://github.com/fukamatacob/spainish-reader-huider/issues/5), [#6](https://github.com/fukamatacob/spainish-reader-huider/issues/6), [#7](https://github.com/fukamatacob/spainish-reader-huider/issues/7), [#8](https://github.com/fukamatacob/spainish-reader-huider/issues/8), [#9](https://github.com/fukamatacob/spainish-reader-huider/issues/9), [#10](https://github.com/fukamatacob/spainish-reader-huider/issues/10), [#11](https://github.com/fukamatacob/spainish-reader-huider/issues/11), [#12](https://github.com/fukamatacob/spainish-reader-huider/issues/12), [#13](https://github.com/fukamatacob/spainish-reader-huider/issues/13), [#14](https://github.com/fukamatacob/spainish-reader-huider/issues/14), [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17), [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27), [#42](https://github.com/fukamatacob/spainish-reader-huider/issues/42), [#43](https://github.com/fukamatacob/spainish-reader-huider/issues/43), [#44](https://github.com/fukamatacob/spainish-reader-huider/issues/44), [#51](https://github.com/fukamatacob/spainish-reader-huider/issues/51), [#59](https://github.com/fukamatacob/spainish-reader-huider/issues/59), [#64](https://github.com/fukamatacob/spainish-reader-huider/issues/64).
- **Замещающая ADR** — отсутствует.

<a id="adr-004"></a>
### ADR-004 — Прямой перенос donor tokenizer и segmenter

- **Статус и область** — PROPOSED / NEEDS VERIFICATION, выбор реализации.
- **Контекст** — SPEC требует проверить минимальный перенос.
- **Предложение** — PoC 01 предложил перенос Token, Tokenizer, SentenceSegmenter
  и TextDecoding с тестами. Первичного решения о direct reuse или его
  окончательном отклонении не найдено. Обязательство проверить сохраняется
  в [Issue #40](https://github.com/fukamatacob/spainish-reader-huider/issues/40).
  Единый production tokenizer пока не выбран.
- **Обоснование предложения** — donor Kotlin/JVM допускает проверку совместимости
  и повторное использование существующих тестов.
- **Альтернативы** — адаптация отдельных компонентов, существующий путь
  INT0/INT1, отдельные диагностические токенизаторы. Контракт диапазонов
  [ADR-005](#adr-005) применим в своём scope независимо от выбора.
- **Ограничения** — проверить точные upstream SHA и MIT notices, offsets,
  source round-trip и доказательства совместимости. Донорский smoke и наличие
  независимой реализации недостаточны для принятия.
- **Источники** — [SPEC § 14](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L636-L668), [статический аудит](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_AUDIT.md#L53-L67),
  `cac94dee17a40a9371f10b76dc27a666aeda0dce:experiments/01-donor-build/UPSTREAM.md:3–33,65–70,106` и
  `cac94dee17a40a9371f10b76dc27a666aeda0dce:experiments/01-donor-build/REPORT.md:28–38,124–149` (локальный PoC).
- **Связанные Issues по G02** — [#39](https://github.com/fukamatacob/spainish-reader-huider/issues/39), [#40](https://github.com/fukamatacob/spainish-reader-huider/issues/40), [#47](https://github.com/fukamatacob/spainish-reader-huider/issues/47), [#48](https://github.com/fukamatacob/spainish-reader-huider/issues/48).
- **Замещающая ADR** — отсутствует.

<a id="adr-005"></a>
### ADR-005 — Идентичность документа и диапазонов INT0

- **Статус и область** — ACCEPTED, документальный контракт INT0 Checkpoint A по R9.
- **Контекст** — Reader и Language Core нужно адресовать одно вхождение в
  исходном тексте и сохранять воспроизводимый контекст.
- **Решение** — единая Document Model в INT0, точный UTF-16 slice для
  surface, привязка к ревизии документа и блока, clipping по принятому
  контракту с сохранением целого токена и границ кодовых точек.
- **Обоснование** — один источник координат предотвращает расхождение
  отображаемого текста, контекста и сохранённой привязки.
- **Альтернативы** — отдельная модель токенов на каждом слое, donor reuse
  из [ADR-004](#adr-004), отдельная таблица VG2 и диагностические токенизаторы.
- **Ограничения** — различать координаты блока и предложения. R9 принял
  документы Checkpoint A; Android, реализация и глобальный production tokenizer
  требуют собственных решений или проверок.
- **Источники** — `b701998a32033100f7c7ff0f6b22692ac5317dc4:experiments/06-integration/INT0/CHECKPOINT-A.md:48–105` (локальный checkpoint),
  [независимый R9](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/experiments/06-integration/INT0/REVIEW-INT0-A-R9.md#L3-L14).
- **Связанные Issues по G02** — [#40](https://github.com/fukamatacob/spainish-reader-huider/issues/40), [#54](https://github.com/fukamatacob/spainish-reader-huider/issues/54), [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56).
- **Замещающая ADR** — отсутствует.

<a id="adr-006"></a>
### ADR-006 — Офлайн-словарь, морфология и языковой пакет

- **Статус и область** — ACCEPTED, функциональный офлайн-контракт и граница
  хранения, связанные с [ADR-008](#adr-008).
- **Контекст** — базовое чтение после установки должно работать локально,
  включая словарь, морфологию и контекстный NLP.
- **Решение** — языковые ресурсы заменяемы и версионируются отдельно;
  архитектура предусматривает локальный словарь и разбор lemma/POS/FEATS.
  При недоступном NLP сохраняется базовый lookup с явным ограничением.
- **Обоснование** — чтение и обновление пакета не должны зависеть от облачного
  LLM или от ручного выбора пользователем runtime.
- **Альтернативы** — Kaikki/Doozan, OpenNLP/UDPipe/Apertium, Stanza как
  desktop reference; комплект в APK или отдельно устанавливаемый пакет.
- **Ограничения** — движок, снимки, модель, формат поставки и права остаются
  открытыми. Сравнить покрытие, clitics, FEATS, размер и ARM64 runtime;
  локальный исторический SQLite/TSV прототип даёт ограниченное evidence.
- **Источники** — [SPEC § 9.1](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L282-L299), [SPEC § 12.5.5](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L590-L608),
  [Roadmap v2, фазы IV–V](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L136-L152).
- **Связанные Issues по G02** — [#16](https://github.com/fukamatacob/spainish-reader-huider/issues/16), [#37](https://github.com/fukamatacob/spainish-reader-huider/issues/37), [#46](https://github.com/fukamatacob/spainish-reader-huider/issues/46), [#49](https://github.com/fukamatacob/spainish-reader-huider/issues/49), [#50](https://github.com/fukamatacob/spainish-reader-huider/issues/50), [#61](https://github.com/fukamatacob/spainish-reader-huider/issues/61), [#62](https://github.com/fukamatacob/spainish-reader-huider/issues/62), [#65](https://github.com/fukamatacob/spainish-reader-huider/issues/65), [#67](https://github.com/fukamatacob/spainish-reader-huider/issues/67), [#68](https://github.com/fukamatacob/spainish-reader-huider/issues/68), [#79](https://github.com/fukamatacob/spainish-reader-huider/issues/79), [#81](https://github.com/fukamatacob/spainish-reader-huider/issues/81).
- **Замещающая ADR** — отсутствует.

<a id="adr-007"></a>
### ADR-007 — Адаптеры импорта и общая Document Model

- **Статус и область** — ACCEPTED, архитектура импорта.
- **Контекст** — Reader должен адресовать один документ независимо от формата
  источника.
- **Решение** — отдельные адаптеры → общая Document Model → локальное
  сохранение → токенизация/NLP → Reader. Использовать готовые библиотеки и
  проверяемый выборочный перенос. Paste, TXT и Android Share/SAF входят в
  продуктовый контракт по SPEC.
- **Обоснование** — общая модель сохраняет структуру и позиции, а адаптеры
  локализуют обработку формата и ошибки.
- **Альтернативы** — CommonMark, Readium и Klead плюс HTTP-клиент как
  согласованные первые кандидаты; донорские TextDecoding/ImportCleaner и Share
  как кандидаты на адаптацию. Для веб-статьи предусмотрены Share и вставка.
- **Ограничения** — проверить версию, кодировки, активный контент, URI,
  ограничения размера, dedup и сохранение anchors. URL требует сети.
  PoC review распространяется на испытанный адаптер и тесты.
- **Источники** — [SPEC §§ 10.2–10.2.2](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L322-L373), [SPEC § 15](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L676-L693),
  `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab:experiments/05-integrations/05B/REVIEW-R12.md` (scoped PoC).
- **Связанные Issues по G02** — [#18](https://github.com/fukamatacob/spainish-reader-huider/issues/18), [#19](https://github.com/fukamatacob/spainish-reader-huider/issues/19), [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20), [#21](https://github.com/fukamatacob/spainish-reader-huider/issues/21), [#22](https://github.com/fukamatacob/spainish-reader-huider/issues/22), [#23](https://github.com/fukamatacob/spainish-reader-huider/issues/23), [#54](https://github.com/fukamatacob/spainish-reader-huider/issues/54), [#82](https://github.com/fukamatacob/spainish-reader-huider/issues/82).
- **Замещающая ADR** — отсутствует.

<a id="adr-008"></a>
### ADR-008 — User DB, идентичность и подтверждение показа

- **Статус и область** — ACCEPTED, логические границы данных по SPEC;
  User DB v1 и display acknowledgement приняты отдельно как контракт INT0 A.
- **Контекст** — обновление словаря и инвалидация кеша не должны терять историю,
  прогресс и фактически показанное значение.
- **Решение** — логически разделить Language Database, User Database и Analysis
  Cache. Пользовательская лексическая единица имеет устойчивый ID, независимый
  от словарного rowid. При сомнительном сопоставлении сохранять прежние записи.
  INT0 A фиксирует lookup после подтверждённого UI-показа; сохранить
  миграции, откат и раздельный экспорт без секретов.
- **Обоснование** — история отражает состоявшееся действие, сохраняется при
  обновлении пакета и позволяет проверить происхождение значения.
- **Альтернативы** — Room/SQLite остаются вариантами реализации; SQLiteOpenHelper
  v1 — реализация прототипа. Схема слоёв допускает разную физическую раскладку.
- **Ограничения** — API 26, миграции, seeded rollback, backup/restore и
  split/merge значений требуют своих проверок. Принятие R9 касается DDL и
  договорённостей Checkpoint A.
- **Источники** — [SPEC § 8](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L204-L258), [SPEC § 12.5.3](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L560-L568),
  [SPEC §§ 12.5.5–13](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L590-L628),
  `b701998a32033100f7c7ff0f6b22692ac5317dc4:experiments/06-integration/INT0/CHECKPOINT-A.md:65–105` (локальный checkpoint),
  [R9](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/experiments/06-integration/INT0/REVIEW-INT0-A-R9.md#L3-L14).
- **Связанные Issues по G02** — [#8](https://github.com/fukamatacob/spainish-reader-huider/issues/8), [#9](https://github.com/fukamatacob/spainish-reader-huider/issues/9), [#10](https://github.com/fukamatacob/spainish-reader-huider/issues/10), [#12](https://github.com/fukamatacob/spainish-reader-huider/issues/12), [#13](https://github.com/fukamatacob/spainish-reader-huider/issues/13), [#19](https://github.com/fukamatacob/spainish-reader-huider/issues/19), [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27), [#28](https://github.com/fukamatacob/spainish-reader-huider/issues/28), [#30](https://github.com/fukamatacob/spainish-reader-huider/issues/30), [#36](https://github.com/fukamatacob/spainish-reader-huider/issues/36), [#37](https://github.com/fukamatacob/spainish-reader-huider/issues/37), [#38](https://github.com/fukamatacob/spainish-reader-huider/issues/38), [#42](https://github.com/fukamatacob/spainish-reader-huider/issues/42), [#54](https://github.com/fukamatacob/spainish-reader-huider/issues/54), [#55](https://github.com/fukamatacob/spainish-reader-huider/issues/55), [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56), [#60](https://github.com/fukamatacob/spainish-reader-huider/issues/60), [#61](https://github.com/fukamatacob/spainish-reader-huider/issues/61), [#64](https://github.com/fukamatacob/spainish-reader-huider/issues/64), [#66](https://github.com/fukamatacob/spainish-reader-huider/issues/66).
- **Замещающая ADR** — отсутствует.

<a id="adr-009"></a>
### ADR-009 — Lexical translation и заморозка rule-based selector

- **Статус и область** — ACCEPTED, направление Roadmap v2 и границы
  целевой архитектуры.
- **Контекст** — прежние WSD-результаты зависели от word-specific веток и
  раскрытых примеров.
- **Решение** — приоритет готовым движкам и сопоставимому исследованию
  контекстного английского перевода. Сохранить морфологию, словарь, MWE и
  альтернативы как самостоятельные функции. Заморозить
  SimpleContextRanker/ContextualSenseSelector как исторический baseline.
  Word-specific tuning запрещён, прежний selector исключён из вариантов
  production fallback.
- **Обоснование** — сопоставимые входы отделяют качество контекстного перевода
  от морфологии, выбора source unit, выравнивания и выбора словарного значения.
- **Альтернативы** — прежние WSD keep/replace/hybrid из [ADR-021](#adr-021)
  заменены Roadmap v2. Исходные исследовательские направления —
  нейтральный dictionary baseline, dict-xs и Bergamot; scoped результаты
  отражены в [ADR-014](#adr-014) и [ADR-015](#adr-015).
- **Ограничения** — заморозка не требует разрушения рабочего прототипа.
  Раздельно проверять качество, лицензии и ARM64 deployment. Дополнительные
  модели рассматриваются по результатам диагностики. Production выбор
  остаётся [ADR-020](#adr-020).
- **Источники** — [ROADMAP-V2-DOCS, согласование владельца](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L386-L393),
  [Roadmap v2 §§ 2–3](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L38-L58),
  [Roadmap v2 § 07.6 и фазы IV–V](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L132-L152).
- **Связанные Issues по G02** — [#6](https://github.com/fukamatacob/spainish-reader-huider/issues/6), [#7](https://github.com/fukamatacob/spainish-reader-huider/issues/7), [#15](https://github.com/fukamatacob/spainish-reader-huider/issues/15), [#16](https://github.com/fukamatacob/spainish-reader-huider/issues/16), [#43](https://github.com/fukamatacob/spainish-reader-huider/issues/43), [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56), [#57](https://github.com/fukamatacob/spainish-reader-huider/issues/57), [#60](https://github.com/fukamatacob/spainish-reader-huider/issues/60), [#62](https://github.com/fukamatacob/spainish-reader-huider/issues/62), [#63](https://github.com/fukamatacob/spainish-reader-huider/issues/63), [#67](https://github.com/fukamatacob/spainish-reader-huider/issues/67), [#74](https://github.com/fukamatacob/spainish-reader-huider/issues/74), [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76), [#77](https://github.com/fukamatacob/spainish-reader-huider/issues/77), [#78](https://github.com/fukamatacob/spainish-reader-huider/issues/78).
- **Замена** — заменяет [ADR-021](#adr-021). Замещающая ADR отсутствует.

<a id="adr-010"></a>
### ADR-010 — LLM по запросу и граница секретов

- **Статус и область** — ACCEPTED, политика вызовов, модели профилей и
  требования к защите секретов.
- **Контекст** — LLM нужен для явного уточнения и генерации; платные вызовы и
  передача контекста должны быть контролируемыми.
- **Решение** — on-demand по умолчанию, обычный тап использует локальные данные
  и доступный кеш. Разделить connection, model и task; fallback задаётся
  явно. Шифровать ключи через Android Keystore, исключать из backup, export,
  логов и APK. Использовать HTTPS для облака.
- **Обоснование** — чтение сохраняет локальный путь, а смена модели не требует
  копирования ключа. Пользователь управляет расходом и выбором провайдера.
- **Альтернативы** — local-only, добровольный hybrid, прямой API и
  обоснованный gateway. DeepSeek — первый кандидат, остальные клиенты
  проверяются отдельно.
- **Ограничения** — тест подключения, бюджет, отмена, обработка смены endpoint
  и политика повторов требуют реализации и проверок. Доверенный локальный
  endpoint — явное исключение по SPEC; облачный fallback скрыто не включать.
- **Источники** — [SPEC § 12.3](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L507-L525), [SPEC §§ 12.5.1–12.5.4](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L536-L589),
  [реализация прототипа](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ARCHITECTURE.md#L126-L137).
- **Связанные Issues по G02** — [#24](https://github.com/fukamatacob/spainish-reader-huider/issues/24), [#25](https://github.com/fukamatacob/spainish-reader-huider/issues/25), [#26](https://github.com/fukamatacob/spainish-reader-huider/issues/26), [#28](https://github.com/fukamatacob/spainish-reader-huider/issues/28), [#31](https://github.com/fukamatacob/spainish-reader-huider/issues/31), [#32](https://github.com/fukamatacob/spainish-reader-huider/issues/32), [#33](https://github.com/fukamatacob/spainish-reader-huider/issues/33), [#34](https://github.com/fukamatacob/spainish-reader-huider/issues/34), [#36](https://github.com/fukamatacob/spainish-reader-huider/issues/36), [#52](https://github.com/fukamatacob/spainish-reader-huider/issues/52), [#53](https://github.com/fukamatacob/spainish-reader-huider/issues/53), [#54](https://github.com/fukamatacob/spainish-reader-huider/issues/54), [#64](https://github.com/fukamatacob/spainish-reader-huider/issues/64), [#83](https://github.com/fukamatacob/spainish-reader-huider/issues/83).
- **Замещающая ADR** — отсутствует.

<a id="adr-011"></a>
### ADR-011 — Android TextToSpeech как runtime

- **Статус и область** — ACCEPTED как целевой механизм произношения
  (SPEC §12.4). NEEDS VERIFICATION: конкретный голос, офлайн-доступность,
  качество произношения и выпускная интеграция. Отсутствие окончательной
  проверки реализации не отменяет выбранное техническое направление.
- **Контекст** — испанское произношение должно быть доступно в пределах
  выбранного голосового движка и политики офлайн.
- **Решение** — Android TextToSpeech как целевой механизм; выбирать
  испанскую локаль и доступный голос, предусмотреть проверку озвучивания.
- **Обоснование решения** — SPEC §12.4 напрямую определяет Android
  TextToSpeech как целевой механизм. Встроенный API допускает локальные
  голоса. PoC 05E фиксирует ручной офлайн PASS владельца на S25 Plus для
  испытанного адаптера.
- **Альтернативы** — адаптировать донорскую обёртку, отложить Cloud TTS и
  отдельный listening mode.
- **Ограничения** — офлайн зависит от установленного голоса. Scoped manual
  smoke не утверждает интеграцию Beta, конкретный голос или движок.
- **Источники** — [SPEC § 12.4](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L526-L531), [SPEC § 12.5.3](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L560-L568),
  [SPEC § 15](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L676-L691),
  `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab:experiments/05-integrations/05E/REPORT.md:23–54` (локальный PoC).
- **Связанные Issues по G02** — [#35](https://github.com/fukamatacob/spainish-reader-huider/issues/35), [#52](https://github.com/fukamatacob/spainish-reader-huider/issues/52).
- **Замещающая ADR** — отсутствует.

<a id="adr-012"></a>
### ADR-012 — Публичный репозиторий, права и движение изменений

- **Статус и область** — ACCEPTED, управление проектом.
- **Контекст** — старый private checkpoint workflow усложнял согласование
  источников и доступ к актуальному коду.
- **Решение** — публичный репозиторий каноничен для допущенных исходников,
  тестов, скриптов и документации. Приватный репозиторий и guard/snapshot
  сохраняются как история. В обычном цикле принимать изменения по независимому
  review и решению владельца. Технический руководитель фиксирует scope и gates.
- **Обоснование** — единый источник разрешённых материалов и точный SHA
  позволяют проверять diff и основания приёмки. Закрытое evidence хранится
  отдельно по [ADR-017](#adr-017).
- **Альтернативы** — исторические private guard и checkpoint-синхронизация
  заменены публичным workflow. Смена default branch и решение о несвязанных
  историях вынесены на отдельное решение владельца.
- **Ограничения** — рабочий push не меняет статус приёмки. Без отдельного
  решения владельца нельзя сливать в main, менять GitHub settings или
  распространять защищённые материалы. Force push main запрещён. APK,
  credentials, персональные тексты, закрытые выборки и ресурсы с
  неразрешёнными лицензиями исключены из публичного Git.
- **Источники** — [PUBLIC-REPO-SYNC-01](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L13-L59),
  [регламент §§ 7–10](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/DEVELOPMENT_WORKFLOW.md#L190-L226),
  [согласованная синхронизация документации](https://github.com/fukamatacob/spainish-reader-huider/blob/4c2dee4e2edbfa1c7619a468686aafc6427f2a38/docs/TECHNICAL_DECISIONS.md#L375-L377).
- **Связанные Issues по G02** — [#41](https://github.com/fukamatacob/spainish-reader-huider/issues/41), [#42](https://github.com/fukamatacob/spainish-reader-huider/issues/42), [#44](https://github.com/fukamatacob/spainish-reader-huider/issues/44), [#45](https://github.com/fukamatacob/spainish-reader-huider/issues/45), [#46](https://github.com/fukamatacob/spainish-reader-huider/issues/46), [#55](https://github.com/fukamatacob/spainish-reader-huider/issues/55), [#58](https://github.com/fukamatacob/spainish-reader-huider/issues/58), [#59](https://github.com/fukamatacob/spainish-reader-huider/issues/59), [#66](https://github.com/fukamatacob/spainish-reader-huider/issues/66), [#79](https://github.com/fukamatacob/spainish-reader-huider/issues/79).
- **Замещающая ADR** — отсутствует.

<a id="adr-013"></a>
### ADR-013 — Замороженный development input и контракт scoring

- **Статус и область** — ACCEPTED FOR DEVELOPMENT EXPERIMENTS.
- **Контекст** — ранний контракт смешивал доказательства предсказания с
  оценкой и недостаточно различал given-span и tap-only.
- **Решение** — development v2 input фиксирован. Prediction contract v3
  сохраняет MT, hash, raw alignment/HTML, границы и преобразование offset,
  когда применимо. Независимый scorer выставляет verdict; отсутствие
  English gold оставляет качество `NOT_EVALUATED` и сохраняет prediction.
- **Обоснование** — можно воспроизвести извлечение и пересчитать метрики
  с теми же предсказаниями.
- **Альтернативы** — development v1 сохранён исторически; прежний prediction
  contract v2 заменён v3 в этой области.
- **Ограничения** — v2 development input покрывает одно произведение;
  его draft gold не прошёл независимую проверку. R2 development review
  сохранил остаточные gaps валидатора и не финализировал production scorer.
- **Источники** — [история v1, R1 и R2](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L113-L264),
  [сверенный R2 verdict](https://github.com/fukamatacob/spainish-reader-huider/blob/4c2dee4e2edbfa1c7619a468686aafc6427f2a38/docs/TECHNICAL_DECISIONS.md#L337-L343),
  [регламент § 10](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/DEVELOPMENT_WORKFLOW.md#L219-L225).
- **Связанные Issues по G02** — [#75](https://github.com/fukamatacob/spainish-reader-huider/issues/75), [#84](https://github.com/fukamatacob/spainish-reader-huider/issues/84).
- **Замещающая ADR** — отсутствует.

<a id="adr-014"></a>
### ADR-014 — Отказ от проверенного dict-xs для Reader Huider

- **Статус и область** — REJECTED, проверенный кандидат ikhou/dict-xs для проекта.
  Desktop Phase A и recovery R04 приняты каждый как negative experiment.
- **Контекст** — pinned модель не воспроизвела illustrative example, а
  исследованные варианты recovery не восстановили пригодный результат.
- **Решение** — закрыть recovery R04 с зафиксированным отрицательным
  результатом. Финальный отказ заменяет промежуточную оценку deprioritized
  и ожидание recovery; исходные отрицательные результаты сохраняются.
- **Обоснование** — повторные попытки на одних диагностических входах не
  исправили ответы. Корневая причина осталась неизвестной.
- **Альтернативы** — Phase B была отменена, dict-s — отдельный условный
  кандидат. Повторное открытие требует нового существенного evidence и
  явного технического решения.
- **Ограничения** — решение не даёт универсального вердикта о модели или
  оценки на 120 независимых случаях. R05 и интеграция не авторизованы.
- **Источники** — [независимое desktop review](https://github.com/fukamatacob/spainish-reader-huider/blob/f24d7a6efc793a7bb1feacbd1b191332f35f2cd3/experiments/06-integration/LEXICAL-EVAL/dict-xs-desktop-01-r1/REVIEW.md#L8-L39),
  [итог R04 в координационном журнале](https://github.com/fukamatacob/spainish-reader-huider/blob/4c2dee4e2edbfa1c7619a468686aafc6427f2a38/docs/TECHNICAL_DECISIONS.md#L379-L386),
  `c158b2c49f1c0f6f243812c57e856e3c385ea2f4:experiments/06-integration/LEXICAL-EVAL/ikhou-recovery-01/r04/REVIEW.md:1–9,66–68`
  (локальный независимый verdict).
- **Связанные Issues по G02** — [#74](https://github.com/fukamatacob/spainish-reader-huider/issues/74).
- **Замещающая ADR** — отсутствует.

<a id="adr-015"></a>
### ADR-015 — Bergamot Native и SimAlign как исследовательские кандидаты

- **Статус и область** — ACCEPTED, исследовательские references и приоритеты.
- **Контекст** — нужно различать ошибки MT и ошибки извлечения из
  правильного предложения.
- **Решение** — сохранить Bergamot как исследовательский MT reference.
  В desktop MWE02 ArgMax + U-LONGEST был ведущим quality reference,
  Native + U-LONGEST — дешёвым comparator. В последующем closeout HBE-300
  Native A получил роль основного исследовательского кандидата, SimAlign
  INT8 ArgMax B — альтернативного, FP32 C снят с приоритетного исследования.
- **Обоснование** — кандидаты используют общий MT. У Native одновременно
  больше правильных и неправильных ответов; предварительная оценка сохраняет
  неопределённость. FP32 не показал преимущества над INT8 при большей стоимости.
- **Альтернативы** — HTML extraction для сравнения, IterMax и дополнительные
  aligners по остаточным ошибкам, альтернативный MT при достаточном evidence.
- **Ограничения** — ярлыки A/B/C читать с идентификатором запуска.
  Лицензии, независимая оценка и продуктовый выбор ведутся отдельно.
  Native и SimAlign остаются research candidates; выбор production в
  [ADR-020](#adr-020).
- **Источники** — [desktop и MWE02 reviews](https://github.com/fukamatacob/spainish-reader-huider/blob/4c2dee4e2edbfa1c7619a468686aafc6427f2a38/docs/TECHNICAL_DECISIONS.md#L350-L369),
  [closeout технического руководителя](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L266-L322),
  [агрегированный разбор MT и extraction](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L281-L320).
- **Связанные Issues по G02** — [#71](https://github.com/fukamatacob/spainish-reader-huider/issues/71), [#72](https://github.com/fukamatacob/spainish-reader-huider/issues/72), [#73](https://github.com/fukamatacob/spainish-reader-huider/issues/73), [#74](https://github.com/fukamatacob/spainish-reader-huider/issues/74), [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76), [#79](https://github.com/fukamatacob/spainish-reader-huider/issues/79), [#80](https://github.com/fukamatacob/spainish-reader-huider/issues/80).
- **Замещающая ADR** — отсутствует.

<a id="adr-016"></a>
### ADR-016 — U-LONGEST и определение source unit

- **Статус и область** — ACCEPTED, существующий research scope.
- **Контекст** — в tap-only source unit требуется найти по нажатию;
  oracle given-span проверяет отдельный сценарий.
- **Решение** — сохранить U и селекторы UNIQUE/LONGEST в исследовании,
  U-LONGEST в замороженных конфигурациях. Использовать точное непрерывное
  совпадение полных токенов, содержащее тап, с NFC и casefold при сохранении
  значимых диакритики и пунктуации.
- **Обоснование** — MWE01/MWE02 приняли development evidence об улучшении
  определения source unit при фиксированном MT; более широкий охват ещё
  требует evidence.
- **Альтернативы** — E/F/U, U-UNIQUE, single-tap baseline, отдельный
  морфологический или нейронный детектор по диагностированным ошибкам.
- **Ограничения** — не подавать gold MWE span в tap-only. Хеш исходной БД,
  U inventory и диагностической проекции различаются. Нет разрешения на
  новые детекторы или доказанного покрытия compact pack из этого решения.
- **Источники** — [решения MWE01/MWE02](https://github.com/fukamatacob/spainish-reader-huider/blob/4c2dee4e2edbfa1c7619a468686aafc6427f2a38/docs/TECHNICAL_DECISIONS.md#L361-L369),
  [Android inventory и Unicode](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L108-L125),
  [Roadmap v2, discovery и сравнение](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L110-L126).
- **Связанные Issues по G02** — [#68](https://github.com/fukamatacob/spainish-reader-huider/issues/68), [#74](https://github.com/fukamatacob/spainish-reader-huider/issues/74), [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76), [#77](https://github.com/fukamatacob/spainish-reader-huider/issues/77), [#80](https://github.com/fukamatacob/spainish-reader-huider/issues/80), [#81](https://github.com/fukamatacob/spainish-reader-huider/issues/81).
- **Замещающая ADR** — отсутствует.

<a id="adr-017"></a>
### ADR-017 — Независимая оценка и сохранение evidence

- **Статус и область** — ACCEPTED, методология качества. Исключение владельца
  по HBE-300 относится к техническому исполнению конкретного прогона.
- **Контекст** — прежние раскрытые примеры и отсутствие человеческой проверки
  ограничивают claims о качестве.
- **Решение** — раздельные smoke/development/regression/blind и given-span/tap-only.
  До независимой оценки заморозить кандидатов, preprocessing, scorer и критерии;
  подтвердить изоляцию holdout/gold и независимую двуязычную верификацию.
  Сохранять версии и SHA, конфигурации, команды и exit codes, denominators,
  raw predictions, ошибки и решения review. Закрытые материалы и evidence
  передавать утверждённому хранителю вне доступа разработчика.
- **Обоснование** — независимый scorer и проверяемые артефакты позволяют
  установить, что измерено, и отделить качество от исполнения.
- **Альтернативы** — dev smoke допустим до независимого gate. Для HBE-300
  владелец разрешил разовое раскрытие input-only оператору, gold оставался
  закрыт на этапе исполнения. Приняты 900 технических результатов; качество
  осталось предварительным.
- **Ограничения** — HBE-300 допустим для диагностики и регрессии в разрешённом
  контуре; повторное использование как нового blind holdout запрещено.
  Раскрытые случаи относятся к regression. HBE-300 не закрывает quality gate
  из-за отсутствия human-reviewed gold и неполного сохранения evidence.
  PASS/Resolved не означают Correct. Физический телефон — отдельные UX
  и device-specific performance проверки.
- **Правила доступа к данным (решение владельца).**
  - Для development/regression скрывать примеры и правильные ответы от
    исполнителя не требуется.
  - Для закрытого holdout контролируется фактический доступ к эталонам.
  - Отдельная сессия или Git-ветка сама по себе не обеспечивает изоляцию данных.
  - Независимый тестировщик не участвует в разработке проверяемой реализации.
  - Исходные данные, эталоны, результаты и разметка сохраняются непосредственно
    после получения.
  - Полнота обязательных артефактов проверяется до перехода к следующему
    зависимому этапу.
- **Источники** — [регламент §§ 8–10](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/DEVELOPMENT_WORKFLOW.md#L195-L226),
  [правила оценки](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L75-L88),
  [заморозка и независимый holdout](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L128-L134),
  [состав evidence](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L158-L162),
  [closeout и исключение владельца](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L266-L322),
  [границы повторного использования и D-test](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L518-L530),
  назначение G03, «Обязательные смысловые ограничения» (допуск HBE-300 для диагностики и регрессии).
- **Связанные Issues по G02** — [#70](https://github.com/fukamatacob/spainish-reader-huider/issues/70), [#71](https://github.com/fukamatacob/spainish-reader-huider/issues/71), [#75](https://github.com/fukamatacob/spainish-reader-huider/issues/75), [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76), [#77](https://github.com/fukamatacob/spainish-reader-huider/issues/77).
- **Замещающая ADR** — отсутствует.

<a id="adr-018"></a>
### ADR-018 — Android feasibility в диагностическом контуре

- **Статус и область** — ACCEPTED, scoped Android diagnostic functional
  verification и FV-FIX-01. Owner practical-performance acceptance
  зафиксирована отдельно.
- **Контекст** — desktop reference не проверяет ABI, JNI, parity и офлайн
  работу на реальном Android runtime.
- **Решение** — подтвердить диагностическую функциональность на checkpoint
  `a8a285450961f74fe14c7660842ec13f34abb6ae` для FV-FIX-01, сохранив
  candidate-level результаты, ошибки, офлайн и отдельный контроль evidence.
- **Обоснование** — зафиксированная post-fix parity, негативные случаи и
  сохранение Native при ошибке SimAlign подтверждают diagnostic контракт.
- **Альтернативы** — Python desktop reference для сравнения, JVM unit,
  Android AVD и физический D-test как разные уровни проверки.
- **Ограничения** — отмена отдельной серии performance относится к
  диагностической задаче. Для фазы V сохраняются требования ARM64
  latency/memory, независимого review, functional parity и лицензий.
  Native projection на более позднем checkpoint — [ADR-019](#adr-019).
- **Источники** — [Android functional verification и FV-FIX-01](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L39-L133),
  [сверенный scope приёмки](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L387-L404),
  [фаза V](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L148-L152).
- **Связанные Issues по G02** — [#69](https://github.com/fukamatacob/spainish-reader-huider/issues/69), [#78](https://github.com/fukamatacob/spainish-reader-huider/issues/78).
- **Замещающая ADR** — отсутствует.

<a id="adr-019"></a>
### ADR-019 — Native projection на лексические токены

- **Статус и область** — ACCEPTED для source review и Android diagnostic
  functional verification на `7c961b8962c9c88cf5dfee2065482148637c5093`
  (tree `359912226bc419ec4ca1e7603a1cec07b7aeef91`). Приёмку выполнил
  технический руководитель; координатор перенёс решение в Issue #69.
- **Контекст** — историческая диагностика нашла границы внутри английского
  слова у части Native answers.
- **Решение** — в диагностическом Native проецировать subword links на
  лексические токены с обеих сторон, дедуплицировать пары и брать диапазон по
  полным целевым токенам. Сохранять точные UTF-16 границы и исходный surface.
- **Обоснование** — независимый functional verdict подтверждает 15/15
  синтетических тестов, 813 успешных span records без нарушения лексических
  границ или несовпадения surface/substring. Зафиксированы две коррекции
  Native на 104-case и четыре на edge 114-case. SimAlign INT8, MT и
  U-LONGEST сохранили свои функциональные результаты в сравнении.
- **Альтернативы** — прежний прямой диапазон subword объясняет дефект;
  HTML и SimAlign находятся вне области изменения.
- **Ограничения** — отдельны независимая лингвистическая регрессия, штатная
  воспроизводимость сборки, deployment и выбор production. Functional
  verdict охватывает проверенный диагностический Android runtime.
- **Источники** — [#69, область source acceptance](https://github.com/fukamatacob/spainish-reader-huider/issues/69),
  [#69, verdict технического руководителя](https://github.com/fukamatacob/spainish-reader-huider/issues/69#issuecomment-7313168544),
  [исходная диагностика](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L307-L320),
  `7c961b8962c9c88cf5dfee2065482148637c5093:experiments/06-integration/ANDROID-FEASIBILITY-01/app/src/main/java/net/awkay/spanishreader/diagnostic/Pipeline.java:420–571`
  (локальный source checkpoint).
- **Связанные Issues по G02** — [#69](https://github.com/fukamatacob/spainish-reader-huider/issues/69), [#70](https://github.com/fukamatacob/spainish-reader-huider/issues/70).
- **Дополнительные связанные Issues** — [#86](https://github.com/fukamatacob/spainish-reader-huider/issues/86).
- **Замещающая ADR** — отсутствует.

<a id="adr-020"></a>
### ADR-020 — Выбор production Language Core

- **Статус и область** — PROPOSED / NEEDS VERIFICATION. Решение о
  production Language Core пока не принято.
- **Контекст** — исследования контекстного перевода и Android диагностический
  runtime подтверждают только отдельные свойства кандидатов.
- **Предмет решения** — будущая комбинация контекстного перевода, морфологии,
  словаря, MWE, альтернатив и политики abstention.
- **Обоснование предложения** — выбираемую комбинацию нужно оценить целиком
  и на сопоставимых условиях; результаты извлечения и MT имеют разные причины.
- **Альтернативы** — ADOPT, ADAPT, REJECT или NEEDS MORE EVIDENCE после
  независимого сравнения; возможные Native/SimAlign роли в
  [ADR-015](#adr-015). Ретроспективное объединение ответов не определяет
  автоматически работающую политику гибрида.
- **Ограничения** — требуются независимая оценка и сохранённое evidence
  [ADR-017](#adr-017), лицензии и отдельные mobile functional/performance
  gates. Существенный архитектурный выбор утверждает владелец.
- **Источники** — [Roadmap §§ 07.5–07.6 и фазы IV–V](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-LEXICAL-TRANSLATION.md#L128-L152),
  [closeout без выбора production](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L266-L322),
  [пределы предварительного сравнения](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/PROJECT_STATE.md#L281-L320).
- **Дополнительные связанные Issues** — [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76), [#77](https://github.com/fukamatacob/spainish-reader-huider/issues/77), [#78](https://github.com/fukamatacob/spainish-reader-huider/issues/78).
- **Замещающая ADR** — отсутствует.

<a id="adr-021"></a>
### ADR-021 — Прежняя WSD-постановка PoC 07

- **Статус и область** — SUPERSEDED, историческое исследовательское предложение.
- **Контекст** — первый план сосредоточен на sense ranking.
- **Историческое предложение** — сравнить keep/replace/hybrid для selector
  и готовые WSD методы, после чего выбрать направление. Roadmap v2 заменил
  постановку и сохранил требование к сопоставимому benchmark.
- **Обоснование замещения** — прежние результаты не демонстрировали
  независимую оценку и плохо отделяли выбор словарного значения от
  контекстного перевода.
- **Альтернативы** — Stanza, AMuSE, E5, ML Kit и UKB в историческом плане.
- **Ограничения** — shortlist и предварительные численные пороги относятся к
  историческому предложению; они не устанавливают текущих критериев.
- **Источники** — [явная отметка SUPERSEDED](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-WSD.md#L1-L9),
  [исторические кандидаты и gates](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/ROADMAP-POC07-WSD.md#L69-L146),
  [согласование Roadmap v2](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/docs/TECHNICAL_DECISIONS.md#L386-L393).
- **Связь через ADR-009** — [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76).
- **Замещающая ADR** — [ADR-009](#adr-009).

## Исторические предложения без подтверждённого принятия

| Предложение | Disposition и основание |
|---|---|
| Direct reuse donor tokenizer/segmenter или окончательный отказ от reuse; единый production tokenizer | PROPOSED / NEEDS VERIFICATION. [ADR-004](#adr-004), [ADR-005](#adr-005) |
| Точный выпускной Gradle/module layout, выбор версий SDK и зависимостей | PROPOSED / NEEDS VERIFICATION. [ADR-001](#adr-001), [SPEC §§ 12.1–12.2](https://github.com/fukamatacob/spainish-reader-huider/blob/06e04133bbe1da60cf700e12aa00248c3e2cc411/SPEC.md#L449-L505) |
| Kaikki/Doozan как выпускные снимки; OpenNLP/UDPipe/Apertium или другой production NLP; физическая раскладка пакета и БД | PROPOSED / NEEDS VERIFICATION. [ADR-006](#adr-006), [ADR-008](#adr-008) |
| Выпускные версии CommonMark/Readium/Klead и перенос проверок PoC на интеграцию | PROPOSED / NEEDS VERIFICATION. [ADR-007](#adr-007) |
| Конкретные production LLM-клиенты/модели, автоматический prefetch, точная политика hybrid и бюджет | PROPOSED / NEEDS VERIFICATION. [ADR-010](#adr-010) |
| Выбор конкретного голоса, офлайн-доступность, качество произношения и выпускная интеграция TTS | PROPOSED / NEEDS VERIFICATION. [ADR-011](#adr-011); сам Android TextToSpeech как целевой механизм — ACCEPTED по SPEC §12.4 |
| Production Language Core, гибридная политика и неподтверждённые English thresholds | PROPOSED / NEEDS VERIFICATION. [ADR-017](#adr-017), [ADR-020](#adr-020); историческая WSD-постановка связана с [ADR-009](#adr-009) через [ADR-021](#adr-021) |

G01-R1 оставил R01–R11 и E01–E07 без проверенного первоисточника внешнего
review. Они сохраняются как сведения об отсутствующем источнике.
[Issue #85](https://github.com/fukamatacob/spainish-reader-huider/issues/85).
G03 использует G01 D01–D21 и принятый G02 migration map для трассировки;
источники принятия указаны непосредственно в каждой записи.

<a id="adr-022"></a>
### ADR-022 — Заменяемый Language Core и независимая продуктовая разработка

- **Дата и происхождение** — 2 декабря 2026 г., Issue
  [#100](https://github.com/fukamatacob/spainish-reader-huider/issues/100)
  (LANGUAGE-CORE-CONTRACT-01, FINAL-TL). Установка в репозиторий —
  документальная синхронизация
  [#101](https://github.com/fukamatacob/spainish-reader-huider/issues/101).
- **Связь с действующими контрактами** — ADR-022 не заменяет и не отменяет
  предшествующие записи. Он опирается на [ADR-004](#adr-004) (перенос
  tokenizer/segmenter), [ADR-005](#adr-005) (идентичность документа и диапазонов),
  [ADR-006](#adr-006) (офлайн-словарь, морфология, языковой пакет),
  [ADR-007](#adr-007) (адаптеры импорта и Document Model),
  [ADR-008](#adr-008) (User DB и подтверждение показа),
  [ADR-009](#adr-009) (границы Language Core и заморозка selector) и
  [ADR-017](#adr-017) (независимая оценка и evidence), и оставляет открытым
  [ADR-020](#adr-020) (выбор production Language Core). Выбор tokenizer/segmenter
  остаётся открытым в [#40](https://github.com/fukamatacob/spainish-reader-huider/issues/40);
  production-выбор — в [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76)
  / [#77](https://github.com/fukamatacob/spainish-reader-huider/issues/77).
  Ни один из этих вопросов ADR-022 не решает.
- **Статус и область** — ACCEPTED, архитектурный контракт. Утверждена техническая
  спецификация; реализация архитектуры не авторизована. SPEC.md, продуктовые
  требования, схемы БД и методология оценки не изменены.
- **Контекст** — развитие Reader, библиотеки, пользовательского словаря, истории и
  обучения не должно блокироваться незавершённым выбором лингвистического
  алгоритма. При этом пользовательские данные должны сохранять смысл и
  идентичность при замене словарной базы, MT-модели или alignment.
- **Решение (D1–D5, утверждены техническим руководителем).**
  - **D1 Граница.** Сохраняется существующий module graph, composition root и
    suspend-port. Вводится один версионированный доменный request/result façade,
    адаптеры для существующих v1 путей и presentation/event mapping. Совместно
    собираемое Kotlin-приложение, совместимость source+behavior. Без публичного
    бинарного ABI, plugin framework, wire protocol, новых Gradle-модулей и
    обобщённых фабрик.
  - **D2 Координаты.** Канонические координаты — точные block-local UTF-16
    half-open интервалы отображаемого текста, стабильные doc/block/revision/text
    хеши. Legacy WordTarget остаётся sentence-relative на адаптере; существующие
    поля и сохранённые координаты не переинтерпретируются. ReaderTokenizer,
    Document Model, hit-test сохраняются; принудительной замены токенизатора нет.
  - **D3 Результат.** Контекстный перевод, словарные значения, альтернативы,
    морфология, MWE и происхождение разделены. Sense ID не фабрикуется,
    контекстный перевод не смешивается со словарным gloss, raw score не выдаётся
    за confidence, Resolved за Correct. Отсутствие опционального поля не равно
    полному отказу.
  - **D4 Идентичность и история.** Разделяются стабильный app-owned unit ID,
    occurrence identity, immutable lookup event snapshot и external resource refs.
    Legacy ID сохраняются как непрозрачные, без массового пере-ключевания. Новые
    ID генерирует приложение. Успешный фактически показанный лексический перевод
    сохраняется автоматически, один раз, без закрепления, даже если MT-only и без
    dictionary ref; допустим provisional occurrence-scoped unit. Схема и migration
    — отдельно в #38/#77.
  - **D5 Кеш и ресурсы.** Раздельные версии контракта, реализации, моделей, pack,
    policy и формата кеша. Фиксированная валидированная генерация на время жизни
    процесса, атомарная активация при перезапуске; hot swap не предпосылка Alpha.
    Native slots освобождаются только после фактического завершения операции.
- **Обоснование** — спецификация подтверждена независимым аудитом исходников на
  checkpoint `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb` и независимым JVM-тестом
  TL. Подтверждены: зависимость Reader от словаря, sentence-relative WordTarget,
  потеря идентичности при преобразовании результатов, невозможность представить
  MT-only результат через текущую схему, зависимость User ID от ресурса и конфликт
  нового gloss со старым ID.
- **Альтернативы** — создать всё ядро заново; заменить Reader tokenizer; ввести
  публичный binary ABI и plugin framework; отложить продуктовую разработку до
  выбора алгоритма. Отклонены: первые три как избыточные без доказанной
  необходимости, последняя как блокирующая развитие.
- **Сводка нормативных следствий (со ссылкой на D1–D5, без пересмотра).**
  - D2: различаются original tap (nullable), Reader token hint, explicit selection
    и detected unit; tap-only никогда не получает oracle/given selection.
  - D4: resource ref mapping надёжен 1:1 только при проверяемой непрерывности;
    ложное слияние по lemma/POS/gloss запрещено; split/merge/removed/ambiguous
    остаются unresolved.
  - D4: gloss относится к событию показа; новый контекстный перевод не переписывает
    прежний снимок.
  - D3: usable partial-результат видим и отличим от полного отказа; отсутствие
    опционального поля не равно отказу.
  - D5: при cancel/stale ответе UI, кеш и новое событие подавляются; уже
    допущенное immutable событие может завершиться.
  - D5: кеш отделён от истории; история в кеш не пишется.
  - D1: облачное уточнение запускается только по явному действию пользователя;
    штатный профиль работает офлайн.
- **Ограничения** — архитектура утверждена, но не реализована. Физическое
  устройство, миграции и десять acceptance scenarios A01–A10 не проверены.
  Production quality gate #75 не закрыт. Реализация требует отдельного назначения.
- **Источники** — [LANGUAGE_CORE_SPEC.md](LANGUAGE_CORE_SPEC.md),
  [LANGUAGE_CORE_ACCEPTANCE.md](LANGUAGE_CORE_ACCEPTANCE.md),
  [#100](https://github.com/fukamatacob/spainish-reader-huider/issues/100),
  [FINAL-TL](https://github.com/fukamatacob/spainish-reader-huider/issues/100).
- **Связанные Issues** — #100 (спецификация), #101 (синхронизация документации),
  #102 (E02), #38, #77, #40.
- **Замещающая ADR** — отсутствует.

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


## ALPHA-LIBRARY-ARCHIVE-01 — ручной архив

Решения владельца [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7438036053)
и [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7438036555)
разделяют ручной архив, окончательное удаление и повторный импорт одного содержимого.
Объём текущего [TASK](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7447397319)
ограничен архивом и защитой от дубликата архивного документа.

- Архив сохраняет исходник, идентичность, позицию и учебную историю. SQLite v3 добавляет
  nullable documents.archived_at отдельно от deleted_at. Архивные документы доступны
  для явного открытия и восстановления, исключены из активного поиска и автовозобновления.
- Уникальность содержимого распространяется на архив. При коллизии редактор сохраняет
  черновик для повтора после явного восстановления. Полный выбор продолжения или сброса
  прогресса без потери истории относится к #20.
- Окончательное удаление без корзины и повторное связывание с предоставленным
  пользователем совпадающим источником требуют отдельного задания. Сохраняются история,
  учебные состояния и снимки контекстов. Скрытая копия полного источника не предусматривается.

## ALPHA-IMPORT-DUPLICATE-01 — повторный импорт и позиция

По [TASK #20](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7453434257)
редактор получает результат проверки и вставки под одной транзакцией. Для активного
или архивного совпадения он показывает выбор без записи и очистки черновика.
Подтверждение проверяет документ по ID, хешу, модели, ревизии и состоянию архива.
Восстановление из архива и выбранный сброс выполняются одной транзакцией.

При сбросе существующая позиция переводится в начало первого блока с новым
порядковым номером сессии Reader. История, статусы, учебные события и последнее
открытие сохраняются. При отсутствии позиции строка не создаётся. Редактор
использует существующий путь очистки снимка после подтверждённой записи.
На checkpoint ALPHA-IMPORT-DUPLICATE-01 повторный импорт окончательно
удалённого источника оставался недоступен.

## ALPHA-IMPORT-RESTORE-DELETED-01 — восстановление из совпадающего текста

По [TASK #20](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7453848592)
действующий диалог предлагает восстановить единственный совместимый удалённый документ
текущей модели и ревизии. Активные и архивные совпадения сохраняют приоритет.
Подтверждение заново проверяет исходник, идентичность блоков, позицию чтения и
связи сохранённых контекстов, сбросов учебного цикла и встреч с исходным текстом.

Транзакция заполняет текст в существующих строках, снимает пометку удаления и
убирает проверенные координаты, сохранённые только на период удаления. Те же
координаты снова доступны из исходника. Сохраняются идентификаторы, метаданные
и учебные данные. Позиция меняется только при явном выборе сброса.
Неоднозначные совпадения, несовместимая ревизия и непроверяемые связи оставляют
документ удалённым и сохраняют черновик.

## MVP-RICH-READER-01 — единый нативный Reader

Статус реализации проверяется в [#19](https://github.com/fukamatacob/spainish-reader-huider/issues/19). Источники TXT, Markdown, EPUB 2/3 и FB2 используют одну Document Model и Compose Reader. Координаты перевода, истории и позиции остаются block-local UTF-16. Декор списков и разделителей рисуется отдельно. Привязка маркера к строке учитывает метрики форматированных участков.

Markdown использует CommonMark Java 0.33.0 (BSD-2-Clause), EPUB — Readium shared/streamer 3.4.0 (BSD-3-Clause) и jsoup 1.23.2 (MIT) через локальный адаптер PoC 05B. Адаптер читает XHTML напрямую, сохраняя канонический текст и семантические диапазоны. Сетевой клиент блокирует обращения. EPUB Navigator не подключён. FB2 разбирается платформенным SAX с запретом DTD и разрешения внешних сущностей. Источники лицензий и notices находятся в `experiments/05-integrations/05A/third-party-commonmark-LICENSE.txt` и `experiments/05-integrations/05B/third-party/`.

Аддитивная SQLite-миграция 6→7 сохраняет структуру и форматирование в версионированной записи документа. Для TXT действуют прежние хеши и идентификаторы. При сравнении форматированных документов учитываются структура и стили. Source locators дополняют канонические позиции. URL-импорт остаётся отдельной задачей.

Уточнение [P1-FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/19#issuecomment-7492394056).
EPUB отклоняется при неизвестной ссылке spine, недоступном файле или неполном порядке чтения. Присутствующие элементы spine с типом изображения, аудио или видео пропускаются. Содержимое EPUB читается локально. Пустые структурные блоки остаются частью документа и его идентичности. Навигация и прогресс используют читаемые блоки. Позиция на декоре разрешается к следующему читаемому блоку, при его отсутствии — к предыдущему.
