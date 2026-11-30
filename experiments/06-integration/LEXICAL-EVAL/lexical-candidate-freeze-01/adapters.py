#!/usr/bin/env python3
"""Lazy production adapters for accepted LEXICAL-EVAL components.

All neural/model imports happen only when the adapters are instantiated.  The
trusted code identity, runtime lock and tokenizer bundle are checked before any
model object is created.
"""

from __future__ import annotations

import hashlib
import importlib.metadata
import re
import sys
from pathlib import Path
from typing import Any

from candidate_contracts import (
    Backends,
    CandidateError,
    CandidateResult,
    InputRow,
    SpanSelection,
    Translation,
)
from candidate_runner import canonical_json, sha256_bytes, sha256_text, utf16_slice
from model_guards import MAX_LENGTH, validate_bpe_lengths, validate_model_input_arrays, validate_token_id_rows

EVAL_DIR = Path(__file__).resolve().parent.parent
BASE_DIR = Path(__file__).resolve().parent
BERGAMOT_DIR = EVAL_DIR / "bergamot-desktop-01"
MWE_DIR = EVAL_DIR / "mwe-source-unit-01"
ALIGNER_DIR = EVAL_DIR / "aligner-compact-01"
SIMALIGN_WT = EVAL_DIR.parents[3] / "simalign-desktop-01/experiments/06-integration/LEXICAL-EVAL/simalign-desktop-01"
SIMALIGN_CORE = SIMALIGN_WT / "simalign_core.py"
SIMALIGN_SRC = SIMALIGN_WT / ".simalign-src/simalign"
SIMALIGN_UPSTREAM_ROOT = SIMALIGN_SRC.parent

CODE_PATHS = {
    "candidate_contracts.py": BASE_DIR / "candidate_contracts.py",
    "candidate_cli.py": BASE_DIR / "candidate_cli.py",
    "candidate_runner.py": BASE_DIR / "candidate_runner.py",
    "adapters.py": BASE_DIR / "adapters.py",
    "model_guards.py": BASE_DIR / "model_guards.py",
    "run_bergamot.py": BERGAMOT_DIR / "run_bergamot.py",
    "mwe_core.py": MWE_DIR / "mwe_core.py",
    "compact_aligner.py": ALIGNER_DIR / "compact_aligner.py",
    "compact_common.py": ALIGNER_DIR / "compact_common.py",
    "simalign_core.py": SIMALIGN_CORE,
    "__init__.py": SIMALIGN_SRC / "__init__.py",
    "simalign.py": SIMALIGN_SRC / "simalign.py",
    "utils.py": SIMALIGN_SRC / "utils.py",
}
TOKENIZER_NAMES = {"tokenizer.json", "tokenizer_config.json", "vocab.txt"}
SENSITIVE_TOKENIZER_EXTRAS = {
    "added_tokens.json",
    "special_tokens_map.json",
    "tokenizer.model",
    "vocab.json",
    "merges.txt",
    "sentencepiece.bpe.model",
    "spiece.model",
}


def _prepend(path: Path) -> None:
    text = str(path)
    if text not in sys.path:
        sys.path.insert(0, text)


def _normalized_name(name: str) -> str:
    return re.sub(r"[-_.]+", "-", name).lower()


def verify_accepted_code(trusted_code: dict[str, str]) -> dict[str, str]:
    if not isinstance(trusted_code, dict):
        raise CandidateError("trusted code identities are missing")
    missing = [name for name in CODE_PATHS if name not in trusted_code]
    if missing:
        raise CandidateError(f"trusted code identities missing: {', '.join(missing)}")
    for name, path in CODE_PATHS.items():
        if not path.is_file():
            raise CandidateError(f"accepted source missing: {path}")
        actual = sha256_bytes(path.read_bytes())
        if actual != trusted_code[name]:
            raise CandidateError(f"accepted source hash mismatch: {path}")
    return {name: str(path) for name, path in CODE_PATHS.items()}


def assert_module_origin(module: Any, expected: Path) -> None:
    actual = getattr(module, "__file__", None)
    if actual is None:
        raise CandidateError(f"module {module.__name__} has no source origin")
    if Path(actual).resolve() != expected.resolve():
        raise CandidateError(
            f"module {module.__name__} loaded from {actual}, expected {expected}"
        )


