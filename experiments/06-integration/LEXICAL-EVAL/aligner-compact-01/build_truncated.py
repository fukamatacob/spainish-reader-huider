#!/usr/bin/env python3
"""Build the exact 8-encoder-layer mBERT derivative used by hidden_states[8]."""

from __future__ import annotations

import json
import shutil
from pathlib import Path

import torch
from transformers import BertConfig, BertModel

from compact_common import (
    BASE_DIR,
    LOCAL,
    MODEL_DIR,
    MODEL_SHA256,
    MODEL_WEIGHTS_BYTES,
    TRUNCATED_BUNDLE,
    canonical_json,
    check_reference_identity,
    file_manifest,
    sha256_bytes,
    sha256_file,
)

RETAINED_LAYERS = 8
LAYER = 8


def tensor_sha256(tensor: torch.Tensor) -> str:
    value = tensor.detach().to("cpu").contiguous()
    if value.dtype == torch.bfloat16:
        return sha256_bytes(value.view(torch.int16).numpy().tobytes())
    return sha256_bytes(value.numpy().tobytes())


def record_tensor(name: str, tensor: torch.Tensor) -> dict:
    return {
        "name": name,
        "shape": list(tensor.shape),
        "dtype": str(tensor.dtype),
        "numel": int(tensor.numel()),
        "bytes": int(tensor.numel() * tensor.element_size()),
        "sha256": tensor_sha256(tensor),
    }


