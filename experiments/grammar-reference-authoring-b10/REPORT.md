# GRAMMAR-REFERENCE-AUTHORING-B10 / FIX-01 — READY FOR TL REVIEW

Base for the fix: `24e74adfb1298ca3c0c2646a0dd216c1b5b3d9dd`
Branch: `task/grammar-reference-authoring-b10`
Scope of this revision: the three items in the TL review (comment 7684414507). Same branch and worktree, sole writer. Only `batch.json`, `source-map.json` and this report changed. All 2 article IDs, 6 claim IDs, 19 fixed Spanish strings and their order, both reference-pair Spanish strings, and all statuses are unchanged. No merge, no Codex, no prior-material edits.

## 1. modal.possibility — actualization

**Function.** The blanket non-assertion is replaced with a scoped statement: in ordinary present-tense uses the modal expresses ability, permission or possibility rather than asserting that the action occurred; in past contexts tense, aspect and interpretation can affect whether the action is understood to have taken place.

**Usage.** Added the original contrast `Podía abrir la puerta con aquella llave` (imperfect, ability reported without asserting that the door was opened) against `Por fin pude abrir la puerta con aquella llave` (simple preterite, success in that context), followed by an explicit statement that this is not a rule that every affirmative preterite entails success. The weather example is now scoped to impersonally constructed meteorological predicates, and the usage states that the absence of an agent does not by itself force an epistemic reading, since a material can be said to be able to withstand pressure.

**Contrast.** The distinction now says the pass signals permission and the sentence conveys it, rather than claiming the utterance itself grants authorization.

**Capacity claim.** Rewritten to the same scope: present-tense non-assertion, then the past-context dependence, then the explicit refusal of a universal preterite rule.

**New support.** Vatrican (2015) was accessible and is now cited for actualization. Read directly as a PDF from the journal: *La modalidad en la gramática: la capacidad en las construcciones saber/poder + infinitivo*, RSEL 45(2), pp. 115–141, §3.3, examples (33)–(35) on p. 132. The passage states that with the imperfect the capacity sits in past time without the action being asserted, that with the simple preterite an implication of realization arises so that a denying continuation is unacceptable, and that this follows from the perfective aspect profiling the end of the capacity. The ledger records that the argument covers the ability reading in main clauses and does not extend to epistemic `poder`, permission readings or other tenses, and does not claim every affirmative preterite entails success.

`ngle-28-6` now lists §28.6a and §28.6w, and §28.6w is cited for the three `poder` readings (capacity, permission, conjecture). The ledger notes explicitly that §28.7i does not establish a simple-infinitive actuality effect: it contrasts compound and simple infinitives with radical and epistemic modals.

**C16.** Still genuinely ambiguous between permission and ability/opportunity, both readings listed, both claims linked, no third reading invented. The span now runs through `a las seis`.

## 2. modal.necessity — function, preterite scope, softened claims

**Function.** Epistemic `tener que` is now in the function, not only in the usage: `deber`, `deber de` and `tener que` can present the speaker's inference, with epistemic `tener que` typically conveying a firmer conclusion.

**Preterite scope.** The realization implication is now scoped to the ordinary affirmative personal reading, and phrased as "in this reading, denying realization is normally contradictory" instead of a universal statement.

**Compliance.** The usage now states outright that neither a duty nor a piece of advice established by the sentence shows on its own that the addressee complies. The advice sentence reads "Debería can express advice in a less categorical form; context matters, and the conditional does not guarantee politeness or compliance."

**weak-duty stays inference.** NGLE §23.15v was read: it contrasts `debieras` and `deberías` in one subordinate construction and concerns the morphological alternation, not a politeness hierarchy. §23.15n describes a conditional of attenuation in polite suggestions but illustrates it with other verbs, and GTG `condicional simple` states the attenuating use and the modal courtesy conditional without naming a `deber` form. So no passage directly classifies `debería`, and the source was added as a precise pointer without reclassifying the claim. The inference step now names all three passages and says exactly what the bounded step is.