def verify_runtime_dependencies(lock_paths: list[Path]) -> dict[str, str]:
    errors = []
    verified = {}
    for lock_path in lock_paths:
        if not lock_path.is_file():
            errors.append(f"missing dependency lock: {lock_path}")
            continue
        for line in lock_path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            if "==" not in line:
                errors.append(f"unparseable lock line: {line}")
                continue
            name, expected = line.split("==", 1)
            name = name.strip()
            expected = expected.strip()
            normalized = _normalized_name(name)
            try:
                actual = importlib.metadata.version(name)
            except importlib.metadata.PackageNotFoundError:
                actual = None
            if actual != expected:
                errors.append(f"{name}: installed {actual} != locked {expected}")
            verified[normalized] = expected
    if errors:
        raise CandidateError("runtime dependency mismatch:\n" + "\n".join(errors))
    return verified


def verify_tokenizer_bundle(
    tokenizer_file: Path,
    tokenizer_config: Path,
    vocab: Path,
    expected_hashes: dict[str, str] | None = None,
) -> Path:
    paths = [tokenizer_file.resolve(), tokenizer_config.resolve(), vocab.resolve()]
    if [path.name for path in paths] != ["tokenizer.json", "tokenizer_config.json", "vocab.txt"]:
        raise CandidateError("tokenizer bundle must use tokenizer.json/tokenizer_config.json/vocab.txt")
    parent = paths[0].parent
    if any(path.parent != parent for path in paths):
        raise CandidateError("tokenizer files must share one directory")
    for path in paths:
        if not path.is_file():
            raise CandidateError(f"tokenizer file missing: {path}")
        if expected_hashes and path.name in expected_hashes:
            if sha256_bytes(path.read_bytes()) != expected_hashes[path.name]:
                raise CandidateError(f"tokenizer file hash mismatch: {path}")
    for child in parent.iterdir():
        if child.name in SENSITIVE_TOKENIZER_EXTRAS:
            raise CandidateError(f"unverified tokenizer-affecting file: {child}")
    return parent


def verify_model_config(config_file: Path, tokenizer_dir: Path, trusted_assets: dict[str, dict[str, Any]]) -> Path:
    config_path = config_file.resolve()
    if config_path.name != "config.json" or config_path.parent != tokenizer_dir.resolve():
        raise CandidateError("actual model config.json must be in the verified tokenizer directory")
    if not config_path.is_file():
        raise CandidateError(f"actual model config.json is missing: {config_path}")
    if sha256_bytes(config_path.read_bytes()) != trusted_assets["simalign_config"]["sha256"]:
        raise CandidateError("actual model config.json hash mismatch")
    return config_path


def verify_config_render(source: str, rendered: str, model: Path, vocab: Path, shortlist: Path) -> None:
    values = {"models:": [str(model)], "vocabs:": [str(vocab), str(vocab)], "shortlist:": [str(shortlist)]}
    source_lines = source.splitlines(keepends=True)
    rendered_lines = rendered.splitlines(keepends=True)
    if len(source_lines) != len(rendered_lines):
        raise CandidateError("rendered config changed the number of lines")
    section = None
    index = 0
    replaced = 0
    for original, actual in zip(source_lines, rendered_lines):
        stripped = original.strip()
        if stripped in values:
            section = stripped
            index = 0
            if actual != original:
                raise CandidateError(f"rendered config changed a section header: {stripped}")
            continue
        if section is not None and stripped.startswith("- "):
            if section == "shortlist:" and stripped == "- false":
                if actual != original:
                    raise CandidateError("rendered config changed the shortlist flag")
                continue
            replacement = values[section]
            if index >= len(replacement):
                raise CandidateError("config contains an unexpected asset path line")
            indent = original[: len(original) - len(original.lstrip())]
            newline = "\n" if original.endswith("\n") else ""
            expected = f"{indent}- {replacement[index]}{newline}"
            if actual != expected:
                raise CandidateError("rendered config changed an unauthorized line")
            index += 1
            replaced += 1
            continue
        if actual != original:
            raise CandidateError(f"rendered config changed an unauthorized line: {stripped}")
    if replaced != sum(len(items) for items in values.values()):
        raise CandidateError("rendered config did not replace every authorized asset path")


