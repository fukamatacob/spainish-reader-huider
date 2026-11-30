# Roadmap proposal — PoC 07: Offline Contextual WSD Benchmark

> **SUPERSEDED BY [Roadmap v2 — Offline Contextual Lexical Translation Benchmark](ROADMAP-POC07-LEXICAL-TRANSLATION.md) (30.11.2026).** Ниже сохранён исторический текст; его цели, shortlist, пороги и варианты решения не действуют как план реализации.

**Status:** documentation roadmap only; **not started**. LANG-ARCH-AUDIT-01 is
ready for independent architecture review. No technology has been selected and
no PoC 07 work has been run. `docs/POC_PLAN.md` remains unchanged for now.
**Scope:** documentation only. No libraries added, no app/Language Core changes,
no PoC 02 changes, no paid live requests.

## Prerequisite audit — LANG-ARCH-AUDIT-01

The current `SimpleContextRanker`/`ContextualSenseSelector` was audited at
`6f8a65c` and is frozen as the historical comparison baseline. It is rule-based,
contains word-specific branches that overlap known regression sentences, and has
no trained WSD/morphology/dependency model.

PoC 02/03 were recovered from local historical branches:

- PoC 02 `7696d52…`: 2.16 GB SQLite baseline, provisional synthetic 347-token
  corpus, normal top-1 UPOS 89.04%; licences unresolved.
- PoC 03 `52aeaa8…`: OpenNLP 2.5.4 (Apache-2.0) on Mac and Android emulator
  after a local `XmlUtil` patch; UDPipe 1.3.1 (MPL-2.0) on Mac only, Spanish GSD
  model CC BY-NC-SA 4.0; hybrid POS gains on 347 synthetic tokens; no final
  engine.

Decisions carried into any future research:

- word-specific WSD development is frozen;
- off-the-shelf technologies are evaluated before choosing an architecture;
- PoC 02/03 audit precedes PoC 07;
- former disclosed holdouts are regression only; independent holdout/gold remain
  outside executor access;
- physical phones are not used for mass linguistic evaluation;
- no technology is selected before comparative measurements.

See [LANG-ARCH-AUDIT-01](audits/LANG-ARCH-AUDIT-01.md).

## Number check

`docs/POC_PLAN.md` currently defines PoCs **01–05** only. The directory
`experiments/06-integration/` is the INT integration track, not a numbered PoC in
that plan. **PoC 07 is therefore free**, and the requested number does not
conflict with the accepted plan.

`docs/POC_PLAN.md` is intentionally **not modified** here: adding a new official
PoC to that plan needs separate approval. If the owner prefers to reserve 06 for
this benchmark or renumber the integration track, that is a plan decision, not a
silent edit.

## Goal

Measure whether ready-made offline technologies give a **measurable advantage**
over the current `ContextualSenseSelector` for Spanish → English word-sense
selection. This is a WSD/selection benchmark, not a generic translation-quality
claim.

The benchmark must use:

- separate **development** and **independent test** corpora, not one self-labelled
  set reused for tuning and scoring;
- final reference labels reviewed by a human for both Spanish and English;
  until that review, all results are **provisional**;
- an explicit ban on reporting 100% on a self-labelled set as evidence;
- PoC 02-derived sense candidates with stable source/sense IDs;
- separate ordinary and challenge/MWE subsets;
- the same offline/no-network runtime conditions.

## Candidates to compare

| Candidate | Role | Specific checks |
|---|---|---|
| Current `ContextualSenseSelector` | baseline | same pack/candidates, current rules frozen |
| Stanza | POS/lemma/morphology front-end | Spanish UD model quality, Android/JVM feasibility, model size, licence |
| AMuSE-WSD | multilingual WSD reference | sense-inventory mapping to PoC 02, language coverage, licence, offline feasibility |
| Multilingual E5-small | embedding-based sense ranking | candidate/gloss embeddings, model size, latency, licence, sense-ID alignment |
| Google ML Kit | offline sentence translation baseline | availability on target device, offline model, licence, whether it exposes enough signal for WSD |
| UKB + Spanish WordNet | graph-based fallback | Spanish WordNet coverage, PoC 02 sense mapping, licence, runtime |

Non-commercial licences are **not automatically acceptable**; each code, model
and data licence must be recorded and reviewed. A candidate that cannot run
offline on Android or cannot map to PoC 02 senses is rejected with evidence, not
silently excluded.

## Additional acceptance conditions

