#!/usr/bin/env python3
"""Frozen SEMDEV orchestration. Importing this module never loads a runtime."""

from __future__ import annotations

import argparse
import hashlib
import importlib
import importlib.util
import json
import os
import subprocess
import sys
import sysconfig
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


BASE = Path(__file__).resolve().parent.parent
WORKTREE = BASE.parents[2]
WORKTREES = WORKTREE.parent
EXPERIMENTS = Path("experiments/06-integration/LEXICAL-EVAL")
BERGAMOT = WORKTREES / "bergamot-desktop-01"
PROBE_CWD = BERGAMOT / EXPERIMENTS / "bergamot-desktop-01"
COMPACT = WORKTREES / "aligner-compact-01" / EXPERIMENTS / "aligner-compact-01"
SIM = WORKTREES / "simalign-desktop-01" / EXPERIMENTS / "simalign-desktop-01"
UPSTREAM = SIM / ".simalign-src" / "simalign"
INVENTORY = WORKTREES / "mwe-source-unit-01" / EXPERIMENTS / "mwe-source-unit-01"
BUNDLE = COMPACT / "local-artifacts/model/truncated-8layer"
VENV = COMPACT / ".venv-onnx"

# --- Dataset identity (single static profile, no configuration) -------------
# The profile lives beside this module in the shared LEXICAL-EVAL directory and
# is loaded by explicit path, so the runner, the accepted replay and the
# anchored replay share exactly one frozen identity.
IDENTITY_PATH = BASE / "semdev03_identity.py"
IDENTITY_MODULE_NAME = "anchored_independent_dev_identity"


def _identity_origin(path=IDENTITY_PATH):
    """The canonical profile path derived by this module, resolved once."""
    return Path(path).resolve()


def _load_identity(path=IDENTITY_PATH):
    origin = _identity_origin(path)
    existing = sys.modules.get(IDENTITY_MODULE_NAME)
    if existing is not None:
        # Verify the actual origin here, not via the module's own method: a
        # foreign module could otherwise vouch for itself.
        actual = getattr(existing, "__file__", None)
        if actual is None or Path(actual).resolve() != origin:
            raise ImportError(
                f"{IDENTITY_MODULE_NAME}: already loaded from {actual!r}, "
                f"expected {str(origin)!r}"
            )
        return existing
    if not origin.is_file():
        raise ImportError(f"identity profile missing at {origin}")
    spec = importlib.util.spec_from_file_location(IDENTITY_MODULE_NAME, origin)
    if spec is None or spec.loader is None:
        raise ImportError("cannot build identity loader")
    module = importlib.util.module_from_spec(spec)
    sys.modules[IDENTITY_MODULE_NAME] = module
    try:
        spec.loader.exec_module(module)
    except BaseException:
        sys.modules.pop(IDENTITY_MODULE_NAME, None)
        raise
    # Verify the designated origin for the newly loaded module as well.
    actual = getattr(module, "__file__", None)
    if actual is None or Path(actual).resolve() != origin:
        sys.modules.pop(IDENTITY_MODULE_NAME, None)
        raise ImportError(
            f"{IDENTITY_MODULE_NAME}: loaded from {actual!r}, "
            f"expected {str(origin)!r}"
        )
    return module


IDENTITY = _load_identity()
DATASET_ID = IDENTITY.DATASET_ID
CASE_ID_PREFIX = IDENTITY.CASE_ID_PREFIX
COUNT = IDENTITY.EXPECTED_CASES
INPUT_SHA256 = IDENTITY.INPUT_SHA256
AUTHORIZATION = IDENTITY.AUTHORIZATION
SCHEMA = IDENTITY.RUNTIME_SCHEMA
PRIVATE = IDENTITY.PRIVATE
MAX_LENGTH = 512
HIDDEN_SIZE = 768
VOCAB_SIZE = 119547
UPSTREAM_COMMIT = "ca1932a3655e54880f6f92b73c59100c171c31da"
VERSIONS = {
    "torch": "2.2.2", "numpy": "1.26.4", "scipy": "1.13.1", "sklearn": "1.5.2",
    "regex": "2.5.147", "transformers": "4.44.2", "tokenizers": "0.19.1",
    "onnxruntime": "1.19.2",
}


class RunError(ValueError):
    """The frozen contract could not be established."""


@dataclass(frozen=True)
class Pin:
    path: Path
    sha256: str
    size: int

    def as_record(self):
        return {"path": str(self.path), "sha256": self.sha256, "size": self.size}


