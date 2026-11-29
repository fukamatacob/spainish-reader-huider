# INT1 — Word Card contract

> **Language-direction note (SPEC v0.22):** the Russian-primary experiment is
> withdrawn from INT1. The product requirement is Spanish → English. This file
> is preserved as historical INT1 work until the English B2 plan replaces it.

**Status:** Checkpoint A draft. This contract is the source of truth for the
INT1 card and its tests.

## 1. Principles

- Russian is the primary translation language; English is optional/additional.
- The card shows the meaning of the **token in its sentence**, not merely a
  dictionary headword.
- No unconditional top-1.
- No uncalibrated confidence.
- `Unresolved` is not a success; alternatives are not a substitute for a chosen
  meaning when the context is clear.
- The local card always works without a network or DeepSeek.
- DeepSeek never fills a missing dictionary meaning silently.

## 2. Data model

```kotlin
data class WordTarget(
    val surfaceForm: String,
    val normalizedForm: String,
    val blockId: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val sentence: String,
)

data class LexicalMeaning(
    val meaningId: String,       // stable source + version identity
    val lemma: String,
    val pos: String,
    val upos: String?,
    val russian: String,         // dictionary/lemma meaning
    val contextualRussian: String?, // source-backed contextual form; null = do not invent
    val english: String?,        // optional, separate language
    val senseLabel: String?,
    val grammarLabel: String?,    // shown separately from the translation
    val region: String?,
    val register: String?,
    val sourceId: String,
    val sourceVersion: String,
    val licenseId: String,
)

data class CardState(
    val target: WordTarget,
    val status: CardStatus,
    val selected: LexicalMeaning?,
    val alternatives: List<LexicalMeaning>,
    val englishEnabled: Boolean,
)

sealed interface CardStatus {
    data object Loading
    data object Resolved
    data object Ambiguous
    data class Missing(val reason: MissingReason)
    data class Error(val retryable: Boolean, val action: AiAction? = null)
}
```

## 3. Card states

### Resolved

Exactly one meaning was selected by deterministic context evidence or by the
user. If a source-backed `contextualRussian` exists, it is the primary text;
otherwise the dictionary/lemma `russian` is primary. The lemma and
`grammarLabel` are shown separately. English is shown only when the setting is
enabled and a value exists. Alternatives remain reachable.

Do not generate an inflected Russian form (tense, aspect, gender, number) unless
the source/pack provides it. If the contextual form is not reliable, show the
dictionary equivalent and grammar separately; do not fabricate `пришёл` from an
infinitive gloss.

### Ambiguous

No single meaning is justified. Show all materially different meanings
(lemma/POS/sense) with short labels. Do not bold a "winner", do not show a
confidence percentage, and do not create a learning highlight from the card
opening alone.

Examples:

- `banco` without context: `банк` / `скамейка`;
- `vino` where the syntax does not settle verb/noun: `пришёл` / `вино`;
- `como` where the role is unclear: `как` / `ем`.

### Missing

No Russian meaning exists in the approved internal source. Show:

`Русский перевод не найден`

English, if enabled, may be shown as a clearly separate optional value. It must
not be presented as a Russian dictionary result and must not turn the result
into `Resolved`.

### Error

Local analysis/database failure or explicit AI failure. The local card remains
available. Retry is offered only for retryable failures. AI error wording is
defined in section 7.

## 4. Meaning selection policy

1. A form may produce multiple lemma/POS candidates; keep all candidates until
   context ranking.
2. The context analyzer may resolve when the evidence is explainable and
   validated on the fixed corpus: grammar, agreement, articles, prepositions,
   auxiliaries, nearby words, common expressions and explicit regional tags.
3. Otherwise return `Ambiguous`.
4. Never select a candidate solely because it is first in the source, has the
   highest frequency, or has a familiar English gloss.
5. `English` is never evidence for a Russian meaning.
6. The final displayed meaning is checked against the **Russian text and
   context**, not only an internal lemma/sense ID.
7. `abuela` must be `бабушка`, not `дедушка` via an internal `abuelo` identity.
8. `guagua` in a Cuban context must be `автобус` if the approved source has the
   regional meaning; otherwise `Missing/Unresolved`, never `ребёнок`.

## 5. No confidence UI