def render_bergamot_config(
    source: Path,
    target: Path,
    model: Path,
    vocab: Path,
    shortlist: Path,
) -> Path:
    values = {"models:": [str(model)], "vocabs:": [str(vocab), str(vocab)], "shortlist:": [str(shortlist)]}
    text = source.read_text(encoding="utf-8")
    section = None
    index = 0
    output = []
    for line in text.splitlines(keepends=True):
        stripped = line.strip()
        if stripped in values:
            section = stripped
            index = 0
            output.append(line)
            continue
        if section is not None and stripped.startswith("- "):
            replacement = values[section]
            if index < len(replacement):
                indent = line[: len(line) - len(line.lstrip())]
                newline = "\n" if line.endswith("\n") else ""
                line = f"{indent}- {replacement[index]}{newline}"
                index += 1
            output.append(line)
            continue
        output.append(line)
    rendered = "".join(output)
    verify_config_render(text, rendered, model, vocab, shortlist)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(rendered, encoding="utf-8")
    return target


class ULongestSelector:
    def __init__(self, inventory_path: Path, trusted_code: dict[str, str]):
        _prepend(MWE_DIR)
        import mwe_core

        assert_module_origin(mwe_core, CODE_PATHS["mwe_core.py"])
        self._core = mwe_core
        entries, sequences = mwe_core.load_inventory(inventory_path)
        self._index = mwe_core.InventoryIndex(entries, sequences)
        self.inventory_sha256 = sha256_bytes(inventory_path.read_bytes())

    def __call__(self, row: InputRow) -> SpanSelection:
        core = self._core
        tokens = core.tokenize(row.sentence)
        start, end = core.tap_token_indices(tokens, row.tap)
        candidates = self._index.generate(row.sentence, tokens, start, end)
        selection = core.select_longest(candidates, row.tap)
        return SpanSelection(
            status=selection["status"],
            selected_span=selection["selected_span"],
            selected_is_tap=selection["selected_is_tap"],
            candidate_status=core.candidate_status(candidates),
            candidate_count=len(candidates),
            selector="u_longest",
        )


class BergamotTranslator:
    def __init__(
        self,
        probe_path: Path,
        config_path: Path,
        work_dir: Path,
        model_path: Path,
        vocab_path: Path,
        shortlist_path: Path,
    ):
        _prepend(BERGAMOT_DIR)
        import run_bergamot

        assert_module_origin(run_bergamot, CODE_PATHS["run_bergamot.py"])
        self._run = run_bergamot
        # The accepted probe runs with a different child cwd.  Resolve every
        # path that crosses that subprocess boundary before rendering config.
        self._probe = probe_path.resolve()
        self._accepted_config = config_path.resolve()
        self._work = work_dir.resolve()
        self._work.mkdir(parents=True, exist_ok=True)
        self._config = render_bergamot_config(
            self._accepted_config,
            self._work / "config.yml",
            model_path.resolve(),
            vocab_path.resolve(),
            shortlist_path.resolve(),
        )
        self.accepted_config_sha256 = sha256_bytes(self._accepted_config.read_bytes())
        self.rendered_config_sha256 = sha256_bytes(self._config.read_bytes())

    def __call__(self, cases: list[tuple[InputRow, SpanSelection]]) -> dict[str, Translation]:
        rows = [
            {
                "case_id": row.case_id,
                "input_mode": "given_span",
                "sentence": row.sentence,
                "tap": row.tap,
                "given_span": selection.selected_span,
            }
            for row, selection in cases
        ]
        probes, meta, _, _ = self._run.run_probe(self._probe, self._config, rows, self._work)
        result = {}
        for row, probe in zip(rows, probes):
            if probe.get("error"):
                raise CandidateError(f"{row['case_id']}: Bergamot error: {probe['error']}")
            translation = probe.get("translation")
            if not isinstance(translation, str) or not translation:
                raise CandidateError(f"{row['case_id']}: empty Bergamot translation")
            result[row["case_id"]] = Translation(
                text=translation,
                sha256=sha256_text(translation),
                evidence={
                    "probe": probe,
                    "probe_meta": meta,
                    "probe_sha256": sha256_bytes(canonical_json(probe)),
                    "accepted_config_sha256": self.accepted_config_sha256,
                    "rendered_config_sha256": self.rendered_config_sha256,
                },
            )
        return result


