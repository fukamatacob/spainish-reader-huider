# GRAMMAR-REFERENCE-AUTHORING-B10 — READY FOR TL REVIEW

Base: `42108f8aceb57242e4fb7f51fcaca65826641733`
Branch: `task/grammar-reference-authoring-b10`
Worktree: `/Users/gregorymatasov/Open Code Projects/ReaderHuider-grammar-reference-authoring-b10`
Files: `experiments/grammar-reference-authoring-b10/{batch.json,source-map.json,REPORT.md}`. No `holds.json` — nothing was withheld.

## Result

2 articles, 6 claims, 19 fixed cases. 15 linked, 1 ambiguous (P10-C16), 3 negative (P10-C17–C19). 7 sources, all `access: "direct"`. 5 claims supported, 1 inference.

## Claim and variant mapping

### modal.necessity

| Variant (canonical) | Claim | Status | Sources |
| --- | --- | --- | --- |
| `modal.necessity.personal-obligation` | `personal-obligation` | supported | ngle-28-6, ngle-28-7, dpd-tener |
| `modal.necessity.deduction` | `deduction` | supported | ngle-28-6, ngle-28-7, gtg-perifrasis-modal |
| `modal.necessity.weak-duty` | `weak-duty` | inference | ngle-28-6, gtg-condicional-simple |

What each is claimed to do, in the article:

- **personal-obligation.** Tener que as circumstance-imposed necessity, deber as norm-linked duty; the contrast is typical, not a rigid split; present and imperfect alone say nothing about fulfilment, the simple preterite with tener que generally implies it; negated tener que usually removes a necessity while negated deber usually states a prohibition, with context able to reverse either. The entry also notes the haber de obligation value as a recognition boundary (`Hemos de respetar las normas`), with its future and conjectural values mentioned but not taught as a paradigm.
- **deduction.** Deber de as the traditional conjecture form, deber without de widely used the same way, deber de with obligation value documented especially in Mexico and Central America, epistemic tener que as a firmer conclusion rather than proof, and a present epistemic modal with a compound infinitive concerning a prior event.
- **weak-duty.** Debería as an attenuated advice form, with the explicit statement that the conditional has other readings and that no fixed politeness degree follows.

**Inference ID: `modal.necessity / weak-duty`.** NGLE §28.6i says deber + infinitive expresses advice or obligation toward the addressee; §28.6l contrasts its norm-linked obligation with the circumstance-imposed necessity of tener que. GTG `condicional simple` says the conditional appears in constructions that express an order or advice in an attenuated way and that the conditional of modesty occurs with modal verbs, but it illustrates attenuation with a different verb. Neither passage names `debería` as an advice form, so the bounded step is to combine the two documented facts and describe `debería` as an attenuated advice form while keeping the other conditional readings and refusing a fixed politeness degree.

### modal.possibility

| Variant (canonical) | Claim | Status | Sources |
| --- | --- | --- | --- |
| `modal.possibility.capacity` | `capacity` | supported | ngle-28-6, ngle-28-7 |
| `modal.possibility.permission` | `permission` | supported | ngle-28-6, ngle-28-7 |
| `modal.possibility.possibility` | `possibility` | supported | ngle-28-6, ngle-28-7, gtg-perifrasis-modal |

- **capacity.** Ability or enabling circumstances, with no occurrence assertion, and an explicit refusal of any blanket non-occurrence rule since actualization depends on tense, aspect and context.
- **permission.** Authorization from a rule or another person, with negated permission as prohibition, and authority attributed only when context supplies it. NGLE §28.7b states the permission denial explicitly.
- **possibility.** Epistemic poder as possible rather than certain or actual, forced in impersonal contexts, extendable to a prior event with a compound infinitive, with genuine ambiguity preserved where context does not decide.

## Fixed cases

