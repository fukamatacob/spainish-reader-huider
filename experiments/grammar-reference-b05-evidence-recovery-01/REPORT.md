# GRAMMAR-REFERENCE-B05-EVIDENCE-RECOVERY-01

**READY FOR TL REVIEW · 4 статьи · 12 claims.**

Карта источников восстановлена для принятого B05/FIX-01 `617da00f48fc58fc7b9791725214cfcd6722219a`. По итогам сверки 9 claims имеют прямую поддержку, 3 представляют ограниченные выводы, 0 удержаны. Принятые статьи, примеры и 13 dev-кейсов сохранены побайтово. Требование по наличию доказательств выполнено для всех 12 claims в указанных границах. Финальная сборка ожидает решения TL по карте, трём выводам и предлагаемым уточнениям. Прогресс остаётся 49/60 launch и 49/139 overall. [Задание](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7715441144) · [Принятие B05/FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7678916873)

## Происхождение и сверка

База работы `14bc243a6e09395a9674964e5e1b0b80f49e624d` подтверждена по удалённой ветке preflight. Для задачи использован отдельный worktree без конкурирующего автора. Исходный B05 опирался на пакет TL. В его принятом отчёте зафиксировано, что исполнитель B05 не извлекал источники самостоятельно. Все отметки `direct` в новой [карте](source-map.json) относятся к чтению полных текстов разделов NGLE и DPD онлайн 15.12.2026. Сохранены десять локальных записей с точными параграфами, исходным и фактически открытым URL, предметом поддержки и ограничениями. Идентификатор записи при консолидации — `(B05, source_id)`. Формулировки в карте являются парафразами. [Исходный пакет TL](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7678283531) · [Принятый отчёт B05](https://github.com/fukamatacob/spainish-reader-huider/blob/617da00f48fc58fc7b9791725214cfcd6722219a/experiments/grammar-reference-authoring-b05/REPORT.md) · [Решение по preflight](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7715351036)

Я сверил исходный packet, `function`, `usage`, `contrast.distinction`, `uncertainty`, пары ES/EN и все пояснения P05-C01–C13 с содержанием параграфов. `supported` означает, что прочитанный текст прямо обосновывает правило. Для `inference` в каждом случае указан переход от прочитанного к конкретной формулировке B05. Проверка охватывает утверждения и примеры B05, без оценки частотности, географической репрезентативности и поведения приложения.

| Тема | Claims и статус | Сверка с принятым содержанием |
| --- | --- | --- |
| `aspect.recent` | `recent`, `boundary`, `negation` — supported | C01/C02 различают настоящую и прошлую точки отсчёта. Пара статьи и C03 разводят временную близость и завершение ремонта. C04 допускает смягчённое отрицание понимания, а у редкого чтения недавности требуется контекст внешнего отрицания. [NGLE §28.9h–m](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-iv-per%C3%ADfrasis-temporales-y-aspectuales-otras-per%C3%ADfrasis) · [NGLE §28.11i–k](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-vi-per%C3%ADfrasis-de-fase-y-per%C3%ADfrasis-escalares-per%C3%ADfrasis-de-interrupci%C3%B3n-y-t%C3%A9rmino) |
| `aspect.repeat` | `repetition`, `restoration`, `lexical` — supported | C05 иллюстрирует повторение. C06 допускает возврат к ходьбе без вывода об утрате способности. C07 иллюстрирует буквальное движение к месту. При отрицании и гипотезе прежний случай может оставаться в фоне без утверждения нового. [NGLE §28.9n](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-iv-per%C3%ADfrasis-temporales-y-aspectuales-otras-per%C3%ADfrasis) · [DPD volver(se), §§1–2](https://www.rae.es/dpd/volver) |
| `aspect.stop` | `cessation`, `negation` — supported. `endpoint` — inference | C08 сообщает об остановке поиска. Успех поиска остаётся открытым. Противопоставление читать до конца / прекратить чтение согласуется с NGLE. C09 отрицает прекращение дождя, C10 побуждает выполнить разовое действие. [NGLE §28.11a–f,i](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-vi-per%C3%ADfrasis-de-fase-y-per%C3%ADfrasis-escalares-per%C3%ADfrasis-de-interrupci%C3%B3n-y-t%C3%A9rmino) · [NGLE §28.15n](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-gerundio-iv-otras-per%C3%ADfrasis) |
| `modal.hay-que` | `clitics` — supported. `necessity`, `impersonal` — inference | C11 выражает необходимость с энклитикой, C12 ставит необходимость в будущее и оставляет открытым момент её возникновения. C13 верно отмечает первое лицо множественного числа в `tenemos que`. В карте синтаксис безличного вспомогательного глагола отделён от контекстного определения участника действия. [DPD haber, §3b](https://www.rae.es/dpd/haber) · [DPD pronombres personales átonos, §3d](https://temporalweb.asale.org/dpd/pronombres%20personales%20%C3%A1tonos) · [NGLE §16.12k](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/alternancias-en-la-posici%C3%B3n-de-los-pronombres-%C3%A1tonos) · [NGLE §28.6s–u](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-i-caracter%C3%ADsticas-fundamentales-de-las-per%C3%ADfrasis-modales) |

## Решения для TL

Следующие формулировки относятся только к принятым полям B05. Изменения предложены для последующей консолидации.

1. **`modal.hay-que.usage`, область маркировки лица и числа.** Текущая фраза приписывает первое лицо множественного числа конструкции `tener que` в целом. Предлагаемая замена одного предложения: “In *tenemos que entregarlos*, the first-person plural verb form includes the speaker among those who must hand them in, even with no overt subject pronoun.” Пояснение C13 из FIX-01 уже имеет нужный охват. [Решение по FIX-01](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7678916873) · [DPD haber, §3b](https://www.rae.es/dpd/haber)
2. **`modal.hay-que.usage`, место клитики.** “Attaches it to haber instead” оставляет позицию неясной. DPD §3d и NGLE §16.12k прямо различают энклитику при инфинитиве и региональную проклитику перед личной формой `haber`. Минимальная замена окончания: “though some regional varieties place it before *haber*.” [DPD, §3d](https://temporalweb.asale.org/dpd/pronombres%20personales%20%C3%A1tonos) · [NGLE §16.12k](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/alternancias-en-la-posici%C3%B3n-de-los-pronombres-%C3%A1tonos)
3. **`modal.hay-que.function`, область вывода о выполнении.** Формулировку “not … the fact that the action happened” можно прочесть как правило для всех следующих перечисленных форм. Прочитанный §28.6u описывает в том числе чтение неизбежности в будущем и простом прошедшем. Этого недостаточно для универсального вывода о выполнении действия; вывод в карте ограничен значениями и примерами B05. Минимальная замена второго предложения: “In the ordinary necessity use illustrated here, the construction expresses a requirement rather than existence; in these examples the requirement itself does not establish that the action took place.” Никакой новый claim о прошедшем не предлагается. [NGLE §28.6s–u](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-i-caracter%C3%ADsticas-fundamentales-de-las-per%C3%ADfrasis-modales)
4. **`aspect.recent.usage` и `P05-C04.explanation`, смягчённое отрицание.** “Incomplete understanding” может подсказать читателю, что частичное понимание установлено. §28.11j трактует этот оборот как смягчённое отрицание, без обязательной стадии понимания. Точечное уточнение обеих формулировок: “normally softens a statement that the speaker does not understand.” Перевод “I don't quite understand your question” и граница относительной недавности сохраняют смысл. [NGLE §28.11j–k](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-vi-per%C3%ADfrasis-de-fase-y-per%C3%ADfrasis-escalares-per%C3%ADfrasis-de-interrupci%C3%B3n-y-t%C3%A9rmino)

C10 и пример в §28.11c используют один диагностический шаблон уведомления с временной клаузой. Испанские предложения различаются. Это замечание о независимости фиксированного dev-примера, а интерпретация non-omission подтверждена. Исходный GO закрепил текст C10, поэтому отдельную замену в этой работе не предлагаю. [NGLE §28.11c](https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/per%C3%ADfrasis-de-infinitivo-vi-per%C3%ADfrasis-de-fase-y-per%C3%ADfrasis-escalares-per%C3%ADfrasis-de-interrupci%C3%B3n-y-t%C3%A9rmino) · [Фиксированные dev-кейсы](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7678283531)

## Воспроизведение проверок

Исходный `batch.json` имеет blob `3b456964186d8095ceb6fa52d6bcc47fbef6dd43`, `REPORT.md` — `2b935c09a2d4b1e86bb02560d1bd349ae77e0011`. Вызов из корня worktree проверяет frozen overlay по принятому снимку и отдельно проверяет структуру и разрешимость доказательных ссылок. Смысловую проверку фиксируют записи и пояснения к ним в карте.

```sh
PYTHONDONTWRITEBYTECODE=1 python3 - <<'PY'
from collections import Counter
import json
from pathlib import Path
import subprocess
import sys
from urllib.parse import urlparse

design = Path("experiments/grammar-reference-design-01")
package = Path("experiments/grammar-reference-b05-evidence-recovery-01")
b05 = "experiments/grammar-reference-authoring-b05"
sha = "617da00f48fc58fc7b9791725214cfcd6722219a"
sys.path.insert(0, str(design))
from validate import validate_submission

for name in ("batch.json", "REPORT.md"):
    path = f"{b05}/{name}"
    original = subprocess.check_output(["git", "show", f"{sha}:{path}"])
    assert Path(path).read_bytes() == original
batch = json.loads(Path(b05, "batch.json").read_bytes())
evidence = json.loads((package / "source-map.json").read_text())
assert evidence["version"] == batch["version"] == 1 and batch["batch_id"] == "B05"
index = {row["id"]: row for row in json.loads((design / "catalog.json").read_text())["topics"]}
topics = {row["topic"]: row for row in evidence["topics"]}
expected = {
    "aspect.recent": ["recent", "boundary", "negation"],
    "aspect.repeat": ["repetition", "restoration", "lexical"],
    "aspect.stop": ["cessation", "endpoint", "negation"],
    "modal.hay-que": ["necessity", "impersonal", "clitics"],
}
assert len(topics) == len(evidence["topics"]) == 4 and topics.keys() == expected.keys()
cases = batch["cases"]
assert [row["id"] for row in cases] == [f"P05-C{i:02d}" for i in range(1, 14)]
assert Counter(row["status"] for row in cases) == {"linked": 8, "negative": 5}
assert sum(len(row["links"]) for row in cases) == 13
validate_submission(batch["entries"], cases, index, topics, set(expected))
assert all(set(link) == {"start", "end", "text"}
           for row in cases if row["status"] == "negative" for link in row["links"])
print("Frozen B05 overlay PASS — 4 entries, 13 cases and spans, 8 linked / 5 negative.")

sources = evidence["sources"]
seen, counts = set(), Counter()
for topic, row in topics.items():
    assert [claim["id"] for claim in row["claims"]] == expected[topic]
    for claim in row["claims"]:
        status, refs = claim["status"], claim["sources"]
        assert status in {"supported", "inference", "unverified"} and claim["claim"].strip()
        assert len(refs) == len(set(refs))
        if status == "unverified":
            assert not refs and claim["hold_reason"].strip()
        else:
            assert refs and all(sources[ref]["access"] == "direct" for ref in refs)
        if status == "inference":
            assert claim["inference_step"].strip()
        seen.update(refs)
        counts[status] += 1
assert len(sources) == 10 and seen == sources.keys()
for source in sources.values():
    assert all(source[field].strip() for field in ("section", "supports", "limit"))
    assert source["access_date"] == "2026-12-15"
    for field in ("url", "retrieved_url"):
        url = urlparse(source[field])
        assert url.scheme == "https" and url.netloc in {"www.rae.es", "temporalweb.asale.org"}
assert counts == {"supported": 9, "inference": 3}
print("Source map/resolver PASS — 10 cited attestations, 9 supported / 3 inference / 0 held.")
PY
```

Фактический результат, код выхода 0:

- Frozen overlay PASS — 4 статьи, 13 кейсов, 13 границ, 8 linked и 5 negative.
- Source map и resolver PASS — 10 записей, 9 supported, 3 inference, 0 held. Все references разрешились в непосредственно прочитанные записи.
- Дополнительная сверка с исходным комментарием GO — 13/13 фиксированных испанских строк и ID совпали в исходном порядке. Принятое пояснение FIX-01 для C13 сохранено.