PINS = {
    "probe": Pin(BERGAMOT / ".bergamot-src/build-native/app/bergamot_probe",
                 "f8f9cf716f93cca43ca3552b05065713319114022fa2d306f0eba5fb1f60b2b6", 9568944),
    "probe_source": Pin(BASE / "bergamot-desktop-01/bergamot_probe.cpp",
                        "97508f7a97f1ae04571f76cce4a4db6bbc7b7551d802a60e0dd22ea44f31564f", 11698),
    "probe_config": Pin(PROBE_CWD / "config.yml",
                        "c4e1236fa6e936350c3f4a47c20ac76cb82a2a185a323c0c1ce063f79eee7b1f", 492),
    "bergamot_adapter": Pin(BASE / "bergamot-desktop-01/run_bergamot.py",
                             "15042fb756cb5d49c17be0862c3b15c03786d9f2b2c25d28d3d3441e9a330ec1", 29231),
    "mt_model": Pin(BERGAMOT / ".bergamot-model/model.esen.intgemm.alphas.bin",
                    "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033", 31561787),
    "mt_shortlist": Pin(BERGAMOT / ".bergamot-model/lex.50.50.esen.s2t.bin",
                        "e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa", 4636248),
    "mt_vocab": Pin(BERGAMOT / ".bergamot-model/vocab.esen.spm",
                    "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad", 816054),
    "mwe_core": Pin(BASE / "mwe-source-unit-01/mwe_core.py",
                    "aea27ce7a3e492edda2b3e5acc17a45ae9135f9440c8aed2a391f2e13c4fe002", 12214),
    "inventory_u": Pin(INVENTORY / "local-artifacts/inventory/inventory-U.json",
                       "89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae", 91212903),
    "compact_aligner": Pin(BASE / "aligner-compact-01/compact_aligner.py",
                           "5d4661784e39f62d0b72db16b44b07d1663e7d55e36f8d1c96f1eb430ca5b972", 17121),
    "compact_common": Pin(BASE / "aligner-compact-01/compact_common.py",
                          "0a3e4c3b7ce73f5fd8d2d1b779dc7bb0763d97a7a541b3f11a8d190e8d9df229", 11217),
    "simalign_core": Pin(SIM / "simalign_core.py",
                         "cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080", 10056),
    "simalign_init": Pin(UPSTREAM / "__init__.py",
                         "a2d8ea062d744f20fffa194a33f0a8f562c7ebe87f980029427654c66bdc70da", 55),
    "simalign_source": Pin(UPSTREAM / "simalign.py",
                           "eb8532acd7e0ed44ceab0a321d386cea379d1a248300a8828e9f1d158e4d7089", 8805),
    "simalign_utils": Pin(UPSTREAM / "utils.py",
                          "07c8254be1eb371fb7391b7ef3163a7a925e3165de80df831983b3bf0aa44a3c", 600),
    "onnx_int8": Pin(COMPACT / "local-artifacts/model/compacted-8layer-int8.onnx",
                     "41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c", 426358088),
    "tokenizer_config_model": Pin(BUNDLE / "config.json",
                                  "7b14bb66c07f3687ef74047470a52c5e7460f568b8bc3cf044b9a682c6e69e85", 806),
    "tokenizer_json": Pin(BUNDLE / "tokenizer.json",
                          "f4a4d5bf7301717e261fafbe26e1eb967f6ba4cb3ae0ab7a29f4642ec229f386", 1961828),
    "tokenizer_config": Pin(BUNDLE / "tokenizer_config.json",
                            "0f6d13e6f4da6f9e24f22ada6bc3be571123d858d7c0c05a8a7cd55a9c23c2e8", 49),
    "tokenizer_vocab": Pin(BUNDLE / "vocab.txt",
                           "fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c", 995526),
}
INPUT_IDENTITY = {
    "sha256": INPUT_SHA256,
    "records": COUNT,
    "record_fields": ["case_id", "sentence", "tap"],
    "tap_fields": ["surface", "start_utf16", "end_utf16"],
}


def digest(data):
    return hashlib.sha256(data).hexdigest()


def file_digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def json_bytes(record):
    return json.dumps(record, ensure_ascii=False, sort_keys=True, allow_nan=False).encode("utf-8")


def strict_json(data):
    def object_pairs(items):
        result = {}
        for key, value in items:
            if key in result:
                raise RunError("duplicate JSON key")
            result[key] = value
        return result

    def invalid_constant(value):
        raise RunError(f"invalid JSON constant: {value}")

    return json.loads(data.decode("utf-8"), object_pairs_hook=object_pairs,
                      parse_constant=invalid_constant)


