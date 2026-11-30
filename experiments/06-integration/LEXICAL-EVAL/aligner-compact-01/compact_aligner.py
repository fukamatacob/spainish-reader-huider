#!/usr/bin/env python3
"""Compact model loaders that preserve the accepted SimAlign call path."""

from __future__ import annotations

import time
from typing import Any

import numpy as np
import torch
from transformers import AutoConfig, AutoModel, AutoTokenizer, BertModel

from compact_common import CompactError, INPUT_BUNDLE_SHA256, MODEL_DIR, TRUNCATED_BUNDLE
from simalign_core import (
    canonical_json,
    extract_target_span,
    is_lexical,
    overlapping_source_indices,
    parse_source_span,
    sha256_bytes,
    tokenize,
)

MAX_LENGTH = 512
TORCH_THREADS = 8


class TorchEmbeddingLoader:
    """Exact transformers path used by upstream SimAlign EmbeddingLoader."""

    def __init__(self, model: Any, tokenizer: Any, layer: int = 8):
        self.emb_model = model
        self.tokenizer = tokenizer
        self.layer = layer
        self.last_inputs: dict[str, torch.Tensor] | None = None
        self.last_outputs: torch.Tensor | None = None

    def get_embed_list(self, sent_batch: list[str]) -> torch.Tensor:
        with torch.no_grad():
            if not isinstance(sent_batch[0], str):
                inputs = self.tokenizer(
                    sent_batch,
                    is_split_into_words=True,
                    padding=True,
                    truncation=True,
                    return_tensors="pt",
                )
            else:
                inputs = self.tokenizer(
                    sent_batch,
                    is_split_into_words=False,
                    padding=True,
                    truncation=True,
                    return_tensors="pt",
                )
            self.last_inputs = {key: value.detach().cpu().clone() for key, value in inputs.items()}
            hidden = self.emb_model(**inputs)["hidden_states"]
            if self.layer >= len(hidden):
                raise ValueError(
                    f"layer {self.layer} requested but model returned {len(hidden)} hidden states"
                )
            outputs = hidden[self.layer]
            self.last_outputs = outputs.detach().cpu()
            return outputs[:, 1:-1, :]


class OnnxEmbeddingLoader:
    """Same tokenizer and slicing as upstream, with ONNX Runtime as the model."""

    def __init__(self, session: Any, tokenizer: Any):
        self.session = session
        self.tokenizer = tokenizer
        self.last_inputs: dict[str, torch.Tensor] | None = None
        self.last_outputs: torch.Tensor | None = None
        self.input_names = [item.name for item in session.get_inputs()]
        self.output_names = [item.name for item in session.get_outputs()]

    def get_embed_list(self, sent_batch: list[str]) -> torch.Tensor:
        if not isinstance(sent_batch[0], str):
            inputs = self.tokenizer(
                sent_batch,
                is_split_into_words=True,
                padding=True,
                truncation=True,
                return_tensors="pt",
            )
        else:
            inputs = self.tokenizer(
                sent_batch,
                is_split_into_words=False,
                padding=True,
                truncation=True,
                return_tensors="pt",
            )
        self.last_inputs = {key: value.detach().cpu().clone() for key, value in inputs.items()}
        feed = {}
        for name in self.input_names:
            if name not in inputs:
                raise CompactError(f"ONNX input {name} is not produced by the tokenizer")
            feed[name] = inputs[name].numpy()
        outputs = self.session.run(self.output_names, feed)
        if len(outputs) != 1:
            raise CompactError(f"ONNX model returned {len(outputs)} outputs; expected 1")
        tensor = torch.from_numpy(np.asarray(outputs[0]))
        self.last_outputs = tensor.detach().cpu()
        return tensor[:, 1:-1, :]


def make_sentence_aligner(loader: TorchEmbeddingLoader | OnnxEmbeddingLoader) -> Any:
    from simalign.simalign import SentenceAligner

    aligner = SentenceAligner.__new__(SentenceAligner)
    aligner.model = "compact-8layer"
    aligner.token_type = "bpe"
    aligner.distortion = 0.0
    aligner.matching_methods = ["inter", "itermax"]
    aligner.device = torch.device("cpu")
    aligner.embed_loader = loader
    return aligner


