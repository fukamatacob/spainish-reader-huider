# REPORT — ALPHA-READER-RESUME-01-CLOSEOUT

- Issue: [#17](https://github.com/fukamatacob/spainish-reader-huider/issues/17)
- TASK: [comment 7414175995](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7414175995)
- Ревью TL: [comment 7414078307](https://github.com/fukamatacob/spainish-reader-huider/issues/17#issuecomment-7414078307)
- Base: `e755747593781225fd0785d2225745cf31cf7767`
- Статус: **READY_FOR_REVIEW — остановлено для ревью TL**

Ровно три локальных пункта. Архитектура, схема, Language Core и механизм
сохранения позиции не менялись. `StartupResumeTestSeams` оставлен. Адаптации
существующих фикстур не тронуты.

## R01 — системный файловый пикер не потреблял startup-решение

### Дефект

`App.kt` в `onFile` напрямую запускал `fileLauncher.launch(...)`. Потребление
происходило только в `importTxt`, то есть уже после возврата из пикера и только
при ненулевом URI. Пока пикер был открыт, первый снимок мог открыть Reader, а
отмена выбора возвращала пользователя в этот Reader.

### Исправление

`onFile` вызывает `viewModel.consumeStartupResumeForExplicitAction()`
**синхронно перед** `fileLauncher.launch(...)`. Защита внутри `importTxt`
сохранена. Новых UI и фреймворков нет: один публичный метод, делегирующий в
существующий `consumeStartupResume()`.

### Тест

`ReaderResumeFilePickerTest` — новый, фактическая проводка кнопки:

- `@BeforeClass` заранее ставит seam на Application и удерживает **первый**
  снимок `LibraryLoader` (тот, который вправе решать), до запуска Activity;
- нажимается реальная кнопка `bento-file` (`Load TXT`);
- ещё до любого Activity Result проверяется, что startup-решение уже потреблено;
- затем снимок отпускается: Reader не открывается, `libraryLoading` гаснет,
  пользователь остаётся в Library;
- 0 `lookup_events`, 0 `learning_encounters`;
- последующий обычный refresh остаётся в Library.

Отсутствие Activity Result здесь и есть сценарий отмены (`URI == null`).

## R02 — проверялся запрос на восстановление, а не факт прокрутки

### Дефект

Тест утверждал `pendingAnchor.offset == 7` и наличие `paragraph-0`; это запрос,
а не выполненная прокрутка, и он даже требовал, чтобы anchor остался pending.

### Исправление

Фикстура заменена на достаточно длинный документ: 30 различных абзацев, anchor
указывает на абзац 12 со смещением 9 — за пределами первоначального viewport.
Тест теперь:

- ждёт, пока `pendingAnchor` будет **потреблён** (`reader.pendingAnchor == null`);
- проверяет фактическую геометрию через существующий хелпер
  `getUnclippedBoundsInRoot`: верх целевого абзаца у верха viewport (допуск
  240 dp на строку заголовка), низ ниже верха — то есть абзац реально виден;
- проверяет, что `reader-paragraph-0` больше не существует: документ
  действительно прокручен, а не показан с начала;
- подтверждает сохранённые `anchorBlockId` и `anchorOffsetUtf16`;
- подтверждает 0 lookup и 0 встреч.

Механизм anchor не менялся.

**Важно:** при отладке этого теста обнаружилась ошибка в моей собственной
фикстуре (не в продукте): запрос брал блок как
`ORDER BY ordinal = ?` вместо `WHERE ... AND ordinal = ?`, из-за чего
сохранялся блок 0. После исправления запроса тест проходит. Продуктового
дефекта восстановления позиции не обнаружено.

## R03 — тест не выполнял поворот

### Дефект

`rotationKeepsTheCurrentScreenAndDoesNotResumeAgain` вызывал `showLibrary()` и ждал
загрузку; пересоздания Activity не было.

### Исправление

Тест теперь:

1. доводит Reader до потреблённого anchor;
2. запоминает экземпляр `ReaderController` и `documentId`;
3. выполняет фактический `compose.activityRule.scenario.recreate()`;
4. ждёт, что целевой абзац снова на экране;
5. проверяет `assertSame` для контроллера — ViewModel пережил пересоздание;
6. проверяет, что экран остался `Reader` с тем же `documentId`;
7. проверяет, что решение уже потреблено, поэтому пересоздание не вызвало
   второго авто-открытия;
8. после выхода в Library обычная загрузка не возобновляет документ.

## Проверки

| Сценарий | Результат |
|---|---|
| R01 `ReaderResumeFilePickerTest` | **OK (1 test)** |
| R02 anchor + фактическая геометрия | **OK (1 test)** |
| R03 фактический `recreate()` | **OK (1 test)** |
| `ReaderResumeTest` целиком (после смены фикстуры) | **OK (3 tests)** |

Сырые логи: `r01-picker-raw.txt`, `r02-anchor-raw.txt`, `r03-rotation-raw.txt`,
`reader-resume-suite-raw.txt`.

Полный regression по TASK не запускался. APK, архивы и скриншоты не публикуются.

### Проверка, что тесты не фиктивны

| Временный откат | Результат |
|---|---|
| убрать `consumeStartupResumeForExplicitAction()` из `onFile` | R01 FAIL: «the startup decision must be consumed before the picker returns» |
| отключить восстановление anchor (`pendingAnchor = null`) | R02 FAIL |
| вставить заведомо ложное утверждение после `recreate()` | падает, то есть до этой точки выполнение реально доходит после пересоздания |

Исправления восстановлены; финальные прогоны выполнены на итоговом коде.

## Diff

| Файл | Изменение |
|---|---|
| `app/src/main/.../App.kt` | `onFile` потребляет startup-решение до `launch` |
| `app/src/main/.../AppViewModel.kt` | один публичный метод, делегирующий в `consumeStartupResume()` |
| `app/src/androidTest/.../ReaderResumeTest.kt` | длинная фикстура, проверка фактической геометрии, настоящий `recreate()` |
| `app/src/androidTest/.../ReaderResumeFilePickerTest.kt` | новый: R01 на фактической кнопке |

Не изменялись: `ReaderScreen.kt`, `ReaderController.kt`, `ReaderModels.kt`,
`core/`, схема, `schemas/*.sql`, Language Core.

## Ограничение

`ReaderResumeFilePickerTest` проверяет проводку кнопки до `launch`, но не
взаимодействует с системным UI пикера: Activity Result в инструментальном тесте
не доставляется. Это соответствует требуемому сценарию отмены (`URI == null`) и
не требует новых UI или фреймворков.

## Вывод

Все три пункта закрыты минимально и в заданных границах, каждый подтверждён
откатом исправления. Готово к ревью TL. #17 остаётся открытой.
