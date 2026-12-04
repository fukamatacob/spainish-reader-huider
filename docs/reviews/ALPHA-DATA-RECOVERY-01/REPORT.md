# REPORT — проверка ALPHA-DATA-RECOVERY-01: сохранность состояния на API 26 и после force stop

- Issue: [#66 AUD-D-API26](https://github.com/fukamatacob/spainish-reader-huider/issues/66)
- Связано: [#38](https://github.com/fukamatacob/spainish-reader-huider/issues/38)
- TASK: [comment 7410027851](https://github.com/fukamatacob/spainish-reader-huider/issues/66#issuecomment-7410027851)
- Статус: **READY_FOR_REVIEW — остановлено для решения технического руководителя**

Это проверочная задача. Схема, миграции, алгоритмы, идентичность, Language Core,
интерфейс и `minSdk` не изменялись. Изменения только в тестовом коде.

## 1. Ревизия и окружение

| Поле | Значение |
|---|---|
| Base | `22d1b574a98ad0de69c38ae0e135f1e09cf03eac` / tree `7a16f736e7930a1f644f65bc3cb3d147ebc7d3ce` |
| Ветка | `development/alpha-data-recovery-01` |
| Worktree | `ReaderHuider/worktrees/alpha-data-recovery-01` |
| JDK | Temurin 21 (`main/.cache/tools/jdk21`) |
| Gradle | 9.8.0, offline, `GRADLE_USER_HOME=main/.cache/gradle-handoff-alpha` |
| SDK | `artifacts/ALPHA-SDK/sdk`, compileSdk 37, `minSdk = 26`, `targetSdk = 36` |

Перед началом `git status --short --branch` был пустой, `HEAD` и tree совпали с
назначенным base.

### Проверенные устройства

| Роль | AVD | Android | API | ABI | ADB |
|---|---|---|---|---|---|
| Минимальная поддерживаемая версия | `recovery-api26` (создан для этой задачи) | 8.0.0 | 26 | `arm64-v8a` | `emulator-5570`, port 15373 |
| Существующая рабочая среда | `handoff-alpha` | 16 | 36 | `arm64-v8a` | `emulator-5566`, port 15372 |

Fingerprints:

```
API 26: google/sdk_gphone_arm64/generic_arm64:8.0.0/OSR1.180418.028.A3/10734686:userdebug/dev-keys
API 36: google/sdk_gphone64_arm64/emu64a:16/BE2A.250530.026.F3/13894323:userdebug/dev-keys
```

## 2. Доступность официального emulator image API 26

Образ **доступен** и совместим с Mac ARM64, поэтому ограничение «только API 26»
не применяется и обходных решений не потребовалось.

```
sdkmanager --list | grep "system-images;android-26"
  system-images;android-26;default;arm64-v8a
  system-images;android-26;google_apis;arm64-v8a
```

Установлен официальный `system-images;android-26;google_apis;arm64-v8a`
(`arm64-v8a-26_r03.zip` с `dl.google.com`). AVD создан `avdmanager`
(`recovery-api26`, `pixel_5`), загружен за ~20 s: `ro.build.version.sdk=26`,
`ro.product.cpu.abi=arm64-v8a`.

Среда изолирована от рабочего AVD: отдельные `ANDROID_AVD_HOME`,
`ANDROID_EMULATOR_HOME`, порт эмулятора 5570 и ADB-порт 15373 — существующий
`handoff-alpha` не затронут.

## 3. Результаты на API 26

### 3.1 Целевые миграционные тесты

`EncounterPersistenceTest` — 38 тестов, **38 PASS, 0 FAIL**.

```
OK (38 tests)
```

Прямо названные в TASK случаи:

| Критерий TASK | Результат |
|---|---|
| seeded upgrade | PASS `seededUpgradePreservesEveryV1UserRow` |
| эквивалентность схем (`schemas/1.sql` vs `schemas/2.sql`) | PASS `freshInstallAndMigratedV1ProduceTheSameSchema` |
| seeded upgrade создаёт epoch 0 без выдуманных встреч | PASS `upgradeCreatesEpochZeroAndNoInventedEncounters` |
| rollback неудачной миграции | PASS `aFailedMigrationRollsBackAndKeepsTheV1DatabaseUsable` |

Полный список: `api26-encounter-persistence-summary.txt` (читаемая сводка) и
`api26-encounter-persistence-raw.txt` (исходный вывод `am instrument -r`).

### 3.2 Важная деталь: несовместимость тестового harness, а не продукта

Первый прогон на API 26 дал 3 падения из 38:

```
java.lang.ClassCastException: UserDatabase cannot be cast to java.lang.AutoCloseable
  at EncounterPersistenceTest.schemaOf(EncounterPersistenceTest.kt:1116)
  at EncounterPersistenceTest.upgradeToV2(EncounterPersistenceTest.kt:1237)
```

Причина — не продукт, а идиома теста. `UserDatabase` наследует
`SQLiteOpenHelper`, который реализует `Closeable` только с **API 27**.
Соответственно `use { }` (требует `AutoCloseable`) на API 26 бросает
`ClassCastException`.

Проверено эмпирически минимальным пробником в существующем test APK, затем
пробник удалён:

```
PROBE api=26 autoCloseable=false superclass=android.database.sqlite.SQLiteOpenHelper
PROBE api=36 autoCloseable=true  superclass=android.database.sqlite.SQLiteOpenHelper
```

Продукт это не затрагивает: production нигде не приводит helper к
`AutoCloseable`, а закрывает его напрямую (`UserRepository.close()` →
`database.close()`). Поэтому исправлены только две строки теста — `use { }`
заменён на `let { helper -> ...; helper.close() }`. Это сохраняет ровно то же
поведение на API 27+ и делает harness корректным на API 26. Продуктовый код,
схема и `schemas/*.sql` не менялись. После правки — 38/38 PASS.

## 4. Force stop и повторный запуск

### 4.1 Как проверялось

Одного теста недостаточно: `am instrument` завершает процесс сам, поэтому
«остановка» уже завершившегося процесса ничего не доказывает. Проверка разбита
на три фазы, каждая — отдельный процесс, и остановка приходится на **живой**
процесс с открытой базой:

1. `phase1SeedSyntheticUserState` — пишет синтетическое состояние через
   production-репозитории, затем процесс завершается.
2. `phase2HoldTheDatabaseOpenToBeForceStopped` — открывает базу, печатает PID и
   живёт 120 s. Именно этот процесс останавливается.
3. `am force-stop` — реальная остановка (в транскрипте `Process crashed`,
   `pid_after_force_stop=none`).
4. Запускается настоящее приложение `MainActivity` и снова останавливается.
5. `phase3EverythingSurvivedTheForceStop` — проверяет состояние в **новом**
   процессе.

Каждая фаза включается только аргументом `forceStopRecoveryPhase`, поэтому в
обычном прогоне suites класс инертен: не очищает общий файл настроек и не
блокирует прогон на 120 s (проверено: `OK (3 tests)` за ~5 s без аргумента).

Данные пишутся в отдельную БД `force-stop-recovery.db`; база владельца не
используется. Настройки Reading/Learning идут через реальный
`ReadingPreferencesStore` (`reader-display-preferences`).

### 4.2 Сценарий данных

Два абзаца: «Ayer comió una manzana.» / «Hoy el perro mira la manzana.»
Через production API записаны: 3 записи истории (`comió`, `manzana`,
`manzana`), закрепление, Known, прогресс чтения (offset 4, ordinal 3,
activitySeq 7), одна подтверждённая встреча и настройки Reading + Subtle.

Две продуктовые правила учтены при построении фикстуры (это не дефекты, а
задокументированное поведение): `PINNED` не накапливает встречи
(`DecayPolicy.accumulatesEncounters`), а подтверждённый lookup открывает новый
цикл и исключает свой абзац (`resetSentence`). Поэтому встреча записана для
`KNOWN`-единицы в другом абзаце.

### 4.3 Результат

Одинаково на API 26 и API 36:

```
RECOVERY_PHASE3 ok history=3 pinned=lu-07f9f79d3449e54a80fc00bc0e5c5f9e
  known=lu-4f2ee21b3d8406efd27fe652c926bfef encounters=1 progress=4
  mode=READING intensity=SUBTLE
```

| Что проверялось | API 26 | API 36 |
|---|---|---|
| документ в библиотеке | PASS | PASS |
| история (3 записи) | PASS | PASS |
| закрепление (PINNED) | PASS | PASS |
| Known | PASS | PASS |
| прогресс чтения (offset/ordinal/activitySeq) | PASS | PASS |
| состояние встреч (1 встреча, epoch) | PASS | PASS |
| Reading/Learning (READING + SUBTLE) | PASS | PASS |

Идентификаторы единиц совпали между API 26 и API 36 побайтно, то есть
идентичность не зависит от версии платформы.

Транскрипты: `force-stop-api26-transcript.txt`, `force-stop-api36-transcript.txt`.
Сырые логи остановленного процесса и проверки:
`force-stop-holder-raw.txt`, `force-stop-phase3-raw.txt`.

## 5. Ограничение, которое важно зафиксировать

`ReadingPreferencesStore.save()` использует `SharedPreferences.apply()`, то есть
асинхронную запись. Если процесс убит **сразу** после изменения настройки, до
того как очередь записи дошла до диска, значение может не сохраниться. В
проверке это проявилось как артефакт теста: фаза seed завершалась мгновенно
после `save()`, и файл настроек оставался пустым. При жизни процесса 2 s
значения записываются штатно.

Это не дефект миграции и не связано с API 26/36 — это стандартное поведение
`apply()`. В реальном приложении процесс после смены настройки продолжает жить.
Отдельного решения в рамках этой задачи не предлагаю: если требуется
гарантированная запись «до последнего байта», это отдельный вопрос к TL
(`commit()` либо синхронный flush на жизненном цикле).

## 6. Изменённые файлы

| Файл | Изменение |
|---|---|
| `core/src/androidTest/.../EncounterPersistenceTest.kt` | 2 строки: `use { }` → `let { ...close() }` для совместимости harness с API 26 |
| `app/src/androidTest/.../ForceStopRecoveryTest.kt` | новый трёхфазный тест force-stop recovery, инертен без аргумента |

Diff не затрагивает `src/main`, `schemas/`, `minSdk`, интерфейс и Language Core.

## 7. Как воспроизвести

```
# API 26 миграционные тесты
adb -H 127.0.0.1 -P 15373 -s emulator-5570 shell am instrument -w -r \
  -e class 'net.awkay.spanishreader.integration.core.learning.EncounterPersistenceTest' \
  net.awkay.spanishreader.integration.core.test/androidx.test.runner.AndroidJUnitRunner

# force-stop recovery (порт, серийный номер, метка)
sh docs/reviews/ALPHA-DATA-RECOVERY-01/run-force-stop-check.sh 15372 emulator-5566 api36
sh docs/reviews/ALPHA-DATA-RECOVERY-01/run-force-stop-check.sh 15373 emulator-5570 api26
```

Сборка:

```
./gradlew --offline -q :core:assembleDebugAndroidTest \
  :app:assembleDebug :app:assembleDebugAndroidTest
```

Словарные ассеты (`int0-dictionary-v1.db`, `int1-english-*.tsv`) не входят в Git
по лицензионным причинам; перед сборкой они взяты из `worktrees/alpha/.../assets`
и сверены с `tools/android-handoff/build-assets.json` — все четыре SHA-256
совпали.

## 8. Вывод

- Официальный API 26 arm64-v8a доступен; ограничение «только API 26» не
  применяется.
- Seeded upgrade, эквивалентность схем и rollback проходят на API 26: 38/38.
- Синтетическое пользовательское состояние полностью переживает реальный
  force-stop живого процесса и повторный запуск на API 26 и API 36.
- Единственная найденная особенность — асинхронность `SharedPreferences.apply()`;
  это не регрессия и не дефект миграции.

Дефектов, требующих остановки по правилу TASK, не обнаружено. Задача остановлена
для независимого ревью и решения технического руководителя.