**Reference contrast.** The invented "building's routine" is gone. The distinction now says the instruction to hand the keys in before leaving supplies the obligation context and the sentence reports that requirement, and it notes that English *you* is one possible reading of `tienen`, which does not itself identify the addressee since it can also refer to *them*. The English gloss was changed to mark the plural: "You (plural) have to hand the keys in…". The Spanish string is unchanged.

**Case wording.**
- C01: "Tener que presents the delivery as necessary", dropping the literal impossibility of disobedience.
- C05: "Impersonal existential haber has no grammatical subject" instead of "impersonal subject".
- C08: reads as the conditional scope — if you do not want to come, there is no obligation to do so.
- C09: softened to "In this context the natural reading … is prohibition. In other contexts, negated deber can deny the existence of an obligation."
- C10/C11: retain *they* in English and now note the person ambiguity (third person or formal `usted`; `tenía` can be first or third person).
- C15: unchanged in substance, keeps *they* and the non-assertion of the forgotten password.
- C19: "have, possess", with an explicit note that it does not by itself assert legal ownership.

**Spans.** Widened only where the reading depends on surrounding material: C01, C02 (norm phrase), C08 (conditional clause), C11 (denying continuation), C12 (time phrase and operation), C16 (time expression). C03, C04, C06 and C13 keep the modal clause, with the disambiguating material preceding it and described in the explanation; C05, C07, C09, C10, C14, C15 keep the minimum span.

## 3. Ledger and report consistency

- `ngle-28-6` gained §28.6a and §28.6w in its section list, with the §28.6w summary and a limit note.
- `ngle-28-7` now summarises §28.7i with its actual scope: the counterfactual inference belongs to the radical reading with a perfect infinitive, an epistemic modal with a compound infinitive may or may not receive that reading, and simple preterite realization is not established there. The earlier wording that implied a broader nonoccurrence claim is gone.
- New sources `ngle-23-15` and `vatrican-2015` added with precise locators and scoped limits.
- `dpd-haber` is no longer orphaned: it is attached to `personal-obligation` and `deduction`, which are the claims that use the `haber de` recognition boundary.
- The report no longer implies that negation never affects epistemic truth; it does not discuss negation of epistemic claims at all, and the ledger describes §28.7e as concerning the anticipatory-negation phenomenon.

## Counts

- 2 entries, 2 topics, 6 claims: **5 supported, 1 inference** (`weak-duty`).
- 19 cases: 15 linked, 1 ambiguous, 3 negative.
- 9 sources, all `access: "direct"`.

These are recomputed from the files; the status distribution is unchanged from the base commit.

## Claim and variant mapping

| Variant (canonical) | Claim | Status | Sources |
| --- | --- | --- | --- |
| `modal.necessity.personal-obligation` | `personal-obligation` | supported | ngle-28-6, ngle-28-7, dpd-tener, dpd-haber |
| `modal.necessity.deduction` | `deduction` | supported | ngle-28-6, ngle-28-7, gtg-perifrasis-modal, dpd-haber |
| `modal.necessity.weak-duty` | `weak-duty` | inference | ngle-28-6, ngle-23-15, gtg-condicional-simple |
| `modal.possibility.capacity` | `capacity` | supported | ngle-28-6, ngle-28-7, vatrican-2015 |
| `modal.possibility.permission` | `permission` | supported | ngle-28-6, ngle-28-7 |
| `modal.possibility.possibility` | `possibility` | supported | ngle-28-6, ngle-28-7, gtg-perifrasis-modal |

## Fixed cases

All 19 IDs, Spanish strings and order are unchanged from the base commit.

