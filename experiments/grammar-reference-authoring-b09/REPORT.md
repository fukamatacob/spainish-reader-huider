# GRAMMAR-REFERENCE-AUTHORING-B09 — READY FOR TL REVIEW

Base: `4df5e15598b897c0e55e17a3b9d2aa5b5591cb99`
Branch: `task/grammar-reference-authoring-b09`
Scope: 3 articles, 10 claims, 20 fixed cases. Source-only; no merge; catalog, v1 contract and prior accepted materials unchanged.

## What was produced

| File | Content |
| --- | --- |
| `source-map.json` | 9 sources, 3 topics, 10 claims |
| `batch.json` | 3 entries, 20 cases |

`holds.json` was not written: no topic or claim was withheld.

The claim IDs are exactly the suffixes of the ten canonical variant IDs listed in `experiments/grammar-reference-inventory-02/catalog.json` for these three articles, so variant-level coverage is complete by construction. Verified programmatically: for each topic the set `{topic + "." + claim id}` equals the set of `variant_records[].canonical`.

## Topic and variant mapping

### argument.copula — Property or state with ser and estar

| Variant (canonical) | Claim | Status | Sources |
| --- | --- | --- | --- |
| `argument.copula.individual-vs-stage` | `individual-vs-stage` | supported | ngle-37-7, ngle-37-9 |
| `argument.copula.adjective-shift` | `adjective-shift` | supported | ngle-37-9 |
| `argument.copula.identity-predication` | `identity-predication` | supported | ngle-37-7, ngle-37-9 |

Covered: the characterizing/state contrast, the refutation of the permanent/transitory rule (transitory nominal predicates with ser, irreversible state with estar, episodic ser behaviour), the requirement of temporal anchoring for stage predicates, the failure of free alternation, and the `listo` lexical pair with its contextual disambiguation.

Excluded by boundary, as the GO directs: event and entity location (next topic), passive `ser`, participle result states, temporal and deictic formulas, full copular syntax.

### clause.existential — Introducing versus locating an entity

| Variant (canonical) | Claim | Status | Sources |
| --- | --- | --- | --- |
| `clause.existential.existence-vs-location` | `existence-vs-location` | supported | ngle-15-6, ngle-37-8 |
| `clause.existential.event-location` | `event-location` | supported | ngle-37-8 |
| `clause.existential.impersonal-haber` | `impersonal-haber` | supported | dpd-haber, ngle-15-6 |
| `clause.existential.definiteness-restriction` | `definiteness-restriction` | supported | ngle-15-6 |

Covered: presentative `haber` against locative `estar` as a tendency about discourse status rather than a universal definiteness law; `ser` locating events versus `estar` locating persons and material things, including nouns that denote either; singular agreement of existential `haber` with its documented informal plural concord; the definiteness restriction with the exceptions the NGLE passage actually gives (qualitative plurals such as `todas las condiciones`, endophoric phrases licensed by `mismo`).

Excluded by boundary: auxiliary `haber`, `haber que` and `haber de` plus infinitive, possessive `haber`. Those stay with their previously accepted topics.

### argument.experiencer — Experiencer and stimulus roles

| Variant (canonical) | Claim | Status | Sources |
| --- | --- | --- | --- |
| `argument.experiencer.liking` | `liking` | supported | ngle-35-5, ngle-28-1, gtg-experimentante |
| `argument.experiencer.need-or-lack` | `need-or-lack` | inference | ngle-35-5, gtg-experimentante |
| `argument.experiencer.stimulus-vs-experiencer` | `stimulus-vs-experiencer` | supported | ngle-35-5, ngle-28-1, gtg-experimentante |

Covered: dative as experiencer with the liked entity as agreeing subject; the infinitive and finite-clause subject types; the `faltar` frame with the missing entity controlling agreement; the explicit refusal to treat every dative as an experiencer or the `faltar` dative as a person feeling something.

Excluded by boundary: transitive psychological verbs (`asustar`, direct-object `admirar`), `gustar de`, intentional-agent constructions, datives of other semantic classes, and the direct-object clitic system (`clitic.object`), mentioned only as a boundary in the article prose.

### Inference IDs

One bounded inference: `argument.experiencer / need-or-lack`.

The step: NGLE §35.5o lists `faltar` among verbs of *necesidad, adecuación o suficiencia* that take an argumental indirect object and illustrates the class with `Para morir te sobra tiempo`, where the postverbal noun phrase is what the verb agrees with; GTG `experimentante` gives `A esa palabra le falta un acento` as a stative dative construction and states that extending the experiencer label to it is contested. Neither passage states in so many words that the postverbal phrase is the subject and therefore the agreement controller. The bounded step combines the documented agreement with the general subject–verb agreement rule and describes the dative as the participant to whom the lack pertains rather than as an experiencer, since the glossary explicitly leaves that label open.