def exact_fields(value, fields, label):
    if not isinstance(value, dict) or set(value) != set(fields):
        raise RunError(f"{label}: missing or unexpected fields")


def manifest_identity():
    return {
        "schema_version": SCHEMA, "clean_room_certified": False,
        "input": INPUT_IDENTITY, "probe_cwd": str(PROBE_CWD),
        "python_venv": str(VENV), "python_version": "3.11.14",
        "versions": VERSIONS, "simalign_commit": UPSTREAM_COMMIT,
        "roles": {name: pin.as_record() for name, pin in PINS.items()},
    }


def validate_roles(roles, pins):
    exact_fields(roles, pins, "runtime roles")
    for name, pin in pins.items():
        record = roles[name]
        exact_fields(record, ("path", "sha256", "size"), name)
        if record != pin.as_record() or type(record["size"]) is not int:
            raise RunError(f"{name}: unexpected origin or declared identity")
    for name, pin in pins.items():
        path = pin.path
        if not path.is_absolute() or path.resolve(strict=True) != path or not path.is_file():
            raise RunError(f"{name}: unexpected file origin")
        if path.stat().st_size != pin.size or file_digest(path) != pin.sha256:
            raise RunError(f"{name}: file identity differs")


def validate_manifest(raw):
    value = strict_json(raw)
    expected = manifest_identity()
    exact_fields(value, expected, "runtime manifest")
    for key in expected.keys() - {"roles"}:
        if type(value[key]) is not type(expected[key]) or value[key] != expected[key]:
            raise RunError(f"runtime manifest: unexpected {key}")
    if type(value["input"]["records"]) is not int:
        raise RunError("runtime manifest: input records must be an integer")
    validate_roles(value["roles"], PINS)
    if not os.access(PINS["probe"].path, os.X_OK):
        raise RunError("pinned probe is not executable")
    # The pinned 492-byte config names these paths relative to its historical cwd.
    for key in ("mt_model", "mt_shortlist", "mt_vocab"):
        pin = PINS[key]
        relative = Path("../../../../.bergamot-model") / pin.path.name
        if (PROBE_CWD / relative).resolve(strict=True) != pin.path:
            raise RunError(f"{key}: config resolves outside its approved origin")
    # These are the only tokenizer-facing files in the frozen compact bundle.
    # Transformers' optional files can change preprocessing even with all pinned files present.
    expected_bundle = {pin.path.name for name, pin in PINS.items() if name.startswith("tokenizer_")}
    observed_bundle = {entry.name for entry in BUNDLE.iterdir()} - {"model.safetensors"}
    if observed_bundle != expected_bundle:
        raise RunError("unexpected file set in the historical tokenizer bundle")
    return value


def check_module_origin(module, path):
    if getattr(module, "__file__", None) != str(path) or path.resolve(strict=True) != path:
        raise RunError(f"{module.__name__}: unexpected import origin")
    return module


def load_pinned(name, role, *, package=False):
    """Load verified source bytes without using import-path or bytecode-cache resolution."""
    pin = PINS[role]
    data = pin.path.read_bytes()
    if (digest(data), len(data)) != (pin.sha256, pin.size) or pin.path.resolve(strict=True) != pin.path:
        raise RunError(f"{role}: source identity changed before import")
    search = [str(pin.path.parent)] if package else None
    spec = importlib.util.spec_from_file_location(name, pin.path, submodule_search_locations=search)
    module = importlib.util.module_from_spec(spec)
    if name in sys.modules:
        raise RunError(f"{name}: already imported before verification")
    sys.modules[name] = module
    try:
        # The verified package imports these two siblings in its __init__.
        if package:
            module.utils = load_pinned("simalign.utils", "simalign_utils")
            module.simalign = load_pinned("simalign.simalign", "simalign_source")
        exec(compile(data, str(pin.path), "exec"), module.__dict__)
        return check_module_origin(module, pin.path)
    except BaseException:
        sys.modules.pop(name, None)
        raise


def check_environment():
    if Path(sys.prefix) != VENV or sys.version.split()[0] != "3.11.14":
        raise RunError("use the pinned Python environment")
    site = Path(sysconfig.get_path("purelib"))
    if not site.is_relative_to(VENV) or site.resolve(strict=True) != site:
        raise RunError("unexpected Python site-packages origin")
    imports = {}
    for name, version in VERSIONS.items():
        expected = site / name / "__init__.py"
        spec = importlib.util.find_spec(name)
        if spec is None or spec.origin != str(expected):
            raise RunError(f"{name}: unexpected import resolution")
        module = check_module_origin(importlib.import_module(name), expected)
        if module.__version__ != version:
            raise RunError(f"{name}: unexpected runtime version")
        imports[name] = {"version": version, "origin": module.__file__}
    return imports


