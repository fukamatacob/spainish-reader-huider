#!/usr/bin/env python3
"""Static dataset identity for ANCHORED-INDEPENDENT-DEV-01 (SEMDEV-03).

One frozen profile, one designated location. The runner, the accepted replay and
the anchored replay all import this module by explicit path, so every module in
the pipeline derives the same dataset identity from the same bytes.

There is deliberately no configuration framework, no environment variable, no
CLI override, no automatic dataset detection and no runtime profile selection.
Changing the profile means editing this file and reviewing the diff.
"""

from __future__ import annotations

import importlib.util
import sys
from pathlib import Path
from types import ModuleType

# --- Frozen identity -------------------------------------------------------

DATASET_ID = "SEMDEV-03"
CASE_ID_PREFIX = "SD03-"
EXPECTED_CASES = 240
INPUT_SHA256 = "00c310854befcc98915b7fb85b30d8929ac227c3fe7f930e0f23ffd9b5b8b1bc"

PRIVATE_ROOT = "artifacts/ANCHORED-INDEPENDENT-DEV-01"
AUTHORIZATION = "semdev03-authorized"
RUNTIME_SCHEMA = "anchored-independent-dev-runtime-v1"
PAIRED_SCHEMA = "anchored-independent-dev-paired-v1"

# Derived, not configurable: the ordered namespace is a function of the two
# frozen values above.
CASE_IDS = tuple(
    f"{CASE_ID_PREFIX}{index:04d}" for index in range(1, EXPECTED_CASES + 1)
)

# --- Repository location ---------------------------------------------------

HERE = Path(__file__).resolve().parent
WORKTREE = HERE.parents[2]
PRIVATE = WORKTREE / PRIVATE_ROOT

# The identity is imported by explicit path under this name so an accidental
# same-named module on sys.path can never substitute a different profile.
MODULE_NAME = "anchored_independent_dev_identity"


class IdentityError(ValueError):
    """The static profile is inconsistent with the module's own location."""


def _require(condition: object, message: str) -> None:
    if not condition:
        raise IdentityError(message)


def is_case_id(value: object) -> bool:
    """True for exactly ``SD03-0001`` .. ``SD03-0240`` (format only)."""
    if not isinstance(value, str) or len(value) != 9:
        return False
    return value.startswith(CASE_ID_PREFIX) and value[5:].isdigit()


def check_ordered_case_ids(case_ids: object) -> None:
    """Require the complete frozen namespace in exact order.

    Used by the runner *before* any model or session is loaded, so a misordered
    or incomplete input sequence can never reach inference.
    """
    _require(
        isinstance(case_ids, (list, tuple)),
        f"{DATASET_ID}: case IDs must be an ordered sequence",
    )
    observed = tuple(case_ids)
    if observed == CASE_IDS:
        return
    seen = [value for value in observed if is_case_id(value)]
    if len(set(seen)) != len(seen):
        raise IdentityError(f"{DATASET_ID}: duplicate case ID in the input sequence")
    missing = [value for value in CASE_IDS if value not in set(seen)]
    extra = [value for value in observed if value not in set(CASE_IDS)]
    if extra:
        raise IdentityError(
            f"{DATASET_ID}: case ID outside the frozen namespace: {extra[:3]}"
        )
    if missing:
        raise IdentityError(
            f"{DATASET_ID}: input sequence is missing {len(missing)} case IDs"
        )
    raise IdentityError(
        f"{DATASET_ID}: input case IDs are not in the frozen order"
    )


def profile() -> dict[str, object]:
    """The complete profile, for manifests and identity tests."""
    return {
        "dataset_id": DATASET_ID,
        "case_id_prefix": CASE_ID_PREFIX,
        "expected_cases": EXPECTED_CASES,
        "input_sha256": INPUT_SHA256,
        "private_root": PRIVATE_ROOT,
        "authorization": AUTHORIZATION,
        "runtime_schema": RUNTIME_SCHEMA,
        "paired_schema": PAIRED_SCHEMA,
    }


def verify_location(module: ModuleType) -> None:
    """Fail closed if this profile was loaded from an unexpected origin."""
    expected = str(HERE / "semdev03_identity.py")
    actual = getattr(module, "__file__", None)
    _require(actual == expected, f"{MODULE_NAME}: unexpected profile origin {actual!r}")


def load(path: Path | None = None) -> ModuleType:
    """Load the profile from its designated path under a fixed module name.

    Each pipeline module calls this with its own resolved ``LEXICAL-EVAL``
    directory, so a same-named module on ``sys.path`` can never substitute a
    different identity. Loading twice returns the already verified module.
    """
    path = HERE / "semdev03_identity.py" if path is None else path.resolve()
    existing = sys.modules.get(MODULE_NAME)
    if existing is not None:
        verify_location(existing)
        return existing
    _require(path.is_file(), f"{MODULE_NAME}: profile missing at {path}")
    spec = importlib.util.spec_from_file_location(MODULE_NAME, path)
    _require(spec is not None and spec.loader is not None, "cannot build profile loader")
    module = importlib.util.module_from_spec(spec)
    sys.modules[MODULE_NAME] = module
    try:
        spec.loader.exec_module(module)
    except BaseException:
        sys.modules.pop(MODULE_NAME, None)
        raise
    module.verify_location(module)
    apply(module)
    return module


def apply(module: ModuleType) -> None:
    """Bind the profile's frozen values into the calling module namespace."""
    module.CASE_IDS = CASE_IDS
    module.INPUT_SHA256 = INPUT_SHA256


if __name__ == "__main__":
    import json

    print(json.dumps(profile(), indent=2, sort_keys=True))
