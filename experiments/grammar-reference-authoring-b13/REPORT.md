# GRAMMAR-REFERENCE-AUTHORING-B13 — REPORT

Batch: B13. Topic: `clause.cause`. Base: `39b52b859d7be82f1f455d844049413e2fef9669` (B12 accepted).
Branch: `task/grammar-reference-authoring-b13`. Worktree: `ReaderHuider-grammar-reference-authoring-b13`.
Files added: `experiments/grammar-reference-authoring-b13/{batch.json,source-map.json,REPORT.md}`. No `holds.json` was needed.
No Codex, no paid API calls, no credentials inspected, no merge, no runtime change, no edit to earlier accepted materials,
the frozen contracts or the validator.

## 1. What was produced

| Item | Count |
|---|---|
| Reference entries | 1 (`clause.cause`) |
| Claim IDs (exactly as assigned) | 4 — `event-cause`, `inference-premise`, `speech-justification`, `rejected-cause` |
| Fixed contextual cases | 15, `P13-C01`…`P13-C15`, exact strings and order |
| Linked / negative cases | 11 / 4 |
| Sources in the ledger | 7, all `access: "direct"`, retrieved 2026-12-14 from the ASALE mirror |
| Entry usage length | 400 words |

Status of the four claims: all four are `supported`. No claim was downgraded, and none was left `unverified`. The count is
what the evidence supports, not a target.

## 2. Reported separately (the three questions TL asked to keep apart)

### 2.1 Identifier coverage
`set(entry.claim_ids)` equals the four non-unverified claim IDs in the ledger, and each claim in `source-map.json` names at
least one source with `supports` text. Identifiers match. This says nothing yet about whether the article explains them.

### 2.2 Substantive treatment
Each of the four claims has a distinct paragraph or clause in the learner article, with an original example:

| Claim | Where in `usage` | Original example |
|---|---|---|
| `event-cause` | paragraph 1 | `No entré porque había perdido la entrada`; `Como hacía frío, encendimos la estufa`; `Hablaba como un profesor` |
| `inference-premise` | paragraph 2 | `La farmacia está cerrada, porque no hay nadie detrás del mostrador` / `porque es domingo` |
| `speech-justification` | paragraph 3 | `Abre la ventana, porque aquí hace mucho calor`; `Ven, que quiero enseñarte algo` |
| `rejected-cause` | paragraph 4 | `No llamé porque me obligaran, sino porque quería saber cómo estabas`; `No llamé porque me quedé sin batería` |

The reference pair in the entry is the original controlled contrast `La puerta está abierta porque el conserje acaba de
entrar` / `La puerta está abierta, porque entra una corriente de aire del pasillo`. Same main clause, same conjunction,
opposite function. It is not the NGLE rain/umbrella pair, the DPD wet-ground pair, or the GTG concert pair.

### 2.3 Case coverage
Each claim is exercised by at least one fixed case: `event-cause` by C01–C03, `inference-premise` by C04–C05,
`speech-justification` by C06–C07, `rejected-cause` by C08–C11. Every case ID appears below.

## 3. Essential qualifications → actual article text

Left column is the TL requirement. Middle column is the field and the exact fragment. Right column says honestly whether
that fragment is a quote of the article or a paraphrase of its effect.

| Requirement | Field and exact fragment | Kind |
|---|---|---|
| Same conjunction serves different functions; choose by relation, not keyword/comma | `usage`: "the same porque serves both, and the relation decides, not a keyword or comma" | quote |
| Punctuation is not a semantic classifier | `usage`: "A comma often marks a postposed clause of this kind, but punctuation alone does not decide" | quote |
| No claim that the stated reason is objectively true | `usage`: "the clause reports the reason given, not whether it is objectively true" | quote |
| Evidence is not proof; conclusion is presented, not asserted | `usage`: "Evidence is grounds, not proof; the speaker presents a conclusion" | quote |
| Indicative is a tendency, not a rule against the subjunctive | `usage`: "a tendency, not a rule" | quote |
| Not every `como` is causal | `usage`: "Not every como is causal: Hablaba como un profesor gives manner" | quote |
| Causal `como` is typically fronted / a background premise | `usage`: "Causal como introduces a background premise, normally before the main clause" | quote |
| `ya que` / `puesto que` / `dado que` are recognition forms with several uses | `usage`: "Ya que, puesto que and dado que have several uses, so the conjunction does not classify meaning" | quote |
| Causal `que` after an imperative | `usage`: "Que after an imperative works the same way: Ven, que quiero enseñarte algo" | quote |
| Inference and speech-justification are related, not a closed taxonomy | `usage`: "Context, not a fixed list, separates it from the inferential use" | quote |
| Subjunctive marks focus under negation, not falsity | `usage`: "it does not make that reason false" | quote |
| No claim about whether anyone pressured the speaker | `usage`: "or say whether anyone pressured the speaker" | quote |
| Real reason may be left unstated | `usage`: "the real reason need not be stated" | quote |
| Negating the action + real reason is a different construction | `usage`: "Contrast No llamé porque me quedé sin batería, which negates the call and gives its actual cause" | quote |
| Indicative can also carry the rejected-reason reading | `usage`: "The indicative can also carry this reading" | quote |
| Mood alone does not settle meaning | `usage`: "mood alone does not settle meaning; no porque and sino make it explicit" | quote |
| Fronted `no porque` + subjunctive denies sufficiency | `usage`: "denies that a reason is sufficient without asserting that the action happened" | quote |
| `por qué` asks a question; `por que` has a selected `por` | `usage`: "accented por qué asks a question; por que has por selected by a verb" | quote |
| Rare purposive `porque` + subjunctive is a separate pattern | `usage`: "older or literary texts, a separate pattern that does not reject a causal reading" | quote |
| Rejected reason is not false, alternative not always named | `usage`: "it does not make that reason false" and "the real reason need not be stated" | quote |

