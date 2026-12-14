# GRAMMAR-REFERENCE-AUTHORING-B15 — REPORT

Batch: B15. Topic: `preposition.por-para`. Base: `d8929fbb395cbf87c5b2c79d21cc9da0a17d0a8e` (B14 accepted).
Branch: `task/grammar-reference-authoring-b15`. Worktree: `ReaderHuider-grammar-reference-authoring-b15`.
Files added: `experiments/grammar-reference-authoring-b15/{batch.json,source-map.json,REPORT.md}`. No `holds.json`.
No Codex, no paid API calls, no credentials inspected, no merge, no runtime change, no edit to earlier accepted material,
the frozen contracts or the validator.

## 1. What was produced

| Item | Count |
|---|---|
| Reference entries | 1 (`preposition.por-para`) |
| Claim IDs | 3, exactly as assigned |
| Fixed contextual cases | 15, `P15-C01`…`P15-C15`, exact strings and order |
| Linked / negative | 11 / 4 (C12–C15) |
| Sources in the ledger | 3, all `access: "direct"`, retrieved 2026-12-14 |
| Entry usage length | 349 words |

All three claims are `supported`, each directly by the source packet. Nothing was forced.

## 2. Reported separately

### 2.1 Identifier coverage
`entry.claim_ids` equals the three non-unverified claim IDs; each claim cites at least one source. Identifiers match.

### 2.2 Substantive treatment
Each claim has its own paragraph in the learner article with original examples:

| Claim | Where | Original example |
|---|---|---|
| `cause-vs-purpose` | ¶1–2 | `Le dieron una medalla por su valor`; `Ensayó la presentación para corregir los errores`; `Lo guardó por si hacía falta`; `Se mudaron por mejorar su salud`; `Hablaba bajo por no despertar a nadie` |
| `route-vs-goal` | ¶3 | `La furgoneta salió para la estación por el desvío`; `Vive por aquí cerca` |
| `recipient` | ¶4 | `Esta llave es para el conserje`; `No pude ir y firmó por mí`; `Entregué el sobre a Ana para su jefe` |

The reference pair is the original controlled contrast `Renunció al viaje por el cansancio acumulado` vs `Renunció al viaje
para descansar una semana` — same main action, reason vs intended purpose. Neither is a fixed case.

### 2.3 Case coverage
`cause-vs-purpose`: C01–C04. `route-vs-goal`: C05–C07. `recipient`: C08–C11. Every claim is exercised by at least one
positive case.

## 3. Essential qualifications → actual article text

Every fragment is a literal substring of the learner `usage` (verified by substring test), so the label is "quote"
throughout. Source discussion stays in `source-map.json`.

| Requirement | Exact fragment in `usage` | Kind |
|---|---|---|
| Organize by relation, not English 'for' | "best learned by the relation they mark, not by translating English 'for'" | quote |
| Por gives reason | "Por can give the reason for an action" | quote |
| Para gives intended purpose | "Para can give an intended purpose" | quote |
| Not an absolute past/future test | "that is not a past/future test" | quote |
| Anticipation can motivate | "anticipating something can be a reason" | quote |
| Intention can be a reason | "wanting something can be one" | quote |
| Purpose does not guarantee success | "Purpose does not guarantee success" | quote |
| Por prospective aim with negated infinitive | "With a negated infinitive, por often gives a prospective aim" | quote |
| Near interchangeability | "nearly interchangeable" | quote |
| No mechanical rule | "no mechanical rule says por is always cause and para always purpose" | quote |
| Por = path | "por can mark the path crossed" | quote |
| Para = direction/destination | "para the direction or intended destination" | quote |
| Neither asserts arrival | "Neither guarantees arrival" | quote |
| Same sentence, both roles | "one sentence can carry both" | quote |
| Approximate location boundary | "Por also marks approximate location without motion" / "not proof that every por + place means transit" | quote |
| Para not only directional | "Para is not directional in all its uses" | quote |
| Intended recipient / beneficiary / use | "para usually identifies an intended recipient, beneficiary or use" | quote |
| No transfer or ownership | "does not mean it was handed over, that it is now his" | quote |
| Para not an indirect object | "or that para marks an indirect object" | quote |
| Por + person: motive / substitution / interest | "Por with a person can instead give a motive, or mark substitution or acting in someone's interest" | quote |
| Actual dative vs intended beneficiary in one sentence | "a Ana is the actual receiver and para su jefe the intended" | quote |
| Recipient vs beneficiary not identical | "Recipient and beneficiary are related but not the same role" | quote |
| Other uses acknowledged as outside | "Price (Lo vendió por poco), means (por correo), agent" | quote |

