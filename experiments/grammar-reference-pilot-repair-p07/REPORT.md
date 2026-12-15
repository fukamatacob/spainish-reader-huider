# GRAMMAR-REFERENCE-PILOT-REPAIR-P07 — REPORT

Status: READY FOR TL REVIEW. Scope: `address.voseo` only. No claim of pilot-wide acceptance.

Task: grammar-reference-pilot-repair-P07. Base: `cc9ba350f8fb652fc69efaaa4ecf296cd4c0da6f` (P06 accepted, TL comment 7720192164). GO: issue #142 comment 7720228905.
Branch: `task/grammar-reference-pilot-repair-p07`. Worktree: `ReaderHuider-pilot-repair-p07`.
Files (new only): `experiments/grammar-reference-pilot-repair-p07/{pilot-reference.json,pilot-context.json,source-map.json,REPORT.md}`, copied from the accepted P06 directory at base. No historical/frozen/catalog/queue/schema/validator/runtime edits, no Codex, no paid calls, no credentials, no merge; no final assembly or other topic authoring.

## 1. Counts (from the final JSON)

| Item | Value |
|---|---|
| Entries / cases / links | 12 entries / 17 cases / 18 links; all literal Unicode offsets valid |
| Case statuses | 13 linked / 1 multiple / 1 ambiguous / 2 negative |
| Topics in source map | 12 |
| Claims | 30: 20 supported, 8 inference, 2 unverified (all holds unchanged) |
| Sources | **23** (22 existing + one new record `voseo-tener`) |

No new Spanish example sentences; no ES/EN changes; no full corpus uniqueness rerun; no new word quota.

## 2. Exact changes (recursive diff against accepted P06 `cc9ba35`)

Leaf-by-leaf diff: **4 changed leaves in `pilot-reference.json`** (`/entries[11]`: `pattern`, `function`, `usage`, `uncertainty`), **1 in `pilot-context.json`** (`/cases[13]/explanation`, C14), and 9 changed leaves in `source-map.json` (5 on `voseo`, the added `voseo-tener` record, 2 claim texts, `regional` sources). Nothing else differs anywhere.

### `pilot-reference.json` — `address.voseo` (`/entries[11]`)

| Field | Change (exact GO text) |
|---|---|
| `pattern` | "American voseo: vos and/or regional singular verb forms" |
| `function` | "In American Spanish, voseo is a way of addressing one person, often in familiar interaction. It can involve the pronoun vos, voseo verb forms, or both. English you usually does not show this distinction." |
| `usage` | "The examples here combine vos with tenés, a present indicative form of tener used in Rioplatense voseo and also found beyond that region. Pronominal voseo uses vos in place of tú or ti, while verbal voseo uses distinctive verb forms for a single addressee. Some regional patterns combine vos with tuteo verb forms; others combine tú with voseo verb forms. The choice and social meaning depend on the variety and situation. The unstressed pronoun te and possessives tu and tuyo are also used with American voseo." |
| `uncertainty` | "One pronoun or verb form does not establish a speaker's nationality or the complete local address system. Other tenses and regional combinations require separate evidence." |

Preserved: `id`, `example` (`es`/`en`), `contrast` (`es`/`en`, `distinction`), `claim_ids`, `regional_scope` ("Rioplatense example; other voseo systems differ.").

### `pilot-context.json` — `C14` (`/cases[13]`)

| Field | Change (exact GO text) |
|---|---|
| `explanation` | "Vos is the subject pronoun for a single addressee, and tenés is a voseo present indicative form of tener. Together they illustrate a familiar singular address pattern documented in Rioplatense Spanish and beyond. The sentence does not establish the speaker's nationality." |

Preserved: `es`, `en`, `id`, `status`, link span/offsets; all other cases are identical to P06.

### `source-map.json` — `address.voseo`

| Path | Field | Change |
|---|---|---|
| `topics[11]/claims[0]` (`address`) | `claim` | "American voseo addresses a single interlocutor; pronominal and verbal voseo can occur separately or together, with social interpretation varying across varieties and contexts. The unstressed te and possessives tu and tuyo are used with American voseo." Status `supported` and sources `["voseo"]` unchanged. |
| `topics[11]/claims[1]` (`regional`) | `claim` | "Tenés is a documented Rioplatense second-person singular present indicative form of tener; the pattern is not exclusive to the Río de la Plata or universal across American Spanish." Status `supported` retained. |
| `topics[11]/claims[1]` (`regional`) | `sources` | Now `["voseo","voseo-tener"]`. |
| `sources.voseo` | `section`, `supports`, `limit`, `access_date`, `retrieved_url` | Refreshed with precise DPD sections; canonical `url` (`https://www.rae.es/dpd/voseo`) and `access` ("direct") preserved. |
| `sources.voseo-tener` | new record | Added per GO; canonical URL `https://www.rae.es/dpd/ayuda/modelos-de-conjugacion-verbal`, mirror `retrieved_url` actually read, `access` direct, `access_date` `2026-12-15`, `provenance` and limits below. |

