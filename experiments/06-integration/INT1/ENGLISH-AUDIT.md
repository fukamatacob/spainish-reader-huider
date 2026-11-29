# INT1 — Spanish → English PoC 02 audit

> **Language direction:** Spanish → English per SPEC v0.22. Russian-primary work
> is archived and is not used as a source or acceptance baseline here.

**Status:** B2 audit, agent-draft labels. Not an independent linguistic review and
not a quality acceptance. Source data is PoC 02 variant A, read-only.

## 1. Method

Inputs:

- 100 Spanish contexts in [corpus-en.tsv](corpus-en.tsv); 30 independent contexts
  in [holdout-en.tsv](holdout-en.tsv).
- English labels authored anew for this audit, not translated from the Russian
  labels.
- PoC 02 `lookup`/form/lemma/sense chain, with the database opened read-only.
- No AI translation, no new dictionary, no contextual selector invented from the
  labels.

For each item the audit records separately:

1. form found;
2. expected lemma found;
3. expected lemma + POS found;
4. expected English meaning present anywhere in candidate senses;
5. expected meaning with the expected POS;
6. top-1 lemma/POS;
7. top-1 lexical meaning;
8. top-1 contextual form (where a source-backed form exists);
9. wrong lemma / wrong sense;
10. ambiguity and missing expected meaning;
11. top-1 gloss readability flags.

The audit output is kept outside Git at:
`ReaderHuider/reviews/ReaderHuider-int1-english-audit-2026-11-28/`.

## 2. Aggregate results

| Metric | Development (100) | Independent holdout (30) |
|---|---:|---:|
| Form found | 100 | 30 |
| Expected lemma found | 84 | 23 |
| Expected lemma + POS found | 80 | 22 |
| Expected meaning anywhere (any POS) | 82 | 22 |
| Expected meaning with expected POS | 78 | 21 |
| Contextual form found in source | 63 | 14 |
| Top-1 lemma/POS correct | 67 | 15 |
| Top-1 lexical meaning correct | 54 | 11 |
| Top-1 contextual form correct | 39 | 6 |
| Wrong lemma selection | 17 | 8 |
| Wrong sense selection | 10 | 3 |
| Wrong selection (lemma or sense) | 27 | 11 |
| Ambiguous candidate/sense list | 98 | 30 |
| Missing expected meaning | 18 | 8 |
| Priority top-1 lexical correct | 15/33 | — |
| Priority wrong selection | 13/33 | — |
| Priority expected meaning present | 29/33 | — |
| Priority missing expected meaning | 4/33 | — |

**Interpretation:** candidate/form availability is above the 50% investigation
threshold (82/100 expected meaning present; 100/100 form row), so B2 does not
stop on coverage alone. But **top-1 selection is only 54/100 lexical and 39/100
contextual**, with 27 wrong selections. This is not sufficient for a user-facing
acceptance claim. The result supports a real contextual selector and source-gloss
curation, not a synthetic pack.

## 3. Priority cases

The table shows the agent-draft expected English, the PoC 02 top-1 candidate and
whether that top-1 is the expected lexical meaning. `PASS` here means only
top-1 lexical meaning; it is not a full card/quality PASS.

