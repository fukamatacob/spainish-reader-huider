# GRAMMAR-REFERENCE-PILOT-REPAIR-P05 — REPORT

Status: READY FOR TL REVIEW, with **HOLD on `lex.realize`** (DLE page unreadable from this environment) and `se.affected` repaired. No claim of pilot-wide acceptance.

Task: grammar-reference-pilot-repair-P05. Base: `54577657223536ba150114696394a819f59a87e7` (P04 accepted, TL comment 7719144355). GO: issue #142 comment 7719177661.
Branch: `task/grammar-reference-pilot-repair-p05`. Worktree: `ReaderHuider-pilot-repair-p05`.
Files (new only): `experiments/grammar-reference-pilot-repair-p05/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`, copied from the accepted P04 directory at base. No Codex, no paid calls, no credentials, no merge, no runtime or frozen-file edits.

Scope: `se.affected` and `lex.realize` only. `se.affected` was repaired; `lex.realize` is held unchanged pending TL decision because the essential DLE evidence could not be read (see §4).

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links; all literal offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (holds unchanged) |
| Sources | **22** (unchanged from P04; no new source record added) |

No new Spanish illustrations; no ES changes; no full corpus uniqueness rerun; no new word quota.

## 2. Exact changes (recursive diff against accepted P04 `5457765`)

Leaf-by-leaf diff: **3 changed leaves in `pilot-reference.json`** (`/entries[5]`: `function`, `usage`, `uncertainty`), **1 in `pilot-context.json`** (`/cases[7]/explanation`, C08), and 11 changed leaves in `source-map.json` (4 on `dative`, 5 on `change-state`, plus `entailment` `claim` and added `inference_step`). Nothing else differs anywhere.

### `pilot-reference.json` — `se.affected` (`/entries[5]`)

| Field | Change (exact GO text) |
|---|---|
| `function` | "In this pronominal change-of-state pattern, the thing that undergoes the change is the grammatical subject. A separate dative pronoun can indicate a person or group affected by what happens. Se is part of the pronominal verb construction; it does not identify that affected participant." |
| `usage` | "In the projector example, nos indicates that the breakdown affects us. The same change can be described without the dative. Depending on context, a dative may also suggest a possessive relationship, but affectedness does not by itself establish ownership. Neither the pronominal construction nor the dative identifies a cause, establishes that the event was accidental, or determines who was responsible." |
| `uncertainty` | "The nature of the participant's involvement, any possessive relationship and the cause of the change depend on context." |

Preserved: `pattern`, `example` (`es`/`en`), `contrast` (`es`/`en`, `distinction`), `claim_ids`.

### `pilot-context.json` — `C08` (`/cases[7]`)

| Field | Change (exact GO text) |
|---|---|
| `explanation` | "Dos baldosas del museo is the plural subject, as shown by agrietaron. Se belongs to the pronominal change-of-state construction; nos marks the group affected by the cracking. The sentence does not establish that the tiles belonged to us, that we caused the damage, or that it was accidental." |

Preserved: `es`, `en`, `id`, `status`, link span and offsets. All other cases unchanged.

### `source-map.json` — `se.affected`

| Path | Field | Change |
|---|---|---|
| `topics[5]/claims[2]` (`entailment`) | `claim` | "In the demonstrated change-of-state examples, affectedness does not establish ownership, accident, cause or responsibility." |
| `topics[5]/claims[2]` (`entailment`) | `inference_step` | Added: "The pronominal intransitive construction presents the changed entity as subject, while the separate dative adds an affected participant. Neither grammatical role specifies the relation of ownership or the circumstances causing the change in these examples." |
| `topics[5]/claims[0]` (`dative`) | — | Claim, status `supported`, sources `["dative"]` unchanged. |
| `topics[5]/claims[1]` (`se-role`) | — | Claim, status `supported`, sources `["change-state","dative"]` unchanged. |
| `topics[5]/claims[2]` (`entailment`) | `status` | Remains `inference`; sources unchanged. |
| `sources.dative` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Refreshed; `url`/`access` ("direct") preserved. |
| `sources.change-state` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Refreshed; `url`/`access` ("direct") preserved. |

Exact final source-record text:

