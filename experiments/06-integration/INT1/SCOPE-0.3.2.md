# INT1 0.3.2 — scope and gates (documentation only)

**Status:** planning only. **0.3.2 is not started.**
**Date:** 2026-11-29

> **30.11.2026:** a separate UX test build `0.3.1-ux1-int1` (`4772bb5`,
> versionCode 5) exists for the accepted UX R1 fixes. It is not 0.3.2 and is
> **not accepted**; independent APK review is blocked by the missing binary.
> The old `0.3.1-int1` APK below remains the historical device-test artifact.

**0.3.1 APK:** code checkpoint `62ffc75`, SHA-256
`d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e`
**Patch candidates accepted for integration conditionally:**

| Commit | Scope | State |
|---|---|---|
| `39a6a27` | P1 occurrence cache + explicit English-pack failure + debug log text removal | delta-reviewed, conditional |
| `2e7b7f5` | P2 conservative accent-folding collision behavior | delta-reviewed, conditional |
| `bcb72fa` | full-path test `tap → cache → display → History` | delta-reviewed, conditional |

The patch set has **not** been accepted as a complete INT1 implementation. The
0.3.1 APK does not contain these commits; it remains the device-test artifact.

## 1. Residual P2 — forms/expressions must not degrade silently

Current `AppContainer` behavior is still partial:

- `expressions` uses `runCatching { … }.getOrDefault(emptyIndex)`;
- `formIndex` uses `runCatching { … }.getOrNull()`;
- a missing or malformed TSV therefore produces a working but reduced-coverage
  English core without an explicit state.

This is **not** the former silent fixture substitution. It is partial package
degradation and remains a 0.3.2 requirement.

### 1.1 Decision for the English production path

- **Form index is mandatory.** It is a material part of the current English
  pack; absence or invalid content must produce an explicit
  `English language pack incomplete/unavailable` state, not a core with no
  form fallback.
- If the main dictionary is present but the mandatory form index is missing or
  invalid, the app **must not silently enter an exact-only limited mode**.
  The combination is an incomplete English pack.
- **Expressions are mandatory for the complete English pack.** A missing or
  empty expression index is a packaging failure. If a future product decision
  makes expressions optional, it must be an explicit degraded state with
  diagnostics and a coverage note — never silent.
- A missing pack remains a hard failure (`English language pack unavailable`),
  as introduced by `39a6a27`.

### 1.2 Build-time validation

At pack build, before an APK is produced:

- parse all TSV resources and validate required columns and row shape;
- validate row counts;
- validate referential integrity between the pack, form index and expressions;
- compute SHA-256 for each resource;
- write the results into a manifest with a format version.

The acceptance criteria for these checks must be fixed **before** the test run.
Do not tune thresholds or integrity rules to the current pack after seeing the
results.

### 1.3 Runtime validation

At app start / first Reader use:

- verify resource presence;
- verify manifest/format version compatibility between pack, form index and
  expressions;
- verify successful initialization of the selected combination;
- use the manifest for version/count checks.

Do **not** recompute SHA-256 of every large TSV on every Reader open without a
measurement showing the cost is acceptable. If runtime checksum verification is
added, perform it once at install/first launch or otherwise cache the result;
the exact policy is a 0.3.2 measurement decision.

If the main dictionary is present but the mandatory form index is absent or
invalid, show an explicit incomplete-pack error and stop the English lookup
path; do not fall back to exact-only coverage.

### 1.4 Content validity, not only object construction

The loader must reject corrupt content, not merely catch construction
exceptions. The current parser can accept an empty, header-only, truncated or
mostly invalid file without throwing.

Minimum checks to specify and test:

- required header columns are present;
- required fields per row are non-empty;
- manifest row counts match the parsed counts;
- duplicate identifiers and invalid cross-resource references are structural
  errors;
- tolerated, explicitly discarded rows are reported separately from corruption;
- a critical structural error cannot be ignored merely because the total row
  count is above a minimum threshold.

The exact thresholds and whether full checksums are verified at runtime are
0.3.2 implementation decisions. They must be measured and fixed before the
tests, not invented after the results.

### 1.5 Required negative scenarios

Помимо missing, empty, header-only, truncated и invalid-row cases, 0.3.2
integration tests must cover:

- a syntactically valid TSV with a **wrong SHA-256** → resource-integrity error;
- a **truncated but syntactically valid** file → manifest row-count mismatch;
- **incompatible pack and form-index versions** → refuse the incomplete
  combination;
- **duplicate identifiers or invalid cross-resource references** → a structural
  data error, not a silent candidate choice.

