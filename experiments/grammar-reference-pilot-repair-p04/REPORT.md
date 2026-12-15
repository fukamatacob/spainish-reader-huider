# GRAMMAR-REFERENCE-PILOT-REPAIR-P04 — REPORT (HOLD-RESOLUTION-01)

Status: READY FOR TL REVIEW — P04 partial acceptance and HOLD resolution. `tense.perfective-view` was accepted with limitations at P04 (`73e5558ce68ea8428c6885b7e2e4ed601305efa2`) and is preserved unchanged. `condition.de-inf` HOLD is resolved by the TL and repaired per GO issue #142 comment 7718895181. No claim of pilot-wide acceptance is made.

Task: GRAMMAR-REFERENCE-PILOT-REPAIR-P04 / HOLD-RESOLUTION-01. Base for this commit: `73e5558ce68ea8428c6885b7e2e4ed601305efa2`. Same branch `task/grammar-reference-pilot-repair-p04` and worktree `ReaderHuider-pilot-repair-p04`. Only the existing four P04 files (`pilot-reference.json`, `pilot-context.json`, `source-map.json`, `REPORT.md`) were modified. Scope: `condition.de-inf` only; accepted `tense.perfective-view` and all prior accepted P01–P04 fields are preserved. No catalog/queue/schema/validator/frozen-file edits, no Codex, no paid calls, no credentials, no merge, no runtime changes.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links; all literal offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (all holds unchanged) |
| Sources | **22**: 20 in P04 (19 original + `past-imperfect`) + 2 new direct records `conditional-infinitive` and `conditional-47-11l` |

No new Spanish illustrations; no ES changes; no full corpus uniqueness rerun; no new word quota.

## 2. Exact changes in this commit (recursive diff against P04 `73e5558`)

Leaf-by-leaf diff: **3 changed leaves in `pilot-reference.json`** (`/entries[9]`: `function`, `usage`, `uncertainty`), **1 in `pilot-context.json`** (`/cases[11]/explanation`, C12), and in `source-map.json` 10 metadata leaves on `conditional`/`conditional-alt`, the two added source records, and claim source-ref lists plus the `time` claim text and `inference_step` (16 changed leaves total in `source-map.json`). Nothing else differs anywhere.

### `pilot-reference.json` — `condition.de-inf` (`/entries[9]`)

| Field | Change (exact GO text) |
|---|---|
| `function` | "In a conditional construction, de + infinitive can express a condition on which the main clause depends. With de haber + participle, the construction can present a counterfactual alternative to what happened." |
| `usage` | "The conditional meaning comes from the construction, not from de in every use. A simple infinitive can introduce an open future condition or an unreal alternative, depending on the main clause and context. In the conditional pattern with de haber + participle illustrated here, the compound infinitive presents an earlier counterfactual condition: the speaker takes the opposite of that condition as given. The main clause describes the consequence under that alternative. Read both clauses together; do not infer that the consequence actually happened." |
| `uncertainty` | "A simple infinitive does not by itself distinguish an open condition from an unreal alternative. In the counterfactual pattern illustrated here, the opposite of the condition is taken as given, but the sentence does not independently verify events or establish the actual outcome." |

Preserved: `pattern`, `example` (`es`/`en`), `contrast` (`es`/`en`, `distinction`), `claim_ids`.

### `pilot-context.json` — `C12` (`/cases[11]`)

| Field | Change (exact GO text) |
|---|---|
| `explanation` | "De haber olido el humo presents a counterfactual earlier condition: the speakers take it as given that they did not smell the smoke. Habríamos salido describes the exit under that alternative. The sentence does not establish whether they actually left by some other means or for another reason." |

Preserved: `es`, `en`, `id`, `status`, link span and offsets; all other cases are identical to P04.

### `source-map.json` — `condition.de-inf`

| Path | Field | Change |
|---|---|---|
| `topics[9]/claims[0]` (`conditional`) | `sources` | Now `["conditional","conditional-alt","conditional-infinitive","conditional-47-11l"]`; claim "De with infinitive can introduce a nonfinite condition." and status `supported` unchanged. |
| `topics[9]/claims[1]` (`time`) | `claim` | "In this conditional construction, the simple infinitive receives its temporal interpretation from the main clause and can be prospective or retrospective. NGLE §26.13ñ describes de with the compound infinitive as counterfactual, with the opposite of the condition taken as given." |
| `topics[9]/claims[1]` (`time`) | `inference_step` | Added: "NGLE §26.13ñ distinguishes the context-dependent temporal interpretation of the simple infinitive from the counterfactual interpretation of conditional de with compound infinitive. Applying that account to the existing pair and C12, avisaré supports an open future reading, while de haber visto and de haber olido with conditional-perfect main clauses present earlier counterfactual alternatives. This is a reading of the conditional, not independent evidence about actual events." |
| `topics[9]/claims[1]` (`time`) | `sources` | Now `["conditional","conditional-infinitive","conditional-47-11l"]`; status stays `inference` (not promoted). |
| `sources.conditional` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Refreshed; `url`/`access` ("direct") preserved. |
| `sources.conditional-alt` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Refreshed; `url`/`access` ("direct") preserved. |
| `sources.conditional-infinitive` | new direct record | `section` `NGLE §26.13ñ`; mirror URL recorded; `access` direct; `access_date` `2026-12-15`. |
| `sources.conditional-47-11l` | new direct record | `section` `NGLE §47.11l`; mirror URL recorded; `access` direct; `access_date` `2026-12-15`. |

