# INT1 — Spanish → English context corpus

**Status:** agent-draft English labels, not independently reviewed. The 100
Spanish contexts are preserved from the fixed INT1 corpus. The Russian labels are
archived and were not used to create these English labels.

## Files

- [corpus-en.tsv](corpus-en.tsv) — 100 development contexts, 33 priority cases.
- [holdout-en.tsv](holdout-en.tsv) — 30 independent contexts, `used_for_ranking=no`.

Each row keeps the Spanish sentence/target/lemma/POS and records:

- `expected_lemma_en` — dictionary/lemma English value;
- `expected_context_en` — optional contextual English value (agent draft);
- `acceptable_en` — allowed synonyms (to be filled by review);
- `expected_outcome` — resolved or ambiguous;
- `english_review_status` — `agent_draft_needs_english_review` or holdout
  equivalent.

Contextual English values are not generated automatically. If a source-backed
form is unavailable, the card should show the dictionary lemma and grammar
separately; no unconfirmed tense/aspect/gender form is produced.

## Review

The owner is not required to review all 100. A bilingual/English reviewer should
check the 33 priority cases before user acceptance; all 100 before D where
possible. The holdout is not used for selector rules or tuning.

## Metrics

The audit is in [ENGLISH-AUDIT.md](ENGLISH-AUDIT.md). Development and holdout are
reported separately: candidate recall, correct automatic sense selection, wrong
selection, ambiguous/unresolved, missing expected English meaning and gloss
quality.