def load_tokenizer(model_dir=TRUNCATED_BUNDLE) -> Any:
    tokenizer = AutoTokenizer.from_pretrained(str(model_dir), local_files_only=True)
    if getattr(tokenizer, "do_lower_case", False):
        raise CompactError("mBERT tokenizer unexpectedly lowercases input")
    return tokenizer


def load_torch_model(config_name: str) -> tuple[Any, Any]:
    if config_name == "full":
        config = AutoConfig.from_pretrained(str(MODEL_DIR), output_hidden_states=True)
        model = AutoModel.from_pretrained(str(MODEL_DIR), config=config)
        tokenizer = AutoTokenizer.from_pretrained(str(MODEL_DIR), local_files_only=True)
    elif config_name == "truncated":
        model = BertModel.from_pretrained(str(TRUNCATED_BUNDLE), add_pooling_layer=False)
        tokenizer = load_tokenizer(TRUNCATED_BUNDLE)
    else:
        raise CompactError(f"unknown PyTorch configuration {config_name}")
    model.eval()
    model.to(torch.device("cpu"))
    return model, tokenizer


def load_onnx_session(path, threads: int = TORCH_THREADS):
    import onnxruntime as ort

    options = ort.SessionOptions()
    options.intra_op_num_threads = threads
    options.inter_op_num_threads = 1
    options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    options.execution_mode = ort.ExecutionMode.ORT_SEQUENTIAL
    session = ort.InferenceSession(
        str(path), sess_options=options, providers=["CPUExecutionProvider"]
    )
    return session


def model_input_record(loader, source_bpe_count: int, target_bpe_count: int) -> dict[str, Any]:
    if loader.last_inputs is None:
        raise CompactError("model inputs were not captured")
    inputs = loader.last_inputs
    tensors = {}
    for key in ("input_ids", "attention_mask", "token_type_ids"):
        value = inputs.get(key)
        if value is None:
            raise CompactError(f"tokenizer did not produce {key}")
        tensors[key] = {
            "shape": list(value.shape),
            "sha256": sha256_bytes(value.numpy().tobytes()),
            "values": value.tolist(),
        }
    sequence_length = int(tensors["input_ids"]["shape"][1])
    if sequence_length > MAX_LENGTH:
        raise CompactError(f"model input length {sequence_length} exceeds {MAX_LENGTH}")
    return {
        "input_ids": tensors["input_ids"]["values"],
        "attention_mask": tensors["attention_mask"]["values"],
        "token_type_ids": tensors["token_type_ids"]["values"],
        "input_ids_sha256": tensors["input_ids"]["sha256"],
        "attention_mask_sha256": tensors["attention_mask"]["sha256"],
        "token_type_ids_sha256": tensors["token_type_ids"]["sha256"],
        "sequence_length": sequence_length,
        "source_subtoken_count": source_bpe_count,
        "target_subtoken_count": target_bpe_count,
        "source_special_tokens": 2,
        "target_special_tokens": 2,
        "max_length": MAX_LENGTH,
        "truncated": False,
    }