`alternates` and `operational_limit` ("Do not generalize Rioplatense endings.") are unchanged.

Exact final source-record text:

- `voseo.section`: "DPD 2.ª ed., voseo §§2, 2.1.1–2.1.2, 2.1.2.1a, 2.2, 2.3.1–2.3.2, 2.3.5a"
- `voseo.supports`: "§2 introduces American voseo as the use of second-person plural pronominal or verbal forms (or derivatives) for a single interlocutor, characteristic of geographic and social varieties of American Spanish and, unlike reverential voseo (§1), implying closeness and familiarity. §2.1.1 describes pronominal voseo: vos replaces tú and ti as subject, vocative, prepositional term and comparison term, while the unstressed pronoun and possessives use te, tu and tuyo. §2.1.2 and §2.1.2.1a describe verbal voseo: plural-derived second-person singular endings vary by tense, geography and social factors, with present indicative forms in -ás, -és or -ís (first-conjugation verbs never in -ís). §2.2 lists exclusively verbal (tú + voseo verb), exclusively pronominal (vos + tuteo verb) and fully voseante (vos + voseo verb) modalities. §2.3.1 describes the Rioplatense pattern (Argentina, Paraguay, Uruguay) as predominantly pronominal and verbal (vos llegás), with formal Montevideo favoring verbal voseo (tú llegás), and gives the educated-norm present indicative cantás, comés, vivís and imperative cantá, comé, viví. §2.3.2 describes Chile, where the accepted combination is tuteo pronoun with verbal voseo and pronominal voseo is considered vulgar or discourteous. §2.3.5a describes Central America, where the most widespread modality is pronominal and verbal voseo of Rioplatense type with some variations."
- `voseo.limit`: "Consult only the named DPD voseo sections. The passage describes American voseo pronouns, verb forms, regional modalities and social distribution; §§2.3.1 and 2.3.5a document sharing of the Rioplatense-type paradigm outside the Río de la Plata, not the exact distribution of every tener form; it gives no frequency statistics, is not a claim that one paradigm is universal across American Spanish and does not validate our examples. It does not equate historical or reverential vos (§1) with American singular voseo."
- `voseo.url`: "https://www.rae.es/dpd/voseo"; `voseo.retrieved_url`: "https://temporalweb.asale.org/dpd/voseo"; `voseo.access`: "direct"; `voseo.access_date`: "2026-12-15"
- `voseo-tener.section`: "DPD 2.ª ed., apéndice 1 Modelos de conjugación verbal, advertencia 5 and model 57 TENER present indicative"
- `voseo-tener.url`: "https://www.rae.es/dpd/ayuda/modelos-de-conjugacion-verbal"; `voseo-tener.retrieved_url`: "https://temporalweb.asale.org/dpd/ayuda/modelos-de-conjugacion-verbal"; `voseo-tener.access`: "direct"; `voseo-tener.access_date`: "2026-12-15"
- `voseo-tener.supports`: "Advertencia 5 states that in the second-person singular of the present indicative, and in the same person of the imperative, forms are offered in parentheses alongside those current in Spain and non-voseante America: the accepted Rioplatense voseo forms in the educated norm. Model 57 TENER lists tienes (tenés) as the second-person singular present indicative form (and ten (tené) in the imperative)."
- `voseo-tener.limit`: "Consult only advertencia 5 and model 57 TENER present indicative in the DPD conjugation-model appendix. The appendix documents the parenthetical Rioplatense voseo forms admitted in the educated norm; it does not establish the distribution of every tener form outside the Rioplatense paradigm, give frequency statistics or validate our examples. The canonical URL is recorded; retrieved_url is the official ASALE mirror actually read by the executor (direct www.rae.es returned HTTP 403)."
- `voseo-tener.provenance`: "Executor read the official ASALE temporal mirror (HTTP 200), matching the TL packet; direct www.rae.es returned HTTP 403."

## 3. Evidence actually read and provenance

- **DPD 2nd edition `voseo`**, read directly by the executor at `https://temporalweb.asale.org/dpd/voseo` (official ASALE mirror, HTTP 200):
  - §2 defines American voseo as using second-person plural pronominal/verbal forms (or derivatives) for a single interlocutor; it belongs to geographic/social varieties of American Spanish and, unlike reverential voseo (§1), implies closeness/familiarity.
  - §2.1.1 pronominal voseo: `vos` replaces `tú`/`ti`; the unstressed pronoun and possessive use tuteo forms `te`, `tu`, `tuyo`.
  - §2.1.2 and §2.1.2.1a verbal voseo: plural-derived singular endings vary by tense, geography and social factors; not all forms are accepted in the educated norm; present indicative has `-ás`, `-és` or `-ís` forms (first-conjugation verbs never `-ís`).
  - §2.2 modalities: exclusively verbal (`tú` + voseo verb), exclusively pronominal (`vos` + tuteo verb), fully voseante (`vos` + voseo verb).
  - §2.3.1 Rioplatense (Argentina, Paraguay, Uruguay): generalized voseo; predominant combination pronominal + verbal (`vos llegás`); formal Montevideo more frequently exclusively verbal (`tú llegás`); educated-norm paradigm has present indicative `cantás`, `comés`, `vivís` and imperative `cantá`, `comé`, `viví`; subjunctive alternation in Argentina, tuteo preferred in Uruguay/Paraguay.
  - §2.3.2 Chile: familiar/colloquial voseo, formal tuteo; accepted combination is tuteo pronoun + verbal voseo; pronominal voseo considered vulgar/discourteous; differs from Rioplatense in tenses and morphology.
  - §2.3.5a Central America: voseo general across all social classes in several countries; most widespread modality is pronominal and verbal voseo of Rioplatense type with some variations.
