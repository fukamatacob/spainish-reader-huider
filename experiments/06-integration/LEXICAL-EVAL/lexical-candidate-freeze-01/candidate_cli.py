#!/usr/bin/env python3
"""Documented CLI entrypoint for LEXICAL-CANDIDATE-FREEZE-01.

The CLI imports the library module (never executes it as ``__main__``), so
shared CandidateResult/Backends classes have one identity across orchestration
and production adapters.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any, Callable

from candidate_contracts import CandidateError
from candidate_runner import (
    TRUSTED_IDENTITIES_PATH,
    enrich_freeze_manifest,
    evaluate,
    load_freeze_spec,
    load_input,
    load_trusted_identities,
    preflight,
    validate_output_location,
    verify_freeze,
)


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    for name, help_text in (
        ("preflight", "validate input, contract, identity and code; no inference"),
        ("run", "run the end-to-end evaluation (neural inference)"),
    ):
        item = sub.add_parser(name, help=help_text)
        item.add_argument("--input", type=Path, required=True)
        item.add_argument("--freeze-spec", type=Path, required=True)
        item.add_argument("--out", type=Path, required=True)
    return parser


def main(
    argv: list[str] | None = None,
    backend_factory: Callable[[dict[str, Any], Path, dict[str, Any]], Any] | None = None,
    identities_path: Path = TRUSTED_IDENTITIES_PATH,
) -> int:
    args = _parser().parse_args(argv)
    try:
        if args.command == "preflight":
            result = preflight(args.input, args.freeze_spec, args.out, identities_path)
            print(json.dumps({
                "status": "PREFLIGHT_OK",
                "records": result["input"]["records"],
                "bundle_bytes": result["freeze"]["bundle_bytes"],
            }, sort_keys=True))
            return 0

        rows, input_sha = load_input(args.input)
        spec = load_freeze_spec(args.freeze_spec)
        validate_output_location(
            args.out,
            args.input,
            spec["assets"].values(),
            protected_paths=[args.freeze_spec, identities_path],
        )
        identities = load_trusted_identities(identities_path)
        freeze_manifest = enrich_freeze_manifest(
            verify_freeze(spec, identities), args.freeze_spec
        )
        if backend_factory is None:
            from adapters import production_backends

            backends = production_backends(
                spec, args.out, identities["code"], identities["assets"]
            )
        else:
            backends = backend_factory(spec, args.out, identities)
        manifest = evaluate(rows, input_sha, backends, args.out, freeze_manifest)
        print(json.dumps({
            "status": "RUN_COMPLETE",
            "cases": manifest["cases"],
            "status_counts": manifest["status_counts"],
        }, sort_keys=True))
        return 0 if not manifest["status_counts"].get("ERROR", 0) else 1
    except CandidateError as exc:
        print(f"BLOCKED: {exc}", file=sys.stderr)
        return 2
    except Exception as exc:  # noqa: BLE001 - init/preflight failure must be code 2
        print(f"BLOCKED: {type(exc).__name__}: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
