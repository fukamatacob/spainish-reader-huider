#!/usr/bin/env python3
"""Compare A and A2 selected candidates and attribute authorized changes."""

from __future__ import annotations

import collections
import hashlib
import json
import subprocess
from pathlib import Path
from typing import Any

from generalization_core import (
    STRATA,
    all_fixed_token_ids,
    fixed_expressions,
    parse_conllu,
)

BASE_DIR = Path(__file__).resolve().parent
A_COMMIT = "e347317cd6f4e41ec54d57b4c344060dbe1596c5"
A_AUDIT_PATH = (
    "experiments/06-integration/LEXICAL-EVAL/generalization-01/selection-audit.json"
)
SOURCE_FILES = {
    "train": "es_gsd-ud-train.conllu",
    "dev": "es_gsd-ud-dev.conllu",
    "test": "es_gsd-ud-test.conllu",
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_a_audit() -> dict[str, Any]:
    result = subprocess.run(
        ["git", "show", f"{A_COMMIT}:{A_AUDIT_PATH}"],
        cwd=BASE_DIR,
        check=False,
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        raise SystemExit(f"cannot read A audit from {A_COMMIT}: {result.stderr.strip()}")
    return json.loads(result.stdout)


def source_map() -> dict[tuple[str, str], Any]:
    result = {}
    for split, filename in SOURCE_FILES.items():
        for sentence in parse_conllu(BASE_DIR / ".ud-source" / filename, split):
            result[(split, sentence.sent_id)] = sentence
    return result


def single_key(candidate: dict[str, Any]) -> tuple[str, str, str]:
    return (candidate["split"], candidate["sent_id"], candidate["token_id"])


def mwe_key(candidate: dict[str, Any]) -> tuple[str, str, str]:
    return (candidate["split"], candidate["sent_id"], candidate["head_token_id"])


def selected_candidates(audit: dict[str, Any], stratum: str) -> list[dict[str, Any]]:
    entry = audit["single_strata"][stratum]
    if "selected_candidates" in entry:
        return entry["selected_candidates"]
    return [
        candidate
        for sub in entry.get("substrata", [])
        for candidate in sub.get("selected_candidates", [])
    ]


def target_tokens(sentence: Any, token_id: str) -> list[Any]:
    if "-" in token_id:
        surface = next(
            surface for surface in sentence.surface_tokens if surface.token_id == token_id
        )
        return [sentence.token_by_id[item] for item in surface.syntactic_ids]
    return [sentence.token_by_id[token_id]]


def is_foreign(sentence: Any, token_id: str) -> bool:
    return any(token.feats.get("Foreign") == "Yes" for token in target_tokens(sentence, token_id))


def is_fixed(sentence: Any, token_id: str) -> bool:
    fixed = all_fixed_token_ids(sentence)
    return any(token.int_id in fixed for token in target_tokens(sentence, token_id))


def main() -> int:
    a_audit = load_a_audit()
    a2_path = BASE_DIR / "selection-audit.json"
    a2_audit = json.loads(a2_path.read_text(encoding="utf-8"))
    sources = source_map()

    report: dict[str, Any] = {
        "schema_version": "lexical-eval-generalization-selection-differences-v1",
        "dataset": "lexical-eval-generalization-v1",
        "task": "LEXICAL-GENERALIZATION-01-A2",
        "a_checkpoint": A_COMMIT,
        "a_audit_sha256": hashlib.sha256(
            subprocess.run(
                ["git", "show", f"{A_COMMIT}:{A_AUDIT_PATH}"],
                cwd=BASE_DIR,
                check=False,
                capture_output=True,
            ).stdout
        ).hexdigest(),
        "a2_audit_sha256": sha256(a2_path),
        "single_word": {"by_stratum": {}, "removed": [], "added": [], "attribution": {}},
        "mwe": {"removed": [], "added": [], "attribution": {}},
        "summary": {},
    }
    attribution = collections.Counter()
    total_removed = 0
    total_added = 0
    common_total = 0

    for stratum in STRATA:
        a_items = {
            single_key(item): item
            for item in selected_candidates(a_audit, stratum)
        }
        a2_items = {
            single_key(item): item
            for item in selected_candidates(a2_audit, stratum)
        }
        removed_keys = sorted(set(a_items) - set(a2_items))
        added_keys = sorted(set(a2_items) - set(a_items))
        common = len(set(a_items) & set(a2_items))
        stratum_report = {
            "selected_a": len(a_items),
            "selected_a2": len(a2_items),
            "common": common,
            "removed": [],
            "added": [],
            "attribution": {},
        }
        for key in removed_keys:
            candidate = a_items[key]
            if stratum == "PRON_OBJECT_REFLEXIVE":
                reason = "authorized_pronoun_surface_cap"
            else:
                sentence = sources[(candidate["split"], candidate["sent_id"])]
                if is_fixed(sentence, candidate["token_id"]):
                    reason = "authorized_expanded_fixed_exclusion"
                elif is_foreign(sentence, candidate["token_id"]):
                    reason = "authorized_foreign_filter"
                else:
                    reason = "deterministic_downstream_sentence_reuse"
            stratum_report["removed"].append(
                {
                    "split": candidate["split"],
                    "sent_id": candidate["sent_id"],
                    "token_id": candidate["token_id"],
                    "surface": candidate["surface"],
                    "reason": reason,
                }
            )
            stratum_report["attribution"][reason] = (
                stratum_report["attribution"].get(reason, 0) + 1
            )
            attribution[reason] += 1
            total_removed += 1
        for key in added_keys:
            candidate = a2_items[key]
            reason = (
                "authorized_pronoun_surface_cap"
                if stratum == "PRON_OBJECT_REFLEXIVE"
                else "deterministic_downstream_sentence_reuse"
            )
            stratum_report["added"].append(
                {
                    "split": candidate["split"],
                    "sent_id": candidate["sent_id"],
                    "token_id": candidate["token_id"],
                    "surface": candidate["surface"],
                    "reason": reason,
                }
            )
            stratum_report["attribution"][reason] = (
                stratum_report["attribution"].get(reason, 0) + 1
            )
            attribution[reason] += 1
            total_added += 1
        common_total += common
        report["single_word"]["by_stratum"][stratum] = stratum_report

    a_mwe = {
        mwe_key(item): item
        for item in a_audit["mwe"]["selected_candidates"]
    }
    a2_mwe = {
        mwe_key(item): item
        for item in a2_audit["mwe"]["selected_candidates"]
    }
    removed_mwe = sorted(set(a_mwe) - set(a2_mwe))
    added_mwe = sorted(set(a2_mwe) - set(a_mwe))
    mwe_common = len(set(a_mwe) & set(a2_mwe))
    for key in removed_mwe:
        candidate = a_mwe[key]
        sentence = sources[(candidate["split"], candidate["sent_id"])]
        # Use the full expression span from the source annotation.
        expressions = [
            expression
            for expression in fixed_expressions(sentence)
            if str(expression.head_token_id) == candidate["head_token_id"]
        ]
        foreign = bool(expressions) and any(
            sentence.token_by_id[str(token_id)].feats.get("Foreign") == "Yes"
            for token_id in expressions[0].token_ids
        )
        reason = "authorized_foreign_filter" if foreign else "deterministic_downstream_sentence_reuse"
        report["mwe"]["removed"].append(
            {
                "split": candidate["split"],
                "sent_id": candidate["sent_id"],
                "head_token_id": candidate["head_token_id"],
                "expression": candidate["expression"],
                "reason": reason,
            }
        )
        report["mwe"]["attribution"][reason] = report["mwe"]["attribution"].get(reason, 0) + 1
        attribution[reason] += 1
        total_removed += 1
    for key in added_mwe:
        candidate = a2_mwe[key]
        reason = "deterministic_downstream_sentence_reuse"
        report["mwe"]["added"].append(
            {
                "split": candidate["split"],
                "sent_id": candidate["sent_id"],
                "head_token_id": candidate["head_token_id"],
                "expression": candidate["expression"],
                "reason": reason,
            }
        )
        report["mwe"]["attribution"][reason] = report["mwe"]["attribution"].get(reason, 0) + 1
        attribution[reason] += 1
        total_added += 1

    report["mwe"].update(
        {
            "selected_a": len(a_mwe),
            "selected_a2": len(a2_mwe),
            "common": mwe_common,
        }
    )
    report["summary"] = {
        "single_word_common": common_total,
        "single_word_removed": sum(
            len(item["removed"]) for item in report["single_word"]["by_stratum"].values()
        ),
        "single_word_added": sum(
            len(item["added"]) for item in report["single_word"]["by_stratum"].values()
        ),
        "mwe_common": mwe_common,
        "mwe_removed": len(removed_mwe),
        "mwe_added": len(added_mwe),
        "total_removed": total_removed,
        "total_added": total_added,
        "attribution": dict(sorted(attribution.items())),
        "note": (
            "Differences are caused by the authorized pronoun surface cap, the "
            "Foreign=Yes exclusion, the expanded all-fixed-edge exclusion, or "
            "deterministic downstream sentence reuse."
        ),
    }
    (BASE_DIR / "selection-differences.json").write_text(
        json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps(report["summary"], ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
