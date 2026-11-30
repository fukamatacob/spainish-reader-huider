# Independent evaluator instructions — frozen input-only runner

This runner is for the independent evaluator. Do not send your private input
file, its contents, or your gold labels to the development agent.

## Frozen artifact

Install this APK only if its SHA-256 matches:

```text
/Users/gregorymatasov/Open Code Projects/ReaderHuider/artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-eval-readiness.apk
SHA-256 7b28cf9c9d1bb3d27d444e7565ce8eb067448f06d9f658a6891e1c179c3f4bba
bytes   1,018,456,661
```

Application ID: `net.awkay.spanishreader.diagnostic`
Implementation checkpoint: `75a7cf27ca824a72653a606e0b0f5832163c0c5a`
Runner tree: `322bde2bf66f343a884a42663f107ff481cfd055`
Accepted Android implementation: `a8a285450961f74fe14c7660842ec13f34abb6ae`

The APK is self-contained and offline. It does not contain the evaluator's
input or gold. It needs no USB, ADB, root or developer options.

## Input format

One JSON object per line (JSONL). Each line must contain **only**:

```json
{"case_id":"case-001","sentence":"El niño come pan.","tap":{"surface":"niño","start_utf16":3,"end_utf16":7}}
```

- `case_id`: non-empty string.
- `sentence`: exact Spanish source text.
- `tap.surface`: exact surface selected by the evaluator.
- `tap.start_utf16` / `tap.end_utf16`: half-open UTF-16 offsets.
- No expected outputs, references, correctness labels, gold, or extra keys.
  Extra keys are rejected and recorded as input errors.

A synthetic four-case example is in
`handoff/lexical-blind-eval-01/synthetic-input-only.jsonl`.

## Run

1. Install the frozen APK and open **Reader Huider Diagnostics**.
2. Select **A**.
3. Tap **Run input-only evaluation file (JSONL)**.
4. Choose your private input file from the Android document picker.
5. Wait for the session to complete; the app writes candidate-level results.
6. Select **B-INT8**, repeat steps 3–5 with the same private input.
7. Select **B-FP32**, repeat steps 3–5 with the same private input.
8. Tap **Export diagnostic ZIP** and save it. Return that ZIP only.

The runner maps:

- A → evaluation candidate **A** (`Bergamot Native + U-LONGEST`);
- B-INT8 → evaluation candidate **B** (`SimAlign INT8 ArgMax`);
- B-FP32 → evaluation candidate **C** (`SimAlign FP32 ArgMax`).

Each record has `evaluation_candidate` and `input_only: true`. For B/C, the
Native A object is retained as auxiliary evidence, but it is **not** substituted
when the SimAlign candidate abstains or errors. Candidate status, target span,
primary translation, abstention reason and explicit error remain candidate-level.

## Exported data

The exported ZIP contains the existing five files:

```text
run.json
measurements.csv
results.jsonl
diagnostics.json
summary.json
```

`results.jsonl` contains, per case and configuration:

- case ID; source sentence and SHA-256; original tap;
- U-LONGEST selected source span;
- machine translation and SHA-256;
- candidate status, target span, primary translation;
- abstention reason or explicit error;
- raw B/C alignment pairs where the candidate produced them.

The app has no network permission. The private input is read only through the
Android document picker and remains on the evaluator's device. The development
agent receives only the returned export ZIP, which the evaluator may inspect and
redact before returning if desired.

## Verification already performed

The same input-only path was executed on the four synthetic cases for A, B and C
on the ARM64 emulator. All 12 candidate records matched the accepted Android
records; see `synthetic-smoke-comparison.json` and
`synthetic-smoke-table.md`.
