#!/usr/bin/env python3
"""Run the shared gold-aware validator and isolate the expected MWE exceptions.

The Bergamot adapter cannot see gold, so it records `UNSCORED` for every
tap-only case. On the current v2 development gold, the shared validator expects
`NOT_APPLICABLE_SINGLE_WORD` for the 109 single-word tap-only cases. That one
gold-dependent disagreement is preserved as an explicit exception list. Any
other validator error is a failure.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

EXPERIMENT_DIR = Path(__file__).resolve().parent
V2_DIR = EXPERIMENT_DIR.parent / "v2"
sys.path.insert(0, str(V2_DIR / "tools"))

from validate_predictions import load_jsonl, validate_prediction_file  # noqa: E402

EXPECTED_MESSAGE = "mwe_discovery must be NOT_APPLICABLE_SINGLE_WORD for single_word/tap_only"
CASE_RE = re.compile(r"prediction (LEF-[0-9]{4}):")


def expected_cases(gold_path: Path, input_path: Path) -> set[str]:
    inputs = {row["case_id"]: row for row in load_jsonl(input_path)}
    cases = set()
    for gold in load_jsonl(gold_path):
        case_id = gold["case_id"]
        if (
            gold.get("evaluation_span_kind") == "single_word"
            and inputs[case_id].get("input_mode") == "tap_only"
        ):
            cases.add(case_id)
    return cases


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=V2_DIR / "dev-input.jsonl")
    parser.add_argument("--gold", type=Path, default=V2_DIR / "dev-gold-draft.jsonl")
    parser.add_argument("--output", type=Path, default=EXPERIMENT_DIR / "gold-aware-validation-exceptions.json")
    parser.add_argument("predictions", nargs="+", type=Path)
    args = parser.parse_args()

    expected = expected_cases(args.gold, args.input)
    report = {
        "generated_by": "check_gold_aware.py",
        "input": str(args.input.relative_to(V2_DIR.parent.parent.parent)),
        "gold": str(args.gold.relative_to(V2_DIR.parent.parent.parent)),
        "expected_message": EXPECTED_MESSAGE,
        "expected_case_count": len(expected),
        "reason": (
            "The adapter never reads gold and cannot know whether a tap-only input is a "
            "single word or an MWE, so it records UNSCORED for every tap-only case. The "
            "independent scorer owns this classification."
        ),
        "files": {},
        "unexpected_errors": [],
    }
    for path in args.predictions:
        errors = validate_prediction_file(path)
        expected_errors = [error for error in errors if EXPECTED_MESSAGE in error]
        other_errors = [error for error in errors if EXPECTED_MESSAGE not in error]
        cases = sorted(
            match.group(1)
            for error in expected_errors
            if (match := CASE_RE.search(error))
        )
        if set(cases) != expected:
            other_errors.append(
                f"{path.name}: expected exception case set differs; "
                f"missing={sorted(expected - set(cases))} extra={sorted(set(cases) - expected)}"
            )
        if other_errors:
            report["unexpected_errors"].extend(other_errors)
        report["files"][path.name] = {
            "total_errors": len(errors),
            "expected_mwe_errors": len(expected_errors),
            "unexpected_error_count": len(other_errors),
            "cases": cases,
        }

    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if report["unexpected_errors"]:
        print(f"FAIL: {len(report['unexpected_errors'])} unexpected validator errors", file=sys.stderr)
        for error in report["unexpected_errors"]:
            print(f"  {error}", file=sys.stderr)
        return 1
    print(
        f"OK: {len(expected)} expected gold-aware exceptions per file; no unexpected errors"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