`alternates` and `operational_limit` ("Hypothetical and counterfactual readings require context.") unchanged.

Exact final source-record text:

- `conditional.section`: "NGLE §26.11a"
- `conditional.supports`: "§26.11a classifies substantival infinitive clauses and notes that the preposition de with conditional value (de haberlo sabido yo) is considered conjunctive and is analyzed in §47.11l; category analysis is not the reader explanation."
- `conditional.limit`: "Consult only §26.11a. The passage cross-references §47.11l; it does not itself describe anteriority, counterfactuality or the simple-infinitive pattern, give frequency data or validate our examples."
- `conditional-alt.section`: "GTG, conjunción condicional"
- `conditional-alt.supports`: "Defines the conditional conjunction and states that the construction < de + infinitivo> has conditional meaning, as in De venir Juan, vendrá el lunes; notes that it is controversial whether de is a preposition in these cases because the infinitive does not alternate with a finite que-clause, pronoun or nominal phrase; gives the simple-infinitive example and its future main clause."
- `conditional-alt.limit`: "Consult only the GTG entry 'conjunción condicional'. It discusses simple de + infinitive and the category controversy; it does not discuss compound infinitives, anteriority or counterfactuality, give frequency data or validate our examples."
- `conditional-infinitive.section`: "NGLE §26.13ñ"
- `conditional-infinitive.supports`: "§26.13ñ states that the temporal interpretation of the conditional infinitive depends on the main clause and can be prospective (De enterarme, te avisaré) or retrospective (De seguir allí, nos habrían matado); that when de is constructed with a compound infinitive in this conditional pattern (de haberlo sabido yo), it acquires the irreal interpretation of counterfactual constructions, which presuppose the state of affairs contrary to what they express (si lo hubiera sabido implies 'No lo sabía'); and that the construction admits compound tenses, auxiliaries, negation, passives and other properties of full verb groups. It refers the de+infinitive conditional construction to §47.11l and notes the debate over whether de is a preposition or conjunction."
- `conditional-infinitive.limit`: "Consult only §26.13ñ. The passage describes the conditional de + infinitive construction, simple and compound; its counterfactual statement concerns de with the compound infinitive in this construction, not compound infinitives or de in other uses, and it does not give frequency data or validate our examples."
- `conditional-47-11l.section`: "NGLE §47.11l"
- `conditional-47-11l.supports`: "§47.11l states that the schemes de + infinitive, para + infinitive and a + infinitive form conditional protases placed before their apodoses; gives simple-infinitive examples such as De venir, vendría a las cinco and compound-infinitive examples such as De haberlo sabido, te habría avisado, and directs the de + infinitive pattern to §26.13ñ."
- `conditional-47-11l.limit`: "Consult only §47.11l. The passage lists conditional protasis patterns and examples; it does not state a general rule about anteriority or counterfactuality, give frequency data or validate our examples."

All four records use `access: "direct"`, `access_date: "2026-12-15"`, and `retrieved_url` equal to their recorded mirror `url`.

## 3. Evidence read and HOLD resolution

The following primary sources were read directly from the temporalweb mirror (HTTP 200) in P04 and re-used here; no new contradiction with the resolved TL wording was found:

- **NGLE §26.11a** (`temporalweb.asale.org/gramática/sintaxis/el-infinitivo-en-las-oraciones-sustantivas`): classifies substantival infinitive clauses; notes that the preposition de with conditional value (`de haberlo sabido yo`) is considered conjunctive and analyzed in §47.11l.
- **NGLE §47.11l** (`temporalweb.asale.org/gramática/sintaxis/otras-construcciones-de-sentido-condicional`): `de + infinitivo`, `para + infinitivo` and `a + infinitivo` form conditional protases before their apodoses; examples include `De venir, vendría a las cinco` and compound `De haberlo sabido, te habría avisado`; refers `de + infinitivo` to §26.13ñ.
- **GTG "conjunción condicional"** (`temporalweb.asale.org/gtg/conjunción-condicional`): the construction `< de + infinitivo>` has conditional meaning (`De venir Juan, vendrá el lunes`); controversy over whether de is a preposition or conjunction because the infinitive does not alternate with a finite que-clause, pronoun or nominal phrase.
- **NGLE §26.13ñ** (`temporalweb.asale.org/gramática/sintaxis/el-infinitivo-y-las-partículas`): temporal interpretation of the conditional infinitive depends on the main clause, prospective (`De enterarme, te avisaré`) or retrospective (`De seguir allí, nos habrían matado`); with a compound infinitive in this conditional pattern (`de haberlo sabido yo`) it acquires the irreal interpretation of counterfactual constructions, which presuppose the contrary state of affairs (`si lo hubiera sabido` implies `No lo sabía`); the construction admits compound tenses, auxiliaries, negation, passives and other properties of full verb groups; refers the conditional construction to §47.11l and notes the category debate.