def load_cases(raw, mwe, core, *, expected_hash=INPUT_SHA256, count=COUNT):
    if digest(raw) != expected_hash:
        raise RunError("input SHA-256 differs")
    lines = raw.split(b"\n")
    if lines[-1] == b"":
        lines.pop()
    if len(lines) != count:
        raise RunError(f"expected exactly {count} input records")
    if any(not line.strip() for line in lines):
        raise RunError("empty input JSONL line")
    cases = []
    ids = set()
    sentences = set()
    for line in lines:
        row = strict_json(line)
        exact_fields(row, INPUT_IDENTITY["record_fields"], "input record")
        case_id, sentence, tap = row["case_id"], row["sentence"], row["tap"]
        if (not isinstance(case_id, str) or not case_id or case_id != case_id.strip()
                or any(ord(char) < 32 or ord(char) == 127 for char in case_id)
                or case_id == "__WARMUP__"):
            raise RunError("invalid input case ID")
        if not IDENTITY.is_case_id(case_id):
            raise RunError(f"case ID is outside the {DATASET_ID} namespace")
        if not isinstance(sentence, str) or not sentence.strip() or "\0" in sentence:
            raise RunError("invalid input sentence")
        if case_id in ids or sentence in sentences:
            raise RunError("duplicate input ID or sentence")
        exact_fields(tap, INPUT_IDENTITY["tap_fields"], "tap")
        if any(type(tap[key]) is not int for key in ("start_utf16", "end_utf16")):
            raise RunError("tap offsets must be integers")
        span = core.parse_source_span(sentence, tap, "tap")
        mwe.check_span(sentence, tap, "tap")
        mwe.tap_token_indices(mwe.tokenize(sentence), tap)
        source_tokens = core.tokenize(sentence)
        indices = core.overlapping_source_indices(source_tokens, span["start"], span["end"])
        if not any(core.is_lexical(source_tokens[index]["surface"]) for index in indices):
            raise RunError("tap: no lexical source token")
        ids.add(case_id)
        sentences.add(sentence)
        envelope = {
            **row, "input_mode": "tap_only", "given_span": None,
            "sentence_sha256": digest(sentence.encode("utf-8")),
            "input_record_sha256": digest(line),
        }
        cases.append({**envelope, "model_input_sha256": core.model_input_sha256(envelope)})
    # The frozen namespace must appear complete and in order whenever the full
    # dataset size is requested. Synthetic tests pass a smaller ``count`` with a
    # substituted hash, which is the existing test-only mechanism and stays
    # available without being reachable from the production CLI.
    if count == IDENTITY.EXPECTED_CASES:
        try:
            IDENTITY.check_ordered_case_ids([case["case_id"] for case in cases])
        except IDENTITY.IdentityError as error:
            raise RunError(str(error)) from error
    return cases


def choose_source(row, mwe, inventory):
    sentence, tap = row["sentence"], row["tap"]
    tokens = mwe.tokenize(sentence)
    start, end = mwe.tap_token_indices(tokens, tap)
    candidates = inventory.generate(sentence, tokens, start, end)
    if candidates != inventory.exhaustive(sentence, tokens, start, end):
        raise RunError("frozen trie and exhaustive candidate results differ")
    selected = mwe.select_longest(candidates, tap)
    mwe.check_span(sentence, selected["selected_span"], "selected source")
    return {
        **selected, "tap_token_indices": [start, end], "candidate_count": len(candidates),
        "candidates": [
            {
                **{key: value for key, value in candidate.items() if key != "entries"},
                "entry_ids": [entry["entry_id"] for entry in candidate["entries"]],
            }
            for candidate in candidates
        ],
    }


def write_json(path, value):
    with path.open("xb") as stream:
        stream.write(json_bytes(value) + b"\n")


def reserve_output(path, private=PRIVATE):
    if not path.is_absolute() or path.parent != private or path.resolve() != path:
        raise RunError("output must be a new direct child of the private directory")
    if private.resolve(strict=True) != private or not private.is_dir():
        raise RunError("private output root is unavailable")
    path.mkdir(mode=0o700, exist_ok=False)
    return path