## Fixed-case accounting

20 cases, exact IDs, strings and order as given. 17 linked, 3 negative, no multiple and no ambiguous.

| Case | Status | Link span | Topic | Claims |
| --- | --- | --- | --- | --- |
| P09-C01 | linked | `Clara es arquitecta` | argument.copula | identity-predication |
| P09-C02 | linked | `es muy tranquila` | argument.copula | individual-vs-stage |
| P09-C03 | linked | `Hoy Elena está muy tranquila` | argument.copula | individual-vs-stage |
| P09-C04 | linked | `es listo` | argument.copula | adjective-shift |
| P09-C05 | linked | `está listo para salir` | argument.copula | adjective-shift |
| P09-C06 | linked | `está muerto` | argument.copula | individual-vs-stage |
| P09-C07 | linked | `Hay dos farmacias` | clause.existential | existence-vs-location, definiteness-restriction |
| P09-C08 | linked | `Las dos farmacias están` | clause.existential | existence-vs-location, definiteness-restriction |
| P09-C09 | linked | `La charla es en la biblioteca` | clause.existential | event-location |
| P09-C10 | linked | `El ponente está en la biblioteca` | clause.existential | event-location |
| P09-C11 | linked | `Había muchas bicicletas` | clause.existential | impersonal-haber |
| P09-C12 | linked | `Habían muchas bicicletas` | clause.existential | impersonal-haber |
| P09-C13 | linked | `A Julia le gusta esta novela` | argument.experiencer | liking |
| P09-C14 | linked | `A Julia le gustan estas novelas` | argument.experiencer | liking |
| P09-C15 | linked | `Me gusta cocinar para mis amigos` | argument.experiencer | stimulus-vs-experiencer |
| P09-C16 | linked | `Nos faltan dos sillas` | argument.experiencer | need-or-lack |
| P09-C17 | linked | `Al contrato le falta una firma` | argument.experiencer | need-or-lack |
| P09-C18 | negative | `Julia lee` | — | — |
| P09-C19 | negative | `Han cerrado` | — | — |
| P09-C20 | negative | `fue cerrada` | — | — |

Every completed topic has at least one unambiguous positive occurrence. Negative links carry only `start`, `end` and `text`.

C12 is treated as a documented informal variant with the same existential meaning, linked positively to `impersonal-haber`; it is not a negative control, and neither the entry nor the case explanation claims anything about the speaker's origin or presents the plural as the formal standard. C17's dative is a contract, and the explanation says so rather than describing an experiencer of a feeling.

## Deterministic checks run

- `validate_submission` overlay against the frozen v1 `validate.py`, with the topics map built from the v2 inventory records for these three IDs and `maps` taken from the new ledger. `validate_catalog` was not called on the v2 inventory. Result: PASS.
- Exact 20 case IDs, Spanish strings and order against the GO list.
- Exact 10 claim IDs, each equal to a canonical variant suffix; entry claim sets equal the non-unverified claim sets of their topics.
- Half-open code-point spans recomputed by `str.find`, each asserted `es[start:end] == text`.
- Negative links asserted to have no `topic` and no `claim_ids`.
- Uniqueness: the 26 new Spanish strings (20 cases + 6 example/contrast) normalized (NFC, casefold, whitespace collapse, trailing `.!?` stripped) against 152 prior strings from pilot and B05–B08, with B08 read via `git show af9bef8:...`. 26 unique, 0 collision. Inline example fragments quoted inside `usage` were checked the same way against the prior set.

Computed counts: 3 entries, 3 topics, 10 claims (9 supported, 1 inference), 20 cases (17 linked, 3 negative), 9 sources, all `access: "direct"`.

## Source access notes

All eight prescribed pages were fetched from the official ASALE mirror `https://temporalweb.asale.org/`, because `www.rae.es` and `dle.rae.es` return 403 to this client. Each page was confirmed by body size and by its JSON-LD `DefinedTerm` block naming the expected section, not by HTTP status alone. The `url` fields record the canonical rae.es address and `retrieved_url` the mirror actually read.

Two points the source text forced into the wording:

- NGLE §37.9m notes that the 'inteligente' sense of `ser listo` is "más usado en España". The entry reports this as a frequency note about the sense, and the case explanations draw no conclusion about anyone's nationality.
- GTG `experimentante` and NGLE §35.5c/§35.5o both label the extension of *experimentador* to stative non-psychological predicates as contested. The `faltar` article therefore avoids the label and describes the dative functionally.

## Status

READY FOR TL REVIEW. No merge, no push to any other branch, no runtime changes.
