# ANCHORED-INDEPENDENT-DEV-01 — Stage C

Status: **ACCEPTED WITH LIMITATIONS** — dataset identity adaptation only.
Accepted checkpoint: `1c46dc607259b89ad7057fd63bd75c75634a4e5e` (Stage C / R1).
Real inference remains NOT AUTHORIZED; it requires the Stage B reference freeze
and a separate technical-lead authorization.

Branch: `research/anchored-independent-dev-01`.
Base: `29aff2bb536b05619160c52310b86553a9c476f5` (ANCHORED-TARGET-SPAN-01/R1).
Issue: #128.

This stage adapts the accepted SEMDEV-02 runner and the accepted Anchored R1
replay to the frozen **SEMDEV-03** identity. It changes dataset identity only.
No algorithm changed, no model was loaded, no real inference occurred, and no
real SEMDEV-03 input, reference annotation or gold was touched.

## Frozen identity profile

One static module, one location:

`experiments/06-integration/LEXICAL-EVAL/semdev03_identity.py`

| Field | Value |
|---|---|
| `DATASET_ID` | `SEMDEV-03` |
| `CASE_ID_PREFIX` | `SD03-` |
| `EXPECTED_CASES` | `240` |
| `INPUT_SHA256` | `00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc` |
| Private artifact root | `artifacts/ANCHORED-INDEPENDENT-DEV-01` |
| Execution authorization | `semdev03-authorized` |
| Runtime schema | `anchored-independent-dev-runtime-v1` |
| Paired schema | `anchored-independent-dev-paired-v1` |

The ordered namespace `SD03-0001 … SD03-0240` is **derived** from the prefix and
the count; it is not a second place to edit.

There is no configuration framework, no environment variable, no CLI override,
no dataset auto-detection and no runtime profile selection. Changing the
identity means editing this file and reviewing the diff.

### How the three modules bind it

`run_semdev.py`, `replay_candidate.py` and `anchored_span.py` each load the
profile **by explicit path** under the fixed module name
`anchored_independent_dev_identity`, from their own resolved `LEXICAL-EVAL`
directory. A same-named module on `sys.path` therefore cannot substitute a
different identity, and the three modules necessarily observe the same object.
`run_semdev` resolves it as `BASE / "semdev03_identity.py"`; the replay modules
as `HERE.parent / "semdev03_identity.py"`. Both expressions name the same file,
which is asserted by test.

Directory topology and accepted dependency resolution are unchanged: the
adapter, the frozen extractor, the upstream SimAlign package and all 20 pinned
runtime assets resolve exactly as before.

## Identity adaptation

Replaced consistently:

- the literal `SD02-` namespace check in `run_semdev.py` (now
  `IDENTITY.is_case_id`, failing with a `SEMDEV-03` message);
- `INPUT_SHA256`, `COUNT` / `EXPECTED_CASES`, `CASE_ID_PREFIX` in all three
  modules, now profile-derived rather than literal;
- `INPUT_IDENTITY` and `manifest_identity()` construction;
- the ordered case-ID check on replay and in paired metadata;
- the baseline input-aggregate verification and record-count checks;
- `PRIVATE` in all three modules;
- runtime and paired manifest schema strings;
- the execution authorization label (`--execution-mode` now accepts only
  `semdev03-authorized`);
- module docstrings that named SEMDEV-02.

### Strict ordering before inference

The accepted runner validated case-ID **format** and **uniqueness** but not
strict sequence, so an input list could be reordered and still pass. The
technical lead required the full frozen order to be enforced before any model
load.

`load_cases()` now calls `IDENTITY.check_ordered_case_ids()` on the complete
sequence, which rejects duplicates, missing IDs, out-of-range IDs and any
reordering with distinct messages. Because `main()` calls `load_cases()` before
`check_environment()`, `load_pinned()` and `load_onnx_session()`, the gate
provably runs before inference. A test asserts this by making
`load_pinned`/`check_environment` raise if reached.

The gate applies whenever the full frozen `EXPECTED_CASES` is requested.
Synthetic tests that pass a smaller `count` with a substituted hash keep the
existing test-only mechanism; it is not reachable from the production CLI,
whose hash and count are the frozen constants.

## Frozen implementation

Structurally compared against the authorized base — **38 functions across the
three modules, all byte-identical**, including:

- `choose_source` (U-LONGEST), `run_batch`, `probe_batch`, `parse_probe`;
- `_success_evidence`, `_failure_evidence`, `_validate_error_row`,
  `_validate_success_row`, `_tensor_reference`, `_verify_tensor_inventory`;
- `replay` (both the accepted two-phase gate and the anchored driver);
- `lexical_target_positions`, `baseline_lexical_anchor`, `anchored_component`,
  `anchored_candidate`, `candidate_pairs`, `propose_edges`, `run_case`,
  `failure_case`.