def probe_batch(cases, adapter, output, *, invoke=subprocess.run):
    requests = [adapter.request_line(*adapter.make_request(row), row["sentence"]) for row in cases]
    if not requests or len(requests) > COUNT:
        raise RunError("probe request count outside the authorization")
    payload = ("\n".join(requests) + "\n").encode("utf-8")
    with (output / "probe-requests.tsv").open("xb") as stream:
        stream.write(payload)
    stdout_path, stderr_path = output / "probe-stdout.bin", output / "probe-stderr.bin"
    diagnostics = {
        "requests_submitted": 0, "subprocess_attempts": 0, "subprocess_started": False,
        "exit_code": None, "launch_error": None,
        "request_cap": COUNT, "warmup_requests": 0, "retries": 0,
        "internal_decoder_operations": "not measured",
    }
    with stdout_path.open("xb") as stdout, stderr_path.open("xb") as stderr:
        try:
            diagnostics["subprocess_attempts"] = 1
            process = invoke(
                [str(PINS["probe"].path), "--model-config-paths", str(PINS["probe_config"].path)],
                input=payload, stdout=stdout, stderr=stderr, cwd=PROBE_CWD, check=False,
            )
            diagnostics["subprocess_started"] = True
            diagnostics["requests_submitted"] = len(requests)
            diagnostics["exit_code"] = process.returncode
        except OSError as error:
            diagnostics["launch_error"] = f"{type(error).__name__}: {error}"
    diagnostics["requests_prepared"] = len(requests)
    results, parsed = parse_probe(cases, stdout_path.read_bytes(), adapter, diagnostics["exit_code"])
    diagnostics.update(parsed)
    complete_responses = (diagnostics["exit_code"] == 0 and not parsed["protocol_violations"]
                          and parsed["returned_records"] == diagnostics["requests_submitted"])
    diagnostics["native_service_translate_requests"] = {
        "upper_bound": diagnostics["requests_submitted"],
        "count_from_complete_responses": parsed["returned_records"] if complete_responses else None,
        "basis": "one service.translate invocation per parsed request in pinned probe source",
    }
    diagnostics["sha256"] = {
        path.name: file_digest(path)
        for path in (stdout_path, stderr_path, output / "probe-requests.tsv")
    }
    write_json(output / "probe-exit.json", diagnostics)
    return results, diagnostics


def parse_probe(cases, raw, adapter, exit_code):
    expected = {row["case_id"]: row for row in cases}
    matched = {}
    violations = []
    count = 0
    lines = raw.split(b"\n")
    if lines[-1] == b"":
        lines.pop()
    for number, line in enumerate(lines, start=1):
        try:
            record = strict_json(line)
            case_id = record.get("case_id") if isinstance(record, dict) else None
            if not isinstance(case_id, str):
                raise RunError("invalid return ID")
        except (ValueError, UnicodeError) as error:
            violations.append({"line": number, "reason": f"INVALID_PROBE_RECORD: {error}"})
            continue
        count += 1
        if case_id not in expected:
            violations.append({"line": number, "case_id": case_id, "reason": "UNEXPECTED_ID"})
            continue
        if case_id in matched:
            violations.append({"line": number, "case_id": case_id, "reason": "DUPLICATE_ID"})
            matched[case_id] = {"status": "ERROR", "reason": "DUPLICATE_ID"}
            continue
        row = expected[case_id]
        try:
            adapter.validate_probe_record(row, record)
            if not record["translation"].strip():
                raise RunError("blank translation")
            translation_sha256 = digest(record["translation"].encode("utf-8"))
        except (RuntimeError, ValueError) as error:
            reason = "PROBE_RECORD_ERROR"
            # Error-only rows may lack source_text and remain explicit per-case failures.
            if ("source_text" in record and record["source_text"] != row["sentence"]
                    or not record.get("error") and "source_text" not in record):
                reason = "SOURCE_MISMATCH"
                violations.append({"line": number, "case_id": case_id, "reason": reason})
            matched[case_id] = {"status": "ERROR", "reason": reason, "detail": str(error)}
        else:
            matched[case_id] = {
                "status": "OK", "mt_text": record["translation"], "mt_sha256": translation_sha256,
                "mt_provenance": "bergamot_probe.translation", "probe_line": number,
                "probe_line_sha256": digest(line),
            }
    for case_id in expected:
        if case_id not in matched:
            matched[case_id] = {"status": "ERROR", "reason": "MISSING_PROBE_RECORD"}
        elif matched[case_id]["status"] == "OK" and (violations or exit_code != 0):
            valid = matched[case_id]
            matched[case_id] = {
                "status": "ERROR", "reason": "PROBE_PROTOCOL_ERROR" if violations else "PROBE_PROCESS_ERROR",
                "unaccepted_mt": valid,
            }
    return matched, {
        "returned_lines": len(lines), "returned_records": count,
        "protocol_violations": violations,
        "missing_records": sum(row.get("reason") == "MISSING_PROBE_RECORD" for row in matched.values()),
    }