def capture_side_vectors(outputs, attention_mask, source_count: int, target_count: int) -> dict[str, Any]:
    """Capture source from batch row 0 and target from batch row 1.

    Both sequences are padded to one common batch length. The special tokens are
    excluded individually and the remaining active tokens are checked against
    each row's attention mask before slicing.
    """
    if not isinstance(outputs, torch.Tensor) or outputs.ndim != 3:
        raise CompactError("model outputs must be a 3-D tensor")
    if outputs.shape[0] != 2:
        raise CompactError(f"expected source+target batch size 2, got {outputs.shape[0]}")
    if outputs.shape[2] <= 0:
        raise CompactError("empty hidden dimension")
    if not isinstance(attention_mask, torch.Tensor) or attention_mask.shape != outputs.shape[:2]:
        raise CompactError("attention mask shape does not match the output batch")
    if source_count <= 0 or target_count <= 0:
        raise CompactError("source and target token counts must be positive")
    sequence_length = int(outputs.shape[1])
    if source_count + 2 > sequence_length or target_count + 2 > sequence_length:
        raise CompactError("source/target token count exceeds padded sequence length")
    mask = attention_mask.detach().cpu().numpy().astype(np.int8)
    source_mask = mask[0]
    target_mask = mask[1]
    if int(source_mask.sum()) != source_count + 2:
        raise CompactError(
            f"source attention mask has {int(source_mask.sum())} active tokens, "
            f"expected {source_count + 2}"
        )
    if int(target_mask.sum()) != target_count + 2:
        raise CompactError(
            f"target attention mask has {int(target_mask.sum())} active tokens, "
            f"expected {target_count + 2}"
        )
    if not np.all(source_mask[: source_count + 2] == 1):
        raise CompactError("source attention mask is not contiguous")
    if not np.all(target_mask[: target_count + 2] == 1):
        raise CompactError("target attention mask is not contiguous")
    if np.any(source_mask[source_count + 2 :]):
        raise CompactError("source padding mask is not zero after the sequence")
    if np.any(target_mask[target_count + 2 :]):
        raise CompactError("target padding mask is not zero after the sequence")
    source = outputs[0, 1 : 1 + source_count].detach().cpu().numpy()
    target = outputs[1, 1 : 1 + target_count].detach().cpu().numpy()
    if source.shape != (source_count, outputs.shape[2]):
        raise CompactError(f"unexpected source vector shape {source.shape}")
    if target.shape != (target_count, outputs.shape[2]):
        raise CompactError(f"unexpected target vector shape {target.shape}")
    return {
        "source": source,
        "target": target,
        "source_attention_mask": source_mask,
        "target_attention_mask": target_mask,
        "source_count": np.asarray(source_count, dtype=np.int32),
        "target_count": np.asarray(target_count, dtype=np.int32),
    }


def save_vectors(path, loader, source_count: int, target_count: int) -> None:
    if loader.last_outputs is None or loader.last_inputs is None:
        raise CompactError("model outputs or inputs were not captured")
    attention_mask = loader.last_inputs.get("attention_mask")
    if attention_mask is None:
        raise CompactError("attention mask was not captured")
    np.savez(
        path,
        **capture_side_vectors(loader.last_outputs, attention_mask, source_count, target_count),
    )


