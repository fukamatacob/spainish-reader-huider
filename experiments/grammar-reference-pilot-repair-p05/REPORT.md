# GRAMMAR-REFERENCE-PILOT-REPAIR-P05 — REPORT (HOLD-RESOLUTION-01)

Status: READY FOR TL REVIEW — P05 partial acceptance and HOLD resolution. `se.affected` was accepted with limitations at P05 (`ebcda04930bacbe33546a6a2cdf0cf82c21b76d6`) and is preserved unchanged. `lex.realize` HOLD is resolved by the TL and repaired per GO issue #142 comment 7719665252. No claim of pilot-wide acceptance is made.

Task: GRAMMAR-REFERENCE-PILOT-REPAIR-P05 / HOLD-RESOLUTION-01. Base for this commit: `ebcda04930bacbe33546a6a2cdf0cf82c21b76d6`. Same branch `task/grammar-reference-pilot-repair-p05` and worktree `ReaderHuider-pilot-repair-p05`. Only the existing four P05 files (`pilot-reference.json`, `pilot-context.json`, `source-map.json`, `REPORT.md`) were modified. Scope: `lex.realize` only; accepted `se.affected` and all previously accepted fields are preserved. No frozen/catalog/queue/schema/validator/runtime edits, no Codex, no paid calls, no credentials, no merge. DLE HTTP 403 and alternative mirrors were **not** retried, per GO.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links; all literal offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (all holds unchanged) |
| Sources | **22** (unchanged; no new source ID added) |

No new Spanish examples; no ES/EN changes; no new word quota; no full corpus uniqueness rerun.

## 2. Exact changes in this commit (recursive diff against P05 `ebcda04`)

Leaf-by-leaf diff: **3 changed leaves in `pilot-reference.json`** (`/entries[8]`: `function`, `usage`, `uncertainty`), **1 in `pilot-context.json`** (`/cases[10]/explanation`, C11), and 12 changed leaves in `source-map.json` (6 on `realize`, 5 on `realize-de`, 1 `sense.claim`). Nothing else differs anywhere.

### `pilot-reference.json` — `lex.realize` (`/entries[8]`)

| Field | Change |
|---|---|
| `function` | Revised TL text: "Darse cuenta de is a fixed expression meaning to notice or realize something. It can also mean to understand something in colloquial usage. Its complement identifies what the person becomes aware of." (records the actual DLE register label). |
| `usage` | Original GO 7719177661 binding text: "The pronominal form varies with the subject, who is the person noticing or understanding. When the content is expressed, darse cuenta takes de before a noun phrase or a clause introduced by que. In careful standard usage, keep de before que. Tener en cuenta is a different expression meaning to take something into account; it does not take de before its que-clause." |
| `uncertainty` | Original GO binding text: "The expression alone does not tell us how the person came to notice or understand something." |

Preserved: `pattern`, `example` (`es`/`en`), `contrast` (`es`/`en`, `distinction`), `claim_ids`.

### `pilot-context.json` — `C11` (`/cases[10]`)

| Field | Change |
|---|---|
| `explanation` | Original GO binding text: "Se dio cuenta means that the manager realized something. The clause introduced by de que identifies what she realized: the padlock did not close properly. Se is part of the fixed pronominal expression, not a separate affected-person dative." |

Preserved: `es`, `en`, `id`, `status`, link span/offsets; all other cases are identical to P05.

### `source-map.json` — `lex.realize`

| Path | Field | Change |
|---|---|---|
| `topics[8]/claims[0]` (`sense`) | `claim` | "Darse cuenta denotes noticing or becoming aware; DLE also records a colloquial sense of understanding." Status `supported` and sources `["realize"]` unchanged. |
| `topics[8]/claims[1]` (`complement`) | — | Claim, status `supported`, sources `["realize-de"]` unchanged. |
| `sources.realize` | `section`, `supports`, `limit`, `access_date`, `retrieved_url`, `provenance` | Updated per TL evidence packet; `url` (`https://dle.rae.es/cuenta`) and `access` (`direct`) preserved. |
| `sources.realize-de` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Updated to the actual executor mirror read and precise §1f; `url` (`https://www.rae.es/dpd/que%C3%ADsmo`) and `access` (`direct`) preserved. |

Exact final source-record text:

- `realize.section`: "DLE 24.ª ed., cuenta¹, darse cuenta de algo 1–2; tener en cuenta 1"
- `realize.url`: "https://dle.rae.es/cuenta"
- `realize.access`: "direct"
- `realize.access_date`: "2026-12-15"
- `realize.retrieved_url`: "https://dle.rae.es/cuenta"
- `realize.provenance`: "TL direct verification; packet in issue #142, P05/HOLD-RESOLUTION-01; executor access blocked (403)."
- `realize.supports`: "TL evidence packet read 2026-12-15 from the official DLE 24th edition, cuenta¹: darse cuenta de algo sense 1 denotes noticing or becoming aware; sense 2 denotes understanding and is explicitly labelled colloquial; tener en cuenta sense 1 denotes bearing in mind or considering."
- `realize.limit`: "The colloquial label applies to sense 2 (understanding), not to the whole expression. The TL retrieved the official DLE page https://dle.rae.es/cuenta as project evidence; the executor received HTTP 403 and did not directly retrieve DLE. The reference does not validate our examples or certify wider coverage."
- `realize-de.section`: "DPD 2.ª ed., queísmo §1f"
- `realize-de.url`: "https://www.rae.es/dpd/que%C3%ADsmo"
- `realize-de.access`: "direct"
- `realize-de.access_date`: "2026-12-15"
- `realize-de.retrieved_url`: "https://temporalweb.asale.org/dpd/que%C3%ADsmo"
- `realize-de.supports`: "§1f lists darse cuenta de algo among verbal locutions that require de and gives Nos dimos cuenta de que era tarde (not Nos dimos cuenta que era tarde); it contrasts caer en la cuenta and darse cuenta, which require de, with tener en cuenta, which does not require the preposition (No tiene en cuenta que nos esforzamos, not No tiene en cuenta de que nos esforzamos). The article presents this as a normative recommendation for careful standard speech, not a claim that queísmo never occurs."
- `realize-de.limit`: "Consult only §1f. The article is a normative usage recommendation (avoiding queísmo in careful speech); it does not claim that queísmo never occurs, give frequency data or validate our examples. The canonical URL is recorded; retrieved_url is the official ASALE mirror actually read by the executor."