The learner fields contain none of: "ledger", "review", "claim", "batch", "TL", "this article".

## 4. The fixed cases

| ID | Status | Claim | Note |
|---|---|---|---|
| P15-C01 | linked | cause-vs-purpose | reason for suspension; no extra detail asserted |
| P15-C02 | linked | cause-vs-purpose | reason for congratulation; ordinary reading of the solver |
| P15-C03 | linked | cause-vs-purpose | purpose; no claim the traffic was avoided |
| P15-C04 | linked | cause-vs-purpose | prospective motive with negated infinitive; `para` possible, stated |
| P15-C05 | linked | route-vs-goal | route through the centre, not destination |
| P15-C06 | linked | route-vs-goal | direction, not arrival |
| P15-C07 | linked | route-vs-goal | one link spanning both phrases; no arrival claim |
| P15-C08 | linked | recipient | intended recipient, not receipt |
| P15-C09 | linked | recipient | beneficiary; no claim the soup was eaten |
| P15-C10 | linked | recipient | whole two-sentence context; `por ella` on-behalf/substitution left contextual; no invented authority |
| P15-C11 | linked | recipient | whole sentence; `a Elena`/`le` actual receiver vs `para su hermano` intended |
| P15-C12 | negative | — | price |
| P15-C13 | negative | — | means/channel |
| P15-C14 | negative | — | passive agent |
| P15-C15 | negative | — | temporal target |

Negatives are grammatical and outside the three relations. Negative links carry only `start`, `end`, `text`. Spans are
Python `str.find` half-open offsets, validated against each case string; C07/C10/C11 cover the whole relevant context.

## 5. Uniqueness

17 core strings (15 cases + 2 reference strings) checked against 270 prior pilot+B05–B14 strings (B08 via
`git show af9bef818f32afa0c130159db8f394b9f1f58282`). Result: 17 unique and mutually distinct. The 14 inline article
examples and the reference pair show no literal match against the prior set or the fetched sources.

## 6. Checks run

- `validate_submission` overlay with v2 topic map: PASS.
- Entry claim set equals the three supported IDs; every claim exercised: PASS.
- Negative links have no `topic` and no `claim_ids`: PASS.
- Span equality for all 15 cases; IDs and order exact; 11/4 counts: PASS.
- Source integrity (3 sources, all required fields, all cited): PASS.
- 17 core strings unique vs 270 prior: PASS.
- Inline examples independent of cases, prior material and sources: PASS.
- Ledger copy check: longest shared run with a source is 2 words ("in a"); no source sentence reproduced. PASS.
- Qualification audit (section 3): all present.
- Word count: 349.

## 7. Honest limitations

- `cause-vs-purpose` overlap is supported by NGLE §46.1d and §29.8n; the article states it in the learner text rather than
  implying a clean split.
- `route-vs-goal` rests on §29.8o (path and approximate location) and §29.8k (destination); only §29.5j is cross-referenced
  in the source, and it was read in the §29.8o summary rather than as a separate page.
- `recipient` rests on GTG `destinatario` for the recipient/beneficiary split and on §29.8r/§29.8ñ for the por + person
  contrasts. The GTG entry says nothing about por, so that half of the contrast is NGLE-only.
- The article does not treat price, means, agent, deadline, degree, distributive or substitutive uses beyond naming them as
  outside scope; it does not reauthor `porque` / `para que` clause topics from B13/B14.
- C10's on-behalf reading is left contextual deliberately; the explanation does not choose between substitution and acting
  for someone's sake.
