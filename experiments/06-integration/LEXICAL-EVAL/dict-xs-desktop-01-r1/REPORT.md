# DICT-XS-DESKTOP-01-R1 — Phase A report

**Status:** PASS — protocol executed; official example output not reproduced.

**Base:** `9137011972a6028fc39de1ff9052b4d4d9ff73ab`
**Branch:** `research/dict-xs-desktop-01-r1`
**Model:** `ikhou/dict-xs`, revision `6313038489e2352c27323383ad3211a58cf174b0`
**Model card SHA-256:** `cf2129a23d3cb7fedd3bd696aa4dfa9b955aa51aa8a4d551a501e2a4e998abf4`
**Card URL:** https://huggingface.co/ikhou/dict-xs/raw/6313038489e2352c27323383ad3211a58cf174b0/README.md

## Questions

### 1. Does the installed model reproduce the official example?

**No, not under the current reference run.**

- Official example: French → English, `maison`, context `Il habite dans une petite 【maison】 près de la mer.`
- Model card illustrative output: `nf. house, home`
- Actual raw output:

```text
<think>

</think>

nf. maj, maomba
```

- Generated token IDs: `[151667, 271, 151668, 271, 31737, 13, 23953, 11, 7491, 2855, 64, 151645]`
- The model spontaneously emitted a `<think>` block even though no `enable_thinking` argument was passed.
- Sampling parameters exactly match the card: `max_new_tokens=50`, `temperature=0.3`, `do_sample=True`, `top_p=0.9`.
- Fixed seed `20261130` is a runtime deviation; the card specifies no seed.
- Runtime used CPU float32 instead of the card's `bfloat16` + `device_map="auto"`, because the previous MPS float16 path produced NaN/inf. This deviation may affect output and is not ruled out.

### 2. Do direct and two-stage tokenization produce different token IDs?

**No. They are identical in this environment.**

- Direct `tokenizer.apply_chat_template(..., add_generation_prompt=True)` SHA-256: `985d328be34cd08e11c77f9f7ffce083f392ee51f1fc92e6f617f82729f13b4a`
- Two-stage text template + tokenizer with default special-token handling: **equal**
- Two-stage text template + tokenizer with `add_special_tokens=False`: **equal**
- Special tokens: `<|im_start|>` 151644, `<|im_end|>` 151645, pad `<|endoftext|>` 151643.

Therefore the reviewer's two-stage tokenization concern is not supported by the actual token IDs in this environment.

## Delimiter check

The pinned model card uses **`【】`**, not `〖〗`. It contains no `〖〗`. The reviewer's delimiter concern is not supported by the pinned revision.

## Scope

- Phase A only.
- No Phase B.
- No full 120-case benchmark.
- No accuracy computation, no prompt search, no manual correction.

## Evidence

- `phase-a-reference.json` — prompt, token IDs, special tokens, seed, raw output, runtime, warnings.
- `tokenizer-path-comparison.json` — direct vs two-stage IDs and equality.
- `phase-a-raw-output.txt` — exact raw output.
- `phase_a_reference.py` — minimal reference runner.
- `model-card-evidence.md` — pinned model-card excerpt and hash.

## Limitations

- The model-card output is illustrative, and sampling is stochastic; a fixed seed does not guarantee the card's example.
- CPU float32 vs card bfloat16 is an unresolved runtime deviation.
- The `<think>` block is emitted as added tokens and remains in raw output; it is not evidence of a parser error.
- No conclusion is made about dict-xs product suitability or linguistic accuracy.