## 3. Provenance and TL evidence authorization

- **TL evidence packet (authorized as project evidence):** the TL independently read the official DLE 24th edition `https://dle.rae.es/cuenta`, `cuenta¹`, complex forms `darse cuenta de algo` senses 1–2 and `tener en cuenta` sense 1, on 2026-12-15, and DPD 2nd edition `https://www.rae.es/dpd/que%C3%ADsmo` §1f. The packet states that sense 1 denotes noticing or becoming aware; sense 2 denotes understanding and is explicitly labelled `coloquial`; `tener en cuenta` denotes bearing in mind or considering. The packet consists of TL paraphrases of retrieved dictionary text, not executor retrieval. The TL GO explicitly authorizes TL-supplied directly inspected evidence as project evidence, and `access: "direct"` denotes actual project reviewer access, not necessarily executor access.
- **Executor did not read DLE.** DLE `https://dle.rae.es/cuenta` returned HTTP 403 (Cloudflare) to the executor in initial P05 and was not retried in this resolution, per GO; no alternative or unofficial mirror was used. The `realize` record's `limit` records this, and the new `provenance` field records the TL packet and executor 403.
- **Executor read DPD §1f directly** via the official ASALE temporal mirror `https://temporalweb.asale.org/dpd/que%C3%ADsmo` (HTTP 200). The article defines queísmo and recommends avoiding it "en el habla esmerada"; §1f lists `darse cuenta de algo` among verbal locutions that require `de` (`Nos dimos cuenta de que era tarde`, not `Nos dimos cuenta que era tarde`) and contrasts it with `tener en cuenta`, which does not require the preposition (`No tiene en cuenta que nos esforzamos`, not `No tiene en cuenta de que nos esforzamos`). The `realize-de` record records the canonical URL and the mirror actually read; the wording is normative careful standard usage, not a claim that queísmo never occurs, with no new regional or frequency claims.

## 4. Preserved accepted fields and boundaries

Accepted `se.affected` fields from P05 (entry, C08, ledger, `dative`/`change-state` records) and all P01–P05 accepted fields are unchanged. All ES/EN text, case IDs, order, statuses, links and Unicode offsets are preserved; no new examples.

Boundary notes retained from P05: B33 `se.change-state` (`65bb04f7a1f01b747a98702405873d3259a9b3d4`) distinguishes the subject undergoing change from a backgrounded causing participant and does not imply accident/spontaneity; B19 `se.lexical` (`488a5a1ed87c88d8570e41b129107359035dd45c`) covers the fixed/required pronominal clitic (subject-linked, nonargumental) rather than an independent reflexive reading. `lex.realize` C11's `Se dio cuenta` is aligned with that fixed-expression boundary; B19/B33 articles were not modified and no B19 source was added as a new independent source (no new source IDs).

## 5. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` overlay with actual P05 snapshot maps/topics | **PASS** (returned None) |
| Separate resolver / local map integrity including `unverified` holds: unique IDs, refs resolve to `direct` sources, holds, required fields, https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 22 sources; 20 supported / 8 inference / 2 unverified) |
| Literal Unicode offsets: `es[start:end] == text` for all 18 links | **PASS** |
| Recursive leaf diff vs P05 `ebcda04` | Only the leaves listed in §2; accepted `se.affected`, all other entries/cases/topics/sources unchanged; `realize`/`realize-de` original `url`/`access` preserved |
| Case statuses 13 linked / 1 multiple / 1 ambiguous / 2 negative; claim statuses unchanged | **PASS** |
| Counts: 12 entries / 17 cases / 30 claims / 22 sources | **PASS** |
| REPORT quotes verified against final JSON and GO | **PASS** |
| Global corpus uniqueness rerun / new examples | not run (per GO; ES unchanged, no new examples) |

### CLI historical-manifest limitation (unchanged, reported separately)

The frozen CLI `experiments/grammar-reference-design-01/validate.py` passes its own frozen folder (`Structural PASS: 50 topics, 12 entries, 17 cases, 4 batch specs`, exit 0). On a temporary overlay folder combining the updated P05 snapshot with frozen historical `catalog.json`/`batches.json`, it stops with `Structural rejection: tense.perfective-view: batch/source map mismatch` (exit 1) because historical manifest source-ID lists predate the authorized new source IDs (`past-imperfect`, `conditional-infinitive`, `conditional-47-11l`). Manifest limitation, not overlay failure; frozen files were not modified.

## 6. Gaps and notes for TL

- No independent executor retrieval of DLE; the `realize` record relies on the TL-authorized evidence packet in issue #142 as stated in its `provenance`, `limit` and this report.
- `realize-de` was read by the executor on the official ASALE mirror; `url` remains canonical and `retrieved_url` records the mirror actually read.
- No independent reviewer reread DPD beyond the executor; exact passages are quoted in §3.
- No P06 was started. TL-reported progress is 57/60 and 57/139 pending further acceptance; no pilot-wide acceptance is claimed.