Every row is a literal substring of the learner `usage` field. Nothing in the table depends on the ledger alone. The detailed
source justification lives in `source-map.json` (`supports` and `limit` per source) and is not shown to learners.

None of the following appears in the learner fields: "review", "ledger", "claim", "batch", "TL", "this article", "the entry".

## 4. The fixed cases

| ID | Status | Claim | Note |
|---|---|---|---|
| P13-C01 | linked | `event-cause` | burst pipe causes the closure |
| P13-C02 | linked | `event-cause` | fronted causal `como`; explicitly not every `como` |
| P13-C03 | linked | `event-cause` | cause of non-occurrence; fever reported, not diagnosed |
| P13-C04 | linked | `inference-premise` | voices are grounds, not cause; `debe de` marks inference |
| P13-C05 | linked | `inference-premise` | hot glass is evidence; glass can stay hot |
| P13-C06 | linked | `speech-justification` | `que` after imperative justifies the instruction |
| P13-C07 | linked | `speech-justification` | question as request; clause motivates asking |
| P13-C08 | linked | `rejected-cause` | salary rejected, project named; no claim salary was low |
| P13-C09 | linked | `rejected-cause` | price rejected, need named; no claim about cheap/expensive |
| P13-C10 | linked | `rejected-cause` | anger rejected, appointment named; leaves ordinary reading that the person left |
| P13-C11 | linked | `rejected-cause` | fronted `no porque` denies sufficiency; no claim about arriving or travelling |
| P13-C12 | negative | — | `por qué` interrogative, no causal clause |
| P13-C13 | negative | — | `para que` purpose |
| P13-C14 | negative | — | `como` of manner |
| P13-C15 | negative | — | `esforzarse` selects `por`; selected complement, and the GTG notes cause and purpose converge here |

The four negatives are grammatical and simply outside the topic. Negative links carry only `start`, `end`, `text`.

Spans are Python `str.find` half-open offsets and the validator confirms `es[start:end] == text` for every link. The spans
cover the whole relevant clause, including the preceding question in C07 and the correction clause in C10.

## 5. Uniqueness

The 17 core strings (15 case Spanish strings plus the 2 reference Spanish strings) were normalized with NFC, casefold,
whitespace collapse and trailing `.!?` removal, then compared against 234 prior pilot + B05–B12 strings
(`/tmp/b13_prior_strings.json`, B08 via `git show af9bef818f32afa0c130159db8f394b9f1f58282`). Result: 17 unique, 0 clashes,
and 17 mutually distinct. The 11 inline article examples and the reference contrast were also checked against the prior set
(0 clashes) and against the fetched source text (0 literal matches). Every example in the article and every fixed case is
original.

## 6. Checks run

- `validate_submission` overlay with the v2 topic map: PASS.
- Entry claim set equals the four supported claim IDs: PASS.
- Every topic has one unambiguous `role:match` occurrence: PASS.
- Every negative link has no `topic` and no `claim_ids` key: PASS.
- Span equality for all 15 cases: PASS.
- Case ID uniqueness, status/link agreement, no `readings` on settled cases: PASS.
- Source integrity: all 7 sources have `url`, `retrieved_url`, `section`, `access: "direct"`, `access_date`, `supports`,
  `limit`; every source is cited by at least one claim: PASS.
- 17 core strings unique against 234 prior: PASS.
- Inline examples not repeated from cases or prior material: PASS.
- Qualification audit (section 3): all present.
- Word count: 400.

## 7. Honest limitations

- The ledger's `supports` text paraphrases the NGLE and DPD passages; it does not quote them at length. The Spanish example
  sentences in `supports` are copied from the sources as anchors, and they are not used in the learner fields or in the cases.
- §25.13s allows the indicative with the cause in the scope of negation, and that is stated in the article. The article
  therefore does not present mood as a rule, only as a tendency of the focus construction.
- The rare purposive `porque` + subjunctive (§46.2k–l) is mentioned as a boundary but not taught. Teaching it is out of scope.
- The article does not cover `porqué` as a noun, the full orthography system, causal `por` + infinitive, or standalone `sino`.
- The reference contrast relies on a comma difference plus the reverse-evidence relation. It is one controlled pair, not a
  claim that every inferential clause takes a comma.
- The inferred state in C04 and C05 is presented, not established. Nothing in those explanations asserts it as fact.