class NativeExtractor:
    def __init__(self, trusted_code: dict[str, str]):
        _prepend(BERGAMOT_DIR)
        import run_bergamot

        assert_module_origin(run_bergamot, CODE_PATHS["run_bergamot.py"])
        self._run = run_bergamot

    def __call__(self, row: InputRow, selection: SpanSelection, translation: Translation) -> CandidateResult:
        probe = translation.evidence.get("probe")
        if not isinstance(probe, dict):
            return CandidateResult(
                status="ERROR",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=None,
                error={"code": "MISSING_BERGAMOT_PROBE", "message": "translation evidence has no probe"},
            )
        start = self._run.utf16_to_utf8_offset(row.sentence, selection.selected_span["start_utf16"])
        end = self._run.utf16_to_utf8_offset(row.sentence, selection.selected_span["end_utf16"])
        span, reason = self._run.native_extraction(probe, start, end)
        evidence = {
            "source_span": selection.selected_span,
            "source_start_utf8": start,
            "source_end_utf8": end,
            "probe_sha256": translation.evidence.get("probe_sha256"),
        }
        if span is None:
            return CandidateResult(
                status="ABSTAIN",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=reason or "NATIVE_EXTRACTION_ABSTAIN",
                evidence=evidence,
            )
        public = {"surface": span["surface"], "start": span["start"], "end": span["end"]}
        if utf16_slice(translation.text, public["start"], public["end"]) != public["surface"]:
            return CandidateResult(
                status="ERROR",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=None,
                evidence=evidence,
                error={"code": "NATIVE_SPAN_MISMATCH", "message": "native span does not match MT"},
            )
        return CandidateResult(
            status="OK",
            target_en_span=public,
            primary_translation=public["surface"],
            abstention_reason=None,
            evidence=evidence,
        )


class VerifiedOnnxEmbeddingLoader:
    """ONNX loader that validates actual inputs before session.run."""

    def __init__(self, session: Any, tokenizer: Any):
        self.session = session
        self.tokenizer = tokenizer
        self.last_inputs = None
        self.last_outputs = None
        self.last_model_input = None

    def get_embed_list(self, sent_batch: list[str]):
        import numpy as np
        import torch

        if isinstance(sent_batch[0], str):
            source_words = sent_batch[0].split()
            target_words = sent_batch[1].split()
            split_words = False
        else:
            source_words = list(sent_batch[0])
            target_words = list(sent_batch[1])
            split_words = True
        source_bpe = [piece for word in source_words for piece in self.tokenizer.tokenize(word)]
        target_bpe = [piece for word in target_words for piece in self.tokenizer.tokenize(word)]
        validate_bpe_lengths(source_bpe, target_bpe)
        inputs = self.tokenizer(
            sent_batch,
            is_split_into_words=split_words,
            padding=True,
            truncation=False,
            return_tensors="pt",
        )
        ids = inputs["input_ids"].tolist()
        masks = inputs["attention_mask"].tolist()
        types = inputs["token_type_ids"].tolist()
        model_input = validate_model_input_arrays(
            ids, masks, types, len(source_bpe), len(target_bpe), MAX_LENGTH
        )
        cls_id = self.tokenizer.cls_token_id
        sep_id = self.tokenizer.sep_token_id
        expected_rows = []
        for bpe in (source_bpe, target_bpe):
            expected_rows.append([cls_id, *[self.tokenizer.convert_tokens_to_ids(piece) for piece in bpe], sep_id])
        validate_token_id_rows(ids, expected_rows)
        self.last_inputs = {key: value.detach().cpu().clone() for key, value in inputs.items()}
        self.last_model_input = model_input
        feed = {
            "input_ids": inputs["input_ids"].numpy(),
            "attention_mask": inputs["attention_mask"].numpy(),
            "token_type_ids": inputs["token_type_ids"].numpy(),
        }
        outputs = self.session.run(None, feed)
        if len(outputs) != 1:
            raise CandidateError(f"ONNX model returned {len(outputs)} outputs; expected 1")
        tensor = torch.from_numpy(np.asarray(outputs[0]))
        self.last_outputs = tensor.detach().cpu()
        return tensor[:, 1:-1, :]


