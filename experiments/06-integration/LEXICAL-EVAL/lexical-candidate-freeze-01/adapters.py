#!/usr/bin/env python3
"""Lazy production adapters for accepted LEXICAL-EVAL components.

Imports of torch, ONNX Runtime, the mBERT tokenizer, the U inventory and the
accepted Bergamot/SimAlign modules happen only when these adapters are
instantiated.  Phase 0 tests use synthetic backends and never import this
module.
"""

from __future__ import annotations

import hashlib
import sys
from pathlib import Path
from typing import Any

from candidate_runner import (
    Backends,
    CandidateResult,
    CandidateError,
    InputRow,
    SpanSelection,
    Translation,
    canonical_json,
    sha256_bytes,
    sha256_text,
    utf16_slice,
)

EVAL_DIR = Path(__file__).resolve().parent.parent
BERGAMOT_DIR = EVAL_DIR / "bergamot-desktop-01"
MWE_DIR = EVAL_DIR / "mwe-source-unit-01"
ALIGNER_DIR = EVAL_DIR / "aligner-compact-01"


def _prepend(path: Path) -> None:
    text = str(path)
    if text not in sys.path:
        sys.path.insert(0, text)


class ULongestSelector:
    def __init__(self, inventory_path: Path):
        _prepend(MWE_DIR)
        import mwe_core  # lazy

        self._core = mwe_core
        entries, sequences = mwe_core.load_inventory(inventory_path)
        self._index = mwe_core.InventoryIndex(entries, sequences)
        self.inventory_sha256 = mwe_core.sha256_file(inventory_path)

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


def render_bergamot_config(
    source: Path,
    target: Path,
    model: Path,
    vocab: Path,
    shortlist: Path,
) -> Path:
    """Copy the accepted config, replacing only the asset path lines.

    Relative paths in the accepted config resolve against the accepted
    Bergamot experiment directory.  Phase 1 uses explicit external asset paths,
    so the runner writes a derived config with exactly those paths.  All other
    settings and ordering are preserved byte-for-byte apart from the path
    lines.
    """
    values = {
        "models:": [str(model)],
        "vocabs:": [str(vocab), str(vocab)],
        "shortlist:": [str(shortlist)],
    }
    section = None
    index = 0
    replaced = 0
    output = []
    for line in source.read_text(encoding="utf-8").splitlines(keepends=True):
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
                replaced += 1
            output.append(line)
            continue
        output.append(line)
    if replaced != sum(len(items) for items in values.values()):
        raise CandidateError(
            f"accepted config did not contain the expected asset path lines: replaced {replaced}"
        )
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("".join(output), encoding="utf-8")
    return target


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
        import run_bergamot  # lazy

        self._run = run_bergamot
        self._probe = probe_path
        self._accepted_config = config_path
        self._work = work_dir
        self._work.mkdir(parents=True, exist_ok=True)
        self._config = render_bergamot_config(
            config_path,
            self._work / "config.yml",
            model_path,
            vocab_path,
            shortlist_path,
        )
        self.accepted_config_sha256 = sha256_bytes(config_path.read_bytes())
        self.rendered_config_sha256 = sha256_bytes(self._config.read_bytes())

    def __call__(self, cases: list[tuple[InputRow, SpanSelection]]) -> dict[str, Translation]:
        rows = []
        for row, selection in cases:
            rows.append(
                {
                    "case_id": row.case_id,
                    "input_mode": "given_span",
                    "sentence": row.sentence,
                    "tap": row.tap,
                    "given_span": selection.selected_span,
                }
            )
        probes, meta, _, _ = self._run.run_probe(
            self._probe, self._config, rows, self._work
        )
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
    def __init__(self):
        _prepend(BERGAMOT_DIR)
        import run_bergamot  # lazy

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


class SimalignInt8Argmax:
    def __init__(self, onnx_path: Path, tokenizer_file: Path):
        _prepend(ALIGNER_DIR)
        import compact_aligner  # lazy: torch/transformers/onnxruntime
        from simalign_core import parse_source_span, tokenize

        self._compact = compact_aligner
        self._tokenize = tokenize
        self._parse_source_span = parse_source_span
        tokenizer_dir = tokenizer_file.parent
        tokenizer = compact_aligner.load_tokenizer(tokenizer_dir)
        session = compact_aligner.load_onnx_session(onnx_path)
        self._loader = compact_aligner.OnnxEmbeddingLoader(session, tokenizer)
        self._aligner = compact_aligner.make_sentence_aligner(self._loader)

    def __call__(self, row: InputRow, selection: SpanSelection, translation: Translation) -> CandidateResult:
        from simalign_core import overlapping_source_indices

        source_tokens = self._tokenize(row.sentence)
        target_tokens = self._tokenize(translation.text)
        span = self._parse_source_span(row.sentence, selection.selected_span, "selected source span")
        source_indices = overlapping_source_indices(source_tokens, span["start"], span["end"])
        if not source_indices:
            return CandidateResult(
                status="ABSTAIN",
                target_en_span=None,
                primary_translation=None,
                abstention_reason="NO_SOURCE_TOKEN_OVERLAP",
            )
        pairs = self._aligner.get_word_aligns(
            [token["surface"] for token in source_tokens],
            [token["surface"] for token in target_tokens],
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
            "pairs": pairs["inter"],
            "source_tokens": [
                {key: token[key] for key in ("index", "surface", "start_utf16", "end_utf16")}
                for token in source_tokens
            ],
            "target_tokens": [
                {key: token[key] for key in ("index", "surface", "start_utf16", "end_utf16")}
                for token in target_tokens
            ],
            "model_input_sha256": (
                sha256_bytes(self._loader.last_inputs["input_ids"].numpy().tobytes())
                if self._loader.last_inputs and "input_ids" in self._loader.last_inputs
                else None
            ),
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


def production_backends(spec: dict[str, Any], output_dir: Path) -> Backends:
    assets = spec["assets"]
    selector = ULongestSelector(assets["u_inventory"]["path"])
    translator = BergamotTranslator(
        assets["bergamot_probe"]["path"],
        assets["bergamot_config"]["path"],
        output_dir / "bergamot",
        assets["bergamot_model"]["path"],
        assets["bergamot_vocab"]["path"],
        assets["bergamot_shortlist"]["path"],
    )
    native = NativeExtractor()
    aligner = SimalignInt8Argmax(
        assets["simalign_onnx"]["path"],
        assets["simalign_tokenizer"]["path"],
    )
    return Backends(
        select_span=selector,
        translate_batch=translator,
        native_extract=native,
        argmax_extract=aligner,
    )