def capture_feed(np, feed, counts):
    required = {"input_ids", "attention_mask"}
    if not required <= feed.keys() or feed.keys() - (required | {"token_type_ids"}):
        raise RunError("unexpected ONNX tensor names")
    mask = feed["attention_mask"]
    shape = mask.shape
    if mask.ndim != 2 or shape[0] != 2 or not 3 <= shape[1] <= MAX_LENGTH:
        raise RunError("expected two padded input rows within MAX_LENGTH")
    expected_length = max(counts) + 2
    if shape[1] != expected_length:
        raise RunError(f"padded sequence length {shape[1]} != {expected_length}")
    for tensor in feed.values():
        if tensor.shape != shape or tensor.dtype != np.int64:
            raise RunError("input tensor shape or dtype differs")
    ids = feed["input_ids"]
    if np.any((ids < 0) | (ids >= VOCAB_SIZE)):
        raise RunError("input ID outside the frozen vocabulary")
    types = feed.get("token_type_ids")
    if types is not None and np.any((types < 0) | (types > 1)):
        raise RunError("token type ID outside the frozen model range")
    for side, (row, count) in enumerate(zip(mask, counts, strict=True)):
        active = count + 2
        if not 3 <= active <= shape[1] or not np.all(row[:active] == 1) or np.any(row[active:] != 0):
            raise RunError(f"side {side}: attention mask does not match the BPE count")


class PairCapture:
    """Observe the tokenizer and ONNX boundaries of one upstream paired call."""

    def __init__(self, runtime, words):
        self.runtime = runtime
        self.words = words
        self.flat_words = words[0] + words[1]
        self.groups = []
        self.encoded_word_ids = None
        self.arrays = {}
        self.calls = 0

    def tokenize(self, word):
        index = len(self.groups)
        if index >= len(self.flat_words) or word != self.flat_words[index]:
            raise RunError("upstream tokenization order differs")
        pieces = self.runtime.tokenizer.tokenize(word)
        self.groups.append(pieces)
        return pieces

    def side_groups(self):
        if len(self.groups) != len(self.flat_words):
            raise RunError("upstream did not tokenize every word")
        split = len(self.words[0])
        return self.groups[:split], self.groups[split:]

    def __call__(self, batch, **options):
        if batch != self.words or options != {
            "is_split_into_words": True, "padding": True, "truncation": True, "return_tensors": "pt",
        }:
            raise RunError("upstream changed the paired tokenizer request")
        counts = [sum(map(len, side)) for side in self.side_groups()]
        if any(count <= 0 or count + 2 > MAX_LENGTH for count in counts):
            raise RunError("empty or overlength BPE sequence")
        encoded = self.runtime.tokenizer(batch, **options)
        if getattr(encoded, "is_fast", False):
            self.encoded_word_ids = [encoded.word_ids(0), encoded.word_ids(1)]
        return encoded

    def get_inputs(self):
        return self.runtime.session.get_inputs()

    def get_outputs(self):
        return self.runtime.session.get_outputs()

    def run(self, names, feed):
        runtime = self.runtime
        np = runtime.np
        if self.calls or runtime.onnx_calls >= COUNT:
            raise RunError("paired ONNX call cap exceeded")
        self.arrays.update({f"feed_{name}": tensor.copy() for name, tensor in feed.items()})
        counts = [sum(map(len, side)) for side in self.side_groups()]
        capture_feed(np, feed, counts)
        self.calls += 1
        runtime.onnx_calls += 1
        outputs = runtime.session.run(names, feed)
        if len(outputs) != 1:
            raise RunError("unexpected number of ONNX outputs")
        output = np.asarray(outputs[0])
        self.arrays["source_pre_slice"], self.arrays["target_pre_slice"] = (
            (output[0].copy(), output[1].copy())
            if output.ndim == 3 and output.shape[0] == 2 else (output.copy(), np.empty(0))
        )
        expected_shape = (*feed["input_ids"].shape, runtime.hidden_size)
        if output.shape != expected_shape or output.dtype != np.float32 or not np.isfinite(output).all():
            raise RunError("unexpected ONNX output shape, dtype or nonfinite values")
        return outputs

    def persist(self, path):
        if not self.arrays:
            return None
        with path.open("xb") as stream:
            self.runtime.np.savez(stream, **self.arrays)
        return {
            "path": str(Path("tensors") / path.name), "sha256": file_digest(path),
            "arrays": {
                name: {"shape": list(array.shape), "dtype": array.dtype.str,
                       "sha256": digest(array.tobytes())}
                for name, array in self.arrays.items()
            },
        }


