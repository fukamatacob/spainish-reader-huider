# REPORT — LC-READER-UX-01

- Issue: [#136](https://github.com/fukamatacob/spainish-reader-huider/issues/136)
- Branch: `work/lc-reader-ux-01`
- Base: `64251f7109fe99e1c3066a5a31dd72e49f1da8f2`
- Реализация: `b577c6ff6b256a9dd16a020b8cc182ffcb9a603d`
- Status: **READY FOR TL REVIEW — stopped for technical-lead independent review**

Экспериментальная сборка `.anchored` перестала требовать ручного запуска
контекстного перевода: обычный тап сам запускает один запрос через уже
принятые request, валидатор, provider, ограниченную очередь и resident
runtime. Полная карточка показывает результат, но inference не повторяет.
Восстановлен реальный английский словарь, обе поверхности показывают
контекст и словарь раздельно, многословный источник подсвечивается точными
block-local UTF-16 offsets.

Алгоритмы Anchored / SimAlign / Bergamot / U-LONGEST, веса моделей,
inventory, публичный Language Core contract и схема User DB не менялись.
Обычная Alpha-сборка по умолчанию и release-вариант экспериментальной не
затронуты.

## 1. Восстановление English language pack

Причина отсутствия словаря: три ресурса `int1-english-pack.tsv`,
`int1-english-expressions.tsv`, `int1-english-forms.tsv` исключены
корневым `.gitignore` и отсутствовали в свежем worktree, поэтому
`AppContainer` не мог создать `LanguageCore`. Словарь не генерировался и
не скачивался: файлы скопированы из уже существующей локальной копии
(`alpha-data-recovery-01`), SHA-256 совпадает во всех 28 найденных копиях.

| Файл | Байт | SHA-256 |
|---|---|---|
| `int1-english-pack.tsv` | 14 508 036 | `bd3ef078…a5d598` |
| `int1-english-expressions.tsv` | 1 360 276 | `07c8013c…8096ef` |
| `int1-english-forms.tsv` | 11 652 551 | `72173012…25c5d6` |

Ресурсы остаются gitignored и не коммитятся. Реальный legacy lookup
проверен на устройстве вместе с Anchored: `comió` → словарь «to eat»,
контекст «ate».

## 2. Автоматический контекстный перевод

`ReaderController.onTokenTap` после запуска принятого legacy lookup вызывает
`requestContextualTranslation()`; флаг `autoContextTranslation` включает
экспериментальный composition root (`AppViewModel`), а обычная сборка
оставляет его выключенным (provider отсутствует). `openCard()` запросов не
делает. Повторный вызов для того же `displayVersion` — no-op, поэтому
раскрытие карточки не запускает второй inference. Cold init остаётся
ленивым: тяжёлый runtime поднимается только на первом запросе, popover
показывается из legacy-состояния и не ждёт ядро. Существующие
invalidation/cancellation/stale-гарантии очереди сохранены.

## 3. Политика представления

- Anchored OK первым, в той же единственной поверхности popover.
- Loading: доступный legacy-результат остаётся, снизу компактный индикатор.
- ABSTAIN показывает legacy, если он есть; ERROR/UNAVAILABLE оставляют
  legacy рабочим и не заменяют его сообщением об ошибке.
- Legacy Missing + Anchored OK: показывается контекстный перевод.
- Оба пусты: одно понятное сообщение без внутренних кодов.
- Происхождение не смешивается: контекст и словарь — отдельные блоки,
  никакого искусственного dictionary sense, резервный словарь не запускает
  inference.

Из пользовательского вида убраны model hashes, component versions,
`baseline OK`, `span extended` и внутренние ABSTAIN reason codes. Техническая
детализация остаётся в logcat (`AnchoredReader`).

## 4. Quick popover и полная карточка

Одна существующая поверхность (`quick-popover`), без второй карточки.
Popover компактный, ограничен по высоте и прокручивается, остаётся привязан
к слову принятым `WordPopupPositionProvider` и не выходит за границы.
Полная карточка: контекст вверху, точная исходная форма многословной
единицы, словарь отдельным блоком. Ручная кнопка «Request context
translation» удалена. Существующие инструменты карточки не переделаны.

## 5. Многословная подсветка

Валидированный adapter уже отдаёт один непрерывный block-local
`LexicalSpan`; он доносится до `ContextualTranslationSeam.View` и
используется для подсветки без повторного поиска строки. Диапазон
сбрасывается при смене слова, документа и закрытии карточки. На устройстве:
тап по `acababa` подсвечивает `acababa de` (offsets 15..25).

## 6. Проверки

| Проверка | Результат |
|---|---|
| JVM experimental (Anchored) | 248 тестов, 0 failures, 1 skipped |
| JVM ordinary `app` | 188 тестов, 0 failures |
| JVM `core` / `llm` / `secure` | 109 / 3 / 29, 0 failures |
| Instrumented experimental, целевые классы | 36 тестов, 0 failures |
| Instrumented ordinary Reader | 15 тестов, 0 failures |
| Полный пакет androidTest (211) | нестабилен: падения в несвязанных ActivityScenario/DB teardown тестах, воспроизводятся на неизменённом checkpoint |
| Обычная сборка: engine entries в APK | 0, размер 26 642 703 B |
| Release экспериментальной сборки | задача отсутствует (`assembleRelease` not found) |
| Новые строки экспериментального User DB | 0 |

Целевые классы (owner smoke, presentation, lifecycle, real pack, TerraBento,
ReadingMode, cancellation) проходят. Полный пакет в одном процессе
показывает перемежающиеся падения `ReaderResumeFilePickerTest`,
`ImportEditorTest`, `IntegrationFlowTest`, `ReaderControllerTest`; те же
классы проходят по отдельности и те же падения воспроизводятся на
неизменённом checkpoint `64251f7` в отдельном worktree, поэтому к этому
diff они не относятся.

## 7. Owner smoke на устройстве

Эмулятор `sdk_gphone64_arm64`, API 36 (arm64-v8a); реальные модели и
реальный English pack. Холодная загрузка ≈ 5 с, прогретый перевод почти
мгновенный.

| Случай | Наблюдение |
|---|---|
| обычное слово `comió` | legacy «to eat», контекст «ate», один inference |
| многословное `acababa` | `acababa de` найдено и подсвечено |
| ABSTAIN `Mañana` | ABSTAIN, legacy остаётся рабочим, текст не выдуман |

Открытие полной карточки не изменило счётчики Bergamot/ONNX.
Скриншоты: `evidence/lc-reader-ux-01/screenshots/` (popover слова,
полная карточка, многословный popover и карточка, ABSTAIN popover).

Не утверждается, что проверены длительная стабильность,
энергопотребление, offline mode или языковая точность.

## 8. Owner APK

| Поле | Значение |
|---|---|
| Файл | `artifacts/lc-reader-ux-01/reader-huider-anchored-0.3.1-ux1-int1-arm64-debug.apk` |
| Размер | 478 807 742 B |
| SHA-256 | `2d4ffb497cf1d50e268fc027b09da505b18adeb65b895ae85fb52f4360c1fb51` |
| applicationId | `net.awkay.spanishreader.integration.anchored` |
| Подпись | Android debug, SHA-256 `d918f156…7f1cae` — совместима с установленным экспериментальным приложением, обновление сохраняет данные |
| Публикация | не выполнялась |

APK лежит вне Gradle build output; обычное приложение
`net.awkay.spanishreader.integration` не заменяется.