def run_case(
    row: dict[str, Any],
    aligner: Any,
    loader: Any,
    configuration: str,
    vectors_dir,
) -> tuple[list[dict[str, Any]], dict[str, Any], dict[str, Any]]:
    case_start = time.perf_counter()
    sentence = row["sentence"]
    mt_text = row["mt_text"]
    source_tokens = tokenize(sentence)
    target_tokens = tokenize(mt_text)
    source_bpe = [piece for token in source_tokens for piece in loader.tokenizer.tokenize(token["surface"])]
    target_bpe = [piece for token in target_tokens for piece in loader.tokenizer.tokenize(token["surface"])]
    if not source_bpe or not target_bpe:
        raise CompactError(f"{row['case_id']}: empty subword sequence")
    if len(source_bpe) + 2 > MAX_LENGTH or len(target_bpe) + 2 > MAX_LENGTH:
        raise CompactError(f"{row['case_id']}: subword sequence exceeds {MAX_LENGTH}")

    policies = {}
    for policy, span_field in (("tap", "tap"), ("u_longest", "u_longest_span")):
        span = parse_source_span(sentence, row[span_field], f"{row['case_id']}/{policy}")
        indices = overlapping_source_indices(source_tokens, span["start"], span["end"])
        if not indices:
            raise CompactError(f"{row['case_id']}/{policy}: no source token")
        if not any(is_lexical(source_tokens[index]["surface"]) for index in indices):
            raise CompactError(f"{row['case_id']}/{policy}: no lexical source token")
        policies[policy] = {
            "span": span,
            "span_out": {
                "surface": span["surface"],
                "start_utf16": span["start"],
                "end_utf16": span["end"],
            },
            "indices": indices,
        }

    prep_ms = (time.perf_counter() - case_start) * 1000.0
    align_start = time.perf_counter()
    pairs = aligner.get_word_aligns(
        [token["surface"] for token in source_tokens],
        [token["surface"] for token in target_tokens],
    )
    align_ms = (time.perf_counter() - align_start) * 1000.0
    if set(pairs) != {"inter", "itermax"}:
        raise CompactError(f"{row['case_id']}: unexpected alignment keys {sorted(pairs)}")

    if loader.last_inputs is None:
        raise CompactError(f"{row['case_id']}: model inputs not captured")
    sequence_length = int(loader.last_inputs["input_ids"].shape[1])
    expected_length = max(len(source_bpe), len(target_bpe)) + 2
    if sequence_length != expected_length:
        raise CompactError(
            f"{row['case_id']}: sequence length {sequence_length} != {expected_length}"
        )
    if len(source_bpe) + 2 > MAX_LENGTH or len(target_bpe) + 2 > MAX_LENGTH:
        raise CompactError(f"{row['case_id']}: silent tokenizer truncation")

    input_record = {
        "case_id": row["case_id"],
        **model_input_record(loader, len(source_bpe), len(target_bpe)),
    }
    pairs_sha = {
        "inter": sha256_bytes(canonical_json(pairs["inter"])),
        "itermax": sha256_bytes(canonical_json(pairs["itermax"])),
    }
    raw = {
        "case_id": row["case_id"],
        "sentence_sha256": row["sentence_sha256"],
        "mt_sha256": row["mt_sha256"],
        "source_tokens": [
            {key: token[key] for key in ("index", "surface", "start_utf16", "end_utf16")}
            for token in source_tokens
        ],
        "target_tokens": [
            {key: token[key] for key in ("index", "surface", "start_utf16", "end_utf16")}
            for token in target_tokens
        ],
        "source_subtokens": source_bpe,
        "target_subtokens": target_bpe,
        "methods": {
            "argmax": {"pairs": pairs["inter"], "pairs_sha256": pairs_sha["inter"]},
            "itermax": {"pairs": pairs["itermax"], "pairs_sha256": pairs_sha["itermax"]},
        },
    }
    vectors_dir.mkdir(parents=True, exist_ok=True)
    save_vectors(vectors_dir / f"{row['case_id']}.npz", loader, len(source_bpe), len(target_bpe))

    predictions = []
    for policy, policy_data in policies.items():
        for method, key in (("argmax", "inter"), ("itermax", "itermax")):
            extract_start = time.perf_counter()
            extraction = extract_target_span(
                mt_text,
                target_tokens,
                pairs[key],
                len(source_tokens),
                policy_data["indices"],
            )
            extract_ms = (time.perf_counter() - extract_start) * 1000.0
            span = extraction.get("target_span")
            predictions.append(
                {
                    "schema_version": "aligner-compact-prediction-v1",
                    "experiment_id": "ALIGNER-COMPACT-01",
                    "configuration": configuration,
                    "case_id": row["case_id"],
                    "method": method,
                    "policy": policy,
                    "tap": row["tap"],
                    "selected_source_span": policy_data["span_out"],
                    "source_token_indices": policy_data["indices"],
                    "sentence_sha256": row["sentence_sha256"],
                    "mt_sha256": row["mt_sha256"],
                    "target_en_span": span,
                    "primary_translation": None if span is None else span["surface"],
                    "status": extraction["status"],
                    "abstention_reason": extraction.get("abstention_reason"),
                    "linked_target_indices": extraction["linked_target_indices"],
                    "retained_target_indices": extraction["retained_target_indices"],
                    "pairs_sha256": pairs_sha[key],
                    "model_input_sha256": input_record["input_ids_sha256"],
                    "timing": {
                        "preprocessing_ms": round(prep_ms, 3),
                        "alignment_joint_ms": round(align_ms, 3),
                        "extraction_ms": round(extract_ms, 3),
                        "case_total_ms": round((time.perf_counter() - case_start) * 1000.0, 3),
                    },
                    "evidence": {
                        "input_bundle_sha256": INPUT_BUNDLE_SHA256,
                        "policy_manifest_sha256": row["policy_manifest_sha256"],
                        "mt_only_sha256": row["mt_only_sha256"],
                        "u_longest_predictions_sha256": row["u_longest_predictions_sha256"],
                    },
                }
            )
    return predictions, input_record, raw
