# REPORT — ALPHA-LC-INTEGRATION-01

- Issue: [#137](https://github.com/fukamatacob/spainish-reader-huider/issues/137)
- Branch: `development/alpha-lc-integration-01`
- Merge: `159819553bc42a4684b5f6f5983ab04acf3d9f45`, tree `18b83ff6a06a7e7719b7087ebaa05aef90ee0215`
- Parents: Alpha `4580d3ba82ea77bf38bfbd3804adb17672adb37f`; Language Core v1 `71903a03b11f9164a962d0b4bbdcdd6d58fa0090`
- Common ancestor: `f890dfd2c2352fa2cb50d04535fc5931b2960495`
- Status: **READY FOR TL REVIEW — stopped for technical-lead independent review**

Объединены принятая продуктовая Alpha и замороженный Language Core v1 в одной
ветке. Принятые функции обеих линий сохранены, алгоритмические файлы
идентичны `71903a0`, quick popover приведён к утверждённой компактной модели.
Research-тег, research-ветка и принятые статусы линий не менялись.

## 1. Merge

| Поле | Значение |
|---|---|
| Merge SHA | `159819553bc42a4684b5f6f5983ab04acf3d9f45` |
| Tree | `18b83ff6a06a7e7719b7087ebaa05aef90ee0215` |
| Diff к принятой Alpha | 46 файлов, +8623/−35 |
| Diff к общему предку | 148 файлов, +25528/−145 |

Конфликты только в двух файлах; ни один файл не взят целиком одной стороной:

1. **AppViewModel.kt** — сохранены именованные аргументы, test seams
   (`lookupBindingOverride`, `statusGate`, `progressGate`) и accepted
   lifecycle; добавлен `autoContextTranslation` в обе точки создания
   `ReaderController`: обычное открытие документа и открытие сохранённого
   Vocabulary context.
2. **ReaderController.kt** — основой остался принятый Alpha: `departing`,
   `freezeForExit`, `awaitAcceptedWrites`, `trackWrite`, navigation generation,
   session-bound acknowledgement, безопасные status actions. К нему добавлены
   frozen contextual state, `requestContextualTranslation`, `contextualSourceSpan`
   и автоматический запуск по обычному tap.

`ReaderScreen.kt` слился автоматически; изменения Alpha (`reader-loading`,
`onGenuineUserScroll`) проверены и сохранены.

## 2. Reader lifecycle и composition root

- Контекстный запрос инвалидируется в `freezeForExit` (через accepted `close`)
  и при закрытии Reader session.
- `freezeForExit` не ждёт устаревший native inference: тест подтверждает
  возврат при заблокированном runtime.
- Контекстный read-only lookup не входит в очередь durable User DB writes.
- Resident runtime не освобождается при переходах между документами.
- Пассивное открытие сохранённого Vocabulary context не запускает lookup,
  не создаёт History и не квалифицирует встречу; настоящий последующий tap
  запускает контекстный перевод (проверено существующими navigation-тестами
  на объединённой сборке).

## 3. Компактный quick popover

- Один основной перевод, одна поверхность; никаких двух блоков и заголовков
  `In context` / `Dictionary`.
- Anchored OK: только контекстный перевод и кнопка раскрытия; словарный
  перевод одновременно не показывается.
- Loading: одна компактная строка; если словарь уже готов, показывается его
  перевод с маленьким индикатором; холодная инициализация не блокирует UI.
- ABSTAIN / ERROR / UNAVAILABLE: компактный словарный fallback; при
  AMBIGUOUS показывается только первый ранжированный вариант, остальные —
  в Full Card. Первый вариант не подтверждается без выбора.
- Оба механизма без результата: короткое сообщение.
- Геометрия: 52 dp для короткого и двухстрочного перевода (цель 48–56 dp),
  максимум 96 dp, не более двух строк с ellipsis, полный текст в карточке,
  кнопка раскрытия 48 dp, ширина по содержимому, fontScale 1.5 не обрезает
  управляющие элементы. Проверены фактические Compose bounds, а также
  верхнее и нижнее положение слова.

## 4. Full Word Card

Контекстный перевод остаётся вверху, показывается точная обнаруженная
исходная единица (для многословной — `acababa de`), словарный блок, морфология
и существующие инструменты доступны. Раскрытие карточки не повторяет
inference. Комплексного редизайна нет.

## 5. History, Vocabulary и Learning

- Popover только с Anchored не вызывает `acknowledgeDisplayed`: скрытый
  словарный кандидат не подтверждается. Тест: 0 lookup-событий и 0 строк
  Vocabulary.
- Показанный fallback и Full Card сохраняют прежнее visibility-based
  acknowledgement.
- Повторное раскрытие не дублирует запись.
- AMBIGUOUS остаётся AMBIGUOUS без выбора.
- Контекстный результат read-only; dictionary sense ID не фабрикуется;
  схема User DB и семантика Pin/Known не менялись.

## 6. Проверки

| Проверка | Результат |
|---|---|
| JVM merged experimental | app 248 (1 skipped), core 109, llm 3, secure 29 — 0 failures |
| JVM ordinary | app 188, core 109, llm 3, secure 29 — 0 failures |
| Android ordinary Reader | 61 тест, 0 failures |
| Android ordinary navigation/import/draft | 58 тестов, 1 перемежающееся падение `ImportEditorTest` (8/8 отдельно) |
| Android ordinary encounters | 23 теста, 0 failures |
| Android experimental Anchored | 24 теста, 0 failures (real-engine smoke, lifecycle, compact presentation) |
| Android experimental navigation/import | 28 тестов, 0 failures |
| Release экспериментальной сборки | задача отсутствует |
| Обычная сборка | 26 659 087 B, 0 экспериментальных entry |

Алгоритмическое ядро: `git diff 71903a0 -- lcengine,
AnchoredLanguageCoreAdapter, AnchoredRuntime, EngineAnchoredRuntime,
AnchoredLexicalBinding, core/language/contract` пуст.

Известная нестабильность полного пакета в одном процессе и одного
import-теста в смешанном прогоне воспроизводится на базовой линии и не
блокирует приёмку по критерию задачи.

## 7. Android smoke

ARM64 эмулятор `sdk_gphone64_arm64`, API 36; принятые локальные модели и
настоящий English pack.

| Случай | Наблюдение |
|---|---|
| обычное слово `comió` | popover «ate», одна строка; Full Card: контекст и словарь «to eat» |
| многословное `acababa` | popover «had just», подсвечено `acababa de`, Full Card с точной единицей и словарём |
| ABSTAIN `Mañana` | compact fallback «tomorrow», полный выбор в карточке |

Один inference на жест; раскрытие карточки счётчики Bergamot/ONNX не меняет.
SEMDEV bulk inference и новая семантическая/performance-оценка не выполнялись.

Скриншоты: `docs/reviews/ALPHA-LC-INTEGRATION-01/renders/`.
Сырой журнал прогона: `experiments/06-integration/INT0/evidence/alpha-lc-integration-01/owner-smoke.txt`.

## 8. Тестовая APK (не публиковалась)

| Поле | Значение |
|---|---|
| Путь | `artifacts/alpha-lc-integration-01/reader-huider-alpha-lc-integration-0.3.1-ux1-int1-arm64-debug.apk` |
| Размер | 478 840 510 B |
| SHA-256 | `70686913e5614a784ffb6d60ed143c3701f6a9a0198896734e49043c5438d110` |
| applicationId | `net.awkay.spanishreader.integration.anchored` |
| Подпись | Android debug, SHA-256 `d918f15699f0ac491cec1f67c222a1d34f05d05080760fa685eb49bf7f7f1cae`, совместима с установленным ранее экспериментальным приложением |

APK лежит вне Gradle build output. Обычное приложение
`net.awkay.spanishreader.integration` не заменялось. Production adoption не
выполнялась.
