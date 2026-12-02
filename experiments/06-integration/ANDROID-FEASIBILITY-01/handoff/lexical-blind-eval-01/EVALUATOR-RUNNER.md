# Independent evaluator instructions — frozen input-only runner

This runner is for the independent evaluator. Do not send your private input
file, its contents, or your gold labels to the development agent.

## Frozen artifact

Install this APK only if its SHA-256 matches:

```text
/Users/gregorymatasov/Open Code Projects/ReaderHuider/artifacts/ANDROID-FEASIBILITY-01/reader-huider-android-eval-readiness.apk
SHA-256 ba5797798b5b4824a2b3cd88d91d8a46f0a43ede19332a295f7eeef7c855f3a7
bytes   1,018,456,661
```

Application ID: `net.awkay.spanishreader.diagnostic`
Implementation checkpoint: `2cd640810fa6f1552f3e43ba5aae07af2b2d54cb`
Runner tree: `ef9e28c6e01ce96797dcb67bfebf010862ac1b1f`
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
  Extra keys are rejected.
- The entire batch is validated before inference. Invalid UTF-8, keys, types,
  blank/duplicate IDs, UTF-16 boundaries or a surface mismatch reject the whole
  batch with explicit line diagnostics; no case runs.

A synthetic four-case example is in
`handoff/lexical-blind-eval-01/synthetic-input-only.jsonl`.

## Clean installation and run

Before blind execution, uninstall any previous diagnostic build or clear its app
data, then install this frozen APK from scratch. Do not upgrade over a
development build.

1. Verify the APK SHA-256 above, perform a clean install, and open **Reader
   Huider Diagnostics**.
2. Select **A**.
3. Tap **Run input-only evaluation file (JSONL)**.
4. Choose your private input file from the Android document picker.
5. Wait for the session to complete; the app writes candidate-level results.
6. Select **B-INT8**, repeat steps 3–5 with the same private input.
7. Select **B-FP32**, repeat steps 3–5 with the same private input.
8. Tap **Export diagnostic ZIP** and save it. Send the full ZIP directly to the
   independent evaluator/technical lead — **not** to the development agent.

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
Android document picker and remains on the evaluator's device. The private input,
gold, and full prediction exports must remain outside development-agent access.
The full export goes directly to the independent evaluator/technical lead. If
implementation diagnosis is ever required, provide only a redacted subset
explicitly approved by the evaluator; never provide the private input, gold, or
full predictions to the development agent.

## Verification already performed

The same input-only path was executed on the four synthetic cases for A, B and C
on the ARM64 emulator. All 12 candidate records matched the accepted Android
records; see `synthetic-smoke-comparison.json` and
`synthetic-smoke-table.md`.
