# DICT-XS-DESKTOP-01-R1 — independent review closure

**Base:** `92fe9dc80818a579427b8d557c21035ccfd12938`
**Tree:** `3f94817b7f66f98c085b2866edb0d9935a982464`
**Branch:** `research/dict-xs-desktop-01-r1`
**Parent:** `9137011972a6028fc39de1ff9052b4d4d9ff73ab`
**Public `main`:** `7bc85d2a94e4fff2b53b1439523ade6391170071` — unchanged

## Decisions

- `DICT-XS-DESKTOP-01`: **ACCEPTED AS NEGATIVE EXPERIMENT**
- `R1 Phase A`: **ACCEPTED**
- `R1 Phase B`: **CANCELLED**
- `dict-xs`: **DEPRIORITIZED**
- Further dtype/runtime investigation: **DEFERRED**
- Bergamot: **PRIORITY — independent evaluation**

## Independent verification

The reviewer verified the remote commit/tree, all six uploaded Git blobs, prompt/output/token hashes, and exact equality of all three 134-token input sequences.

- Direct `apply_chat_template`: 134 token IDs.
- Two-stage default special tokens: 134 identical IDs.
- Two-stage `add_special_tokens=False`: 134 identical IDs.
- Pinned model card uses `【】`; the previous `〖〗` concern is withdrawn.
- Previous concern about duplicated special tokens is withdrawn for the tested example and environment.

## Results

- Official French→English `maison` example was not reproduced.
- Raw output: `<think>\n\n</think>\n\nnf. maj, maomba`; card example: `nf. house, home`.
- `enable_thinking` was not passed; the model still emitted a `<think>` block.
- Root cause remains **UNKNOWN**.
- CPU float32 versus upstream bfloat16 is an unresolved runtime deviation.

The decision to stop investigation is based on observed poor outputs, resource costs (p50 1.55 s, peak RSS 3.65 GiB, 1.19 GB weights) and the availability of a more promising alternative. It does not establish that dict-xs is universally defective.

## Scope

Historical reports, raw outputs and manifests remain unchanged. No Phase B, no full rerun, no bfloat16 investigation, no accuracy claim and no product selection.

## Evidence

- `REPORT.md`
- `phase-a-reference.json`
- `tokenizer-path-comparison.json`
- `phase-a-raw-output.txt`
- `model-card-evidence.md`
- `phase_a_reference.py`
