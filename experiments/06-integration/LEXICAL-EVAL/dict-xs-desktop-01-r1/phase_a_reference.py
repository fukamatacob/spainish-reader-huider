#!/usr/bin/env python3
"""Phase A: reproduce the pinned upstream dict-xs French->English example."""
from __future__ import annotations

import hashlib
import json
import platform
import sys
import time
import warnings
from datetime import datetime, timezone
from pathlib import Path

import torch
from transformers import AutoModelForCausalLM, AutoTokenizer

EXP = Path(__file__).resolve().parent
ROOT = EXP.parents[3]
MODEL_DIR = ROOT / ".model-cache"
REVISION = "6313038489e2352c27323383ad3211a58cf174b0"
CARD_SHA256 = "cf2129a23d3cb7fedd3bd696aa4dfa9b955aa51aa8a4d551a501e2a4e998abf4"
SEED = 20261130

SYSTEM = (
    "You are a bilingual dictionary. Given a word/phrase in context, output a short gloss.\n\n"
    "Rules:\n"
    "- One line only, no labels\n"
    "- Use grammar markers: nm./nf./nn. for gendered nouns, n. for others, adj., adv., verbs with tense info\n"
    "- 1-4 short translations, comma-separated\n"
    "- Apply markers based on definition language"
)
USER = (
    'Expression: "maison"\n'
    "Context: Il habite dans une petite 【maison】 près de la mer.\n"
    "Source language: fra (French)\n"
    "Definition language: eng (English)\n\n"
    "Return the single-line gloss now."
)
MESSAGES = [{"role": "system", "content": SYSTEM}, {"role": "user", "content": USER}]


def sha256_text(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def main() -> int:
    card = MODEL_DIR / "model-card-README.md"
    card_text = card.read_text(encoding="utf-8")
    if hashlib.sha256(card_text.encode("utf-8")).hexdigest() != CARD_SHA256:
        raise SystemExit("pinned model card hash mismatch")
    if "【maison】" not in card_text:
        raise SystemExit("official 【maison】 example not found")
    if "〖" in card_text or "〗" in card_text:
        raise SystemExit("unexpected 〖〗 delimiter in pinned card")

    tokenizer = AutoTokenizer.from_pretrained(str(MODEL_DIR))
    prompt_text = tokenizer.apply_chat_template(
        MESSAGES, add_generation_prompt=True, tokenize=False
    )
    direct = tokenizer.apply_chat_template(
        MESSAGES, add_generation_prompt=True, return_tensors="pt"
    )
    two_stage_no_special = tokenizer(
        prompt_text, return_tensors="pt", add_special_tokens=False
    )["input_ids"]
    two_stage_default = tokenizer(prompt_text, return_tensors="pt")["input_ids"]

    with warnings.catch_warnings(record=True) as caught:
        warnings.simplefilter("always")
        model = AutoModelForCausalLM.from_pretrained(
            str(MODEL_DIR), torch_dtype=torch.float32, device_map=None
        )
        model.eval()
        torch.manual_seed(SEED)
        started = time.perf_counter()
        with torch.inference_mode():
            outputs = model.generate(
                direct,
                max_new_tokens=50,
                temperature=0.3,
                do_sample=True,
                top_p=0.9,
            )
        elapsed_ms = (time.perf_counter() - started) * 1000.0

    generated_ids = outputs[0][direct.shape[1]:].tolist()
    raw_output = tokenizer.decode(generated_ids, skip_special_tokens=True)
    warnings_text = [str(item.message) for item in caught]

    result = {
        "phase": "A",
        "task": "DICT-XS-DESKTOP-01-R1",
        "status": "PASS",
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "model": {
            "repo_id": "ikhou/dict-xs",
            "revision": REVISION,
            "local_dir": str(MODEL_DIR),
            "card_path": "model-card-README.md",
            "card_sha256": CARD_SHA256,
            "card_url": f"https://huggingface.co/ikhou/dict-xs/raw/{REVISION}/README.md",
        },
        "example": {
            "language_pair": "fra->eng",
            "expression": "maison",
            "context": "Il habite dans une petite 【maison】 près de la mer.",
            "delimiter": "【】",
            "delimiter_note": "The pinned model card uses 【】. It contains no 〖〗; reviewer claim 1 is not supported by the pinned revision.",
            "system_prompt": SYSTEM,
            "user_prompt": USER,
            "messages": MESSAGES,
            "prompt_text": prompt_text,
            "prompt_text_sha256": sha256_text(prompt_text),
        },
        "tokenization": {
            "method": "direct tokenizer.apply_chat_template(..., add_generation_prompt=True, return_tensors='pt')",
            "direct_input_ids": direct[0].tolist(),
            "direct_shape": list(direct.shape),
            "direct_sha256": sha256_text(json.dumps(direct[0].tolist(), separators=(",", ":"))),
            "two_stage_text_then_tokenizer_add_special_tokens_false_ids": two_stage_no_special[0].tolist(),
            "two_stage_text_then_tokenizer_add_special_tokens_false_equal": bool(
                torch.equal(direct, two_stage_no_special)
            ),
            "two_stage_text_then_tokenizer_default_ids": two_stage_default[0].tolist(),
            "two_stage_text_then_tokenizer_default_equal": bool(
                torch.equal(direct, two_stage_default)
            ),
            "special_tokens_map": tokenizer.special_tokens_map,
            "all_special_ids": tokenizer.all_special_ids,
            "bos_token": tokenizer.bos_token,
            "eos_token": tokenizer.eos_token,
            "pad_token": tokenizer.pad_token,
        },
        "generation": {
            "seed": SEED,
            "seed_note": "The model card does not specify a seed; the existing experiment base seed 20261130 is used and recorded as a runtime deviation.",
            "parameters": {
                "max_new_tokens": 50,
                "temperature": 0.3,
                "do_sample": True,
                "top_p": 0.9,
            },
            "enable_thinking_argument": None,
            "enable_thinking_note": "No enable_thinking argument is passed; the chat template therefore inserts no empty <think> block. This follows the published example.",
            "generated_token_ids": generated_ids,
            "generated_token_count": len(generated_ids),
            "raw_output": raw_output,
            "raw_output_sha256": sha256_text(raw_output),
            "latency_ms": round(elapsed_ms, 3),
        },
        "runtime": {
            "python": sys.version.split()[0],
            "torch": torch.__version__,
            "transformers": __import__("transformers").__version__,
            "device": "cpu",
            "dtype": "float32",
            "platform": platform.platform(),
            "machine": platform.machine(),
            "deviations": [
                "CPU float32 instead of model-card bfloat16/device_map=auto, because the previous MPS float16 path produced NaN/inf.",
                "A fixed seed 20261130 is set; the model card example does not specify a seed.",
                "The model card's exact Python generate call is used without pad/eos overrides.",
            ],
        },
        "warnings": warnings_text,
    }
    (EXP / "phase-a-reference.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    (EXP / "phase-a-raw-output.txt").write_text(raw_output + "\n", encoding="utf-8")
    (EXP / "tokenizer-path-comparison.json").write_text(
        json.dumps(result["tokenization"], ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "status": "PASS",
        "raw_output": raw_output,
        "direct_equal_no_special": result["tokenization"]["two_stage_text_then_tokenizer_add_special_tokens_false_equal"],
        "direct_equal_default": result["tokenization"]["two_stage_text_then_tokenizer_default_equal"],
        "input_tokens": len(result["tokenization"]["direct_input_ids"]),
        "generated_tokens": len(generated_ids),
        "latency_ms": result["generation"]["latency_ms"],
    }, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
