# REPORT — ALPHA-IMPORT-SHARE-TEXT-01 (#134)

- Issue: [#134](https://github.com/fukamatacob/spainish-reader-huider/issues/134)
- TASK: [TL TASK — ALPHA-IMPORT-SHARE-TEXT-01](https://github.com/fukamatacob/spainish-reader-huider/issues/134#issuecomment-7437731974)
- База: `dec4cccaabc02b6677f72b87616e49a8b5b94574` / tree `e92379092653cb326b4b2d3c56fb7c99b2c9bccc`
- Ветка: `development/alpha-import-share-text-01`
- Продуктовый коммит: **`41f2fbcc1d3dadc18ab237e4b4458e069f819710`** / tree `79fcda9fbf1fe6d99ca1f7d1762778a9635ab44d`
- Статус: **READY FOR TL**

Android Share (ACTION_SEND text/plain) входит в существующий ImportScreen через один
и тот же `ImportDraft`, без автоматического commit, без сети и LLM. Принятый
checkpoint остаётся `4580d3b`; Reader, Language Core, схема и политики не менялись.

## 1. Архитектура

### Manifest

К существующей единственной `MainActivity` добавлен **аддитивный** intent-filter:

```xml
<intent-filter>
    <action android:name="android.intent.action.SEND" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="text/plain" />
</intent-filter>
```

и `android:launchMode="singleTask"`. Launcher-фильтр, `exported`, ориентация, тема и
все прочие записи не тронуты. Hunk манифеста — известное пересечение с базой #136;
он помечен комментарием в самом файле и должен быть пере-проверен при интеграции.

### MainActivity

- `onCreate` доставляет intent только при `savedInstanceState == null`.
- `onNewIntent` доставляет тёплый `singleTask` intent в **ту же** ViewModel.
- Каждый объект `Intent` доставляется не более одного раза на Activity instance.
- Activity не переписывает свой intent (это ломало бы контракт ActivityScenario),
  shared text не попадает ни в `Bundle`, ни в `SavedState`, ни в лог.
- Читаются только `action`, `type` и `EXTRA_TEXT`; stream, ClipData, URI и прочие
  extras игнорируются.

### Чистый парсер `ShareText.kt`

Проверяет action и MIME, принимает только `text/plain`, отклоняет null/blank,
проверяет **существующий** `ImportLimits().maxChars` без усечения и распознаёт
URL-only (одна абсолютная http/https ссылка вне пробелов) как actionable инструкцию.
Текст со встроенным или добавленным URL остаётся оригиналом. Возвращает текст
посимвольно (`toString()`), без trim/нормализации.

### AppViewModel

- `onShareText` — единственная точка входа; `Accepted`, `Rejected` и `Ignored`
  обрабатываются раздельно.
- Share поглощает startup-resume до первого settled snapshot и инвалидирует
  pending Reader admission.
- Держится **один** `pendingShare`; повторный Share при занятом слоте или
  незавершённой записи получает actionable сообщение, а не тихую замену.
- Непустой текст **или** непустой заголовок в черновике требует существующего
  confirm Replace; Cancel оставляет исходный черновик, snapshot и provenance.
- Замена идёт через тот же `ImportOwner`/preparation mutex: `importOwner.begin()`
  убивает незавершённый file read/preview, но не отменяет уже admitted commit.
- Во время initial restore/retry/error Share сохраняется один и не разрушает
  unreadable snapshot; prompt возобновляется только после успешного restore или
  явного discard.
- Тёплый активный Reader никогда не закрывается и не подменяется: текст ждёт,
  prompt показывает инструкцию выйти существующим Back, после `readerExitBarrier`
  пользователь открывает его явно. Никакой поздней авто-навигации.
- Открытие Share в редактор — `DocumentSourceKind.PASTE`, `sourceName = "shared.txt"`,
  `original = null`, `title = suggestedPasteTitle(text)`.

## 2. Внешняя доставка (не прямой вызов VM)

Полный лог: [`raw/external-sender.txt`](raw/external-sender.txt).

- Холодный implicit `am start -a android.intent.action.SEND -t text/plain` через
  системный resolver: `LaunchState: COLD`, Activity `MainActivity`, редактор содержит
  точный текст, включая non-BMP (`𝔘𝔫𝔦𝔠𝔬𝔡𝔢 🚀`) и акценты.
- После доставки: `documents=0`, `reading_progress=0`, `lookup_events=0`.
- Второй Share в тот же task: система отвечает
  «intent has been delivered to currently running top-most instance», второго
  Activity/VM нет, показывается существующий Replace dialog. После Replace редактор
  содержит второй точный текст, счётчики БД по-прежнему нулевые.
- В recents ровно один product task.

## 3. Тестовое покрытие

| Проверка | Где |
|---|---|
| Launcher intent игнорируется; только text/plain; MIME-параметр допустим | `ShareTextTest` |
| null/blank/lone-URL/oversize отклоняются, текст не усечён | `ShareTextTest` |
| Точное сохранение CRLF, акцентов и non-BMP | `ShareTextTest`, `ShareTextDeliveryTest` |
| Текст с URL внутри/в конце остаётся оригиналом | `ShareTextTest` |
| Внешний cold send через реальный Activity intent | `ShareTextDeliveryTest` |
| Тёплый `onNewIntent` в ту же Activity без второго draft | `ShareTextDeliveryTest` |
| Recreate не replay'ит consumed intent | `ShareTextDeliveryTest` |
| Cold start с durable resume открывает Share, не Reader | `ShareTextDeliveryTest` |
| Start reading / Save for later сохраняют точный source | `ShareTextDeliveryTest`, `ImportEditorTest` |
| Нет автоматических lookup/LLM; `lookup_events=0` | `ShareTextDeliveryTest`, `ImportEditorTest` |
| Восстановленный черновик и Replace/Cancel без потери | `ShareTextDeliveryTest`, `ImportDraftPersistenceUiTest` |
| Тёплый Reader: Back/drain, anchor не изменён, затем explicit open | `ShareTextDeliveryTest` |
| SAF cancel / Paste / обычный launcher | `ImportEditorTest`, `ReaderResumeTest`, `LibrarySearchStartupTest` |
| Empty/invalid/oversize/URL-only и текст+URL | `ShareTextTest`, `ShareTextDeliveryTest` |

## 4. Прогоны на чистом закоммиченном `41f2fbc`

Полный лог: [`raw/final-run.txt`](raw/final-run.txt). `STATUS` и `PRODUCT_DIFF`
пустые.

| Прогон | Результат |
|---|---|
| `ShareTextTest` (JVM) | **8/8 PASS**, skipped=0 |
| `ImportDraftTest` (JVM) | **13/13 PASS**, skipped=0 |
| `ShareTextDeliveryTest` (Android) | **OK (8 tests)** |
| `ImportEditorTest` | **OK (8 tests)** |
| `ImportLifecycleTest` | **OK (5 tests)** |
| `ImportDraftPersistenceUiTest` | **OK (15 tests)** |
| `ImportPreviewLifecycleTest` | **OK (3 tests)** |
| `ImportLargeDraftTest` | **OK (3 tests)** |
| `ImportDraftStoreTest` | **OK (20 tests)** |
| `ImportValidationTest` | **OK (2 tests)** |
| `ReaderResumeTest` | **OK (3 tests)** |
| `LibrarySearchStartupTest` | **OK (1 test)** |

Итого: **21 JVM + 68 Android**, без failures и skipped.

## 5. Привязка

```
HEAD=41f2fbcc1d3dadc18ab237e4b4458e069f819710
TREE=79fcda9fbf1fe6d99ca1f7d1762778a9635ab44d
BUILD_APK_SHA=7bbd857dc76f1e6d4609cf77e5e476ceee127c6a3a72e72307b83769156dff4b
BUILD_TEST_APK_SHA=226f2e670f4ef8b1409119780927820c81cc7a391eb6287005830dce74048e72
INSTALLED_APK_SHA=7bbd857dc76f1e6d4609cf77e5e476ceee127c6a3a72e72307b83769156dff4b
BINDING=installed-apk-equals-build
```

Устройство: `emulator-5566` (handoff-alpha), adb server `127.0.0.1:15372`,
`google/sdk_gphone64_arm64/emu64a:16/BE2A.250530.026.F3/13894323:userdebug/dev-keys`,
1080×2340, 420 dpi, `font_scale 1.0`. Хеш прочитан с устройства.

## 6. Инцидент с эмулятором

Первый регрессионный прогон был заблокирован: handoff-эмулятор
(`127.0.0.1:15372`, `emulator-5566`) завис, adb показывал `offline`, порт не
отвечал, qemu висел на ~85% CPU. Прогон простоял ~30 минут. Зависший adb-клиент и
qemu были сняты, `adb` server перезапущен, AVD `handoff-alpha` поднят заново с
`ANDROID_AVD_HOME=main/.cache/android-handoff/avd` и `ANDROID_ADB_SERVER_PORT=15372`.
Эмулятор `emulator-5554` (параллельный #136) не затрагивался. После восстановления
оставшиеся сьюты и полный evidence-прогон выполнены заново на чистом `41f2fbc`.

## 7. Diff

| Файл | Изменение |
|---|---|
| `AndroidManifest.xml` | аддитивный SEND filter + `singleTask` |
| `MainActivity.kt` | onCreate/onNewIntent доставка один раз, без хранения в Bundle |
| `ShareText.kt` | чистый парсер/валидатор Share |
| `AppViewModel.kt` | pending Share, ownership, Replace, Reader gate, refresh |
| `App.kt` | существующие dialogs для pending Share и Replace |
| тесты | `ShareTextTest`, `ShareTextDeliveryTest` |

Продуктовый diff: 7 файлов, +955/−4.

## 8. Ограничения

- Проверка на эмуляторе, не на устройстве владельца.
- Shell-sender использует String extra; `getCharSequenceExtra` принимает и его, и
  CharSequence от реального приложения. Точные текстовые проверки выполняются в
  in-app тестах.
- Pending in-memory Share не обещан durable через process death (по TASK).
- Политика дубликатов документов не менялась: `commitImport` переиспользован.
- Схема, Language Core, Reader-маркировка, затухание/статусы и словарь не менялись.
  Merge, релиз и owner-device проверка не выполнялись.

#134 остаётся **OPEN** до ревью TL. Checkpoint — `4580d3b`. #136 продолжается
независимо; #17/#20/#28 отложены.