class SimalignInt8Argmax:
    def __init__(
        self,
        onnx_path: Path,
        tokenizer_file: Path,
        tokenizer_config: Path,
        vocab: Path,
        model_config: Path,
        expected_tokenizer_hashes: dict[str, str],
        trusted_assets: dict[str, dict[str, Any]],
    ):
        tokenizer_dir = verify_tokenizer_bundle(tokenizer_file, tokenizer_config, vocab, expected_tokenizer_hashes)
        config_path = verify_model_config(model_config, tokenizer_dir, trusted_assets)
        _prepend(SIMALIGN_UPSTREAM_ROOT)
        _prepend(ALIGNER_DIR)
        import compact_aligner
        import simalign_core
        import simalign.simalign as upstream
        import simalign.utils as upstream_utils

        assert_module_origin(compact_aligner, CODE_PATHS["compact_aligner.py"])
        assert_module_origin(simalign_core, CODE_PATHS["simalign_core.py"])
        assert_module_origin(upstream, CODE_PATHS["simalign.py"])
        assert_module_origin(upstream_utils, CODE_PATHS["utils.py"])
        import simalign

        assert_module_origin(simalign, CODE_PATHS["__init__.py"])
        if "compact_common" in sys.modules:
            assert_module_origin(sys.modules["compact_common"], CODE_PATHS["compact_common.py"])

        self._compact = compact_aligner
        self._tokenize = simalign_core.tokenize
        self._is_lexical = simalign_core.is_lexical
        self._parse_source_span = simalign_core.parse_source_span
        try:
            self._tokenizer = compact_aligner.load_tokenizer(tokenizer_dir)
        except Exception as exc:  # noqa: BLE001
            raise CandidateError(f"accepted tokenizer loader failed: {type(exc).__name__}: {exc}") from exc
        session = compact_aligner.load_onnx_session(onnx_path)
        self._loader = VerifiedOnnxEmbeddingLoader(session, self._tokenizer)
        self._aligner = compact_aligner.make_sentence_aligner(self._loader)
        self.model_config_path = config_path
        assert_module_origin(sys.modules["simalign.simalign"], CODE_PATHS["simalign.py"])
        assert_module_origin(sys.modules["simalign.utils"], CODE_PATHS["utils.py"])

    def __call__(self, row: InputRow, selection: SpanSelection, translation: Translation) -> CandidateResult:
        from simalign_core import overlapping_source_indices

        source_tokens = self._tokenize(row.sentence)
        target_tokens = self._tokenize(translation.text)
        source_bpe = [
            piece for token in source_tokens for piece in self._tokenizer.tokenize(token["surface"])
        ]
        target_bpe = [
            piece for token in target_tokens for piece in self._tokenizer.tokenize(token["surface"])
        ]
        try:
            validate_bpe_lengths(source_bpe, target_bpe)
        except CandidateError as exc:
            return CandidateResult(
                status="ERROR",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=None,
                error={"code": "MODEL_INPUT_GUARD", "message": str(exc)},
            )
        span = self._parse_source_span(row.sentence, selection.selected_span, "selected source span")
        source_indices = overlapping_source_indices(source_tokens, span["start"], span["end"])
        if not source_indices:
            return CandidateResult(
                status="ABSTAIN",
                target_en_span=None,
                primary_translation=None,
                abstention_reason="NO_SOURCE_TOKEN_OVERLAP",
            )
        if not any(self._is_lexical(source_tokens[index]["surface"]) for index in source_indices):
            return CandidateResult(
                status="ABSTAIN",
                target_en_span=None,
                primary_translation=None,
                abstention_reason="NO_LEXICAL_SOURCE_TOKEN",
            )
        try:
            pairs = self._aligner.get_word_aligns(
                [token["surface"] for token in source_tokens],
                [token["surface"] for token in target_tokens],
            )
        except Exception as exc:  # noqa: BLE001 - guard fail-closed, no session result
            return CandidateResult(
                status="ERROR",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=None,
                error={"code": "MODEL_INPUT_GUARD", "message": f"{type(exc).__name__}: {exc}"},
            )
        model_input = self._loader.last_model_input
        if model_input is None:
            return CandidateResult(
                status="ERROR",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=None,
                error={"code": "MODEL_INPUT_GUARD", "message": "model inputs were not validated"},
            )
        extraction = self._compact.extract_target_span(
            translation.text,
            target_tokens,
            pairs["inter"],
            len(source_tokens),
            source_indices,
        )
        evidence = {
            "source_span": selection.selected_span,
            "source_token_indices": source_indices,
            "source_tokens": [
                {key: token[key] for key in ("index", "surface", "start_utf16", "end_utf16")}
                for token in source_tokens
            ],
            "target_tokens": [
                {key: token[key] for key in ("index", "surface", "start_utf16", "end_utf16")}
                for token in target_tokens
            ],
            "source_bpe": source_bpe,
            "target_bpe": target_bpe,
            "model_input": model_input,
            "pairs": pairs["inter"],
        }
        if extraction["status"] != "OK":
            return CandidateResult(
                status="ABSTAIN",
                target_en_span=None,
                primary_translation=None,
                abstention_reason=extraction["abstention_reason"],
                evidence=evidence,
            )
        return CandidateResult(
            status="OK",
            target_en_span=extraction["target_span"],
            primary_translation=extraction["target_span"]["surface"],
            abstention_reason=None,
            evidence=evidence,
        )


