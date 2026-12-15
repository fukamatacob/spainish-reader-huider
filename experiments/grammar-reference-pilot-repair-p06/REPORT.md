# GRAMMAR-REFERENCE-PILOT-REPAIR-P06 — REPORT

Status: READY FOR TL REVIEW. Scope: `scope.not-all` only. No claim of pilot-wide acceptance.

Task: grammar-reference-pilot-repair-P06. Base: `7014e7603c28fe55db2bf08b7f3d95b51f00bc33` (P05 accepted, TL comment 7719911188). GO: issue #142 comment 7719958813.
Branch: `task/grammar-reference-pilot-repair-p06`. Worktree: `ReaderHuider-pilot-repair-p06`.
Files (new only): `experiments/grammar-reference-pilot-repair-p06/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`, copied from the accepted P05 directory at base. No historical/frozen/catalog/queue/schema/validator/runtime edits, no Codex, no paid calls, no credentials, no merge.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links; all literal Unicode offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (all holds unchanged) |
| Sources | **22** (unchanged; existing `scope` record refreshed) |

No new Spanish examples; no ES/EN changes; no full corpus uniqueness rerun; no new word quota.

## 2. Exact changes (recursive diff against accepted P05 `7014e76`)

Leaf-by-leaf diff: **3 changed leaves in `pilot-reference.json`** (`/entries[10]`: `function`, `usage`, `uncertainty`), **1 in `pilot-context.json`** (`/cases[12]/explanation`, C13), and 8 changed leaves in `source-map.json` (5 on the existing `scope` source record, 2 claim texts, added `inference_step`). Nothing else differs anywhere.

### `pilot-reference.json` — `scope.not-all` (`/entries[10]`)

| Field | Change (exact GO text) |
|---|---|
| `function` | "No todos or no todas denies that the predicate holds for every member of the group. In the examples here, this means at least one member does not meet the stated condition." |
| `usage` | "The usual reading suggests that some members meet the condition and others do not. What is explicitly denied is that every member meets it. The denial of that universal claim does not logically guarantee that any member meets the condition, and it does not give an exact count. A statement with ninguno or ninguna instead explicitly says that no member meets the condition." |
| `uncertainty` | "This explanation concerns contiguous no todos or no todas with a distributive predicate. Other word orders, including todos followed later by no, require separate analysis." |

Preserved: `pattern`, `example` (`es`/`en`), `contrast` (`es`/`en`, `distinction`), `claim_ids`.

### `pilot-context.json` — `C13` (`/cases[12]`)

| Field | Change (exact GO text) |
|---|---|
| `explanation` | "No todos denies that every filing cabinet fits, so at least one does not fit. The usual reading suggests that some fit, but the denial of the universal claim does not logically guarantee this or specify how many fit." |

Preserved: `es`, `en`, `id`, `status`, link span/offsets; all other cases are identical to P05.

### `source-map.json` — `scope.not-all`

| Path | Field | Change |
|---|---|---|
| `topics[10]/claims[0]` (`scope`) | `claim` | "In the contiguous no todos or no todas pattern, negation takes scope over the universal quantifier; this differs from an explicit negative existential such as ninguno or ninguna." Status `supported` and sources `["scope"]` unchanged. |
| `topics[10]/claims[1]` (`implication`) | `claim` | "The ordinary interpretation suggests that some members satisfy the predicate, but negation of the universal proposition alone does not logically entail a positive instance." Status `inference` and sources `["scope"]` unchanged. |
| `topics[10]/claims[1]` (`implication`) | `inference_step` | Added: "NGLE §48.5b establishes wider negation scope and §48.5c describes the ordinary partial reading. For a nonempty group with a distributive predicate, not every member satisfying it entails at least one counterexample; it is logically compatible with zero satisfying members. This is a distinction between the logical content and ordinary interpretation, not a claim that NGLE attests a particular cancellation continuation." |
| `sources.scope` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Updated to the actual passages read; `url` and `access` ("direct") preserved. |

Exact final source-record text:

- `scope.section`: "NGLE §48.5b–c, i–k"
- `scope.url`: "https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/el-%C3%A1mbito-de-la-negaci%C3%B3n-ii-otros-cuantificadores"
- `scope.access`: "direct"
- `scope.access_date`: "2026-12-15"
- `scope.retrieved_url`: "https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/el-%C3%A1mbito-de-la-negaci%C3%B3n-ii-otros-cuantificadores"
- `scope.supports`: "§48.5b states that in contiguous negation patterns no + quantificative expression the linear order gives the quantifier wider negation scope (no > todos). §48.5c describes the ordinary reading of no todos as equivalent to algunos or solo algunos, with an example of no todos pueden permitirse. §48.5i distinguishes denying the universal claim (No visitaron todos los museos, meaning some museums they did not visit) from the negative existential no visitaron ningún museo and from Nadie sabe, and notes that no ... todos does not suggest other scale elements. §48.5j–k discuss discontinuous or non-contiguous todos ... no, external or propositional negation, collective interpretation and exceptions."
- `scope.limit`: "Consult only §48.5b–c, i–k. The passages describe the ordinary partial reading of contiguous no todos and contrast it with negative existentials and discontinuous orders; they do not directly attest an explicit cancellation continuation or assert that a zero-positive continuation is natural, do not equate the ordinary interpretation with purely logical truth conditions, do not give frequency data or validate our examples."