| Case | Status | Link span | Topic | Claims |
| --- | --- | --- | --- | --- |
| P10-C01 | linked | `Tengo que entregar el informe antes del viernes` | modal.necessity | personal-obligation |
| P10-C02 | linked | `Según el reglamento, debemos llevar casco` | modal.necessity | personal-obligation |
| P10-C03 | linked | `deben de dejar sus bicicletas afuera` | modal.necessity | personal-obligation |
| P10-C04 | linked | `deben de estar durmiendo` | modal.necessity | deduction |
| P10-C05 | linked | `debe haber una obra cerca` | modal.necessity | deduction |
| P10-C06 | linked | `tiene que ser Clara` | modal.necessity | deduction |
| P10-C07 | linked | `Deberías descansar` | modal.necessity | weak-duty |
| P10-C08 | linked | `No tienes que venir si no quieres` | modal.necessity | personal-obligation |
| P10-C09 | linked | `No debes tocar` | modal.necessity | personal-obligation |
| P10-C10 | linked | `Tuvo que cancelar` | modal.necessity | personal-obligation |
| P10-C11 | linked | `Tenía que cancelar la cita, pero no lo hizo` | modal.necessity | personal-obligation |
| P10-C12 | linked | `Desde la operación, Marta puede leer sin gafas` | modal.possibility | capacity |
| P10-C13 | linked | `puedes consultar los expedientes` | modal.possibility | permission |
| P10-C14 | linked | `Puede llover` | modal.possibility | possibility |
| P10-C15 | linked | `Puede haber olvidado` | modal.possibility | possibility |
| P10-C16 | ambiguous | `Puedes salir a las seis` | modal.possibility | capacity, permission |
| P10-C17 | negative | `Hay que` | — | — |
| P10-C18 | negative | `El poder` | — | — |
| P10-C19 | negative | `Tengo` | — | — |

## Coverage, reported in three parts

- **Identifier identity.** Each canonical variant has exactly one claim whose ID is the variant's suffix, and each entry's `claim_ids` equals its topic's non-unverified claim set. This is an identity check.
- **Substantive treatment.** Each claim is stated in the learner entry: personal-obligation and the negative asymmetry in the necessity usage; deduction in the function plus the compound-infinitive sentence; weak-duty in the `Debería` sentence; capacity in the present/past scope plus the imperfect/preterite pair; permission in the context sentence and the reference contrast; possibility in the meteorological and compound-infinitive sentences.
- **Case coverage.** All six claims have at least one unambiguous positive occurrence, and both completed topics have one.

Remaining scope, unchanged: `hay que` belongs to `modal.hay-que`; lexical `poder`, non-modal `tener`, requests and suggestions with `poder`, and the wider conditional paradigm are outside these articles.

## Checks run

- `validate_submission` overlay against the frozen v1 `validate.py`, topics map from the v2 inventory, `maps` from this ledger. PASS.
- Exact 19 case IDs, Spanish strings and order; exact 6 claim IDs and variant identity per topic.
- Every span recomputed by `str.find` and asserted `es[start:end] == text`; negative links carry only `start`, `end`, `text`.
- Uniqueness: the 23 core strings against the 178 prior pilot+B05–B09 strings (B08 via `git show af9bef8`). 23 unique, 0 collision. The new original inline pair `Podía abrir la puerta con aquella llave` / `Por fin pude abrir la puerta con aquella llave` was checked against both the prior set and the core set: no collision. Other inline fragments re-checked.
- No source sentences copied; all examples and contrasts are original.

## Source access

RAE pages were read from the official ASALE mirror `temporalweb.asale.org` because `www.rae.es` returns 403 here, each confirmed by body size and JSON-LD `DefinedTerm`. The Vatrican article was read from the publisher itself at `revista.sel.edu.es` (PDF, 33 pages), not from the ASALE mirror or the Academia preprint the TL mentioned; the ledger records the version read, the section (§3.3), the example numbers (33)–(35) and the page (132).

## Status

READY FOR TL REVIEW. Same branch, source-only, no merge.
