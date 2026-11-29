# Backlog — English Pack expansion and independent coverage measurement

**Status:** documentation backlog only. Not scheduled, not approved for
implementation, and **no pack change is made now**.
**Scope:** the local English Pack and its coverage; **not** PoC 07 WSD quality.
**Asset:** the internal, licence-unresolved English Pack derived from PoC 02.
It is git-ignored and lives outside the repository.

## Why this is not PoC 07

`despertador`, `toldo` and `empanadas` are missing because the current local
English Pack has no usable entry for those forms/lemmas. They are **not**
ambiguous senses and must not be added to the PoC 07 known-error set.

- Do not add these words manually to the pack.
- Do not add a `-s` or other lemmatisation heuristic to manufacture an entry.
- Do not rebuild or change the pack as part of INT1 0.3.1 or its D-test.
- Do not count these gaps as evidence about `ContextualSenseSelector`.

The 0.3.1 ordinary-text audit (895 tokens, not a gold corpus) currently shows:

```text
635 Resolved / 257 Ambiguous / 3 Missing / 0 Error
Missing: despertador, toldo, empanadas
```

Seventeen of the twenty forms that were Missing in 0.3.0 are now reachable
through the source-backed form index. The remaining three are pack-coverage
gaps, not form-index failures.

## Исторические замеры form-index / threshold probe

Справочный результат зонда при отборе форм из PoC 02 по критерию
«частотная форма или лексема ≤20 форм». Это не новая характеристика APK 0.3.1.

| Метрика | Значение |
|---|---:|
| Уникальные словоформы | 100 701 |
| Связи form→lemma/POS | 130 767 |
| Строки итогового индекса с безударными алиасами | 164 292 |

- Это три разных показателя, а не противоречащие друг другу подсчёты: одна
  словоформа может иметь несколько связей form→lemma/POS, а строки индекса
  добавляют однозначные безударные алиасы.
- Источник — PoC 02.
- **Не подтверждено**, что эти числа описывают фактическое содержимое APK
  0.3.1. Для такого утверждения понадобится сверка с упакованным индексом.
- Это справочный результат зонда, а не новая характеристика APK 0.3.1.

## Backlog items

1. **Independent coverage corpus.** Select a corpus that was not used to tune
   `ContextualSenseSelector`, the pack selection rule, or the form-index
   threshold. Record its source, licence, size and review status.
2. **Coverage definitions.** Measure availability, separately from semantic
   correctness:
   - token coverage: content tokens with at least one local card candidate;
   - exact-form coverage: tokens found without the form index;
   - form-index coverage: tokens found only through a source-backed form link;
   - lemma coverage for the pack's selected lexemes;
   - Missing list with surface form, sentence and reason;
   - Ambiguous counts separately: Ambiguous is not Missing, and availability is
     not accuracy.
   The final corpus and denominator are decisions for the owner; this list is a
   proposal, not an approved metric.
3. **Pack expansion pipeline.** Extend the pack only from a source with recorded
   provenance and a reviewed licence. Preserve source IDs; do not invent lemmas
   or transfer frequency/POS across homographic forms.
4. **Re-measure.** Run the independent corpus before and after any expansion and
   report the denominator, Missing forms, Ambiguous share and Resolved count.
   Do not reuse the tuning corpus as the final coverage corpus.
5. **Cost measurement.** Record pack/form-index size, absolute peak memory,
   cold/warm lookup latency, and device measurements (S25 Plus, not only the
   emulator). Do not optimize the index before those physical measurements.
6. **Decision.** The owner decides whether expansion is worth the size/licence
   cost and whether it blocks any later milestone. This backlog does not set an
   acceptance threshold.

## Non-goals

- No WSD benchmark, sense ranking or PoC 07 work.
- No pack or form-index modification in this documentation change.
- No change to the 0.3.1 APK, Language Core or User DB.
- No paid live requests, external publication, push/merge or Codex work.

Related: [D-TEST-0.3.1.md](D-TEST-0.3.1.md),
[ENGLISH-PACK.md](ENGLISH-PACK.md),
[ROADMAP-POC07-WSD.md](../../../docs/ROADMAP-POC07-WSD.md).
