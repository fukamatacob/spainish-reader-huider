# GRAMMAR-REFERENCE-AUTHORING-B09 / FIX-01 — READY FOR TL REVIEW

Base for the fix: `61cb4a802d8edb71abfe3b64c08bc4921438af50`
Branch: `task/grammar-reference-authoring-b09`
Scope of this revision: the four items in the TL review (comment 7684006200). No new articles, no new cases, no merge, no changes to catalog, v1 contract or prior accepted materials.

## What changed

1. **argument.copula** — usage rewritten so the rule no longer rests on duration: temporary nominal roles take ser, estar can describe an irreversible state, character adjectives admit estar for one occasion of behaviour, and ser can itself describe particular behaviour toward someone. Added the original illustration `Fue muy amable conmigo durante la visita.` The `listo` illustration is now a same-referent contrast (`Lucía es lista` / `Lucía está lista para el examen`) with the Spain-frequency note about the sense, and the sentence about nominal identity selecting ser was added. C01, C02 and C06 explanations adjusted as requested; C06 no longer generalizes.
2. **clause.existential** — the usage now teaches the distinction instead of merely asserting exceptions: impersonal status, the noun phrase not controlling number, singular finite verb, documented plural concord, and the formal recommendation. C12 states that speakers using the plural may treat the noun phrase as a subject, without claiming the syntax is unchanged. Added one original controlled exception for each side of the definiteness contrast (`Hay las mismas dificultades que antes` for the modifier-licensed definite phrase, `Una de las llaves está en el cajón` for the partitive with estar), the event/object same-noun contrast (`La presentación es en el auditorio` / `La presentación está en la carpeta`), and conversational place identification as a separate limited use. C07/C08 spans now cover the whole clause without the final period, so the location itself is linked; C08 says identifiable rather than already known; C09 no longer forces a temporal reading. The event-location claim states the location rule and explicitly does not assert occurrence, replacing the earlier formulation that attributed that point to the source.
3. **argument.experiencer** — new directly consulted source GTG `sujeto`, which gives `Faltan cubiertos` and `Nos falta tiempo` as postverbal subjects of an unaccusative verb and shows number agreement with the subject. `need-or-lack` is now **supported**, cited to NGLE §35.5o, GTG `experimentante` and GTG `sujeto`, and its wording no longer leans on the single `sobra tiempo` illustration. The learner usage scopes subject types to the ordinary single-clause gustar construction, gives an original finite-clause example (`A Leo le gusta que sus amigos lo visiten`), explains the optional prepositional `a`-phrase as naming the same participant as the clitic rather than being personal `a`, and separates the `faltar` frame with its nonhuman affected entity. C13 rewritten around the co-referential clitic and the singular subject; C15 says the infinitival clause takes singular agreement in this pattern; C18 drops the material word.
4. **Evidence and report** — source summaries paraphrased instead of reproducing the sources' example catalogues; PCIC identified as an Instituto Cervantes resource read directly, distinct from the ASALE mirror used for the RAE pages; the operational limit no longer implies that `haber de` and possessive `haber` are already covered by accepted standalone topics (they are simply outside this batch, and the compound auxiliary and `hay que` are separate inventory topics). Counts and inference IDs below are recomputed from the files.

## Counts

- 3 entries, 3 topics, 10 claims: **10 supported, 0 inference**.
- 20 cases: 17 linked, 3 negative. No multiple, no ambiguous.
- 10 sources, all `access: "direct"`.

## Coverage

Three different things are reported separately, because they are not the same claim:

- **Identifier coverage.** Each of the ten canonical variant IDs in the v2 inventory for these three articles has exactly one claim whose ID is that variant's suffix, and each entry's `claim_ids` equals its topic's non-unverified claim set. This is an identity check, not evidence of explanatory completeness.
- **Substantive coverage.** Each variant is addressed in the learner entry by at least one scoped sentence, and the report maps it below. No variant is left as a bare ID.
- **Case coverage.** All ten claims have at least one positive occurrence among the 20 cases, and every completed topic has an unambiguous positive link.

Remaining scope is recorded in the per-topic `operational_limit` and repeated at the end of this report.

## Variant mapping

### argument.copula

| Variant | Claim | Status | Sources | Where the entry treats it |
| --- | --- | --- | --- | --- |
| `individual-vs-stage` | `individual-vs-stage` | supported | ngle-37-7, ngle-37-9 | function; usage sentences on temporary roles, dead, one-off behaviour, temporal anchoring |
| `adjective-shift` | `adjective-shift` | supported | ngle-37-9 | usage `Lucía es lista` / `Lucía está lista para el examen` |
| `identity-predication` | `identity-predication` | supported | ngle-37-7, ngle-37-9 | function; usage sentence on nominal identity and restricted regional exceptions |

Operational limit: locative predicates, passive `ser`, result participles and temporal or deictic formulas are outside this batch.