def bpe_to_word(groups):
    return [word_index for word_index, pieces in enumerate(groups) for _ in pieces]


def replay_inter(aligner_type, np, source, target, source_map, target_map):
    """Reuse the pinned upstream pure operations on the recorded post-slice vectors."""
    similarity = aligner_type.get_similarity(source, target)
    similarity = aligner_type.apply_distortion(similarity, 0.0)
    if similarity.shape != (len(source_map), len(target_map)) or not np.isfinite(similarity).all():
        raise RunError("invalid replay similarity")
    forward, backward = aligner_type.get_alignment_matrix(similarity)
    links = [(int(i), int(j)) for i, j in np.argwhere(forward * backward > 0)]
    pairs = sorted({(source_map[i], target_map[j]) for i, j in links})
    return links, pairs


class AlignmentRuntime:
    def __init__(self, compact, core, np, tokenizer, session, *, hidden_size=HIDDEN_SIZE):
        self.compact = compact
        self.core = core
        self.np = np
        self.tokenizer = tokenizer
        self.session = session
        self.hidden_size = hidden_size
        self.onnx_calls = 0
        self.paired_calls = 0

    def align(self, row, mt, selection, tensor_file):
        core = self.core
        source, target = row["sentence"], mt["mt_text"]
        pair = None
        evidence = {}
        try:
            source_tokens, target_tokens = core.tokenize(source), core.tokenize(target)
            span = core.parse_source_span(source, selection["selected_span"], "selected source")
            selected = core.overlapping_source_indices(source_tokens, span["start"], span["end"])
            if not selected:
                raise RunError("selected span overlaps no source token")
            if not any(core.is_lexical(source_tokens[index]["surface"]) for index in selected):
                raise RunError("selected source: no lexical source token")
            evidence.update(source_tokens=source_tokens, target_tokens=target_tokens,
                            selected_source_indices=selected)
            words = [[token["surface"] for token in side] for side in (source_tokens, target_tokens)]
            pair = PairCapture(self, words)
            # New wrapper on each row. Neither the upstream matcher nor the ONNX session is rerun.
            loader = self.compact.OnnxEmbeddingLoader(pair, pair)
            aligner = self.compact.make_sentence_aligner(loader)
            aligner.matching_methods = ["inter"]
            if aligner.token_type != "bpe" or aligner.distortion != 0.0:
                raise RunError("unexpected upstream alignment settings")
            if self.paired_calls >= COUNT:
                raise RunError("paired alignment call cap exceeded")
            self.paired_calls += 1
            result = aligner.get_word_aligns(*words)
            exact_fields(result, {"inter"}, "upstream alignment")
            if pair.calls != 1 or loader.last_outputs is None or loader.last_inputs is None:
                raise RunError("missing fresh paired ONNX evidence")
            groups = pair.side_groups()
            maps = [bpe_to_word(side) for side in groups]
            evidence.update(bpe_groups=groups, bpe_to_word=maps)
            capture = self.compact.capture_side_vectors(
                loader.last_outputs, loader.last_inputs["attention_mask"], len(maps[0]), len(maps[1]),
            )
            pair.arrays.update(source_post_slice=capture["source"], target_post_slice=capture["target"])
            links, replayed = replay_inter(type(aligner), self.np, capture["source"], capture["target"], *maps)
            pairs = result["inter"]
            if any(type(index) is not int for indices in pairs for index in indices):
                raise RunError("upstream pair indices must be integers")
            evidence.update(bpe_inter_pairs=links, word_inter_pairs=pairs,
                            word_inter_pairs_sha256=digest(json_bytes(pairs)))
            if pairs != replayed:
                raise RunError("upstream word pairs differ from deterministic replay")
            extraction = core.extract_target_span(target, target_tokens, pairs, len(source_tokens), selected)
            primary = None
            if extraction["status"] == "OK":
                span = extraction["target_span"]
                if core.utf16_slice(target, span["start"], span["end"]) != span["surface"]:
                    raise RunError("target span failed its UTF-16 round trip")
                primary = span["surface"]
                if not primary.strip() or not core.is_lexical(primary):
                    raise RunError("empty or nonlexical designated target")
            extraction["primary_translation"] = primary
        except Exception as error:
            extraction = {"status": "ERROR", "reason": "ALIGNMENT_OR_EXTRACTION_ERROR",
                          "detail": str(error), "target_span": None, "primary_translation": None}
        if pair is not None:
            evidence["onnx_session_run_calls"] = pair.calls
            evidence["encoded_word_ids"] = pair.encoded_word_ids
            evidence["tensors"] = pair.persist(tensor_file)
        else:
            evidence["onnx_session_run_calls"] = 0
        return extraction, evidence