| ID | Context | Target | Expected English | PoC 02 top-1 | Top-1 lexical |
|---|---|---|---|---|---|
| C001 | Ayer vino mi amigo. | `vino` | to come | venir/VERB: Senses relating to literal movement. | FAIL/AMB |
| C002 | Bebimos vino tinto. | `vino` | wine | venir/VERB: Senses relating to literal movement. | FAIL/AMB |
| C003 | Mi abuela vive aquí. | `abuela` | grandmother | abuelo/NOUN: grandfather | FAIL/AMB |
| C004 | No tengo tiempo. | `no` | not | número/NOUN: number (counting) | FAIL/AMB |
| C005 | El niño está tranquilo. | `tranquilo` | calm | tranquilar/VERB: to mark with two lines each of the debit and date items of a commercial book, up to where  | FAIL/AMB |
| C006 | En Cuba tomamos una guagua. | `guagua` | bus | guagua/NOUN: baby, infant | FAIL/AMB |
| C007 | Me senté en un banco del parque. | `banco` | bench | banco/NOUN: bank (financial institution) | FAIL/AMB |
| C008 | Fui al banco a sacar dinero. | `banco` | bank | banco/NOUN: bank (financial institution) | PASS |
| C009 | ¿Cómo estás? | `cómo` | how | cómo/ADV: how? | PASS |
| C010 | Como pan todos los días. | `como` | to eat | como/CONJ: as (introducing a basis of comparison or equality) | FAIL/AMB |
| C011 | El libro está bajo la mesa. | `bajo` | under | bajo/ADP: under (in both literal and figurative senses) | PASS |
| C012 | Habla bajo, por favor. | `bajo` | quietly | bajo/ADP: under (in both literal and figurative senses) | FAIL/AMB |
| C013 | La llama del fuego era alta. | `llama` | flame | llamar/VERB: to summon, to call | FAIL/AMB |
| C014 | Ella llama a su madre. | `llama` | to call | llamar/VERB: to summon, to call | PASS |
| C015 | Fui a la escuela. | `fui` | to go | ir/VERB: to go (away from speaker and listener) | PASS |
| C016 | Fui una persona tímida. | `fui` | to be | ir/VERB: to go (away from speaker and listener) | FAIL/AMB |
| C018 | Nunca bebo café. | `nunca` | never | nunca/ADV: never | PASS |
| C019 | Tampoco quiero ir. | `tampoco` | neither | tampoco/ADV: neither; nor; also not | PASS |
| C020 | Sí, quiero. | `sí` | yes | sí/PRON: prepositional form of se | FAIL/AMB |
| C021 | Si llueve, no salimos. | `si` | if | si/CONJ: if, whether | PASS |
| C025 | El niño comió una manzana. | `comió` | to eat | comer/VERB: to eat | PASS |
| C026 | María abrió la ventana. | `abrió` | to open | abrir/VERB: to open, open up | PASS |
| C028 | Las ventanas están abiertas. | `ventanas` | window | ventana/NOUN: window (opening for light and air) | PASS |
| C029 | Cuando era niño, vivía aquí. | `era` | to be | ser/VERB: to be (essentially or identified as) | PASS |
| C034 | Ellos dijeron la verdad. | `dijeron` | to say | decir/VERB: to say, to tell, to name, to mention | PASS |
| C044 | Mañana iremos al campo. | `iremos` | to go | ir/VERB: to go (away from speaker and listener) | PASS |
| C045 | La niña está tranquila. | `tranquila` | calm | tranquilar/VERB: to mark with two lines each of the debit and date items of a commercial book, up to where  | FAIL/AMB |
| C046 | Me di cuenta de que era tarde. | `cuenta` | to realize | cuenta/NOUN: count, tally | FAIL/AMB |
| C047 | Echo de menos a mi familia. | `echo` | to miss | echar/VERB: to throw, toss, cast, jettison (to release an object from one's grasp so that it moves thr | FAIL/AMB |
| C048 | Tengo ganas de salir. | `ganas` | to feel like | ganar/VERB: to gain | FAIL/AMB |
| C061 | La guagua pasa cada diez minutos. | `guagua` | bus | guagua/NOUN: baby, infant | FAIL/AMB |
| C099 | La ventana está abierta. | `ventana` | window | ventana/NOUN: window (opening for light and air) | PASS |
| C100 | El banco está cerrado. | `banco` | bank | bench | banco/NOUN: bank (financial institution) | FAIL/AMB |

## 4. Named cases and why the top-1 is unsafe

- `vino` — `Ayer vino mi amigo`: top-1 is `venir/VERB`, but its first gloss is
  the meta-sense **“Senses relating to literal movement.”**, not a usable
  translation. The form is found and the lemma is right; the expected concise
  meaning (“to come / came”) is missing. `Bebimos vino tinto`: top-1 remains
  `venir`, so the noun “wine” is wrong despite being present later.
- `abuela` — top-1 is `abuelo/NOUN: grandfather`; the correct `abuela:
  grandmother` candidate exists later. This is a wrong lemma selection, not a
  missing form.
- `no` — top-1 is `número/NOUN: number (counting)`; the correct `no/ADV: not`
  exists later, but the expected POS is recorded as `PART`; source/annotation POS
  normalization is a separate issue.
- `tranquila` — top-1 is the technical verb `tranquilar` (“mark with two lines…
  commercial book”); the adjective `tranquilo: calm` exists later.
- `guagua` — top-1 is “baby, infant”; the `bus` sense exists with Caribbean/
  Guatemala regional tags. Context must choose the regional sense; otherwise
  `Ambiguous/Missing`, never baby by default.
- `banco` — one noun candidate has multiple senses: bank, bench, pew. The
  context `Fui al banco a sacar dinero` supports bank; `Me senté en un banco del
  parque` supports bench; `El banco está cerrado` is ambiguous. A candidate-level
  top-1 cannot represent this.
- `como` — top-1 is conjunction “as”; the `comer/VERB: to eat` candidate is
  required for `Como pan todos los días`.
- `bajo` — top-1 is preposition “under”; the adverb “quietly/down” sense is
  required for `Habla bajo`.
- `llama` — top-1 is verb “to call”; the noun “flame” is required for `La llama
  del fuego`.
- `fui` — top-1 is `ir`; `ser` is required for `Fui una persona tímida`.
- Expressions — `darse cuenta de`, `echar de menos`, `tener ganas de`: the
  component `cuenta`/`echo`/`ganas` lookup does not contain the expression
  meaning; they need a minimal expression index or `Missing`, not a literal
  component gloss.

## 5. English gloss readability

- 40/100 development top-1 glosses contain parentheticals or semicolons; many are
  dictionary definitions rather than concise learner translations.
- Meta-senses such as “Senses relating to literal movement” are unusable as a
  card translation.
- Technical/encyclopedic senses exist in the candidate list (for example the
  `tranquilar` commercial-book definition) and can win by source order.
- Some short values are already usable (`window`, `grandmother`, `bank`, `to
  eat`, `to open`), but selecting/shortening them needs curation or a
  source-level gloss strategy. This audit does not use AI to rewrite them.
- The card should distinguish a dictionary lemma (`venir → to come`) from a
  source-backed contextual form (`vino → came`); the PoC 02 source often provides
  only the lemma gloss, so no unconfirmed `came` should be generated.

## 6. Provenance and policy

- PoC 02 variant A was opened read-only; no row or schema was changed.
- Licence/provenance remains unresolved: Kaikki/Wiktionary, Doozan
  allforms/frequency, RAE CREA, Google Ngrams, FreeLing and ignore-list inputs are
  mixed. Do not distribute a derived Language Pack.
- No new source was searched or added.
- English labels and audit are agent drafts; independent review is pending.
- No artificial SQLite-size target is set. A future Language Pack may be a
  separate read-only artifact; optimization is deferred until Android
  measurements and packaging needs are known.

## 7. B2 decision

- **Do not accept the English dictionary yet.**
- Candidate/form coverage is sufficient to continue the technical prototype, but
  the source needs a contextual selector and a curated short-gloss strategy before
  D/user acceptance.
- Use real PoC 02 data, not a synthetic pack. The next B2/C step must show that
  the English card is useful beyond the fixed cases.
- If a later representative check falls below 50% candidate coverage, stop and
  report; do not game the metric with refusals or synthetic entries.

## 8. Reproduction

```sh
python3 experiments/06-integration/INT1/research/english_audit.py \
  --corpus experiments/06-integration/INT1/corpus-en.tsv \
  --poc02-db /path/to/spanish.db \
  --out /tmp/int1-english-audit.tsv
```

The holdout uses the same script with `holdout-en.tsv`; it is not used to tune
the selector.
