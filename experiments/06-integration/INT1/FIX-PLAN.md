# INT1 — contextual selection fix plan (for approval)

**Status:** **implemented and regression-tested** in 0.3.0. See
[FIX-RESULT.md](FIX-RESULT.md) for the actual results and APK SHA. The original
diagnosis below is retained for provenance.

Evidence: [VINO-DIAGNOSIS.md](VINO-DIAGNOSIS.md),
[results/homograph-diagnosis.txt](results/homograph-diagnosis.txt).

## Findings

1. `vino` has the required local candidates: 18 `venir/VERB` senses plus
   `vino/NOUN: wine` (and one idiom row). The local core still chooses wine
   because the source frequency prior for the form is `vino/n` and the narrow
   `vino` context rule does not match `Mateo vino después…`. This is a general
   frequency-prior/POS-context problem, not a missing form or lemma.
2. `familia`, `mujer`, `parque`, `juntos` are **Ambiguous cards**, not wrong
   Resolved mains. The expected primary is source sense 0 (`family`, `woman`,
   `park`, `together`), but the current noun/adjective guard refuses a primary
   when more than one gloss exists.
3. `música` is Ambiguous and additionally contaminated: the noun-context branch
   collects all noun candidates across lemmas, so `músico/musician` enters the
   card next to `music`/`song`.
4. `parque` includes Mexico-regional `ammo` as an equal alternative; region tags
   are stored but not used to demote it from the main group.
5. `familia` has two source senses with the same `family` gloss; the card
   deduplicates them, but the core alternatives still contain the duplicate.
6. `came` is not local: the pack gloss for `venir` is `to come`, and no `vino`
   row contains `came`. DeepSeek supplied it after Clarify.

## Proposed small fix (no Reader/Word Card redesign)

### 1. Candidate normalization (core)

- Collapse exact duplicate senses by `(lemma, pos, normalized gloss)` while
  retaining all source identities for selection/history.
- Keep source `senseIndex`, frequency lemma/POS, region and register metadata on
  each candidate.
- Mark regional/technical/rare senses as **secondary** when a general sense
  exists; do not present them as equal main meanings. `parque` → `park` main,
  `parking lot` secondary, `ammo` regional secondary/More.

### 2. General contextual POS/sense scoring

Replace the dependence on the narrow `vino` rule with a small, testable scoring
layer that works for all noun/verb homographs:

- use the candidate POS sets of nearby tokens (subject/determiner/verb/adjective)
  and the target's own candidate set;
- determiner/adjective before + noun after → noun reading;
- subject before, no determiner, adverb/prepositional phrase after → finite-verb
  reading;
- for same-POS polysemy, prefer source sense 0 when it is the dominant lemma/POS,
  unmarked and general; put narrower/regional senses in `More`;
- keep `Ambiguous` only when top unmarked senses remain genuinely competitive
  without context (for example bank/bench with no cue, or unresolved regional
  defaults).

This is grammar/lexical-priority logic, not hardcoded test answers.

### 3. `música` contamination fix

- Apply the dominant form lemma/analysis before the noun-context grouping.
- If the dominant lemma is `música`, do not mix `músico/musician` into the main
  alternatives; keep it only if the user opens a full word card/More and it is
  genuinely relevant.

### 4. Card data flow (minimal)

- `WordAnalysis.Resolved` carries the chosen meaning **and** its secondary
  alternatives.
- `ReaderController` maps that to `LookupUi.Success` (one-tap main) while
  `TranslationEntry.alternatives` feeds the existing `More` path.
- `LookupUi.Multiple` remains for genuinely unresolved cases.
- No changes to Reader layout, popover/Back/X, History, highlight or position.

### 5. Validation (after implementation, one next APK)

Regression tests:

- `Mateo vino después de desayunar.` → local `venir/VERB: to come`;
- `Bebimos vino tinto.` → local `vino/NOUN: wine`;
- `Una mujer habló.` → main `woman`, `wife` in More;
- `Sobre la música.` → main `music`, `song` in More; no `musician` main;
- `El tiempo y la familia.` → main `family`, relative in More;
- `En el parque había niños.` → main `park`; parking lot in More; `ammo`
  regional/secondary, not equal main;
- `Continuar el paseo juntos.` → main `together`, other senses in More.

Counterexamples with the same words in different contexts must stay correct
(wine context, wife context if supported, park/parking context, etc.). Run the
real app path through `ReaderController`/card DTOs on the emulator with the real
pack, not only the isolated ranker.

Then run a **new small sentence set** not used for tuning and report
Correct / Wrong / Ambiguous separately. Do not optimize the old 100% corpus.

### 6. Offline DeepSeek

The D APK already returns immediately in a true no-network state:
`available=false validated=false`, `No internet connection. Connect and retry.`,
no HTTP request. Plan:

- keep the validated-network preflight;
- add a regression assertion that offline returns before `SecureLlmSession`;
- manually retest on the S25 Plus with **Wi-Fi explicitly off** as well as
  airplane mode, because a validated Wi-Fi network counts as online;
- optionally move the preflight before `AiUi.Loading` so “Talking to DeepSeek…”
  never flashes when offline. This is presentation only, not a network change.

## Non-goals

- No PoC 02 modification, new dictionary or mass translation.
- No Reader/Word Card/History/highlight/position rewrite.
- No DeepSeek involvement in local ranking.
- No push/merge, paid live requests or Codex R4.
