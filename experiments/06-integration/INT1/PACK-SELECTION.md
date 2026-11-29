# INT1 — how the 14 MB English pack was selected

**Purpose:** internal C/D prototype. This is a corpus-targeted subset, not a
representative sample of the full PoC 02 dictionary.

## 1. Inputs

Source: PoC 02 variant A SQLite, opened read-only. SHA-256:
`07bf8e49d6d8169877adc12de90af53d80174acad615fc761844c2d2811aedc9`
(2.0 GB on disk).

Builder: [research/build_english_pack.py](research/build_english_pack.py).

## 2. Included forms

The selected-form set is the union of:

1. **every target surface form** in `corpus-en.tsv` and `holdout-en.tsv`
   (the fixed INT1 development/holdout lists);
2. the **top 20,000** normalized forms by `frequency.count DESC`;
3. any selected form that has at least one usable English source gloss after
   filtering.

Result:

- 19,774 requested forms;
- **18,291** distinct forms actually present in the pack (1,483 requested forms
  had no usable English gloss);
- **80,244** meaning rows;
- **13,952** source lexemes (11.8% of the 118,476 lexemes in PoC 02);
- 14.5 MB TSV.

The full source has 2,852,853 distinct normalized forms and 8,958,903
form–lexeme–sense rows. The pack is therefore about **0.64% of source forms**,
**0.90% of form–sense rows** and **0.7% of the source DB size**. It is not a
complete dictionary.

## 3. Included expressions

The expression file combines:

1. real multiword forms whose tokens intersect a **content target** from
   `corpus-en.tsv`/`holdout-en.tsv` (function words such as `por`, `a`, `no`
   were excluded from target selection);
2. the real PoC 02 `expressions` table.

Proper-noun expressions are excluded. Result: **9,023 rows / 7,593 distinct
expression surfaces**. The source has 4,136 `expressions` rows and 97,369
distinct multiword forms; this file is a selected subset, not all of them.

## 4. Gloss selection

For each form–lexeme–sense row:

- take `gloss` and `glosses_json`;
- drop meta/technical senses (`form of`, `plural of`, `senses relating`, etc.);
- prefer short, non-technical wording;
- strip explanatory parentheticals but preserve semantic continuations
  (`but (rather)` → `but rather`);
- keep the real source wording; no generated translations;
- deduplicate by form/lemma/POS/translation/sense.

The pack carries `sense_index`, `lexeme_uid`, source region/tags and the
frequency table’s dominant lemma/POS for the surface form.

## 5. Did the dev/holdout corpus influence selection?

**Yes.** The target **words** of `corpus-en.tsv` and `holdout-en.tsv` were
explicitly added to the selected-form set. Content target words also drove which
real multiword expressions were exported.

**No** dev/holdout sentences or English labels were used to choose glosses or
tune expression selection. The ranking rules were tuned on the dev corpus; the
old holdout was inspected while fixing two general expression bugs (proper
nouns and `de`+`el`→`del`).

## 6. Consequence for metrics

Because every dev/holdout target word is guaranteed to be in the pack (when a
gloss exists), the reported **candidate recall** on those lists is a closed-set
coverage result and is **potentially inflated**. It is not evidence that the
pack covers ordinary Spanish text.

Likewise:

- `87/87` correct in the dev C audit is **not** 100% general-reading accuracy;
- `27/27` on holdout 2 is a closed-set result on 30 chosen items, with
  agent-draft labels;
- `Resolved` alone is not correctness. A card can be Resolved and still need
  human review.

The independent ordinary-text file `05_lectura_cotidiana_a2b1_utf8.txt` is used
for coverage/runtime only, not as a gold corpus, and its Resolved/Ambiguous/
Missing counts must be reported separately from correctness.

## 7. Packaging decision

The 14 MB TSV is used because it is the current real-data C pack and its Android
cold-start/memory/lookup cost can be measured. It is not a licence-approved
distribution artifact. SQLite is not adopted until measurements show a need; the
2.0–2.16 GB source DB is never packaged into the APK.