| Case | Status | Link span | Topic | Claims |
| --- | --- | --- | --- | --- |
| P10-C01 | linked | `Tengo que` | modal.necessity | personal-obligation |
| P10-C02 | linked | `debemos llevar casco` | modal.necessity | personal-obligation |
| P10-C03 | linked | `deben de dejar sus bicicletas afuera` | modal.necessity | personal-obligation |
| P10-C04 | linked | `deben de estar durmiendo` | modal.necessity | deduction |
| P10-C05 | linked | `debe haber una obra cerca` | modal.necessity | deduction |
| P10-C06 | linked | `tiene que ser Clara` | modal.necessity | deduction |
| P10-C07 | linked | `Deberías descansar` | modal.necessity | weak-duty |
| P10-C08 | linked | `No tienes que venir` | modal.necessity | personal-obligation |
| P10-C09 | linked | `No debes tocar` | modal.necessity | personal-obligation |
| P10-C10 | linked | `Tuvo que cancelar` | modal.necessity | personal-obligation |
| P10-C11 | linked | `Tenía que cancelar` | modal.necessity | personal-obligation |
| P10-C12 | linked | `puede leer sin gafas` | modal.possibility | capacity |
| P10-C13 | linked | `puedes consultar los expedientes` | modal.possibility | permission |
| P10-C14 | linked | `Puede llover` | modal.possibility | possibility |
| P10-C15 | linked | `Puede haber olvidado` | modal.possibility | possibility |
| P10-C16 | ambiguous | `Puedes salir` | modal.possibility | capacity, permission |
| P10-C17 | negative | `Hay que` | — | — |
| P10-C18 | negative | `El poder` | — | — |
| P10-C19 | negative | `Tengo` | — | — |

Notes on the sensitive cases:

- **C03** is linked to personal-obligation. The explanation says the context (building rules) selects the obligation reading, that obligation with `deber de` is documented mostly in American Spanish, that this is not the recommended formal variant, and that nothing about the speaker's nationality follows.
- **C04/C05/C06** claim only inference. None says the inferred event occurred; C06's explanation says the modal expresses conviction rather than proof of identity.
- **C08/C09** are the negative-contrast pair: absence of necessity against prohibition. C09 says the ordinary reading is prohibition and notes that context decides.
- **C10/C11** are the preterite/imperfect pair. C10's explanation ties realization to the simple preterite and states the form does not specify gender; C11's says the imperfect does not imply fulfilment. English translations use *they* to avoid inventing gender, matching the GO's no-gender-assumption rule.
- **C15** English uses *they* for the same reason and its explanation says the sentence does not claim the password was forgotten.
- **C16** is genuinely ambiguous between permission and ability/opportunity. Both readings are listed, both claims are linked, and no context is invented. The explanation says the sentence alone does not decide.
- **C17–C19** are negative with only `start`, `end` and `text`. C17's explanation explicitly says `hay que` belongs to the accepted impersonal-necessity topic and is outside this batch rather than being a negative control; C18 is the lexical noun; C19 is non-modal `tener`.

## Checks run

- `validate_submission` overlay against the frozen v1 `validate.py`, topics map built from the v2 inventory records for the two IDs, `maps` from this ledger. PASS.
- Exact 19 case IDs, Spanish strings and order.
- Exact 6 claim IDs, and for each topic `{topic + "." + claim id}` equals the set of `variant_records[].canonical`.
- Every span recomputed by `str.find` and asserted `es[start:end] == text`; negative links carry only `start`, `end`, `text`.
- Uniqueness: the 23 core strings (19 cases + 4 reference-pair strings) normalized (NFC, casefold, whitespace collapse, trailing punctuation stripped) against the 178 prior pilot+B05–B09 strings, with B08 from `af9bef8` via `git show`. 23 unique, 0 collision. Inline example fragments quoted in `usage` were checked against both the prior set and the core set.
- No source examples were reproduced: every example and contrast is original, and the ledger paraphrases its sources instead of quoting their example catalogues.

## Source access

All pages were read from the official ASALE mirror `https://temporalweb.asale.org/`, because `www.rae.es` returns 403 to this client. Each was confirmed by body size and by its JSON-LD `DefinedTerm` block naming the expected section, not by HTTP status; `url` records the canonical address and `retrieved_url` the mirror read.

Two access notes, recorded as they are:

- `dpd/deber` is not cited. The GO says it was inaccessible to TL and optional, so no claim rests on it and no direct access is asserted for it.
- For conditional advice the GO's NGLE sections do not state the point. §28.6i covers advice vs conjecture for `deber`, and §28.6m only notes the counterfactual conditional with a compound infinitive. I read GTG `condicional simple`, which does state that the conditional expresses orders or advice in an attenuated way, and cited that instead. Because the formulation still combines two passages rather than following from one sentence, `weak-duty` is marked inference rather than supported.

## Coverage statement

Each of the six canonical variants has one claim with the variant's ID suffix, and each claim is stated in the learner entry and exercised by at least one case. Identifier identity is not presented as evidence of explanatory completeness: the per-claim notes above name what the entry actually says, and the per-topic `operational_limit` records what is left out — `hay que`, lexical `poder`, non-modal `tener`, requests and suggestions with `poder`, and the wider conditional paradigm.

## Status

READY FOR TL REVIEW. Source-only, no merge, no changes to prior materials or contracts.