- `dative.section`: "NGLE §35.1e"
- `dative.supports`: "§35.1e distinguishes dativos de interés (commodi o incommodi), which designate the individual benefited or harmed by the action or process, from dativos posesivos or simpatéticos, which relate to a person or thing to which something is attributed, often in a possession or inclusion relation, and from dativos éticos. It notes that simpatéticos are compatible with other interpretations of the indirect complement: the pronoun le in Le dolían las muelas can denote the experiencer (an argumental dative) while also allowing the molars to be understood as belonging to that individual."
- `dative.limit`: "Consult only §35.1e. The passage describes dative types and their compatibility; it does not assign a categorical dative subtype to every change-of-state construction, does not establish cause, accident or responsibility, gives no frequency data and does not validate our examples."
- `change-state.section`: "NGLE §34.6e–f"
- `change-state.supports`: "§34.6e describes the causative alternation V1 [transitive] ~ V2 + se [intransitive], gives transitive and intransitive examples, states that most verbs fitting it denote changes of state though not all verbs conform to the pattern, and notes that a few causative transitives have an intransitive correlate not related morphologically. §34.6f notes wide historical and dialectal variation in the causative alternations."
- `change-state.limit`: "Consult only §34.6e–f. The passage describes the transitive ~ pronominal intransitive alternation and its variation; it does not establish the interpretation of a separate dative, give frequency data or validate our examples. The dialectal notes are not used for any regional claim."

Both records keep their original mirror `url`, `access: "direct"`, `access_date: "2026-12-15"`, and `retrieved_url` equal to `url`.

### `lex.realize`: HOLD, unchanged from P04

No field of `lex.realize` was changed: entry (`function`, `usage`, `uncertainty`, pattern, reference pair), `C11` (including `en`, `explanation`, status, link, offsets), topic claims (`sense`, `complement`, statuses, sources), `alternates`, `operational_limit`, and source records `realize` and `realize-de` are identical to P04. The reason is in §4.

## 3. Evidence actually read (`se.affected`)

| Source | Record | Read | Verified against the record |
|---|---|---|---|
| NGLE **§35.1e** | `dative` | Fetched `temporalweb.asale.org/gramática/sintaxis/introducción-características-del-complemento-indirecto-sus-clases`, HTTP 200; read §35.1e | §35.1e distinguishes dativos de interés (commodi o incommodi), designating the individual benefited or harmed by the action or process; dativos posesivos or simpatéticos, relating to a person or thing to which something is attributed, very often in a relation of possession or inclusion (`A la casa se le mojó el tejado`); and dativos éticos. It states that simpatéticos differ by being compatible with other interpretations of the indirect complement: `Le dolían las muelas` can present le as the experiencer (argumental dative) and also allow the molars to belong (inalienable possession) to that individual. It does not assign a categorical subtype to every change-of-state example and says nothing about cause, accident or responsibility. |
| NGLE **§34.6e–f** | `change-state` | Fetched `temporalweb.asale.org/gramática/sintaxis/alternancias-de-transitividad-ii-verbos-causativos`, HTTP 200; read §34.6e and §34.6f | §34.6e describes the causative alternation “V1 [transitivo] ~ V2 + se [intransitivo]”, with transitive/causative and intransitive examples; most verbs fitting it denote changes of state, though not all conform to the pattern, and a few causative transitives have an intransitive correlate not related morphologically (`matar–morir`, etc.). §34.6f notes wide historical and dialectal variation in causative alternations. The dialectal notes are not used for any claim here. |

No new source record was needed: §35.1e directly supports the dative types/possessive compatibility and §34.6e–f directly supports the pronominal intransitive vs causative transitive alternation. `alternates` and `operational_limit` ("Do not infer how the event happened.") are unchanged.

## 4. HOLD: `lex.realize` (DLE evidence unreadable)

The GO requires reading DLE `cuenta¹` / `darse cuenta de algo` senses 1–2 and the `tener en cuenta` entry, DPD `queísmo` §1f, and refreshing `realize` and `realize-de`. I read the DPD article directly (`temporalweb.asale.org/dpd/que%C3%ADsmo`, HTTP 200): §1f states that `darse cuenta de algo` belongs to verbal locutions that require `de`, gives `Nos dimos cuenta de que era tarde` (not `Nos dimos cuenta que era tarde`), and states that `caer en la cuenta` and `darse cuenta` must not be confused with `tener en cuenta`, which does not require the preposition (`No tiene en cuenta que nos esforzamos`, not `... de que ...`). That supports the complement contrast but is not the lexical definition evidence for the `sense` claim or for the GO wording about noticing, realizing or understanding.