Resolution: the P04 HOLD was valid — TL confirmed the explicit counterfactual reading of conditional `de` + compound infinitive in §26.13ñ and that the original P04 GO had overgeneralized compound-infinitive semantics. The new exact wording in §2 above matches the passage: the simple infinitive is prospective or retrospective depending on the main clause, while the compound infinitive in this conditional pattern receives the counterfactual interpretation. The updated source `limit` fields explicitly distinguish the conditional pattern from other uses of compound infinitive or `de`; no universal claims beyond the passage, no new examples, and the time claim remains `inference` (application to the existing local examples, not promoted). No second HOLD was needed.

## 4. Preserved accepted P04 (`tense.perfective-view`) and earlier fields

The accepted P04 repair of `tense.perfective-view` is unchanged in this commit: entry `usage`/`uncertainty`, C09 `en`/`explanation`, `achievement` claim/`inference_step`/sources `["past","past-imperfect"]`, `past` record metadata and the justified `past-imperfect` record all remain as accepted. All P01–P03 fields remain preserved. All other cases, entries, topics, claims and sources are identical to P04 `73e5558`.

## 5. Comparisons with accepted B07, B12 and B11 (no rewriting of those articles)

- **B07** (`tense.imperfect-view` etc.): separates imperfect internal-course/background viewpoint and habitual readings from the preterite's bounded whole; bounded presentation is not the same as lexical completion, with predicate-specific exceptions. P04 `tense.perfective-view` aligns with those distinctions and is unchanged.
- **B12** (`aspect.progressive`): `estar + gerundio` presents an event's internal course; "A bounded interval is not an achieved goal"; viewpoint, lexical endpoint, completion of an episode and accomplishment of a separate goal remain distinct. P04 keeps the same separation for `tense.perfective-view`; B12 is untouched.
- **B11** (`condition.si`, `129a33aabc58b22479b723e6a729c1e60b3daba6`): finite `si` conditions separate condition from consequence and polarity from actuality; its `operational_limit` places `de + infinitive` conditions outside its scope. HOLD-RESOLUTION handles `condition.de-inf` independently; no finite-`si` mood rules are imported.

## 6. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` overlay (maps/topics from P04 source map, `expected = set(topics)`) | **PASS** (returned None) |
| Separate source resolver / local map integrity: unique topic/claim IDs, all refs resolve to direct sources, `unverified` holds, required source fields, https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 22 sources; 20 supported / 8 inference / 2 unverified) |
| Literal offsets: `es[start:end] == text` for all 18 links | **PASS** |
| Recursive leaf diff vs P04 `73e5558` | Only the leaves listed in §2; accepted `tense.perfective-view`, `past`, `past-imperfect`, C12 non-explanation fields, and all other cases/entries/topics/sources unchanged |
| Case statuses 13 linked / 1 multiple / 1 ambiguous / 2 negative; claim statuses unchanged (conditional supported, time inference) | **PASS** |
| REPORT quotes verified against final JSON, GO and source extracts | **PASS** |
| Global uniqueness audit of unchanged ES / new Spanish illustrations | not rerun (per GO; ES unchanged, no new illustrations) |

### CLI historical-manifest limitation (reported separately)

The frozen CLI `experiments/grammar-reference-design-01/validate.py` runs its own frozen folder by default and passes there (`Structural PASS: 50 topics, 12 entries, 17 cases, 4 batch specs`, exit 0). When pointed at a temporary overlay folder containing the updated P04 snapshot plus the frozen historical `catalog.json`/`batches.json`, it stops with `Structural rejection: tense.perfective-view: batch/source map mismatch` (exit 1) because the historical manifest's catalog/batches source-ID lists predate the authorized new direct source IDs (`past-imperfect`, `conditional-infinitive`, `conditional-47-11l`). This is a manifest limitation, not an overlay failure: the frozen `validate_submission` function called directly with the P04 topics/maps passes (None), and the separate resolver passes. Frozen files were not modified.

## 7. Gaps and notes for TL

- No independent reviewer reread the passages beyond the executor; exact ranges read are listed in §3.
- No P05 was started. TL-reported progress is 55/60 and 55/139 pending further acceptance; no pilot-wide acceptance is claimed.