- No percentage, stars, "high/medium confidence", or similar label unless a
  calibrated evaluation has been approved.
- Internal rank/score may order alternatives but must not be rendered as
  certainty.
- A visually primary meaning is allowed only in `Resolved`; `Ambiguous` shows a
  neutral list, not a confident top-1.
- `Unresolved` counts separately in evaluation and is not silently counted as
  Correct.

## 6. Closing and selection state machine

| Input | Result |
|---|---|
| Tap a word | Open/replace quick card; cancel/ignore old lookup/AI; selection = token |
| Tap another word | Replace selection and content; old response cannot update new card |
| Tap outside quick card | Close card and clear focus/highlight |
| Tap inside card | Do not close; controls behave normally |
| Back with a card open | Close card and clear focus; remain in Reader |
| Back with no card | Leave Reader through the existing path |
| Double tap the same word | Open full Word card without a second lookup/event |
| X on full card | Close full card and clear focus |
| Tap outside full card | Close full card and clear focus |
| Tap same word after close | Open a fresh card; no duplicate committed event for the same occurrence |

The blue focus bubble is transient. A committed learning highlight is separate
and must not be removed merely because the card closed.

### Implementation constraints

- The Reader is `LazyColumn`-based; outside-tap handling must not break scrolling
  or word replacement.
- Blank-area taps inside a paragraph and taps on header/footer must dismiss.
- Full-card surface must consume inside taps; background must dismiss.
- Back handling has priority over leaving Reader.
- Stale lookup/AI responses are bound to the session/generation.

## 7. Local dictionary vs AI vs analysis

- **Language Core/local dictionary** — source of Russian meanings, alternatives,
  grammar and uncertainty.
- The minimal expression index checks the longest known expression around the
  selected token before the component word. It stores surface variants (for
  example `darse cuenta de` / `di cuenta de`) and is not a general MWE runtime.
- **Context analyzer** — chooses among existing candidates; it never invents a
  new dictionary meaning.
- **DeepSeek** — optional explanation on explicit request; not a dictionary
  record, not a source for an automatic Russian translation.
- If local analysis is unresolved, the card must show `Ambiguous` or `Missing`;
  it must not silently ask AI and present the answer as a verified dictionary
  entry.

## 8. Offline DeepSeek messages

| Situation | User text | Behavior |
|---|---|---|
| No usable connection | `No internet connection. Connect and retry.` | No HTTP request; local card remains |
| Connection available, DNS/server/route unreachable | `Cannot reach DeepSeek. Check your internet connection and retry.` | Retry action; no technical string in main text |
| Timeout | `DeepSeek request timed out. Retry.` | Retry |
| No key | `DeepSeek key is not configured. Open Settings to add it.` | No request |
| Technical detail (`host resolution failed`, TLS, socket) | diagnostic log only | Never the primary user text |

The preflight and failure-time network state are distinct. The exact cause of
the V3 miss is not assumed; it must be reproduced and covered by tests.

## 9. Event/highlight contract

- A LookupEvent is created only after a local result is visibly committed.
- The event stores the occurrence, the chosen meaning, its source/version and
  the selection method (`DIRECT`, `CONTEXT`, `USER_SELECTED`).
- `Ambiguous` events keep all candidates and do not create a learning mark until
  the user selects.
- Selecting an alternative promotes the **same** event; it does not duplicate
  history.
- A learning mark is a neutral pale amber mark for a committed resolved/selected
  unit; it is not a `Learned` status and has no decay in INT1.
- Recomposition, reopening the card or restarting the app must not duplicate the
  event or the mark.
- `Missing`, errors and AI explanations create no learning mark.

## 10. Tests (minimum)

- outside tap closes quick card and clears focus;
- Back closes quick card/full card and stays in Reader;
- X closes full card;
- tap outside full card closes it;
- tap another word replaces content and ignores the stale response;
- double tap opens full card without a second lookup;
- `Ambiguous` shows alternatives and no confidence;
- `Missing` shows the Russian-missing text; English is separate if enabled;
- `abuela`, `ventana`, `vino` (both contexts), `no`, `tranquila`, `guagua`
  match the corpus expectations;
- committed event/highlight survives restart and is not duplicated;
- offline error messages and local-card continuity use fake network/transport.