The DLE could not be read directly from this client: `https://dle.rae.es/cuenta` returned HTTP 403 (Cloudflare challenge), `https://www.rae.es/dle/cuenta` and `https://www.rae.es/diccionario/cuenta` returned HTTP 403, and the official ASALE temporal mirror has no DLE route (`https://temporalweb.asale.org/dle/cuenta`, `/dle/`, `/dle/lema/cuenta`, and variants returned HTTP 404; the mirror's dictionary page links to `https://dle.rae.es/` for the DLE). This matches the earlier environment limitation recorded in B07/B09. Per the GO ("If essential evidence contradicts exact TL text or cannot be read, HOLD affected topic and report, no independent redesign") and because the `sense` claim and the exact TL definition wording depend on the unread DLE senses, `lex.realize` is held unchanged for TL decision. No lex.realize text, C11 explanation, or `realize`/`realize-de` metadata was modified, and no substitute or unofficial source was used for it.

## 5. Comparisons with accepted B33 and B19 (no rewriting of those articles)

- **B33** (`se.change-state`, commit `65bb04f7a1f01b747a98702405873d3259a9b3d4`): its accepted claim says the subject undergoes the change, the causing participant is left out as a subject/direct argument, the construction can be paired with a transitive version, and it does not by itself imply self-action, spontaneity, accident, or that no cause existed; its sources include NGLE §41.13f (pronominal morph non-argumental), §41.13c (middle change-of-state/processes) and §41.14a–b (pairs including `agrietar ~ agrietarse`). P05 aligns with this boundary: `se.affected` states that the changed entity is the subject, `se` belongs to the pronominal construction, and a separate dative marks an affected participant; it does not identify cause, accident or responsibility. P05 does not rewrite B33.
- **B19** (`se.lexical`, commit `488a5a1ed87c88d8570e41b129107359035dd45c`): its accepted claim describes inherently pronominal verbs whose clitic is required for the ordinary lexical use and agrees with the subject, is nonargumental and not a separate participant acted on, and notes governed complements (`arrepentirse de`, etc.). This is the boundary for `se` in a fixed pronominal expression rather than an independent reflexive reading. Since `lex.realize` is held, no P05 change uses or alters B19; its evidence was not cited as new independent support.

## 6. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` overlay with actual P05 snapshot maps/topics | **PASS** (returned None) |
| Separate resolver / local map integrity including `unverified` holds: unique IDs, all refs resolve to `direct` sources, holds, required fields, https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 22 sources; 20 supported / 8 inference / 2 unverified) |
| Literal Unicode offsets: `es[start:end] == text` for all 18 links | **PASS** |
| Recursive leaf diff vs P04 `5457765` | Only the leaves listed in §2; `lex.realize`, `C11`, `realize`, `realize-de`, `C08` non-explanation fields, and all other entries/cases/topics/sources unchanged |
| Case statuses 13 linked / 1 multiple / 1 ambiguous / 2 negative; claim statuses unchanged | **PASS** |
| Entry/case counts: 12 entries / 17 cases / 30 claims / 22 sources | **PASS** |
| REPORT quotes verified against final JSON and GO | **PASS** |
| Global uniqueness audit of unchanged ES / new Spanish illustrations | not rerun (per GO; ES unchanged, no new illustrations) |

### CLI historical-manifest limitation (reported separately)

The frozen CLI `experiments/grammar-reference-design-01/validate.py` passes over its own frozen folder (`Structural PASS: 50 topics, 12 entries, 17 cases, 4 batch specs`, exit 0). On a temporary overlay folder combining the updated P05 snapshot with the frozen historical `catalog.json`/`batches.json`, it stops with `Structural rejection: tense.perfective-view: batch/source map mismatch` (exit 1) because the historical manifest's source-ID lists predate the authorized new source IDs (`past-imperfect`, `conditional-infinitive`, `conditional-47-11l`). This is a manifest limitation, not an overlay failure: the frozen `validate_submission` function passes with the P05 topics/maps, and the separate resolver passes. No frozen files were modified.

## 7. Gaps and notes for TL

- `lex.realize` is HOLD: DLE `cuenta¹` / `darse cuenta de algo` senses 1–2 and `tener en cuenta` entry could not be read (403/404 as detailed in §4); DPD `queísmo` §1f was read and supports the complement contrast but not the lexical definitions. No redesign or substitute source was used; TL decision is required.
- `se.affected` changed without new source records; actual source count remains 22 (no justified addition was needed).
- No independent reviewer read the passages beyond the executor; exact ranges are listed in §3.
- No P06 was started. Progress remains 56/60 and 56/139 pending TL acceptance; no pilot-wide acceptance is claimed.