def run_batch(cases, adapter, mwe, inventory, alignment, output, *, invoke=subprocess.run):
    # Source evidence is independent of MT and lexical outcomes, including error rows.
    selections = {}
    for row in cases:
        try:
            selections[row["case_id"]] = choose_source(row, mwe, inventory)
        except (ValueError, RuntimeError) as error:
            selections[row["case_id"]] = {"status": "ERROR", "reason": "SOURCE_SELECTION_ERROR",
                                          "detail": str(error), "selected_span": None}
    mt_rows, probe = probe_batch(cases, adapter, output, invoke=invoke)
    tensor_dir = output / "tensors"
    tensor_dir.mkdir(mode=0o700)
    path = output / "records.jsonl"
    counts = {"OK": 0, "ABSTAIN": 0, "ERROR": 0}
    with path.open("xb") as stream:
        for index, row in enumerate(cases, start=1):
            case_id = row["case_id"]
            source = selections[case_id]
            mt = mt_rows[case_id]
            if mt["status"] == "OK" and source["status"] != "ERROR":
                extraction, evidence = alignment.align(row, mt, source, tensor_dir / f"{index:03d}.npz")
            else:
                extraction = {
                    "status": "ERROR", "reason": mt.get("reason", source.get("reason")),
                    "target_span": None, "primary_translation": None,
                }
                evidence = {"onnx_session_run_calls": 0}
            counts[extraction["status"]] += 1
            stream.write(json_bytes({
                **row, "method": "inter", "source_policy": "U-LONGEST", "source_selection": source,
                "mt": mt, "alignment": evidence, "extraction": extraction,
            }) + b"\n")
            stream.flush()
    summary = {
        "clean_room_certified": False, "cases": len(cases), "records": sum(counts.values()),
        "extraction_counts": counts, "probe": probe, "paired_alignment_calls": alignment.paired_calls,
        "onnx_session_run_calls": alignment.onnx_calls,
        "onnx_session_run_cap": COUNT, "matching_replay_model_calls": 0,
    }
    write_json(output / "summary.json", summary)
    return summary


def seal_output(output):
    files = sorted(path for path in output.rglob("*") if path.is_file())
    with (output / "SHA256SUMS").open("x", encoding="utf-8") as stream:
        for path in files:
            stream.write(f"{file_digest(path)}  {path.relative_to(output).as_posix()}\n")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--execution-mode", choices=[AUTHORIZATION], required=True)
    args = parser.parse_args(argv)
    raw_manifest = args.manifest.read_bytes()
    validate_manifest(raw_manifest)
    environment = check_environment()
    mwe = load_pinned("mwe_core", "mwe_core")
    core = load_pinned("simalign_core", "simalign_core")
    adapter = load_pinned("run_bergamot", "bergamot_adapter")
    cases = load_cases(args.input.read_bytes(), mwe, core)
    output = reserve_output(args.output)
    try:
        (output / "runtime-manifest.json").write_bytes(raw_manifest)
        entries, sequences = mwe.load_inventory(PINS["inventory_u"].path)
        if (len(entries), len(sequences)) != (136183, 92365):
            raise RunError("frozen inventory counts differ")
        inventory = mwe.InventoryIndex(entries, sequences)
        common = load_pinned("compact_common", "compact_common")
        simalign = load_pinned("simalign", "simalign_init", package=True)
        compact = load_pinned("compact_aligner", "compact_aligner")
        imports = {
            module.__name__: module.__file__
            for module in (mwe, core, adapter, common, simalign, simalign.utils, simalign.simalign, compact)
        }
        write_json(output / "run.json", {
            "clean_room_certified": False, "environment": environment, "imports": imports,
            "utc_started": datetime.now(timezone.utc).isoformat(),
        })
        if compact.MAX_LENGTH != MAX_LENGTH or compact.TORCH_THREADS != 8:
            raise RunError("unexpected frozen ONNX settings")
        tokenizer = compact.load_tokenizer(BUNDLE)
        session = compact.load_onnx_session(PINS["onnx_int8"].path)
        alignment = AlignmentRuntime(compact, core, importlib.import_module("numpy"), tokenizer, session)
        summary = run_batch(cases, adapter, mwe, inventory, alignment, output)
    except Exception as error:
        write_json(output / "fatal-error.json", {"type": type(error).__name__, "detail": str(error)})
        raise
    finally:
        seal_output(output)
    return 1 if summary["extraction_counts"]["ERROR"] else 0


if __name__ == "__main__":
    sys.exit(main())
