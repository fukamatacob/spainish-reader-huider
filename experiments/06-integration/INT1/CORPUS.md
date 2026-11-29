# INT1 — fixed context corpus

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** Checkpoint A initial corpus. `agent_draft_needs_human_review` — not yet independently checked by a bilingual reviewer. Do not present it as linguistically certified.

The machine-readable source is [corpus.tsv](corpus.tsv). It contains exactly **100** context occurrences. The owner is not required to label all 100; a bilingual reviewer (not necessarily the owner) checks **25–40 key cases** before checkpoint B where available. All 100 are checked by checkpoint D. If no reviewer is available, the prototype may continue, but the corpus remains explicitly provisional.

## Composition

| Category | Items |
|---|---:|
| `negation_function` | 23 |
| `inflection` | 21 |
| `regional` | 16 |
| `ambiguity_context` | 15 |
| `expression` | 15 |
| `general` | 10 |
| **Total** | **100** |

Priority human-review cases: **33**. Outcomes: **99 resolved**, **1 ambiguous**, **0 missing**.

## Priority review cases

These are the cases where a wrong confident translation is most costly. The reviewer records `Correct`, `Acceptable`, `Wrong` or `Unresolved` for each, using the definitions in [ACCEPTANCE.md](ACCEPTANCE.md).

| ID | Sentence | Target | Expected Russian | Outcome |
|---|---|---|---|---|
| C001 | Ayer vino mi amigo. | `vino` | пришёл | resolved |
| C002 | Bebimos vino tinto. | `vino` | вино | resolved |
| C003 | Mi abuela vive aquí. | `abuela` | бабушка | resolved |
| C004 | No tengo tiempo. | `no` | не | resolved |
| C005 | El niño está tranquilo. | `tranquilo` | спокойный | resolved |
| C006 | En Cuba tomamos una guagua. | `guagua` | автобус | resolved |
| C007 | Me senté en un banco del parque. | `banco` | скамейка | resolved |
| C008 | Fui al banco a sacar dinero. | `banco` | банк | resolved |
| C009 | ¿Cómo estás? | `cómo` | как | resolved |
| C010 | Como pan todos los días. | `como` | ем | resolved |
| C011 | El libro está bajo la mesa. | `bajo` | под | resolved |
| C012 | Habla bajo, por favor. | `bajo` | тихо | resolved |
| C013 | La llama del fuego era alta. | `llama` | пламя | resolved |
| C014 | Ella llama a su madre. | `llama` | звонит | resolved |
| C015 | Fui a la escuela. | `fui` | пошёл | resolved |
| C016 | Fui una persona tímida. | `fui` | был | resolved |
| C018 | Nunca bebo café. | `nunca` | никогда | resolved |
| C019 | Tampoco quiero ir. | `tampoco` | тоже не | resolved |
| C020 | Sí, quiero. | `sí` | да | resolved |
| C021 | Si llueve, no salimos. | `si` | если | resolved |
| C025 | El niño comió una manzana. | `comió` | съел | resolved |
| C026 | María abrió la ventana. | `abrió` | открыла | resolved |
| C028 | Las ventanas están abiertas. | `ventanas` | окна | resolved |
| C029 | Cuando era niño, vivía aquí. | `era` | был | resolved |
| C034 | Ellos dijeron la verdad. | `dijeron` | сказали | resolved |
| C044 | Mañana iremos al campo. | `iremos` | поедем | resolved |
| C045 | La niña está tranquila. | `tranquila` | спокойная | resolved |
| C046 | Me di cuenta de que era tarde. | `cuenta` | понял | resolved |
| C047 | Echo de menos a mi familia. | `echo` | скучаю | resolved |
| C048 | Tengo ganas de salir. | `ganas` | хочется | resolved |
| C061 | La guagua pasa cada diez minutos. | `guagua` | автобус | resolved |
| C099 | La ventana está abierta. | `ventana` | окно | resolved |
| C100 | El banco está cerrado. | `banco` | банк | скамейка | ambiguous |

## What is fixed before implementation

- the 100 sentences, target token, expected lemma/POS and expected Russian meaning;
- the category of each item;
- the `expected_outcome` (`resolved` or `ambiguous`);
- the priority-review subset and the review status.

Changes after results are visible require a new corpus version; do not edit expectations to make a run pass.

## What is not fixed
- a human-reviewed final Russian wording for all 100;
- a claim that every expected lemma/POS is already present in a candidate source;
- a claim that the corpus is balanced for general Spanish; it is a targeted INT1 acceptance set.

## Examples that must not regress

- `Ayer vino mi amigo` → `пришёл`, not `вино`.
- `Bebimos vino tinto` → `вино`, not `пришёл`.
- `Mi abuela vive aquí` → `бабушка`, not `дедушка`.
- `No tengo tiempo` → `не`, not `номер`.
- `El niño está tranquilo` → `спокойный`, not a technical verb lemma.
- `En Cuba tomamos una guagua` → `автобус`, not `ребёнок`; if the approved source has no regional sense, show `Missing/Unresolved`, never a false translation.
- `El banco está cerrado` without context → `Ambiguous` (`банк`/`скамейка`).

## Review record

| Field | Value |
|---|---|
| Corpus version | `int1-corpus-1` |
| Initial author | OpenCode agent draft |
| Independent bilingual review | **pending** |
| Priority cases reviewed | 0 / 33 |
| Full corpus reviewed | 0 / 100 |
| Review note | No claim of linguistic certification |