Also unchanged: the `PINS` block (**20 pins**), the `VERSIONS` block,
`adapter.py`, `simalign_core.py`, model assets, tokenization and preprocessing,
Mutual ArgMax, original-edge preservation, UTF-16 offsets, and the accepted R2 /
Anchored R1 error contracts.

Evidence: [`evidence/source-comparison.txt`](evidence/source-comparison.txt).

## Tests

The 151 accepted tests are preserved in substance; only the dataset namespace
and the pinned identity constants moved from SD02 to SD03.

```
PY=<python 3.11.14 with the pinned packages>
cd experiments/06-integration/LEXICAL-EVAL
$PY -B -m unittest discover -s recovery-independent-dev-01 -p 'test_*.py'
$PY -B -m unittest discover -s anchored-target-span-01 -p 'test_*.py'
```

| Suite | Tests |
|---|---:|
| `test_run_semdev` | 17 |
| `test_replay_candidate` | 35 |
| `test_runner_error_integration` | 11 |
| `test_anchored_span` | 31 |
| `test_failure_rows` | 11 |
| **Accepted pipeline subtotal** | **105** |
| `test_adapter` (unchanged dependency) | 46 |
| **Accepted total** | **151** |
| `test_identity` (30 at Stage C, +5 in R1) | **35** |
| **Grand total** | **186** |

All 151 accepted tests pass, and all 35 identity tests pass. No accepted test was
deleted or skipped.

The 35 identity tests cover: authorized profile values; exactly one identity
module; complete ordered namespace; **identical profile identity across all three
modules**; module constants deriving from the profile; runtime manifest
identity; the authorized private root; and negative cases for the old SD02
namespace (whole file and a single embedded ID), wrong input hash, wrong count,
duplicate IDs, reordered IDs, a missing ID, out-of-range and below-range IDs,
unpadded/wrong-width/lowercase IDs, the gate firing before any runtime load, an
incompatible runtime schema and input identity, the previous
`stage-d-authorized` label, the direct-child private output restriction in all
three modules, and the R1 additions: real foreign-module rejection through each
actual loader, self-vouching rejection, canonical origin agreement, and the two
real `main()` ordering tests.

The adapter's own 46 tests also run unchanged, giving 151 accepted tests in
total, all passing.

## Synthetic end-to-end result

Complete `runner → sealed baseline → accepted replay → anchored replay` over
240 synthetic SD03 rows, using the accepted synthetic provider doubles only:

```
sealed baseline : 240 rows, 233 OK / 0 ABSTAIN / 7 ERROR
ordering        : SD03-0001 … SD03-0240, exact
accepted replay : 240 rows, 233 success / 7 upstream failures
failure reasons : {'ALIGNMENT_OR_EXTRACTION_ERROR': 7}
anchored replay : 240 rows, 233 OK / 0 ABSTAIN / 7 ERROR
changed status  : 0    new technical abstentions: 0
failure rows    : preserved in both configurations, never re-attempted
paired schema   : anchored-independent-dev-paired-v1
```

The seven runner-generated ERROR cases are the accepted fixture set: six with
malformed partial diagnostic NPZ archives and one overlength case with no
arrays.

No model was loaded. Bergamot is the synthetic `fake_probe`; the ONNX session is
the accepted numpy `ProductionShapedSession` double. No pipeline module imports
`torch`, `onnxruntime` or `onnx` at all; `torch` appears only because the
accepted test-double module imports it, and no model is instantiated.

Clean-room check: applied over a fresh worktree of the authorized base at its
canonical sibling location, `SOURCE-IDENTITIES.txt` verified 13/13 and the three
suites ran 63 + 72 + 46 tests OK.

Negative evidence is in the test logs: every rejection above is an executed,
asserted case rather than a code claim.

## Intentional differences from the accepted SEMDEV-02 checkpoint

1. **New file** `semdev03_identity.py` — the single static profile.
2. **New file** `test_identity.py` — 30 identity and negative tests.
3. `run_semdev.py`: profile-derived identity constants; namespace check via
   `IDENTITY.is_case_id`; new strict ordered-sequence gate in `load_cases`;
   SEMDEV-02 docstring references removed; private root, schema
   and authorization label changed.
4. `replay_candidate.py`: profile-derived `EXPECTED_CASES`, `CASE_ID_PREFIX`,
   `INPUT_SHA256`, `PRIVATE`, `SCHEMA`; docstring updated.
5. `anchored_span.py`: same five profile-derived values; `TASK` renamed to
   `ANCHORED-INDEPENDENT-DEV-01`; docstring updated.