### clause.existential

| Variant | Claim | Status | Sources | Where the entry treats it |
| --- | --- | --- | --- | --- |
| `existence-vs-location` | `existence-vs-location` | supported | ngle-15-6, ngle-37-8 | function; usage on the tendency and on locative estar with identifiable referents |
| `event-location` | `event-location` | supported | ngle-37-8 | usage on event nouns with ser, object nouns with estar, and the event/object pair |
| `impersonal-haber` | `impersonal-haber` | supported | dpd-haber, ngle-15-6, gtg-sujeto | usage on impersonality, singular finite verb, documented plural concord |
| `definiteness-restriction` | `definiteness-restriction` | supported | ngle-15-6 | usage on the tendency plus the two controlled exceptions |

Operational limit: the compound-tense auxiliary, `hay que` and the archaic possessive use are outside this batch; the first two are separate inventory topics and are not re-covered here.

### argument.experiencer

| Variant | Claim | Status | Sources | Where the entry treats it |
| --- | --- | --- | --- | --- |
| `liking` | `liking` | supported | ngle-35-5, ngle-28-1, gtg-experimentante | function; usage on agreement with the liked entity |
| `need-or-lack` | `need-or-lack` | supported | ngle-35-5, gtg-experimentante, gtg-sujeto | usage on the separate faltar frame and the nonhuman affected entity |
| `stimulus-vs-experiencer` | `stimulus-vs-experiencer` | supported | ngle-35-5, ngle-28-1, gtg-experimentante | usage on subject types, singular agreement, and the optional `a`-phrase |

Operational limit: transitive psychological verbs in their direct-object pattern, `gustar de`, intentional-agent constructions and other dative classes are outside this batch.

**No inference claims remain.** This is a consequence of the added source, not a target count: GTG `sujeto` states the agreement rule and presents `Faltan cubiertos` and `Nos falta tiempo` as postverbal subjects, which is exactly the link that had previously required a bounded step.

## Fixed-case accounting

| Case | Status | Link span | Topic | Claims |
| --- | --- | --- | --- | --- |
| P09-C01 | linked | `Clara es arquitecta` | argument.copula | identity-predication |
| P09-C02 | linked | `es muy tranquila` | argument.copula | individual-vs-stage |
| P09-C03 | linked | `Hoy Elena está muy tranquila` | argument.copula | individual-vs-stage |
| P09-C04 | linked | `es listo` | argument.copula | adjective-shift |
| P09-C05 | linked | `está listo para salir` | argument.copula | adjective-shift |
| P09-C06 | linked | `está muerto` | argument.copula | individual-vs-stage |
| P09-C07 | linked | `Hay dos farmacias cerca de la estación` | clause.existential | existence-vs-location, definiteness-restriction |
| P09-C08 | linked | `Las dos farmacias están cerca de la estación` | clause.existential | existence-vs-location, definiteness-restriction |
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

All 20 IDs, Spanish strings and their order are unchanged. Negative links carry only `start`, `end` and `text`.

## Checks run on the final files

- `validate_submission` overlay against the frozen v1 `validate.py`, topics map built from the v2 inventory records, `maps` from the new ledger. PASS.
- Exact 20 case IDs, strings and order; exact 10 claim IDs; entry claim sets equal the non-unverified claim sets.
- Every link span recomputed by `str.find` and asserted `es[start:end] == text`, including the widened C07/C08 spans.
- Negative links checked to have no `topic` and no `claim_ids`.
- Uniqueness: 26 core Spanish strings normalized (NFC, casefold, whitespace collapse, trailing punctuation stripped) against 152 prior pilot+B05–B08 strings, with B08 read via `git show af9bef8:...`. 26 unique, 0 collision. The ten inline illustration fragments added in this revision were checked the same way against the prior set and against the core set: no collisions.

The TL's independent JS checks are noted in the review; this report does not restate them as my own verification.

## Source access

All nine RAE pages were fetched from the official ASALE mirror `https://temporalweb.asale.org/`, because `www.rae.es` and `dle.rae.es` return 403 to this client. Each page was confirmed by body size and by its JSON-LD `DefinedTerm` block naming the expected section, not by HTTP status. `url` records the canonical address and `retrieved_url` the mirror actually read. GTG `sujeto` was fetched in this revision and read directly before the claim was reclassified.

PCIC B1–B2 is served by the Instituto Cervantes at `cvc.cervantes.es` and was read directly from there; it is not on the ASALE mirror. It is cited only as curriculum-level evidence that these are intended teaching points, never as grammatical evidence.

NGLE §37.9m's note that the 'clever' sense of `ser listo` is more frequent in Spain is reported in the entry as a fact about the sense, with an explicit statement that no nationality follows from it.

## Status

READY FOR TL REVIEW. Source-only, same branch, no merge.
