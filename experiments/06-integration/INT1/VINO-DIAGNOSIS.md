# INT1 — homograph diagnosis (vino and physical Reader cases)

**Scope:** diagnosis only at the time; the general fix is implemented in 0.3.0
without a `vino → venir` rule. See [FIX-RESULT.md](FIX-RESULT.md).

Evidence: [results/homograph-diagnosis.txt](results/homograph-diagnosis.txt)
(from `HomographDiagnosisTest`, real English pack, no DeepSeek).

## 1. Confirmed `vino` case

Input: `Mateo vino después de desayunar.`

Local candidate set for form `vino` (20 rows):

- 18 `venir/VERB` senses, including `venir/VERB @0 = to come`;
- 1 idiom row (`llamar al pan, pan, y al vino, vino`);
- 1 `vino/NOUN @0 = wine`.

So the needed **candidate is present**. It is not a missing-form or
missing-lemma problem.

Ranking result:

```text
INT1_DIAG_RANK vino chosen=vino/noun:wine alternatives=19
evidence=[dominant source analysis: n/vino]
INT1_DIAG_ANALYSIS vino RESOLVED vino/noun:wine
```

Root cause:

1. The source frequency table has only `vino / n` for the surface form
   (`count=108882`); it has no `venir / v` row. The pack therefore carries
   `frequency_lemma=vino`, `frequency_pos=n` on every `vino` row.
2. `SimpleContextRanker` has a narrow `vino` rule. It recognizes wine phrases
   (`vino tinto`, `el vino`, `bebimos vino`, ...) and a few verb cues
   (`ayer vino`, `vino mi/su/a/de/con/para`). `vino después` matches neither.
3. With no rule match, `dominantAnalysis` treats the source frequency row as a
   strong prior, filters the noun candidates, and `selectPrimary` returns
   `vino/NOUN: wine`.
4. The 18 `venir/VERB` candidates remain alternatives in the ranking but are
   discarded from display because `ReaderController` maps `Resolved` to a
   single-candidate `LookupUi.Success`. The local card therefore shows only
   `wine`.

This is a **general homograph/POS-prior conflict**, not a missing dictionary
entry. A correct general fix would need sentence morphosyntax/POS context (e.g.
a finite-verb reading after a subject), not another word-specific rule.

### Why `came` is not local

The pack's `venir` gloss is `to come`; no `vino` row contains `came`. The local
card maps the dictionary gloss and has no inflection generator. `came` came from
DeepSeek's Clarify response and is not part of local candidates or contextual
ranking.

## 2. Physical Reader cases

| Sentence | Local result | Card | Classification |
|---|---|---|---|
| `Mateo vino después de desayunar.` | Resolved `vino/NOUN: wine` | wine only | **main-value error** |
| `Una mujer habló.` | Ambiguous: woman, wife | woman / wife | card overload; source sense 0 = woman |
| `Sobre la música.` | Ambiguous: music, song, musician | music / song / musician | overload + candidate contamination |
| `El tiempo y la familia.` | Ambiguous: family, family, relative/relation | family + relative/relation (duplicate family collapsed) | card overload; source sense 0 = family |
| `En el parque había niños.` | Ambiguous: park, parking lot, ammo (Mexico) | park / parking lot / ammo | overload + regional sense not downranked |
| `Continuar el paseo juntos.` | Ambiguous: together, joined, next to | together / joined / next to | card overload; source sense 0 = together |
| `Bebimos vino tinto.` | Resolved `vino/NOUN: wine` | wine | correct |

`familia`, `mujer`, `juntos`: the expected main meaning is source sense 0, but
`selectPrimary` deliberately refuses a primary for NOUN/ADJ groups with more
than one distinct translation. The card has no main value; it is a
**presentation/selection-policy overload**, not a wrong Resolved meaning.

`música`: the noun-context branch precedes dominant analysis and collects all
noun candidates across lemmas. The source links `música` to `músico` with an
inflection/form-of relation, so `músico/musician` enters the card. This is
**candidate contamination**, not merely overload.

`parque`: `ammo` is a Mexico-regional sense; the pack stores the region but the
ambiguous card presents it as an equal alternative. The first source sense
`park` is expected.

`familia` has two source senses with the same `family` gloss; the Reader card
deduplicates them by lemma/POS/gloss, but the core still reports three
alternatives.

## 3. What this means for the C metrics

The C numbers (`87/87` Resolved, `0` wrong meaning) are **not** evidence of
user-facing quality:

- English labels are agent drafts;
- the pack was partly selected from dev/holdout target words;
- the physical Reader produced a wrong local meaning for a normal sentence.

The next work should evaluate the whole chain `tap → token → candidates →
selection → Word Card display`; maximizing the old corpus score is not useful.

## 4. Reproduce

```sh
INT1_EN_PACK=core/src/main/assets/int1-english-pack.tsv \
INT1_EN_EXPRESSIONS=core/src/main/assets/int1-english-expressions.tsv \
./gradlew --offline --no-daemon :core:testDebugUnitTest \
  --tests '*HomographDiagnosisTest*' --info
```

The test prints candidate metadata, source frequency prior, ranker evidence and
the final `Resolved/Ambiguous/Missing` state. It makes no network call.