def main() -> int:
    check_reference_identity()
    if TRUNCATED_BUNDLE.exists():
        shutil.rmtree(TRUNCATED_BUNDLE)
    TRUNCATED_BUNDLE.mkdir(parents=True)

    source_config = BertConfig.from_pretrained(MODEL_DIR)
    if source_config.num_hidden_layers != 12:
        raise RuntimeError(f"expected 12 source layers, got {source_config.num_hidden_layers}")
    if source_config.hidden_size != 768 or source_config.vocab_size != 119547:
        raise RuntimeError("unexpected mBERT dimensions")

    full = BertModel.from_pretrained(
        MODEL_DIR, config=source_config, add_pooling_layer=False
    ).eval()
    full_state = full.state_dict()
    retained_names = [
        name
        for name in full_state
        if name.startswith("embeddings.")
        or any(name.startswith(f"encoder.layer.{index}.") for index in range(RETAINED_LAYERS))
    ]
    removed_names = [name for name in full_state if name not in set(retained_names)]
    if not retained_names:
        raise RuntimeError("no retained parameters")

    compact_config = BertConfig.from_pretrained(MODEL_DIR)
    compact_config.num_hidden_layers = RETAINED_LAYERS
    compact_config.output_hidden_states = True
    compact_config.architectures = ["BertModel"]
    compact = BertModel(compact_config, add_pooling_layer=False).eval()
    compact_state = compact.state_dict()
    missing = set(compact_state) - set(retained_names)
    if missing:
        raise RuntimeError(f"compact model contains unexpected keys: {sorted(missing)}")
    retained_state = {name: full_state[name] for name in compact_state}
    compact.load_state_dict(retained_state, strict=True)

    tensor_records = []
    for name, value in compact.state_dict().items():
        if name not in full_state:
            raise RuntimeError(f"{name}: not present in source model")
        if not torch.equal(value, full_state[name]):
            raise RuntimeError(f"{name}: retained tensor changed")
        tensor_records.append(record_tensor(name, value))

    compact.save_pretrained(TRUNCATED_BUNDLE, safe_serialization=True)
    for filename in ("tokenizer.json", "tokenizer_config.json", "vocab.txt"):
        shutil.copy2(MODEL_DIR / filename, TRUNCATED_BUNDLE / filename)

    reloaded = BertModel.from_pretrained(TRUNCATED_BUNDLE, add_pooling_layer=False).eval()
    reloaded_state = reloaded.state_dict()
    if set(reloaded_state) != set(retained_state):
        raise RuntimeError("reloaded compact model has a different state-dict key set")
    for name, value in reloaded_state.items():
        if not torch.equal(value, full_state[name]):
            raise RuntimeError(f"{name}: retained tensor changed after save/reload")

    source_files = [
        file_manifest(MODEL_DIR / name)
        for name in ("model.safetensors", "config.json", "tokenizer.json", "tokenizer_config.json", "vocab.txt")
    ]
    bundle_files = [
        file_manifest(path)
        for path in sorted(TRUNCATED_BUNDLE.iterdir())
        if path.is_file()
    ]

    import transformers.models.bert.modeling_bert as modeling_bert
    import inspect

    model_source = Path(inspect.getsourcefile(modeling_bert.BertModel))
    encoder_source = Path(inspect.getsourcefile(modeling_bert.BertEncoder))
    model_lines = inspect.getsource(modeling_bert.BertModel.forward).splitlines()
    encoder_lines = inspect.getsource(modeling_bert.BertEncoder.forward).splitlines()
    evidence_lines = {
        "bert_model_forward": [
            line for line in model_lines if "hidden_states" in line or "encoder_outputs" in line or "all_hidden_states" in line
        ],
        "bert_encoder_forward": [
            line for line in encoder_lines if "all_hidden_states" in line or "layer_module" in line or "hidden_states" in line
        ],
    }

    manifest = {
        "schema_version": "aligner-compact-model-v1",
        "task": "ALIGNER-COMPACT-01",
        "status": "BUILT",
        "source_model": {
            "repo_id": "google-bert/bert-base-multilingual-cased",
            "revision": "3f076fdb1ab68d5b2880cb87a0886f315b8146f8",
            "weights_sha256": MODEL_SHA256,
            "weights_bytes": MODEL_WEIGHTS_BYTES,
            "hidden_layers": source_config.num_hidden_layers,
            "hidden_size": source_config.hidden_size,
            "vocab_size": source_config.vocab_size,
            "files": source_files,
        },
        "derived_model": {
            "path": str(TRUNCATED_BUNDLE),
            "retained_encoder_layers": RETAINED_LAYERS,
            "retained_layer_indices": list(range(RETAINED_LAYERS)),
            "hidden_states_index": LAYER,
            "removed_encoder_layers": list(range(RETAINED_LAYERS, source_config.num_hidden_layers)),
            "pooler": "removed (not used by SimAlign)",
            "retained_parameter_count": sum(int(t.numel()) for t in compact.state_dict().values()),
            "retained_parameter_bytes": sum(
                int(t.numel() * t.element_size()) for t in compact.state_dict().values()
            ),
            "tensor_identity": "exact torch.equal for every retained tensor, before and after save/reload",
            "tensors": tensor_records,
            "removed_parameter_count": sum(int(full_state[name].numel()) for name in removed_names),
            "removed_parameter_names": removed_names,
            "files": bundle_files,
            "bundle_bytes": sum(item["bytes"] for item in bundle_files),
            "weights_file_bytes": (TRUNCATED_BUNDLE / "model.safetensors").stat().st_size,
        },
        "layer_mapping": {
            "meaning": (
                "transformers 4.44.2 BertEncoder appends the embedding output before the "
                "first layer and the output after each layer. hidden_states[0] is the "
                "embedding output; hidden_states[8] is the output after encoder layer 7, "
                "so exactly 8 encoder layers (0..7) are required."
            ),
            "transformers_version": "4.44.2",
            "bert_model_source": str(model_source),
            "bert_encoder_source": str(encoder_source),
            "source_lines": evidence_lines,
        },
        "notes": [
            "No model forward pass was used to construct this artifact.",
            "Tokenizer files are copied byte-for-byte from the frozen local snapshot.",
            "The original full model remains untouched in the reference worktree.",
        ],
    }
    (LOCAL / "model/truncated-manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "status": "BUILT",
                "retained_layers": RETAINED_LAYERS,
                "tensors": len(tensor_records),
                "bundle_bytes": manifest["derived_model"]["bundle_bytes"],
                "weights_sha256": sha256_file(TRUNCATED_BUNDLE / "model.safetensors"),
            },
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