1. **Corpus separation.** Use separate development and independent test corpora.
   Final gold requires human Spanish/English review; LLM-only or self-labelled
   results remain provisional. Do not repeat the pattern of a 100% score on
   examples created by the same author as the rules.
2. **User-visible value.** Compare the final English value the Reader would show,
   not only POS/lemma/internal sense IDs. Mapping an external sense inventory to
   PoC 02 is a separate error source and must be reported separately.
3. **Reporting.** Measure Correct, Wrong, Ambiguous and Missing together. Report:
   - precision among Resolved;
   - share of correct main translations among all usages;
   - coverage/abstention.
   Do not increase precision by artificially refusing difficult cases.
4. **Research vs deployability.** Separate Mac research effectiveness from
   Android deployability: quality on Mac, Android feasibility, memory, latency,
   model size, licence. A reference model with good Mac numbers does not become
   a product candidate without real Android measurements and a compatible
   licence.
5. **No premature integration.** Do not integrate third-party technology into
   the main Reader before the comparative report. Do not use the previous INT1
   test sentences to optimise new models; the new corpus is independent.

## Experiment shape

1. Separate research worktree/experiment; Mac first, then emulator/ARM64.
2. New corpus not used to tune `ContextualSenseSelector`, with:
   - ordinary A2/B1 sentences;
   - ambiguity/challenge cases;
   - MWE cases including `parque de bomberos` (fire station) and
     `parque de artillería` (artillery depot), where Ambiguous is not a fully
     correct translation;
   - regional variants where relevant.
3. Independent English reference labels; record annotator/review status.
4. Run each candidate with identical inputs and denominators.
5. Report at least:
   - lemma, POS and morphology where gold exists;
   - candidate recall;
   - the final Reader-visible English value;
   - Correct / Wrong / Ambiguous / Missing, precision among Resolved and correct
     main translations among all usages;
   - MWE precision/recall/F1 by fixed spans;
   - p50/p95 latency, cold/warm start, peak memory, model/APK size;
   - offline Android status and licence/provenance.
6. Produce a comparative report and one decision:
   - keep the selector;
   - replace it;
   - adopt a hybrid (e.g. Stanza morphology + selector/reranker).

No model or library is integrated into the main app, and the Language Core is
not changed, until the benchmark and licence review are approved.

## Relation to the current selector

The 0.3.0 selector has passed the limited required/synthetic regression sets, not
arbitrary text. Ordinary-text `Resolved` increased 596 → 635, but there is **no
independent semantic review of those 635 translations**; Resolved is not
accuracy. The benchmark is the mechanism for deciding whether the selector is
good enough or should be replaced/hybridised.

As of LANG-ARCH-AUDIT-01, the selector is the frozen historical baseline. Do not
add new word-specific rules or tune it on the new comparison set before the
off-the-shelf comparison is reported.

## Known WSD inputs from the physical D-test

These are inputs to PoC 07, not cases for new INT1 word rules. Add them to the
PoC 07 known-error set and keep them out of the independent holdout:

| Case | Observed / expected | Research category |
|---|---|---|
| `un viaje en tren` | train / extravagance; expected train | semantic ambiguity, sense ranking |
| `su amiga` | friend / penis / amigue / amigx / cam; expected female friend/friend | candidate contamination, duplicate/regional/vulgar senses |
| `pantalla` | screen / display screen / hand fan / lampshade / earring | semantic ambiguity, technical senses |
| `etiqueta` | label / tag / tag / price tag | duplicate glosses, sense ranking |
| `video` | video camera / video / VCR / video rental shop | sense ordering, candidate set |

`parque de bomberos` (fire station) and `parque de artillería` (artillery depot)
are also MWE inputs; Ambiguous is not a fully correct translation.

## Not WSD inputs: pack coverage gaps

`despertador`, `toldo` and `empanadas` are missing **English Pack** entries, not
sense-selection errors. They must not enter the PoC 07 known-error set or
holdout. They are tracked separately, with future independent-corpus coverage
measurement, in
[BACKLOG-ENGLISH-PACK.md](../experiments/06-integration/INT1/BACKLOG-ENGLISH-PACK.md).

## Non-goals

- No PoC execution in this documentation change.
- No PoC 02 modification or new dictionary.
- No paid live requests, external publication of APK/pack/holdout, merge
  to main or Codex R4. Source commit/push in the working branch follows the
  public workflow.
- No changes to the 0.3.0 APK or its current D-test.