def production_backends(
    spec: dict[str, Any],
    output_dir: Path,
    trusted_code: dict[str, str],
    trusted_assets: dict[str, dict[str, Any]],
) -> Backends:
    assets = spec["assets"]
    origins = verify_accepted_code(trusted_code)
    runtime = verify_runtime_dependencies(
        [assets["bergamot_requirements"], assets["simalign_requirements"]]
    )
    tokenizer_hashes = {
        "tokenizer.json": trusted_assets["simalign_tokenizer"]["sha256"],
        "tokenizer_config.json": trusted_assets["simalign_tokenizer_config"]["sha256"],
        "vocab.txt": trusted_assets["simalign_vocab"]["sha256"],
    }
    verify_tokenizer_bundle(
        assets["simalign_tokenizer"],
        assets["simalign_tokenizer_config"],
        assets["simalign_vocab"],
        tokenizer_hashes,
    )
    selector = ULongestSelector(assets["u_inventory"], trusted_code)
    translator = BergamotTranslator(
        assets["bergamot_probe"],
        assets["bergamot_config"],
        output_dir / "bergamot",
        assets["bergamot_model"],
        assets["bergamot_vocab"],
        assets["bergamot_shortlist"],
    )
    native = NativeExtractor(trusted_code)
    aligner = SimalignInt8Argmax(
        assets["simalign_onnx"],
        assets["simalign_tokenizer"],
        assets["simalign_tokenizer_config"],
        assets["simalign_vocab"],
        assets["simalign_config"],
        tokenizer_hashes,
        trusted_assets,
    )
    module_names = {
        "candidate_contracts.py": "candidate_contracts",
        "candidate_cli.py": "candidate_cli",
        "candidate_runner.py": "candidate_runner",
        "adapters.py": "adapters",
        "model_guards.py": "model_guards",
        "run_bergamot.py": "run_bergamot",
        "mwe_core.py": "mwe_core",
        "compact_aligner.py": "compact_aligner",
        "compact_common.py": "compact_common",
        "simalign_core.py": "simalign_core",
        "__init__.py": "simalign",
        "simalign.py": "simalign.simalign",
        "utils.py": "simalign.utils",
    }
    actual_origins = {
        name: getattr(sys.modules[module], "__file__", None)
        for name, module in module_names.items()
        if module in sys.modules
    }
    identity = {
        "code": origins,
        "runtime_dependencies": runtime,
        "module_origins": actual_origins,
        "tokenizer_files": {
            "tokenizer.json": str(assets["simalign_tokenizer"]),
            "tokenizer_config.json": str(assets["simalign_tokenizer_config"]),
            "vocab.txt": str(assets["simalign_vocab"]),
        },
    }
    return Backends(
        select_span=selector,
        translate_batch=translator,
        native_extract=native,
        argmax_extract=aligner,
        identity=identity,
    )