- **DPD 2nd edition appendix `Modelos de conjugación verbal`**, read directly by the executor at the official ASALE mirror `https://temporalweb.asale.org/dpd/ayuda/modelos-de-conjugacion-verbal` (HTTP 200); direct `https://www.rae.es/dpd/ayuda/modelos-de-conjugacion-verbal` returned HTTP 403 to the executor:
  - Advertencia 5: "En la segunda persona del singular del presente de indicativo, y en la misma persona del imperativo, se ofrecen entre paréntesis, junto a las formas corrientes en el español de España y de la América no voseante, las formas del voseo rioplatense admitidas en la norma culta".
  - Model 57 TENER: present indicative lists `tienes (tenés)` in the second-person singular slot (and imperative `ten (tené)`).
- **Provenance:** because the official ASALE mirror served the appendix directly (HTTP 200), the `voseo-tener` record reflects executor-readable official-mirror evidence and also matches the TL packet in GO 7720228905 (TL direct reading on 2026-12-15: advertencia 5 identifies parenthetical present indicative/imperative forms as accepted Rioplatense forms; model 57 lists `tienes (tenés)`). No claim is made that the executor read the blocked direct `www.rae.es` URL; `retrieved_url` is the mirror actually read, `url` is the canonical address, as in other DPD records. The record's `provenance` field states this.

**Scope limits:** §§2.3.1 and 2.3.5a document sharing of the Rioplatense-type paradigm outside the Río de la Plata; they do not establish the exact distribution of every `tener` form, and the records explicitly state this. No broad register ranking, frequency statistics, new country-specific claims, or universal pan-American rule is asserted; historical/reverential `vos` is kept distinct from American singular voseo. No new Spanish examples were added.

## 4. Checks actually run

| Check | Result |
|---|---|
| Frozen `validate_submission` overlay with actual P07 snapshot maps/topics | **PASS** (returned None) |
| Separate resolver / local map integrity including `unverified` holds: unique IDs, refs resolve to `direct` sources, holds, required fields, https URLs, claim coverage | **PASS** (0 problems; 12 topics, 30 claims, 23 sources; 20 supported / 8 inference / 2 unverified) |
| Literal Unicode offsets: `es[start:end] == text` for all 18 links | **PASS** |
| Recursive leaf diff vs P06 `cc9ba35` | Only the leaves listed in §2; all other entries/cases/topics/sources unchanged; `regional_scope`, reference pair/contrast, C14 non-explanation fields, `operational_limit` preserved; `voseo.url`/`access` preserved |
| Case statuses 13 linked / 1 multiple / 1 ambiguous / 2 negative; claim statuses unchanged (address regional both supported) | **PASS** |
| Counts: 12 entries / 17 cases / 30 claims / 23 sources | **PASS** |
| REPORT quotes verified against final JSON and DPD/mirror source text | **PASS** |
| Global corpus uniqueness rerun / new example sentences | not run (per GO; ES unchanged, no new example sentences) |

### CLI historical-manifest limitation (unchanged, reported separately)

The frozen CLI `experiments/grammar-reference-design-01/validate.py` passes its own frozen folder (`Structural PASS: 50 topics, 12 entries, 17 cases, 4 batch specs`, exit 0). On a temporary overlay folder combining the updated P07 snapshot with frozen historical `catalog.json`/`batches.json`, it stops with `Structural rejection: tense.perfective-view: batch/source map mismatch` (exit 1) because historical manifest source-ID lists predate the authorized new source IDs (`past-imperfect`, `conditional-infinitive`, `conditional-47-11l`, `voseo-tener`). This is a manifest limitation, not an overlay failure; no frozen files were modified.

## 5. Gaps and notes for TL

- No independent reviewer aside from the TL preflight read the DPD passages beyond the executor; exact sections and appendix items read are listed in §3.
- The appendix was read through the official ASALE mirror because direct `www.rae.es` returned 403; the `voseo-tener` record and this report state that truthfully and do not claim executor direct www.rae.es access.
- No P08 was started. Progress remains 59/60 and 59/139 pending TL acceptance; no pilot-wide acceptance, final assembly, other topic authoring or merge is claimed.
