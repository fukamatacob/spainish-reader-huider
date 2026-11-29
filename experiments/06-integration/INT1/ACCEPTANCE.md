# INT1 — acceptance criteria

> **HISTORICAL — Russian-primary INT1 contract.** This is not the current
> English acceptance contract. The English C target numbers were never
> independently pre-registered; see the POST-AUDIT-01 note in
> [CHECKPOINT-C-EN.md](CHECKPOINT-C-EN.md). The Russian rubric is retained only
> for history and must not be cited as an active English gate.

**Status:** Checkpoint A contract. The corpus and rubric are fixed before the
implementation results are known. Do not edit expectations after seeing a run.

## 1. What “correct” means

The unit of evaluation is the **target token in its sentence**, not a dictionary
row in isolation.

| Category | Meaning |
|---|---|
| **Correct** | The right lemma/POS and the right context-specific Russian meaning; the Russian is clear and natural enough |
| **Acceptable** | The meaning is right, but the Russian equivalent is stylistically imperfect or one of several valid equivalents |
| **Wrong** | Another meaning/lemma/POS, a distorted meaning, or a confidently shown incorrect translation |
| **Unresolved** | The system did not select a reliable meaning and explicitly showed alternatives or `Missing` |

`Unresolved` is **not** a success and is not counted as Correct. A system that
shows every word as an alternatives list cannot pass by avoiding decisions.

Examples:

- `Ayer vino mi amigo` → `пришёл` (Correct); `вино` is Wrong.
- `Bebimos vino tinto` → `вино` (Correct); `пришёл` is Wrong.
- `Mi abuela vive aquí` → `бабушка`; `дедушка` is Wrong.
- `No tengo tiempo` → negation `не`; `номер` is Wrong.
- `El niño está tranquilo` → `спокойный`; a technical verb lemma is Wrong.
- `En Cuba tomamos una guagua` → `автобус`; `ребёнок` is Wrong; `Missing` is
  honest if the approved source has no regional sense, but does not count as
  success.
- `El banco está cerrado` without disambiguating context → `Ambiguous` is
  acceptable; a confident `банк` or `скамейка` is not required.

## 2. Corpus

- [corpus.tsv](corpus.tsv): exactly 100 context occurrences.
- [CORPUS.md](CORPUS.md): composition, 33 priority cases, review status.
- [HOLDOUT.md](HOLDOUT.md) / [holdout.tsv](holdout.tsv): 30 independent items
  not used to tune the ranker; results are reported separately.
- Initial labels are agent drafts, not certified translations.
- The owner is not required to label all 100.
- A bilingual reviewer (not necessarily the owner) checks the 33 priority cases
  before checkpoint B where available; all 100 before checkpoint D.
- If no reviewer is available, continue the prototype but mark the corpus as
  provisional. No claim of independent linguistic certification.

Corpus version: `int1-corpus-1`.

## 3. Metrics

Report these separately; do not collapse them into one score:

1. **Candidate recall** — expected lemma/POS/meaning is present in the candidate
   set returned by Language Core.
2. **Automatic selection** — among items the system resolved automatically:
   Correct / Acceptable / Wrong.
3. **Russian translation quality** — among displayed meanings: Correct /
   Acceptable / Wrong, including wrong Russian with a correct internal lemma.
4. **Unresolved rate** — separate for `must_resolve` and expected-ambiguous
   cases.
5. **Top-1 baseline** — same corpus, same source, choosing the first candidate.
6. **Contextual gain** — the contextual analyzer must reduce Wrong/incorrect
   confident answers versus the top-1 baseline, not merely increase the number
   of alternatives or refusals.
7. **Holdout** — the same metrics on [holdout.tsv](holdout.tsv), reported
   separately and never used for ranker tuning.

## 4. Proposed gates

These are the initial contract. They may be adjusted only before B starts and
only with a recorded decision; not after seeing results.

### Critical cases

- The 33 priority cases: **zero Wrong confident answers**.
- `must_resolve` critical cases: Correct + Acceptable at least **80%**; the rest
  may be Unresolved but are reported.
- Expected-ambiguous cases: no forced wrong answer; `Ambiguous` is acceptable.
- Any `Missing` must be explained by the approved source (no Russian meaning) and
  must not be replaced by an English gloss or AI invention.

### Full corpus

- Candidate recall for expected-resolvable items: at least **95%**.
- Auto-resolved items: Wrong at most **10%**; Correct + Acceptable at least
  **85%** of auto-resolved.
- Unresolved rate is reported separately and capped only if it hides a critical
  failure; a higher unresolved rate is not automatically better.
- Russian quality errors count as Wrong even if the internal lemma was right.

These gates are deliberately achievable for a limited INT1 prototype; 100/100
is not required. They are not Alpha or MVP acceptance.

## 5. Contextual analyzer requirement

The analyzer must be explainable:

- grammar, agreement, articles/prepositions, auxiliaries;
- nearby words and a curated expression index;
- explicit regional/register tags.

No trained WSD model, no local LLM, no cloud call for local selection.

`banco` without context stays `Ambiguous` (`банк` / `скамейка`). `vino` is
resolved only when the construction supports verb or noun. `guagua` is resolved
only with a regional meaning source; otherwise `Missing/Unresolved`.

## 6. Reader/device acceptance

- Local lookup does not block scrolling and does not load the document for a
  single token.
- Local lookup performs no network request.
- Word Card closing: outside tap, Back, X, replacement and focus clearing work
  after the `LazyColumn` transition.
- `LookupEvent` stores the document occurrence, selected meaning, source and
  selection method; history/highlight survive restart without duplicates.
- The card uses a source-backed contextual Russian form when available; otherwise
  it shows the dictionary equivalent and grammar separately. No unconfirmed
  grammatical form is generated.
- The minimal longest-match expression index checks known variants (for example
  `darse cuenta de` / `di cuenta de`) before the component word.
- S25 Plus: the full user scenario is checked on the physical device, including
  offline local lookup, card interaction and a long document.
- Measure p50/p95 lookup time, cold start, memory and data footprint on ARM64
  emulator and S25. Report actual values; do not invent thresholds in advance.
- A local lookup failure or missing Russian meaning must leave the Reader usable.

## 7. AI boundary

- DeepSeek is optional and explicit-only.
- No local selection, highlight or `Resolved` state may come from an AI response.
- No automatic English→Russian mass translation.
- No new paid/live requests for INT1 tests.
- AI offline/error messages are tested separately from local lookup.

## 8. Deliverable

Checkpoint D produces **one** build for the owner to test the complete user
scenario: import/read → tap word → Russian/alternative card → close/replace →
History/highlight → optional AI error/success path. A successful INT1 closes the
corrected INT1 scope, not Alpha readiness.

## 9. Evidence levels

| Level | What it proves |
|---|---|
| Unit tests | contract/data mapping logic |
| Compose/instrumentation tests | card/outside/Back/X/replacement/state |
| Emulator | integration, approximate performance |
| S25 Plus | physical UI/UX, real device/offline behavior |
| Bilingual corpus review | linguistic correctness of the fixed labels |

Mock, emulator, phone and live API are different evidence levels. Do not promote
one into another.
