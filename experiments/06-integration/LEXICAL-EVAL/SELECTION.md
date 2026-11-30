# Selection record — lexical-eval-dev-v1

Frozen case set: 120 target occurrences (110 single-word, 10 MWE).

This record documents how the development input was selected. It is not a
blind-holdout protocol and does not claim corpus representativeness.

## 1. Source pool

Public-domain source:

> Pedro Antonio de Alarcón, *El sombrero de tres picos* (1874), Spanish
> Wikisource. Author died 1891; work is public domain. Wikisource transcription
> attributed under CC BY-SA 4.0.

Used chapters: IV, V, VI, VII, VIII, IX, X, XI, XII, XIII, XIV, XV, XVI, XVII,
XIX, XX. The exact page URLs, revision IDs, retrieval date and extracted-body
hashes are in `provenance.json`. Chapters not listed there were not part of the
final source selection.

## 2. Eligible sentence rule

A source sentence was eligible when all of the following held:

- 35–350 characters;
- at least 6 word tokens;
- ends with terminal sentence punctuation (`.`, `!`, `?` or `…`);
- contains no chapter header, navigation, metadata or editorial note;
- is a single line after extraction (no embedded newline or tab).

The source pool yielded 431 eligible sentences. Selection used 97 unique
sentences; a sentence may supply more than one target, and each target
occurrence is a separate case with its own span and `case_id`. Twenty sentences
are repeated with different targets, accounting for the 23 extra occurrences.

## 3. Target types

### Single-word types (31)

`molino`, `mujer`, `sombrero`, `tiempo`, `casa`, `molinero`, `hombre`,
`cabeza`, `mundo`, `ciudad`, `cosa`, `dios`, `corregidor`, `obispo`, `hora`,
`voz`, `camino`, `ojos`, `manos`, `vida`, `noche`, `puerta`, `sombra`,
`gusto`, `cosas`, `agua`, `cuerpo`, `historia`, `tierra`, `amor`, `traje`.

### MWE types (10)

`sin embargo`, `por ejemplo`, `en fin`, `por supuesto`, `cerca de`,
`en cambio`, `de repente`, `sin duda`, `por eso`, `delante de`.

## 4. Occurrence counts

| Target | Cases | Target | Cases |
|---|---:|---|---:|
| `molino` | 4 | `mujer` | 4 |
| `sombrero` | 4 | `tiempo` | 4 |
| `casa` | 4 | `molinero` | 4 |
| `hombre` | 4 | `cabeza` | 4 |
| `mundo` | 6 | `ciudad` | 4 |
| `cosa` | 4 | `dios` | 4 |
| `corregidor` | 4 | `obispo` | 4 |
| `hora` | 4 | `voz` | 4 |
| `camino` | 4 | `ojos` | 4 |
| `manos` | 4 | `vida` | 4 |
| `noche` | 4 | `puerta` | 4 |
| `sombra` | 4 | `gusto` | 1 |
| `cosas` | 4 | `agua` | 1 |
| `cuerpo` | 3 | `historia` | 2 |
| `tierra` | 2 | `amor` | 2 |
| `traje` | 1 |  |  |

| MWE | Cases |
|---|---:|
| `sin embargo` | 1 |
| `por ejemplo` | 1 |
| `en fin` | 1 |
| `por supuesto` | 1 |
| `cerca de` | 1 |
| `en cambio` | 1 |
| `de repente` | 1 |
| `sin duda` | 1 |
| `por eso` | 1 |
| `delante de` | 1 |

`mundo` has six cases because deterministic extras were added to reach 110
single-word cases; the other high-frequency types mostly have four.

## 5. Sampling rule

1. Select the first eligible occurrence of each MWE.
2. For a single-word type with four or fewer eligible occurrences, use all of
   them.
3. For a type with more than four eligible occurrences, use the first, the
   one-third, the two-thirds and the last eligible occurrence.
4. If the total is still below 110 single-word cases, add further occurrences
   from a fixed priority list:
   `mundo`, `casa`, `mujer`, `molino`, `corregidor`, `obispo`, `hora`,
   `noche`, `puerta`, `hombre`, `dios`, `vida`, `ojos`, `manos`, `camino`.
5. Sort selected occurrences by chapter order, paragraph index, sentence index
   and target start; assign `LEF-0001` … `LEF-0120` in that order.

The selection was fixed before any dict-xs, Bergamot or other model/dictionary
inference. No model output, old regression target list or INT1 corpus/holdout
was used to choose cases.

## 6. Known limitations

- The set is not balanced across senses or parts of speech.
- It is a development set, not an independent blind holdout.
- Repeated sentences are intentional and disclosed; only the exact target span
  is required to be unique.
- The gold draft is UNREVIEWED; see `REVIEW.md`.