`alternates` and `operational_limit` ("PCIC dedicated anchor unconfirmed; NGLE directly supports scope.") are unchanged.

## 3. Evidence actually read

Fetched `https://temporalweb.asale.org/gram%C3%A1tica/sintaxis/el-%C3%A1mbito-de-la-negaci%C3%B3n-ii-otros-cuantificadores`, HTTP 200, and read **NGLE §48.5b, §48.5c, §48.5i, §48.5j and §48.5k** directly:

- **§48.5b** states that contiguous negation patterns `no + cuantificativo` (such as `no + todos`, `no demasiados`, `no muchos`) disambiguate scope: linear order gives the interpretation `no > cuantificador` (in the example, `no > muchos`). It notes that some quantifiers (cardinals) reject contiguous negation and allow both scope relations with different intonation.
- **§48.5c** states that `no todos` approaches `algunos` or `solo algunos` (`Escribir es también un lujo que no todos pueden permitirse`), and that an added continuation such as `pero no todos, sino únicamente algunos` is redundant because the partial reading is already implicit in the negated segment. This is a partial restatement, not a cancellation continuation asserting zero positive members.
- **§48.5i** states that `todo` tends to fall within the scope of negation: `No visitaron todos los museos` does not mean `No visitaron ningún museo` but `Hubo algunos museos que no visitaron`; `Todo el mundo no sabe hacer eso` / `No todo el mundo sabe hacer eso` alternates with contiguous negation and is closer to `Solo algunos saben hacer eso` than to `Nadie sabe hacer eso`. It notes that negation of `todos` does not suggest other scale elements such as `bastantes` or `muchos`.
- **§48.5j–k** discuss discontinuous/non-contiguous order (`Todos los directivos ... no estaban informados` vs `No todos los directivos ...`), the medieval availability of `todos > no`, external/propositional negation, exceptions with collective interpretation, and show that `todo > no` can occur in exceptions (`En toda esa mañana no hizo nada`).

**Boundary recorded in the source record.** The passages directly support the ordinary partial reading (`no todos` ≈ `algunos`/`solo algunos`), the scope contrast with explicit negative existentials (`ningún museo`, `Nadie`) and the discussion of discontinuous orders. They do **not** directly attest an explicit cancellation continuation or the naturalness of a zero-positive continuation. The formal non-entailment of a positive instance from negating a universal proposition (for a nonempty group with a distributive predicate) is a logical property stated in the claim/inference step, not a source attestation; ordinary interpretation is not equated with purely logical truth conditions. No frequency or dialect claims are made.

## 4. Comparison with accepted B34 `scope.clausal-negation` (`00a5eed839e15285ed9118e01a7d3c0de9a843da`)

B34's accepted `operational_limit` explicitly treats "the not-all quantifier" as a boundary control only, alongside negative concord, additive `no solo ... sino que también` and modal necessity. Its case `P34-C15` (`No todos los cajones estaban vacíos.`) is a `negative` control for `scope.clausal-negation`, with the span `No todos los cajones` and an explanation that rejects the claim that every drawer was empty, notes the ordinary reading implies at least one was not empty, and says this does not mean any drawer was completely full nor establish that any drawer was empty. P06 keeps `scope.not-all` as its own topic (no taxonomy change), edits no B34 file, and aligns the `scope.not-all` wording with that bounded logical distinction.

## 5. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` overlay with actual P06 snapshot maps/topics | **PASS** (returned None) |
| Separate resolver / local map integrity including `unverified` holds: unique IDs, refs resolve to `direct` sources, holds, required fields, https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 22 sources; 20 supported / 8 inference / 2 unverified) |
| Literal Unicode offsets: `es[start:end] == text` for all 18 links | **PASS** |
| Recursive leaf diff vs P05 `7014e76` | Only the leaves listed in §2; all other entries/cases/topics/sources unchanged; `scope.url`/`access` preserved; `operational_limit` unchanged |
| Case statuses 13 linked / 1 multiple / 1 ambiguous / 2 negative; claim statuses unchanged (scope supported, implication inference) | **PASS** |
| Counts: 12 entries / 17 cases / 30 claims / 22 sources | **PASS** |
| REPORT quotes verified against final JSON and NGLE source text | **PASS** |
| Global corpus uniqueness rerun / new examples | not run (per GO; ES unchanged, no new examples) |

### CLI historical-manifest limitation (unchanged, reported separately)

The frozen CLI `experiments/grammar-reference-design-01/validate.py` passes its own frozen folder (`Structural PASS: 50 topics, 12 entries, 17 cases, 4 batch specs`, exit 0). On a temporary overlay folder combining the updated P06 snapshot with frozen historical `catalog.json`/`batches.json`, it stops with `Structural rejection: tense.perfective-view: batch/source map mismatch` (exit 1) because historical manifest source-ID lists predate the authorized new source IDs (`past-imperfect`, `conditional-infinitive`, `conditional-47-11l`). This is a manifest limitation, not an overlay failure; no frozen files were modified.

## 6. Gaps and notes for TL

- No independent reviewer reopened NGLE §48.5 beyond the executor; exact subsections read are listed in §3.
- The claim that the universal denial is logically compatible with zero satisfying members and does not guarantee a positive instance is stated as logical content distinct from the source-described ordinary reading; NGLE §48.5 is not claimed to attest an explicit cancellation continuation.
- No P07 was started. Progress remains 58/60 and 58/139 pending TL acceptance; no pilot-wide acceptance is claimed.