Also keep:

- missing pack;
- missing expressions;
- missing form index;
- empty file;
- header-only file;
- truncated file;
- invalid required rows;
- a valid real pack with all three resources.

Every negative case must surface an explicit state and must not use the INT0
fixture. The positive case must pass through the production `AppContainer`, not
only a hand-built test core.

## 2. Accent folding

Keep the conservative behavior from `2e7b7f5`:

- a folded lookup is allowed only when exactly one exact form folds to the key;
- a collision returns an empty fallback, never the first row in file order;
- no new `Ambiguous`/error UI contract is introduced now.

Future distinction to record, not implement yet:

- `NO_FORM` — the form is absent from the dictionary;
- `AMBIGUOUS_NORMALIZATION` — an unaccented form corresponds to multiple
  accented spellings.

A separate UI for `AMBIGUOUS_NORMALIZATION` is not needed until the frequency of
such collisions is studied. Order-independence test
`ambiguousAccentFoldingIsOrderIndependent` remains the current evidence.

## 3. Open lexical P1

The following remain open and must not be replaced by new word-specific rules:

- `La guagua duerme en su cama.` → current `bus`, expected `baby`;
- `Como siempre, compré pan.` → current `comer / to eat`, expected `como / as`.

Cause remains the explicit `when(normalized)` branches in
`SimpleContextRanker` running before the general selector. These are PoC 07
regression inputs, not a reason to add another list of probe words. General WSD
is **not validated**.

### 3.1 Excluded from 0.3.2

- changes to the general WSD algorithm;
- fixing `guagua` and `como` with new word-specific rules;
- correction of a wrong `Resolved` value;
- rewriting History v1;
- optimizing the index without physical measurements.

These exclusions do not close the findings. P1 lexical rules remain open, and
moving them to PoC 07 is not an admission that the current behavior is correct.

## 4. Other open P2/P3

| Item | 0.3.2 disposition |
|---|---|
| form→lemma source identity/POS | separate contract diagnosis; do not change ranking speculatively |
| correction of a wrong Resolved | separate product/History contract; do not mix with 0.3.1 defects |
| UI lazy/preload blocking | verify on the physical D-test; fix only if reproduced |
| HTTP-attempt log precision | resolve after the physical offline test |
| highlight async ordering/dedupe | open; fix on reproduction or proven ordering violation |

## 5. Sequence

1. **Now:** physical D-test 0.3.1 on the unchanged APK
   `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e`.
   Do not rebuild, replace or relabel 0.3.1.
2. **After the device report:** finish the three 0.3.2 patches, the mandatory
   forms/expressions work and the regressions found by the physical test.
3. **Independent delta-review and integration tests:** review the final code and
   the three patches plus affected callers; test the negative resource cases and
   the full Reader path with the real English Pack. Do not accept the patches
   independently and claim their combined behavior verified.
4. **One 0.3.2 APK and physical check:** compare the binary with the reviewed
   checkpoint and confirm the fixes on the S25 Plus.

No 0.3.2 build is allowed before step 1. No new lexical rules, PoC 07 execution,
PoC 02 changes, User DB changes or Reader rewrite are part of this scope.

## 6. Closure conditions

Do not mix the two stages:

- **Starting 0.3.2 work** requires only the physical D-test report for 0.3.1.
- **Engineering Validation Complete** requires the final code to pass a new
  independent review without blocking findings, the final build to pass on the
  phone, and the agreed evidence to match that code and artifact.

An independent linguistic holdout is still missing; this limits any WSD quality
claim. Unresolved licences still limit APK distribution. Neither is fixed by
the 0.3.2 build gate.

## 7. Evidence baseline

- 0.3.1 APK: 149 tests at its code checkpoint; technical result only.
- Patched source after `39a6a27` + `2e7b7f5` + `bcb72fa`: **152/152 PASS**
  (96 JVM + 56 Android), including the full-path cache→History test and the
  accent order test. This does not prove semantic accuracy.
- `635 Resolved / 257 Ambiguous / 3 Missing` remains an outcome count, not
  translation correctness.
- Physical D-test and independent language review remain outstanding.

## 8. Non-goals

- No code, tests, APK, PoC 02 or User DB changes in this planning step.
- No WSD validation or new word-specific heuristics.
- No Resolved correction or History v1 rewrite in 0.3.2.
- No index optimization without physical measurements.
- No merge/rebase/reset, publication of data/APK, paid live requests or PoC 07
  work in this planning step. Source commits/pushes follow the current public
  workflow in `docs/DEVELOPMENT_WORKFLOW.md`.