6. Tests in five files: `SD02-` → `SD03-` and the pinned input hash updated.
7. `test_replay_candidate.py`: two fixtures use one-based numbering
   (`range(1, COUNT+1)`) so the sequence is the real frozen namespace, and the
   clean-process CLI test reads the private root from the never-patched
   `R.IDENTITY.PRIVATE`. Both are corrections required by the stricter gate,
   not changes of assertion substance.
8. `test_run_semdev.py`: the 240-row fixture now uses `range(1, COUNT+1)` for
   the same reason.

### R1 additions (base `01e97bf`)

9. Three `_load_identity()` implementations: origin verification on the reuse
   path and on newly loaded modules, via a module-local `_identity_origin()`.
   No other loader behaviour changed.
10. `test_identity.py`: the ineffective identity-only assertion is replaced by
    real foreign-module rejection tests, and a new `MainOrderingTestCase` drives
    the actual `main()` entry point. +5 tests.

No other file in the repository changed.

## Prohibitions observed

No real SEMDEV-03 inputs, annotations, gold, prior case-level verdicts or private
holdout access. No real MT or ONNX inference. No new models, dependencies,
algorithm variants, tuning, fallback, APK builds or production integration. The
Global Recovery comparator was not executed. The independent semantic
experiment was not started.

## Evidence and handoff

- Source comparison: `artifacts/ANCHORED-INDEPENDENT-DEV-01/evidence/source-comparison.txt`
- Test logs: `artifacts/ANCHORED-INDEPENDENT-DEV-01/evidence/tests-*.txt`
- Source-only overlay ZIP: `artifacts/ANCHORED-INDEPENDENT-DEV-01/ANCHORED-INDEPENDENT-DEV-01-SOURCE.zip`

The `artifacts/` directory is ignored and is not committed. Only source, tests,
documentation and text-free aggregates are pushed.

Real inference requires separate technical-lead authorization after technical
acceptance and the Stage B reference freeze.

## R1 — identity origin and regression-test correction (issue 129)

**Defect.** Each of the three `_load_identity()` implementations returned an
existing `sys.modules[anchored_independent_dev_identity]` entry without checking
where it came from. The profile's own `verify_location()` existed but was never
reached on the reuse path, because all three modules re-implemented loading
instead of calling the profile's `load()`. A foreign module preloaded under the
fixed name was therefore accepted silently. Reproduced on the base commit: all
three loaders returned `DATASET_ID='FOREIGN'`.

**Fix.** Every loader now derives the canonical profile path itself and verifies
`module.__file__` against it:

- on **reuse** of an existing `sys.modules` entry, before returning it;
- on a **newly loaded** module, before returning it (popping the entry on
  failure).

Rejection happens when the origin is missing (`__file__ is None`) or foreign.
The check is performed by the calling module, never delegated to the candidate
module's own method, so a foreign module that defines a permissive
`verify_location()` cannot vouch for itself. The legitimate module, whose
`__file__` is the canonical path, is still shared as one object across all three
modules — the loaders return the same instance rather than reloading.

**Tests.** The ineffective identity-only assertion is replaced by real negative
regression tests:

- a genuinely foreign module file is inserted under the fixed name and each of
  the three actual loaders is invoked; all three reject it, the message names
  both origins, and the foreign object is still registered afterwards (rejection
  is a refusal, not a silent swap);
- `sys.modules` is restored in `finally`, and all three loaders then return the
  legitimate shared profile again;
- a foreign module that defines a permissive `verify_location()` is still
  rejected, proving the loader does not trust self-reported validation;
- the canonical origin derived independently by each loader is compared.

A new `MainOrderingTestCase` exercises the **actual `main()` entry point**, not
`load_cases` directly. With a 240-row synthetic input whose case IDs are valid
format but wrongly ordered (and a second case using the old `SD02-` namespace),
it patches only `check_environment`, `load_pinned` and `probe_batch`, plus the
`load_cases` def-time defaults that `main()` reads. Any attempt to load an
unrelated pinned module (inventory, compact aligner, compact common, SimAlign),
create a tokenizer, open an ONNX session or run the probe raises immediately.
The tests assert the specific ordering error, an empty "reached" list and that
no output directory was created. Disabling the ordering gate makes both tests
fail, so they are load-bearing rather than vacuous.

Verified source-module loading and runtime preflight still precede `load_cases`;
their order was not changed.

**Frozen.** Compared with the R1 base `01e97bf`, the profile file is
byte-identical, the `PINS` block (20 pins) and `VERSIONS` block are
byte-identical, and 40 frozen functions across the three modules — including
`load_cases` and `main` — are byte-identical. `adapter.py` and
`simalign_core.py` are unchanged. Only the three loaders changed.

Evidence: `artifacts/ANCHORED-INDEPENDENT-DEV-01/evidence/source-comparison-r1.txt`.
