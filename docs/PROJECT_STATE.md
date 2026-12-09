# Текущее состояние Spanish Reader

## Вход в новую сессию

Актуальное назначение и статус — в [GitHub Issues](https://github.com/fukamatacob/spainish-reader-huider/issues).
Общие указания — в [AGENTS](../AGENTS.md). Ниже — проверенные checkpoints
и исторические результаты в границах соответствующей проверки.

### Единственная продуктовая сборка

[#56 / SINGLE-PRODUCT-BUILD-01](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7536445000)
— **ACCEPTED WITH LIMITATIONS**. Принятый продуктовый checkpoint
[`db848fd9bb558927f28e0aff1bb8372397d4b33a`](https://github.com/fukamatacob/spainish-reader-huider/commit/db848fd9bb558927f28e0aff1bb8372397d4b33a).
Дальнейшая разработка ведётся на единственном Anchored ARM64 debug APK с
Language Core v1. [Команда сборки и ресурсы](DEVELOPMENT_WORKFLOW.md#сборка-reader-huider).
Поддерживаемая конфигурация использует явно заданный чистый общий комплект
`build-resources-v1`. При использовании локального fallback проверяются
наличие и читаемость ресурсов.
По [отчёту исполнителя](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7536714317)
APK побайтно совпал с сохранённой владельческой сборкой (SHA-256
`5148535712239c38e93228aaf377fc7a966035d7bd47a69763b0f6af50138024`).
Прошли 412 JVM-тестов (1 пропущен), 10 Android-тестов Rich Reader и синтетическое
обновление с сохранением базы v7 и секрета Keystore. Офлайн подтверждены слово,
устойчивое выражение и fallback при ABSTAIN. Расширенный тест завершился
тайм-аутом ожидания третьей записи History (строка 188).
[TL принял исходники и отчёт](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7536819335)
без независимого прогона и инспекции APK.
Ordinary выведен из эксплуатации. [#137](https://github.com/fukamatacob/spainish-reader-huider/issues/137)
заменена этим заданием. #56 остаётся открытой, Project — Todo. Пользовательская
приёмка по #19, #23 и #135 и отдельные обязательства #38, #41, #57, #67, #75,
#76, #78 и #79 сохраняются.

### Checkpoints и ссылки для входа

| Область | Issue и checkpoint |
|---|---|
| MVP: Rich Reader | [#19](https://github.com/fukamatacob/spainish-reader-huider/issues/19) `MVP-RICH-READER-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS** по технической приёмке R01–R04. Ожидается пользовательская приёмка на физическом Samsung. Проверяемый checkpoint [`82d20271716c125ae9bb47d4349be7fbde792367`](https://github.com/fukamatacob/spainish-reader-huider/commit/82d20271716c125ae9bb47d4349be7fbde792367), tree `c3b1fba6d8a12ed88b89bf652cf5a10e692274d8`, ветка `codex/mvp-rich-reader-01`. [Результаты исполнителя](https://github.com/fukamatacob/spainish-reader-huider/issues/19#issuecomment-7492903953): 33/33 JVM и 12/12 Android на каждом варианте, целевая миграция заполненной v6 → v7 и откат, парные замеры TXT на ARM64. TL принял исходники и отчёт без независимого запуска. Замеры содержат медленные кадры, плавность на Samsung и пиковая память не подтверждены. Обе APK, исходные результаты и `source-binding.txt` сохранены локально в `ReaderHuider/artifacts/MVP-RICH-READER-01-P1`. #19 открыта с `workflow:review`, Project — In Progress. [#21](https://github.com/fukamatacob/spainish-reader-huider/issues/21), [#22](https://github.com/fukamatacob/spainish-reader-huider/issues/22) и общий migration gate [#38](https://github.com/fukamatacob/spainish-reader-huider/issues/38) остаются открытыми. Дальнейшая оптимизация ожидает обратной связи владельца. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/19#issuecomment-7493145699). |
| Beta: Reader learning marker | [#141](https://github.com/fukamatacob/spainish-reader-huider/issues/141) — **ACCEPTED WITH LIMITATIONS / CLOSED**. Принятый checkpoint [`832f1be36dbcc62aa534250693ca819060a0ad55`](https://github.com/fukamatacob/spainish-reader-huider/commit/832f1be36dbcc62aa534250693ca819060a0ad55), tree `ac52438e9d88a9f867de9a7411d1e3ab0156ddd1`, ветка `codex/beta-reader-marker-01`. Владелец принял визуальный вариант G после P1. Локально сохранены обе APK, привязка сборок, оригинальный референс G и сравнительные кадры Literata и Manrope. [Проверки](https://github.com/fukamatacob/spainish-reader-huider/issues/141#issuecomment-7488898604): 16 JVM-прогонов и 4 целевых Android-проверки кандидата. Единичный сценарий прокрутки на эмуляторе даёт ориентир по времени кадров. Узкий физический зазор между соседними мазками остаётся известным неблокирующим случаем. [Решение о приёмке](https://github.com/fukamatacob/spainish-reader-huider/issues/141#issuecomment-7489270454). |
| Beta: Pronunciation | [#35](https://github.com/fukamatacob/spainish-reader-huider/issues/35) — **ACCEPTED WITH LIMITATIONS / CLOSED**. Принятый продуктовый checkpoint [`2922ebdd4c241abcbd2b8a1d2f228ad6f96d43d4`](https://github.com/fukamatacob/spainish-reader-huider/commit/2922ebdd4c241abcbd2b8a1d2f228ad6f96d43d4), tree `4da01d4a4b1fb14882004382f566696ae488a1f0`, ветка `codex/beta-tts-01`. Владелец подтвердил работу TTS на Samsung S25 Plus. SHA установленной на телефоне APK неизвестен. Сохранены обе APK и [результаты](https://github.com/fukamatacob/spainish-reader-huider/issues/35#issuecomment-7485773739). Пройдено 12 JVM-прогонов и 3 Android UI-прогона. Google TTS на эмуляторе API 36 не обнаружил установленного испанского офлайн-голоса. Проверка слышимого синтеза на физическом устройстве в авиарежиме с выключенным Wi‑Fi перенесена в [#42](https://github.com/fukamatacob/spainish-reader-huider/issues/42). Ограничение идентификации движка при системном fallback сохраняется. Редизайн Settings и выбора голосов отложен до MVP [#143](https://github.com/fukamatacob/spainish-reader-huider/issues/143). [#52](https://github.com/fukamatacob/spainish-reader-huider/issues/52) остаётся открытой. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/35#issuecomment-7486369125). |
| Reader Translation UX | [#7](https://github.com/fukamatacob/spainish-reader-huider/issues/7) — **ACCEPTED WITH LIMITATIONS / CLOSED**. Принятый продуктовый checkpoint [`7fd2cb8f3da2ba5e9fb6fe98ec7fd7eef9ad80c1`](https://github.com/fukamatacob/spainish-reader-huider/commit/7fd2cb8f3da2ba5e9fb6fe98ec7fd7eef9ad80c1), tree `d7cf6b2922ae78f3e11cc0dc297c43c213789406`. Владелец принял Air Lexicon. Обе локальные APK сверены по SHA-256 с [доказательствами](https://github.com/fukamatacob/spainish-reader-huider/issues/8#issuecomment-7483904634), включая 6 JVM и 4 Android-проверки. SHA APK на телефоне владельца неизвестен. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/7#issuecomment-7484763378). |
| MVP: исследование грамматики | [#8](https://github.com/fukamatacob/spainish-reader-huider/issues/8) и [#142](https://github.com/fukamatacob/spainish-reader-huider/issues/142) — **OPEN / Todo**. Visual Grammar заморожена на принятой версии Air. В наборе разработки 55/60 ответов структурно валидны, 49/60 оценены исполнителем как корректные и полезные. Независимая оценка отложена до этапа MVP. GRAMMAR-CONTRACT-03 отозвана. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/8#issuecomment-7484764424). |
| MVP: Visual Grammar | [#8](https://github.com/fukamatacob/spainish-reader-huider/issues/8) `MVP-VISUAL-GRAMMAR-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS / CLOSED** для технического среза. Принятый checkpoint [`d75fedb3089dae8e02e14af07833b9fc2cfe634c`](https://github.com/fukamatacob/spainish-reader-huider/commit/d75fedb3089dae8e02e14af07833b9fc2cfe634c), tree `926a3f84479921161059c33116de37d36710e3ad`, parent `c6c471cefda2fc5d2eaeef371ad059d652a00d8a`, ветка `codex/mvp-visual-grammar-01`. Восстановление прежнего AI-ответа, неизменный Retry и визуальные связи R01–R03 приняты по исходникам и [оригинальным результатам](https://github.com/fukamatacob/spainish-reader-huider/issues/8#issuecomment-7476059374). По одному целевому Android-прогону на каждый вариант (API 36, масштаб 1.0 и 1.5), хеши сборок и установки совпали. XML пяти неизменившихся JVM-тестов от исходного прогона. Android-фикстура проверяет одновременность, схемы раньше/позже проверены TL по коду. Независимый прогон, инспекция APK и визуальная оценка TL не проводились. Физический Samsung, API 26 и независимая лингвистическая оценка не проверены, семантическая ошибка на повторе Ana известна. Новых DeepSeek-запросов не было. APK, снимки и ответы R5 сохранены локально. #8 **OPEN / Todo** для локального глоссария, офлайн-грамматики и оставшихся обязательств. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/8#issuecomment-7476170076). |
| Beta: Library Soft Editorial | [#140](https://github.com/fukamatacob/spainish-reader-huider/issues/140) `BETA-LIBRARY-UX-01` — **ACCEPTED WITH LIMITATIONS / CLOSED**, ветка `codex/beta-library-ux-01`. Принятый checkpoint [`b83f5b1541c7a45bc0a0c32a73a96040104a386f`](https://github.com/fukamatacob/spainish-reader-huider/commit/b83f5b1541c7a45bc0a0c32a73a96040104a386f), tree `b4d479e3aeb91c5f8c104207c7048a13b9a771d3`, parent `b2bb888202071cebe8f7e18bafcbe5eeecb2b376`. Владелец принял визуальную реализацию по снимкам 07.12.2026. По [оригинальным результатам](https://github.com/fukamatacob/spainish-reader-huider/issues/140#issuecomment-7468255206) TL подтвердил 34 JVM-теста в каждом варианте, 16 обычных и 2 экспериментальных Android-прогона на API 36 и совпадение хешей собранных и установленных APK. Обе APK и два снимка сохранены локально. TL не запускал тесты и не инспектировал байты APK независимо. Физический Samsung, API 26, живой DeepSeek и полное сравнение с приватным мастер-макетом со стороны TL не проверены. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/140#issuecomment-7468393408). |
| Governance, ежедневный workflow | [#87](https://github.com/fukamatacob/spainish-reader-huider/issues/87) и [#88](https://github.com/fukamatacob/spainish-reader-huider/issues/88) — ACCEPTED. Принятые checkpoints: G03-R1 [`02562c11`](https://github.com/fukamatacob/spainish-reader-huider/commit/02562c11f8ee8b66128a6b73b14064fcc994224d), G04-R1 [`4aa0450b`](https://github.com/fukamatacob/spainish-reader-huider/commit/4aa0450bf226abfc99d720be4913fc1891638fe1), G05 [`08213ec2`](https://github.com/fukamatacob/spainish-reader-huider/commit/08213ec2dd3a75552cf0de87d6afeec906dbe24c) (tree `e5edb00b9506acc0d709bb95871fedf3e8fc5746`). Назначение, база и оперативное состояние G06 — [#95](https://github.com/fukamatacob/spainish-reader-huider/issues/95). |
| Language Core: контракт и benchmark | **#100** — ACCEPTED 6/6, SPECIFICATION CONTENT APPROVED. Code `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb` / tree `ef9e28c6e01ce96797dcb67bfebf010862ac1b1f`; governance `81642bcab220655850088575bc4734e89b6eb55f` / tree `9896a4fbcece3581e2a7465eea821bd7c6687026`. Архив `LANGUAGE-CORE-CONTRACT-01-FINAL-TL.zip` 76 129 B, SHA-256 `bd0c3337bb91b64953e1520f1ad12a92c87ae2bab3331955aa97d8b49ddc95bc`; source hashes: spec `4546055…59fa`, scenarios `cb38109…b85f`. Установлено: [LANGUAGE_CORE_SPEC.md](LANGUAGE_CORE_SPEC.md), [LANGUAGE_CORE_ACCEPTANCE.md](LANGUAGE_CORE_ACCEPTANCE.md), [ADR-022](TECHNICAL_DECISIONS.md#adr-022). A01–A10 — FUTURE / NOT VERIFIED. **#99** — ACCEPTED, но benchmark методологически ограничен: PRELIMINARY DEV / AI ANNOTATED / AI ADJUDICATED / CLEAN ROOM NOT CERTIFIED / MODEL IDENTITY UNKNOWN. SEMDEV-120: 120 случаев, знаменатель 114 YES / 5 NO / 1 AMBIGUOUS, 22 расширенные единицы. Human gate отсутствует; predictions алгоритмов не оценивались; strict accuracy по benchmark не измерена. **#98** — ACCEPTED только как readiness: матрица соответствия, ADAPT/REUSE решения и порог подготовлены; семантического результата нет. Реализация архитектуры, E02 и Alpha не авторизованы; назначения — [#101](https://github.com/fukamatacob/spainish-reader-huider/issues/101) (документальная синхронизация) и [#102](https://github.com/fukamatacob/spainish-reader-huider/issues/102) (E02, waiting start gate). |
| Нормативный вход в архитектуру | Утверждённые [LANGUAGE_CORE_SPEC.md](LANGUAGE_CORE_SPEC.md), [LANGUAGE_CORE_ACCEPTANCE.md](LANGUAGE_CORE_ACCEPTANCE.md) и [ADR-022](TECHNICAL_DECISIONS.md#adr-022). Спецификация нормативна для последующих TASK; реализация не авторизована, сценарии A01–A10 не проверены. |
| Native projection и независимая регрессия | [#69](https://github.com/fukamatacob/spainish-reader-huider/issues/69) — функциональное доказательство на `7c961b8962c9c88cf5dfee2065482148637c5093`. Назначение регрессии, её checkpoints и критерии — [#70](https://github.com/fukamatacob/spainish-reader-huider/issues/70), ACCEPTED как предварительное scoped evidence. Параллельность #71 и #88 завершена с приёмкой G05; разрешение для G06 и #71 зафиксировано в [#95](https://github.com/fukamatacob/spainish-reader-huider/issues/95). |
| Связанные обязательства | [#85](https://github.com/fukamatacob/spainish-reader-huider/issues/85) — первоисточник внешнего review. [#86](https://github.com/fukamatacob/spainish-reader-huider/issues/86) — штатная воспроизводимая сборка диагностического APK. |
| PoC 07, независимая оценка и production choice | [#75](https://github.com/fukamatacob/spainish-reader-huider/issues/75) и [#76](https://github.com/fukamatacob/spainish-reader-huider/issues/76). Контракты [ADR-017](TECHNICAL_DECISIONS.md#adr-017) и [ADR-020](TECHNICAL_DECISIONS.md#adr-020). |
| Проверки UX 0.3.1 | [#58](https://github.com/fukamatacob/spainish-reader-huider/issues/58) — проверка бинарника. [#59](https://github.com/fukamatacob/spainish-reader-huider/issues/59) — физический D-test. |
| Публичная история и распространение | [#45](https://github.com/fukamatacob/spainish-reader-huider/issues/45) — решение о публичном main. [#79](https://github.com/fukamatacob/spainish-reader-huider/issues/79) — лицензии и provenance. |
| Публикация историй PoC 02/03 | [#46](https://github.com/fukamatacob/spainish-reader-huider/issues/46). Отдельная линия R1, вне критического пути development smoke. |
| Alpha: различные сохранённые контексты Vocabulary | [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27) `AUD-VOCABULARY`, срез R02 — **ACCEPTED WITH LIMITATIONS**, принято на checkpoint [`8b92b9c`](https://github.com/fukamatacob/spainish-reader-huider/commit/8b92b9c4cb56a41959bf31c37d8932f7399e4edb), tree `c75ff819167e0979a64fa35beedd6dba83f2f60c`**; evidence `ee61411a59f47d01a2097a2eefd7bfc24c16ccff` / tree `abe9d73dacdb0a0c58e8ca5be4efad7a7b5feafe`; ветка `fix/alpha-vocabulary-context-identity-01`. Карточка слова считает различные сохранённые контексты, а не lookup-события: ключ — типизированный `SentenceIdentity(documentId, blockId, blockTextHash, sentenceStartUtf16, sentenceEndUtf16)`, границы выводятся существующим `SentenceSegmenter` на валидированном блоке, hash события сверяется с сохранённым hash блока до сегментации. Дедупликация до лимита 200, представитель группы — самое новое событие, при равенстве младший `eventId`. Метаданные и текст блока кешируются вместе по полной паре `(documentId, blockId)` с явным sentinel для отсутствующего блока (`containsKey`, не nullable `getOrPut`), границы — один раз на span; число блочных чтений на фикстуре 415 событий равно 205, а не 415. Непроверяемые события считаются отдельно как `unverifiedLookupEventCount` и не сливаются в distinct total по тексту. Число различных контекстов показывается в карточке независимо от лимита усечения. Тесты: 21 JVM + 38 Android, без пропусков; негативные прогоны со старым ключом кеша падают в обоих направлениях обхода (`expected:<21> but was:<63>` и `expected:<63> but was:<21>`). Ограничения: идентичность позиционная по текущему сегментатору, а не лингвистическая оценка; производительность на очень большой истории не ограничена лимитом показа и отдельно не измерялась; политика удаления источников не определена; INT1 остаётся непринятым prerequisite. UI-мутация с удалением счётчика подтверждена только положительным Compose-тестом, отдельного сырого лога в коммите нет. #27 остаётся OPEN до приёмки R01. |
| Beta — Prepare text | [#135](https://github.com/fukamatacob/spainish-reader-huider/issues/135) `BETA-PREPARE-TEXT-UX-01 / VISUAL-FIX-01` — **ACCEPTED WITH LIMITATIONS / CLOSED**, текущий принятый продуктовый checkpoint `768ac56e241b8d5175661ddbca50fdfdda905ca8`, tree `d195323e17c28b900c3cdb8c47cff93fae72ca29`, parent `49a65de59b721dc9b4a1c892ab33ab57ef5e0769`, ветка `codex/beta-prepare-text-ux-01`. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/135#issuecomment-7467734962). Общая дорожка CEFR, выровненные индикаторы и метки, локальная типографика, согласованные отступы. Снимки обоих состояний сопоставлены с референсами при одинаковой ширине; раскрытая карточка выше референса из-за зон касания 48 dp. Три целевых проверки ARM64/API 36 прошли, включая IME при шрифте 1,5. Два снимка и проверенные APK сохранены локально. Владелец принял визуальную реализацию, включая высоту раскрытой карточки около 414 dp при ориентире 325–375 dp. Дальнейшее уплотнение отложено до комплексной дизайн-ревизии MVP и зафиксировано в backlog #135. TL сверил исходники, снимки и журналы. Физический Samsung, API 26, альбомная ориентация и реальный провайдер не проверялись. #135 остаётся OPEN / Todo. [Доказательства](https://github.com/fukamatacob/spainish-reader-huider/issues/135#issuecomment-7467514741). |
| Beta — импорт веб-статей | [#23](https://github.com/fukamatacob/spainish-reader-huider/issues/23) `BETA-URL-IMPORT-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS / CLOSED**, предыдущий принятый продуктовый checkpoint `18b6dafb044f6e62def094d6dd51c78ae93d10c1`, tree `8563fb90bbd88bcfcb2928b14af71de8c544d056`, parent `21121d5f226875038fee4d2273754e05f9fdfcec`, ветка `codex/beta-url-import-01`. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/23#issuecomment-7465512203). Вставка URL и Share с явной загрузкой публичного HTTPS. PoC 05C `eb2539aa04f2072732f2e46459d50e792a5646eb`, Klead 1.0.2. Статья проходит обычный редактор и AI-адаптацию; User DB v6. P1 защищает соответствие черновика и превью, сохраняет неоднозначный Share как исходный текст, блокирует дополнительные специальные DNS-адреса и HTTP 206/226. Три целевых JVM-проверки и по два Android-сценария на обеих APK ARM64/API 36. TL проверил исходники и оригинальные журналы. Обе точные APK сохранены локально. Реальные сайты и TLS на устройстве, API 26, физический UX, реальные ответы DeepSeek и длительное потребление памяти не проверены. Сетевая проверка ограничена заявленной политикой. #23 остаётся OPEN / Todo. Продукт заморожен до практической проверки владельцем. [Доказательства P1](https://github.com/fukamatacob/spainish-reader-huider/issues/23#issuecomment-7465422739). |
| Beta — предыдущий принятый срез AI Text Studio | [#24](https://github.com/fukamatacob/spainish-reader-huider/issues/24) `BETA-AI-TEXT-STUDIO-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS / CLOSED**, принятый продуктовый checkpoint `455bbc72b13a3337d6706793a6615b21100fb6f2`, tree `e91e0803efe25782fa87ba54ebba856c2468f8b2`, parent `29ebf041166a6ff41827cb4fc3d723e2982cfb50`, ветка `codex/beta-ai-text-studio-01`. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/24#issuecomment-7464813653). Общая форма для генерации, адаптации исходника и практики закреплённых слов. DeepSeek вызывается по явному действию. Сохранение через существующий редактор и обработку дубликатов, оригинал остаётся в атомарном черновике. До P1: JVM 3/3 и Android 6/6 в каждом варианте ARM64/API 36 с mock-транспортом и отдельным процессом на сценарий. [Доказательства сборок](https://github.com/fukamatacob/spainish-reader-huider/issues/24#issuecomment-7464549408). P1: допуск picker/Studio и поколение превью, 7 целевых Android PASS (4 обычных, 3 экспериментальных). Тест-only checkpoint замера памяти `d6ae9073b788ab2eb927b4e2714ec2e93ba2dd71`. Три цикла Studio и офлайн Reader в одном процессе завершились без OOM. По 11 выборкам пик Java heap 153 из 192 МиБ, пик PSS 1008 МиБ. Причина предыдущего группового OOM не установлена. Обе проверенные APK сохранены локально. TL проверил исходники и оригинальные журналы. [Регрессии P1](https://github.com/fukamatacob/spainish-reader-huider/issues/24#issuecomment-7464788391) · [Замеры памяти](https://github.com/fukamatacob/spainish-reader-huider/issues/24#issuecomment-7464788687). API 26, телефон, качество реального провайдера, соблюдение CEFR, сохранение фактов и покрытие значений не проверены. #24 остаётся OPEN / Todo. [#25](https://github.com/fukamatacob/spainish-reader-huider/issues/25) и [#135](https://github.com/fukamatacob/spainish-reader-huider/issues/135) остаются открытыми. |
| Alpha — предыдущий принятый интеграционный checkpoint | [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56) `ALPHA-INTEGRATED-ACCEPTANCE-01` — **ACCEPTED WITH LIMITATIONS**, задача закрыта. Текущий принятый экспериментальный продуктовый checkpoint [`b92894d0b1d5d1d9da74653f8b2cfb25981052ba`](https://github.com/fukamatacob/spainish-reader-huider/commit/b92894d0b1d5d1d9da74653f8b2cfb25981052ba), tree `7beed5e18b7cca709c4c1ca77576b6c2b50771a9`, parent `bcf3a73472ae01a854dcc42ea697b8860e4ca7e6`, ветка `codex/alpha-integrated-acceptance-01`. Холодный Share обрабатывается до автопродолжения Reader. На точных APK ARM64/API 36 прошли по 3 целевые проверки каждого варианта, 1 реальный офлайн-smoke word/MWE/abstain и восстановление обычной сборки после force-stop. [Журналы APK и тестов](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7463303071). На отдельном AVD проверены обычная v4 → v6, экспериментальная v5 → v6 и возврат из снимка. Сохранились строки, черновики, настройки и доступ к синтетическому ключу. Непустые снимки v5 покрыты ранее принятым миграционным тестом. [Журналы обновления и восстановления](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7463364176). Обе проверенные APK сохранены локально. TL проверил исходники и журналы. API 26, экспериментальная v4 → v6 и физическая проверка не выполнялись. Обновление телефона не разрешено, восстановление данных владельца требует отдельной проверки. Alpha/INT1 и production остаются открытыми. #56 остаётся OPEN / Todo. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7463489111). |
| Alpha — контекстные единицы в Vocabulary | [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56) `ALPHA-LC-LEARNING-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS**, R01–R02 закрыты. Предыдущий принятый объединённый экспериментальный продуктовый checkpoint [`eb0c71cf152b0a3c7357db4a28f250b5745f5992`](https://github.com/fukamatacob/spainish-reader-huider/commit/eb0c71cf152b0a3c7357db4a28f250b5745f5992), tree `e421faee340819ebf44b5e4cfb37fbf404c49199`, parent `b9f811f4171ea568295e0278ceafb55c0b5b3816`, ветка `codex/alpha-lc-learning-01`. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462904118). User DB v6 связывает статусы Vocabulary, Pin/Known и подсветку с точным контекстным вхождением. Пассивный переход использует сохранённый снимок, а счётчик использует ту же группировку контекстов, что карточка. [Доказательства P1](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462856353) — 3 core Android и 1 экспериментальная проверка Reader на ARM64/API 36, без ошибок и пропусков. Подтверждены точные подсветки и их восстановление, миграция v4→v6 и её откат, отсутствие записи без показа, счётчик обоих типов единиц. Обе сборки из чистого SHA, три совпадения хешей собранных и установленных APK. [14 JVM и 13 Android](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462553173), включая v5→v6, Compose и [офлайн smoke word/MWE](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7462511404), относятся к родительскому SHA. TL проверил исходники и журналы без независимого запуска и инспекции APK. API 26, физическое устройство, качество для production и лицензии не проверены. Межконтекстная семантическая идентичность, квалифицированные provisional encounters/decay и полная приёмка INT1 остаются за пределами среза. Downgrade v6 не поддерживается, установка поверх данных владельца требует отдельного решения и безопасной процедуры сохранения и восстановления. [Контракт миграции](../experiments/06-integration/INT0/USER-DB-CONTRACT.md#alpha-user-db-v6). #56 остаётся OPEN / Todo до назначения TL. |
| Alpha — единая History для Language Core | [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56) `ALPHA-LC-HISTORY-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS**, R01–R03 закрыты. Предыдущий принятый объединённый экспериментальный продуктовый checkpoint [`2c87782381779b5d485a2d0b4206643ea1e937a4`](https://github.com/fukamatacob/spainish-reader-huider/commit/2c87782381779b5d485a2d0b4206643ea1e937a4), tree `ce56c1c657f3867e0c5a85357b86cf775af28aa0`, parent `8a7575d9b220cb3056c9d9749c2922cf7e87666a`, ветка `codex/alpha-lc-history-01`. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7461964136). User DB v5 хранит один корень на фокус и неизменяемые снимки. Первый сохранённый снимок определяет заголовок History, а каждый перевод сохраняет собственные исходные диапазоны. Сбой записи оставляет видимую ошибку и не блокирует следующие допущенные записи. Повтор словарной проекции сверяется с исходным снимком без сброса эпохи. [Доказательства P1](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7461899836) — 2 core и 4 Android Reader/History на ARM64/API 36, без ошибок и пропусков. Обе сборки из чистого SHA, три совпадения хешей собранных и установленных APK. [62 JVM и 17 Android](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7461169213), [ARM64 smoke и привязка сборок](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7461169637), миграции v2/v4 и откат относятся к родительскому SHA. P1 вызывает callbacks напрямую и проверяет History UI. Геометрию подтверждают прежние ограниченные проверки. TL проверил исходники и журналы без независимого запуска и инспекции APK. API 26, физическое устройство, качество для production, развёртывание и лицензирование остаются непроверенными. Downgrade v5 не поддерживается, установка поверх данных владельца и откат требуют отдельного решения и безопасного сохранения данных. Контекстные единицы остаются только в History. Полный D4, mapping идентичности, provisional Pin/Known/Vocabulary/encounters и INT1 остаются открытыми. [Контракт миграции](../experiments/06-integration/INT0/USER-DB-CONTRACT.md#alpha-user-db-v5). #56 остаётся OPEN / Todo до назначения TL. |
| Alpha — настройки DeepSeek | [#34](https://github.com/fukamatacob/spainish-reader-huider/issues/34) `ALPHA-CREDENTIALS-01 / P1-FIX-01` — **ACCEPTED WITH LIMITATIONS**, P1 закрыт. Предыдущий принятый объединённый продуктовый checkpoint [`1e561022f411a0d0dfeb0c76641c8ad89bcb71d6`](https://github.com/fukamatacob/spainish-reader-huider/commit/1e561022f411a0d0dfeb0c76641c8ad89bcb71d6), tree `eca5599a3d747b36bc1bbd61bf466eb8a94a07c2`, parent `23066af13af702690bb25c5d92be4a4add4a1e1a`, ветка `codex/alpha-credentials-01`. [Решение TL](https://github.com/fukamatacob/spainish-reader-huider/issues/34#issuecomment-7456843697). Ошибка текущей проверки после отказа записи видна в Settings. Действующее поколение учётных данных требуется для успеха, fail-closed сохранён. [Результаты P1](https://github.com/fukamatacob/spainish-reader-huider/issues/34#issuecomment-7456313997) — по одному успешному Android-тесту в обеих сборках, четыре совпадения SHA-256 собранных и установленных APK. [14 JVM и 8 Android](https://github.com/fukamatacob/spainish-reader-huider/issues/34#issuecomment-7456062305) относятся к родительскому SHA. TL проверил исходники и журналы без независимого прогона и инспекции APK. Исходный журнал воспроизведения отказа не опубликован. Маркер позднего ответа фиксируется до выхода из отменённой корутины. Live-проверки кнопки, платных вызовов и проверки на физическом устройстве не было. Приёмка ограничена указанным срезом. #34 остаётся OPEN / Todo до сверки оставшихся обязательств 05E и Alpha→MVP. |
| Alpha: облачные AI-функции по запросу | [#31](https://github.com/fukamatacob/spainish-reader-huider/issues/31) `ALPHA-LLM-ONDEMAND-01` — **ACCEPTED WITH LIMITATIONS** ([TL](https://github.com/fukamatacob/spainish-reader-huider/issues/31#issuecomment-7455836457)). **Предыдущий принятый объединённый экспериментальный продуктовый checkpoint [`7fc2065`](https://github.com/fukamatacob/spainish-reader-huider/commit/7fc2065a40a925ef366ced9e8b2b16563fdad63e)** / tree `5d3944457a196c5ed897d9a25b6f488b48734161`, ветка `codex/alpha-llm-ondemand-01`, parent `4d2c49c`. Существующий LlmService cache/in-flight, credential generation и локальное чтение сохранены; допуск сети перед фактическим transport, offline cache, дедупликация явного действия, stale guards, нейтральная загрузка. [Mock evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/31#issuecomment-7455801013): 37 JVM + 8 Android PASS, clean SHA, четыре совпадающих build/install SHA. [Live patch](https://github.com/fukamatacob/spainish-reader-huider/issues/31#issuecomment-7455801386), [Live logs](https://github.com/fukamatacob/spainish-reader-huider/issues/31#issuecomment-7455801710): отдельная ordinary диагностическая сборка, тот же transport/parser/cache с сетевым счётчиком и cap 12; 8/100 вызовов, 5 успешных, 1 timeout, 2 отмены, 384 input + 127 output tokens успешных ответов, 593–1497 мс, стоимость неизвестна. Первоначальный offline запуск и r2 timeout не скрыты, r3 PASS. TL исходники и журналы проверил, тесты не запускал и APK bytes не инспектировал; live experimental/физическое устройство/независимое качество не проверены. Кеш in-process TTL, clarify form+sentence без occurrence offset. #31 OPEN до полного INT1/применимых prerequisites; #34 отдельно. Принятый product APK experimental SHA `b5e1e79c38cfc5c6b44a9598c0ad5ce1737d7232c1112ecd29b1535c168e16aa`. Предварительный owner smoke предыдущей объединённой сборки зафиксирован в #56 ([сообщение](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7454945963)); не полный device gate. |
| Alpha + Language Core: объединённая экспериментальная сборка | [#56](https://github.com/fukamatacob/spainish-reader-huider/issues/56) `ALPHA-LC-INTEGRATION-01` — **ACCEPTED WITH LIMITATIONS** ([TL](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7454701845)). **Принятый объединённый экспериментальный checkpoint [`bf1138f`](https://github.com/fukamatacob/spainish-reader-huider/commit/bf1138f6fe1c400d494f8bc35a9f829d1bf88380)** / tree `437207e98b03bc7c1c879e6ec8509bcecf6a65fb`; ветка `codex/alpha-lc-integration-01`, база `8c9bc10`, LC `b577c6f`. Принятые алгоритмы и экспериментальные production sources идентичны; Alpha core и схема v4 сохранены. Обычная APK 26 720 297 Б без экспериментальных классов и тяжёлых ресурсов; opt-in `.anchored` ARM64 APK 478 901 708 Б, release отключён. [Тесты](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7454522375) 94 JVM + 29 Android PASS без пропусков, clean SHA, пять совпадающих build/install SHA по журналу. [Изоляция и ресурсы](https://github.com/fukamatacob/spainish-reader-huider/issues/56#issuecomment-7454682336): 4 JNI и 3 English pack SHA сверены TL с историческими манифестами; offline smoke API36: 1986 мс первый tap (1774 мс init), 290 мс MWE, 286 мс ABSTAIN. Экспериментальная APK SHA `a22e96cb8f0e54614ab3389b44f8a25cff76a1d05cefd65552802ba7a82caad0`. Ограничения: TL не запускал тесты и не инспектировал байты APK, выводы об APK по исходникам и журналам; три замера не бенчмарк, телефон/длительная стабильность/качество не проверены. Контекстный результат read-only, persisted learning identity остаётся словарным. #56 OPEN для полного INT1; #57 и production/licence/device gates, #18/#19 остаются открыты. Обычный принятый продуктовый checkpoint Alpha `2b497a6` сохраняется. Следующий шаг — локальная проверка владельцем после разрешения, без публикации, merge в main или production adoption. |
| Alpha: восстановление удалённого источника | [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20) `ALPHA-IMPORT-RESTORE-DELETED-01` — **ACCEPTED WITH LIMITATIONS** ([TL](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7454084450)). **Текущий принятый продуктовый checkpoint Alpha [`2b497a6`](https://github.com/fukamatacob/spainish-reader-huider/commit/2b497a612ff9894e8d6cff299fe3688aa6641824)** / tree `d0ef2529484ffc82db421a3b4aaf1861c7c02271`; ветка `development/alpha-import-restore-deleted-01`. Явное восстановление единственного удалённого документа текущей ревизии из совпадающего текста, проверка блоков/позиции/истории, транзакционная запись в прежние строки, прежние ID и учебные данные, выбор позиции, rollback, повторное удаление/восстановление; отказ при несовместимых данных сохраняет черновик. Схема v4 без изменений. [Evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7454022146): 35 JVM + 19 Android PASS, ноль ошибок/пропусков, clean SHA, совпадающие build/install SHA всех трёх APK по журналу. TL тесты не запускал, API26/телефон не проверены, навигационная идентичность восстановленного контекста проверена в repository, не отдельным сквозным UI-тестом. #20 завершён в Alpha plain-text scope; #18/#19 остаточные проверки и будущие форматы отдельно. Следующая линия — экспериментальная интеграция принятого #136 с текущей Alpha, без production adoption, merge в main или публикации. |
| Alpha: повторный импорт | [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20) `ALPHA-IMPORT-DUPLICATE-01` — **ACCEPTED WITH LIMITATIONS** ([TL](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7453831754)). **Исторический checkpoint Alpha/Duplicate [`e995b61`](https://github.com/fukamatacob/spainish-reader-huider/commit/e995b61d662c70877c562ab01f62754a97981ea3)** / tree `3b5973cd56e7786dbc22e14f64982fac78dcb7f7`; ветка `development/alpha-import-duplicate-01`. Явный выбор сохранения/сброса позиции активного документа, явное восстановление архива, один ID, атомарность, защита от устаревшей сессии Reader, отмена и ошибка сохраняют черновик/preview/snapshot; история и учебные данные сохраняются. Схема v4 без изменений, SPEC и журнал решений синхронизированы. [Evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/20#issuecomment-7453744181): 35 JVM + 20 Android PASS, ноль ошибок/пропусков, clean SHA, совпадающие build/install SHA всех трёх APK по журналу. TL тесты не запускал, API26/телефон не проверены, конкурентные сценарии ограничены проверенным scope. #20 OPEN для восстановления окончательно удалённого источника из точного повторного импорта; текущий отказ сохраняется до следующего среза. Merge/release не авторизованы. |
| Alpha: окончательное удаление | [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17) `ALPHA-LIBRARY-DELETE-01` — **ACCEPTED WITH LIMITATIONS** ([TL](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7453409331)). **Исторический checkpoint Alpha/Delete [`92a7306`](https://github.com/fukamatacob/spainish-reader-huider/commit/92a73065fcaaef1f422a2a1a1a78250dd345d6ea)** / tree `2a86bddd19a91f6c24e713bd3ead40a3b35621ec`; ветка `development/alpha-library-delete-01`. SQLite v4, аддитивная таблица deleted_context_positions; транзакция сохраняет проверенные координаты и очищает исходник/текст блоков, оставляет метаданные, историю, прогресс и учебные состояния; отмена и rollback, запрет записей от удалённого источника, неактивные выдержки Vocabulary, отказ повторного импорта с сохранением черновика. [Evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7453352029): 34 JVM + 12 Android PASS, ноль ошибок/пропусков, clean SHA, совпадающие build/install SHA всех трёх APK по логу. Ограничения: TL тесты не запускал, API26/телефон не проверены, гонки проверены не исчерпывающим планированием; логическое удаление, не forensic wipe или удаление backup; обновлённый отдельный v2 migration test не запускался, v3 populated/v1 sequential/rollback проверены. #17 закрыт в рамках Library; #20 остаётся для явного восстановления и выбора продолжения/сброса. Merge/release не авторизованы. |
| Alpha: ручной архив | [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17) `ALPHA-LIBRARY-ARCHIVE-01` — **ACCEPTED WITH LIMITATIONS** ([TL](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7453165703)). **Исторический checkpoint Alpha/Archive [`2ff4504`](https://github.com/fukamatacob/spainish-reader-huider/commit/2ff4504de36cbb60323938f0878faadec37f3aea)** / tree `aab48346909a55406bbd0aa3bcd6d0e89545f917`; ветка `development/alpha-library-archive-01`. SQLite v3: nullable archived_at, аддитивная миграция, исходные данные и история сохранены; отдельный архив с явным открытием/восстановлением, исключение из поиска и resume, отказ импорта архивного дубликата с сохранением черновика. SPEC и журнал решений синхронизированы. [Evidence](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7452923801): 29 JVM + 8 Android PASS, ноль ошибок/пропусков; app APK SHA c98e69c09bd8a92fad33c3ffc027979e80db5736d04d73022b040e4f5ffa1119, установленный app совпадает по логу. Ограничения: исходный прогон перед коммитом, повторная сборка UP-TO-DATE и сравнение исходников сообщены исполнителем; хеши установленных test APK не считывались, TL тесты не запускал, API26/телефон не проверены, контекст Vocabulary проверен на уровне repository. Первый Codex slice без продуктовых fix-циклов. #17 OPEN для окончательного удаления; #20 OPEN для выбора дубликата/сброса. Merge/release не авторизованы. |
| Alpha: Android Share | [#134](https://github.com/fukamatacob/spainish-reader-huider/issues/134) `ALPHA-IMPORT-SHARE-TEXT-01` — **ACCEPTED WITH LIMITATIONS**, реализация завершена по [решению TL](https://github.com/fukamatacob/spainish-reader-huider/issues/134#issuecomment-7447272204). **Исторический checkpoint Alpha/Share [`0887d25`](https://github.com/fukamatacob/spainish-reader-huider/commit/0887d25a25ef6cacf09eecfd6e8fc3cb5aafa202)** / tree `94738f7b88f085536166e1f99588c50f672f829a`; evidence `2f08735dfc00af51f6c3360f321691a137ee1e76` / tree `8d0c8671f0893946b3277df6afaa72bf777179d2`; ветка `development/alpha-import-share-text-01`. Холодный и тёплый ACTION_SEND text/plain в существующий редактор, сохранение исходника и черновика, явная замена, безопасный вход из Reader и отказ конкурирующих операций; один VM-слот SAF с зарегистрированным callback после пересоздания Activity. Финальные 32 Android-теста PASS, без пропусков/ошибок, установленный APK соответствует сборке; предыдущие 21 JVM и scoped evidence сохраняются как исторические прогоны, не новые результаты. Ограничения: эмулятор с инжектированным registry, не полноценный process death или физическое устройство; отсутствие LLM-вызовов по исходникам, не сетевой счётчик; ненулевой callback без слота принимается через обычные гейты, однократность штатной доставки зависит от Android registry; pending Share недолговечен при смерти процесса. Общий manifest/singleTask и seam IntegrationApplication проверяются при интеграции #136. Следующий срез #17 — ручной архив, Codex pilot; политика окончательного удаления/сохранения истории/дубликатов утверждена в #17/#20, реализация этих частей отдельно. Продуктовый код, merge, публикация и установка не авторизованы этим документальным закрытием. |
| Alpha: Vocabulary — переход к контексту в Reader | [#27](https://github.com/fukamatacob/spainish-reader-huider/issues/27) `AUD-VOCABULARY`, срез R01 — **ACCEPTED WITH LIMITATIONS**; реализация Vocabulary в рамках #27 завершена. **Исторический checkpoint Alpha/Vocabulary [`4580d3b`](https://github.com/fukamatacob/spainish-reader-huider/commit/4580d3ba82ea77bf38bfbd3804adb17672adb37f), tree `4617625d7ddf8484c0831f34b05d93c5923adad8`**; evidence `83caee88498d5b7ecf148030d156fc76f6790f67` / tree `414d1e1eb8b078ba69b220c2e276b71c303f2d65`; ветка `development/alpha-vocabulary-context-nav-01`. Клик по проверенной строке контекста открывает точное сохранённое вхождение в Reader: типизированный `VocabularyContextRequest(unitId, eventId, SentenceIdentity)`, точное разрешение committed RESOLVED события по unit/document/active source, сверка hash блока, UTF-16 границ и codepoint boundaries, surface и выведенной идентичности предложения с запросом, и повторная проверка против загруженной модели Reader до публикации. Anchor — начало токена представителя. Возврат стрелкой и системным Back идёт в исходную карточку, затем в список с сохранёнными filter/search/sort/index/offset; Settings из context Reader закрывает сессию с дренажом и возвращает в карточку. Пассивный осмотр не считается чтением: не создаётся строка прогресса, не обновляется recency, не квалифицируются встречи; первый реальный пользовательский скролл включает обычное сохранение прогресса. Выход из Reader защищён барьером: `awaitAcceptedWrites` ведёт набор `Job` (lookup/promotion/status/anchor/recency) и ждёт его опустошения; `freezeForExit` терминально запрещает новые записи уходящей сессии. Отложенные `openDocument` и context admission привязаны к navigation token и origin screen и инвалидируются Settings/History/вкладками/import/picker/Back. Действия статуса в Vocabulary блокируются UI и VM-guard до авторитетного перечитывания карточки после дренажа. Тесты: 21 JVM + 102 Android, без failures и skip; покрыты дублирующее предложение с одинаковыми смещениями в двух блоках, точная геометрия строки внутри длинного абзаца, пассивный визит без прогресса, дренаж при немедленном reopen, отложенный статус со stale→authoritative обновлением, отмена отложенного открытия через Settings. Ограничения: проверка на эмуляторе, не на устройстве владельца; отсутствует отдельный сквозной тест перехода к карточке другого слова во время дренажа (код поддерживает); готовность статусов опирается на текущий порядок асинхронной публикации; ранее существовавшая конкуренция Settings и финального перехода в Library у обычного Reader не устранена; принятая запись `commitEncounter` не входит в набор `acceptedWrites`; ранняя прерванная попытка прогона и PixelCopy-флейк зафиксированы как наблюдение без сырого лога; INT1 остаётся `DEVICE TESTED — PARTIAL` и блокирует закрытие #27. Merge, публикация и установка не авторизованы. |
| Alpha: крах импорта TXT при длинном черновике | [#133](https://github.com/fukamatacob/spainish-reader-huider/issues/133) `ALPHA-TXT-IMPORT-CRASH-01` — **ACCEPTED WITH LIMITATIONS**, P1. **Исторический checkpoint Alpha/TXT [`c00fb57`](https://github.com/fukamatacob/spainish-reader-huider/commit/c00fb5713ee770340675f5fdaa56c0fd6421554b), tree `7eb012823576d4957f4be4f1ab8538d82a76a07f`**; evidence `51410c207a1742edfcef76a3f323559fd59fb7b4` / tree `97335d8fe408bfe3cdf430df4e31d054eacde80c`; ветка `fix/alpha-txt-import-crash-01`. Причина установлена: редактор импорта укладывал весь черновик в один layout, и выше 262 143 px (`Constraints`, 2^18−1) measure падал с `IllegalArgumentException`; порог наступал уже на 75–100 тыс. символов примерно при 5% действующего лимита, независимо от кодировки и числа абзацев. Исправление — `maxLines = 24` в `OutlinedTextField` (`ImportScreen.kt`), высота поля ограничена, весь текст доступен через прокрутку и сохраняется без усечения; единственное продуктовое изменение. Тесты: новый `ImportLargeDraftTest` 3/3 и существующие import-suite 31/31; baseline без фикса — 3/3 FAIL с исходным исключением. Ручная приёмка на реальном SAF: `source_text` совпадает с источником посимвольно (1 620 040 символов), 2 501 блок, снимок в `noBackupFilesDir` восстановлен целиком, `font_scale 1.5` без краха. Ограничения: первый тест сравнивает длину `EditableText`, а не полное равенство; проверка порядка блоков сама по себе не доказывает отсутствие пропусков; ручные проверки редактирования и прокрутки подтверждают лишь отсутствие краха; равенство снимка и повторное открытие не доказывают холодное восстановление процесса; CP1251 остаётся неподдерживаемой (используется CP1252 fallback с явным предупреждением); проверки на устройстве владельца не было; причинность SIGSEGV в `libhwui` не установлена; автосохранение при крахе не вводилось. Merge в main, релиз и публикация невозможны без отдельного решения TL. |
| Alpha: черновик импорта между запусками | [#20](https://github.com/fukamatacob/spainish-reader-huider/issues/20) `AUD-IMPORT-UX` — **ACCEPTED WITH LIMITATIONS**. Принято на checkpoint [`65c22fc`](https://github.com/fukamatacob/spainish-reader-huider/commit/65c22fc553f62728d91e49484b906fc1d76738fa), tree `32cb18757a6b745e6e997763fd0a014d5ecd5e0d`; ветка `development/alpha-import-draft-persistence-01`. Один приватный версионированный снимок черновика через `AtomicFile` в `noBackupFilesDir`, восстановление при следующем входе, достижимые из Library retry/discard, владение снимком по поколению. Тесты: Store + UI 35/35, import regression 16/16 — 51 успешный статус. Ограничения: черновик гарантируется после явного выхода, а не после каждого изменения; между commit и очисткой сохраняется окно межхранилищной неатомарности; при неудачной замене старый файл может сохраниться; очередь URI после discard остаётся неблокирующим замечанием. #20 остаётся OPEN по копиям дубликатов и остальному scope. |

## Исторические сведения и доказательства

Снимки от 30 ноября и 1 декабря 2026 г. и более ранние checkpoints.
Статусы в таблицах относятся к конкретному этапу и области проверки.
Предыдущие версии сохранены в Git.

### Сводка исторических checkpoints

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
- Лингвистический эксперимент `LEXICAL-BLIND-EVAL-01` **закрыт**: исполнение
  900 результатов принято, предварительная сравнительная оценка завершена.
  Кандидаты: A Native — основной, B SimAlign INT8 — альтернативный,
  C SimAlign FP32 — исключён. Производственная архитектура **не утверждена**;
  полноценная независимая оценка **BLOCKED** (нет человеческой проверки gold).
  Исторические desktop-эксперименты dict-xs/Bergamot на development-наборе
  выполнены и приняты ранее; новых desktop-прогонов не требуется.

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

### LEXICAL-BLIND-EVAL-01 INPUT-FIX-01 (2026-12-01)

- Review base `08c470f01d9a285e1ebc4f38790c6b5f5913c19a`; input-only runner base
  `75a7cf27ca824a72653a606e0b0f5832163c0c5a`.
- Input-fix commit `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb` / tree
  `ef9e28c6e01ce96797dcb67bfebf010862ac1b1f`; 2 files, +190/−43.
- Frozen input-fix APK SHA-256
  `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`.
- The complete input file is validated before `ensureLoaded`/inference: strict
  standard UTF-8, exact keys/types, non-blank unique IDs, UTF-16 bounds and
  surrogate boundaries, exact tap surface, original-byte SHA-256. Any error
  rejects the whole batch with line diagnostics and zero inference.
- Candidate error counting uses `candidates.A` for A and `candidates.B` for
  B-INT8/B-FP32; top-level status is not used.
- Targeted invalid batches (surface, blank/duplicate ID, type, extra key,
  UTF-16 range, invalid UTF-8, surrogate split) were rejected with no
  measurements/results or model assets created. One targeted over-limit B-INT8
  case had top OK, Native A OK, SimAlign B ERROR, session errors=1.
- Four synthetic cases × A/B/C: 12/12 matched accepted Android records; export
  ZIP SHA-256 `1892eb16e77d0015736259b7f041066ba10bf57f2ef6ee4ee9ce8f41eb62c2f0`.
- `Export.java` inventory source hash corrected to
  `89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae`.
- Evaluator docs require clean install, private input/gold outside development
  access, and full export sent directly to the independent evaluator/lead.
- No 104/114 reruns, blind/gold access, performance testing or production changes.

- **Accepted 2026-12-01 by the technical lead.** Readiness and INPUT-FIX-01 are
  **ACCEPTED**; all three candidates remain frozen and eligible for independent
  linguistic evaluation. Accepted HEAD
  `a5b4e81b5a092b913871f56a84f9c325227bf8ed`; runner implementation
  `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb`; frozen APK SHA-256
  `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`.
  The exact APK is preserved at
  `artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-input-fix.apk` and is
  not published publicly. No rebuild, duplicate or replacement is authorized.
  The technical lead owns the next evaluation stage; no private evaluation
  input, gold or prediction exports were accessed.

Technical constraints: the APK is ~1.0 GB because it embeds both accepted ONNX
models; the `cmdline-tools/latest` SDK directory was repaired minimally after a
`ClassNotFoundException`; no production app, model weights, tokenizer,
extraction algorithm or Android app integration was changed. Owner physical
testing on Galaxy S25 Plus is **not** authorized until independent review of
this first handoff.

### LEXICAL-BLIND-EVAL-01 CLOSEOUT (2026-12-01)

Эксперимент закрыт техническим руководителем; документальное обновление
разрешено. Исходные предложения, эталоны и предсказания в документацию и
репозиторий не включаются.

**Техническое исполнение — ACCEPTED.**

- Замороженная APK SHA-256
  `ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7`;
  package `net.awkay.spanishreader.diagnostic`; эмулятор `emulator-5554`,
  sdk_gphone64_arm64, Android 16 / API 36, arm64-v8a.
- Вход `HBE-300-input.jsonl`: 52 469 байт, SHA-256
  `5e9f5766f388572f1ed3fe9e0b0d1456ebf09d86279128148d4ec9c650d2b225`,
  300 уникальных случаев, координаты UTF-16 проверены.
- Данные приложения очищены (`pm clear`) до прогона; старые результаты
  сохранены вне приложения.
- Archive evidence: `HBE-300-EXECUTION-EVIDENCE.zip`, SHA-256
  `b572bc2928408ef1adf3229a8cd7dbe1b0ab57e1312e54edbbf65bfad4fafa92`;
  900 candidate-level записей, 0 технических ошибок.

**Результаты прогона (candidate-level status):**

| Конфигурация | Candidates | Записей | OK | ABSTAIN | ERROR |
|---|---|---:|---:|---:|---:|
| A — Bergamot Native + U-LONGEST | `candidates.A` | 300 | 291 | 9 | 0 |
| B — SimAlign INT8 ArgMax | `candidates.B` | 300 | 248 | 52 | 0 |
| C — SimAlign FP32 ArgMax | `candidates.B` | 300 | 248 | 52 | 0 |

Полный машинный перевод предложения совпал у всех трёх конфигураций во всех
300 случаях; различия возникают только на извлечении контекстного перевода.
INT8 и FP32 совпали по статусу и тексту в 290/300.

**Предварительная сравнительная оценка — COMPLETED (не финальная).**

Согласованное подмножество 150 случаев (блоки 02–04; после исправления одной
ошибки подсчёта):

| Кандидат | Полностью правильные | Частично | Неправильно | Отказ | Точность выданных |
|---|---:|---:|---:|---:|---:|
| A Native | 111 (74,0%) | 14 | 21 | 4 | 76,03% |
| B INT8 | 104 (69,3%) | 7 | 17 | 22 | 81,25% |
| C FP32 | 103 (68,7%) | 7 | 17 | 23 | 81,10% |

Знаменатель — 150 для каждого кандидата. Точность среди выданных ответов
считается от числа не-ABSTAIN: A 111/146, B 104/128, C 103/127.

Смешанная оценка всех 300 случаев (150 согласованных + 150 исходных
AI-разметок, поэтому предварительная): A 216/72,0%, B 201/67,0%,
C 200/66,7%; неправильные 45/30/30; отказы 9/52/52.

**Полноценная независимая оценка качества — BLOCKED.** Ограничения:
150 согласованных AI-эталонов и 150 несогласованных, человеческая проверка не
проводилась. Итоговый gold не сохранялся полностью по вине технического
руководителя; восстановление выполнено только из существующих файлов, задним
числом эталоны не создавались.

**Методология и допуск (решение владельца).** Оценивалась предварительно
замороженная реализация. Входная input-only выборка была **разрешена к
раскрытию техническому оператору** на этапе исполнения: без неё прогон
невозможен. Gold оставался **закрытым** для оператора на всём этапе: оператор
не запрашивал, не читал и не восстанавливал эталонные ответы. Это **не
полностью изолированный blind holdout**: независимость оценки опирается на
разделение ролей (оператор исполнения ≠ оценивающий), а не на физическую
изоляцию входных данных. Повторное использование этого корпуса как нового
закрытого holdout **запрещено**.

**Восстановление эталонов — ACCEPTED.** Доступно 210 случаев:
`HBE-block01-gold-draft.jsonl` (`ede032ed…cd53`, 60, статус
`AI_DRAFT_UNREVIEWED`), `HBE-block02-gold-reviewed.jsonl` (`500677db…1432`,
30), `HBE-block03-gold-reviewed.jsonl` (`8a36c919…f586`, 60),
`HBE-block04-gold-reviewed.jsonl` (`85e8884b…f25a`, 60). Блок
`HBE-0211..0300` (90 случаев) отсутствует: в переписке упомянут
`HBE-block05-gold-draft.jsonl` (33 338 байт, `cf6ae257…`), но файл не был
приложен. Дальнейшее восстановление прекращено.

**Решение по кандидатам:**

| Кандидат | Решение |
|---|---|
| A — Bergamot Native | Основной кандидат |
| B — SimAlign INT8 | Альтернативный кандидат |
| C — SimAlign FP32 | Исключён из приоритетного исследования |

Финальная производственная архитектура **не утверждена**. Большее число
правильных ответов у Native не признано победой: одновременно больше
неправильных. FP32 не показал преимуществ, оправдывающих ресурсы.

**Ключевой технический вывод:** ошибки делятся на (1) семантические ошибки
самого Bergamot, которые выравнивание не исправит, и (2) ошибки извлечения при
корректном MT. Разделение этих классов исследовали на ранее полученных 900 результатах
без новых прогонов, датасетов или изменений APK.

**Диагностика ошибок MT vs извлечения (агрегировано, 2026-12-01).** Пост-фактум
анализ 120 случаев, где хотя бы один кандидат не дал полностью правильный
перевод (смешанная AI-разметка; классификация выполнена техническим
руководителем после получения предсказаний; первичные оценки не менялись):
подходящий contiguous перевод уже есть в MT — 74 (61,7%), потеря значения
самим Bergamot — 34 (28,3%), неявный/распределённый перевод — 6 (5,0%),
неоднозначные — 6 (5,0%). Вывод: улучшение извлечения перспективнее немедленной
замены переводчика.

Отдельный дефект Native: в 17 из 291 выданных ответов границы извлечённого
фрагмента проходят внутри английского слова; у SimAlign INT8/FP32 таких случаев
0/248. Из этих 17: 12 неправильных, 1 частично правильный, 4 правильных.
Причина на уровне кода не установлена.

Ретроспективный потенциал комбинации A+B: хотя бы один правильный в 236/300
(78,7%), но политики автоматического выбора ответа нет; это не ожидаемая
точность гибрида.

На момент closeout предложено read-only исследование проекции английских
токенов/субтокенов Native в лексический span и выбор диапазона; затем отдельно
избыточные отказы SimAlign и границы устойчивых выражений. Изменения
реализации на момент записи не разрешались до установления системной причины. Покейсовая
разметка и приватные артефакты разработчику не передаются.

## Checkpoint сборки UX 0.3.1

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

## Исторический снимок результатов

| Область | Зафиксированный результат | Evidence / ограничение |
|---|---|---|
| UX-D 0.3.1 R1 | Source review **ACCEPTED** | `f73220a`, tree `a4fe049`; 164 checks в R1 |
| UX-DEVICE-BUILD-01 | Source/build metadata **ACCEPTED** | `4772bb5`; APK `0.3.1-ux1-int1` |
| Тестовая APK `0.3.1-ux1-int1` | **NOT ACCEPTED** | Independent APK review **BLOCKED**: binary not supplied; physical D-test not run |
| Старая APK 0.3.1 | **NOT ACCEPTED** | `d92f01b2...f9871e`, versionCode 4; физический D-test pending/not performed |
| INT1 | **DEVICE TESTED — PARTIAL** | Old 0.3.1 D-test не завершён; product/APK review отсутствует |
| 0.3.2 | **NOT STARTED** | Scope-документ существует; реализация не начиналась |
| PoC 07 (lexical translation) | **EXECUTION ACCEPTED; PRELIMINARY EVAL COMPLETE; QUALITY ACCEPTANCE BLOCKED** | [Roadmap v2](ROADMAP-POC07-LEXICAL-TRANSLATION.md); HBE-300: Bergamot Native, SimAlign INT8 и SimAlign FP32. Dict-xs измерялся отдельно на development-данных |
| Public repo migration | **ACCEPTED** | PUBLIC-REPO-SYNC-01; main не изменён |
| Language Core audit | Основной аудит завершён; **R1 BLOCKED** | LANG-ARCH-AUDIT-01, вариант A; исторические PoC 02/03 и лицензии ещё не приняты; не блокирует dev smoke dict-xs/Bergamot |
| Lexical eval v2 | **ACCEPTED FOR SMOKE; R2 CONTRACT READY FOR REVIEW** | LEXICAL-EVAL-FREEZE-01-R2; data checkpoint `c9eefae`; 109 single + 11 MWE; 115 tap-only + 5 given-span; gold `UNREVIEWED` |
| Prediction contract v3 | **READY FOR INDEPENDENT R2 REVIEW** | prediction/scoring split; predicted English spans preserved; 32 tests; input/gold unchanged |
| Lexical eval v1 | **HISTORICAL / CHANGES REQUESTED** | LEXICAL-EVAL-FREEZE-01 checkpoint `57eb430`; preserved unchanged under `v1/`; not for new experiments |
| ANDROID-FEASIBILITY-01 | **ACCEPTED** | FV-FIX-01 accepted; fix commit `a8a2854`; 104-case post-fix predictions identical to accepted Android; negative/edge suite complete; owner performance acceptance separate |
| LEXICAL-BLIND-EVAL-01 | **CLOSED — EXECUTION ACCEPTED; QUALITY EVAL BLOCKED** | 900 результатов принято; предварительная оценка 150 согласованных + 150 несогласованных AI-эталонов; gold recovery 210/300; финальная архитектура не утверждена |

## Технический прогон UX 0.3.1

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

## Снимок миграции GitHub и правила публикации

- `main` публичного репозитория не перезаписывался и не force-push-ился.
- Audit-ветка `audit/language-core-01` опубликована отдельно от `main` в ходе миграции.
- Публичный `main` и новая история **несвязаны**. Автоматический merge
  запрещён; смена default branch/слияние — решение владельца.
- Приватный репозиторий сохранён; он не является основным рабочим remote.
- Старые guard/snapshot-механизмы удалены из актуального tip; в истории Git
  они остаются как исторические артефакты. Новые guard-механизмы не создаются.
- В публичную ветку не входят APK, внешние словари/пакеты, blind holdout/gold,
  персональные тексты, секреты и старые PoC-ветки, не входящие в проверенную
  историю.

## Ограничения зафиксированных проверок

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
- Сравнения готовых кандидатов задокументированы для development и
  HBE-300. Production-решение требует gates [ADR-020](TECHNICAL_DECISIONS.md#adr-020).
  Раскрытые случаи допускаются только в разрешённой регрессии.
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

## Обновление записи

При изменении проверенного checkpoint актуализируй входные ссылки и границы
проверки. Оперативные результаты, блокеры и решения остаются в Issue.
