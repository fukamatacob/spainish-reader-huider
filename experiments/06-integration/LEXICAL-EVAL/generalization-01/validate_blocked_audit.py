#!/usr/bin/env python3
"""Independent-of-builder check of the BLOCKED selection audit.

This is not a complete-dataset validator: no complete dataset exists. It
recomputes the eligibility and pronoun-lemma evidence from the pinned source and
checks that the audit's missing quota is real.
"""

from __future__ import annotations

import collections
import hashlib
import json
import sys
import unicodedata
from pathlib import Path

from generalization_core import (
    InputError,
    fixed_token_ids_for_sentence,
    max_under_cap,
    normalize_lemma,
    parse_conllu,
    pronoun_is_object_or_reflexive,
    read_jsonl,
    sha256_bytes,
)

BASE_DIR = Path(__file__).resolve().parent
SOURCE_DIR = BASE_DIR / ".ud-source"
SOURCE_FILES = {
    "train": "es_gsd-ud-train.conllu",
    "dev": "es_gsd-ud-dev.conllu",
    "test": "es_gsd-ud-test.conllu",
}
EXPECTED = {
    "es_gsd-ud-train.conllu": "9e527de0e45dca4a8ef00105a3ebd102da941964b35f01916a6baa6288130f7b",
    "es_gsd-ud-dev.conllu": "704fb19afc0a34cff476e1a70351b7026c4364f862e8e8388b02873852567c22",
    "es_gsd-ud-test.conllu": "ecce253f44bffaa9803ae7ec0c10911c13e4f1fc3cb439dbd1db2cebe0a12741",
}
PREVIOUS = BASE_DIR / "../v2/dev-input.jsonl"
PREVIOUS_SHA = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
CONTROL_OR_FORMAT = {"Cc", "Cf", "Cs"}


class Failure(AssertionError):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise Failure(message)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> int:
    audit = json.loads((BASE_DIR / "selection-audit.json").read_text(encoding="utf-8"))
    protocol = json.loads((BASE_DIR / "selection-protocol.json").read_text(encoding="utf-8"))
    provenance = json.loads((BASE_DIR / "source-provenance.json").read_text(encoding="utf-8"))
    require(audit["status"] == "BLOCKED", "audit is not BLOCKED")
    require(protocol["status"] == "BLOCKED", "protocol is not BLOCKED")
    require(provenance["report_status"] == "BLOCKED", "provenance is not BLOCKED")
    require(not (BASE_DIR / "generalization-input.jsonl").exists(), "unexpected final input file")
    require(
        not (BASE_DIR / "reviewer-metadata.jsonl").exists(),
        "unexpected reviewer metadata file",
    )

    require(provenance["source"]["commit"] == "6364fa8cf5420ff7156e6b383d25936d759c68a3", "source commit")
    require(provenance["source"]["tree"] == "8e204a96b3b71ef276525f17728561c224ff081d", "source tree")
    for name, expected in EXPECTED.items():
        path = SOURCE_DIR / name
        require(path.exists(), f"missing source file {name}")
        require(sha256(path) == expected, f"source hash mismatch {name}")

    previous_data = PREVIOUS.read_bytes()
    require(sha256_bytes(previous_data) == PREVIOUS_SHA, "previous dev input hash")
    previous = {record["sentence"] for record in read_jsonl(PREVIOUS)}

    sentences = []
    for split in ("train", "dev", "test"):
        sentences.extend(parse_conllu(SOURCE_DIR / SOURCE_FILES[split], split))
    require(len(sentences) == 16013, "source sentence count")

    eligible = []
    rejected = collections.Counter()
    for sentence in sentences:
        if not sentence.text or sentence.text != sentence.text.strip():
            rejected["invalid_trim"] += 1
            continue
        if any(unicodedata.category(char) in CONTROL_OR_FORMAT for char in sentence.text):
            rejected["invalid_control_format"] += 1
            continue
        if not (5 <= len(sentence.surface_tokens) <= 35):
            rejected["length_outside_5_35"] += 1
            continue
        if sentence.text in previous:
            rejected["previous_dev_overlap"] += 1
            continue
        eligible.append(sentence)
    require(len(eligible) == audit["filters"]["eligible_sentences"], "eligible sentence count")
    require(
        dict(sorted(rejected.items())) == audit["filters"]["rejected_sentences"],
        "rejected sentence counts",
    )

    pronoun_lemmas: collections.Counter[str] = collections.Counter()
    for sentence in eligible:
        fixed_ids = fixed_token_ids_for_sentence(sentence)
        for surface in sentence.surface_tokens:
            if surface.is_mwt:
                continue
            token = sentence.token_by_id[surface.syntactic_ids[0]]
            if token.int_id in fixed_ids:
                continue
            if token.feats.get("Typo") == "Yes":
                continue
            if pronoun_is_object_or_reflexive(token):
                pronoun_lemmas[normalize_lemma(token.lemma)] += 1
    expected_lemmas = {"él", "yo", "tú"}
    require(set(pronoun_lemmas) == expected_lemmas, f"pronoun lemmas {sorted(pronoun_lemmas)}")
    require(
        dict(sorted(pronoun_lemmas.items()))
        == audit["missing_quotas"][0]["lemma_counts_all_eligible"],
        "pronoun all-eligible lemma counts",
    )
    maximum = max_under_cap(dict(pronoun_lemmas), 2)
    require(maximum == 6, "pronoun theoretical maximum")
    missing = audit["missing_quotas"]
    require(len(missing) == 1, "expected exactly one missing quota")
    entry = missing[0]
    require(entry["stratum"] == "PRON_OBJECT_REFLEXIVE", "missing stratum")
    require(entry["required"] == 10 and entry["selected"] == 6 and entry["missing"] == 4, "missing quota values")
    require(entry["theoretical_max_under_cap"] == 6, "missing quota max")
    require(audit["totals"]["projected_total_records"] == 116, "projected records")
    require(audit["totals"]["missing_records"] == 4, "missing records")
    require(audit["totals"]["projected_unique_sentences"] == 96, "projected sentences")
    require(audit["totals"]["missing_sentences"] == 4, "missing sentences")
    for stratum in (
        "NOUN",
        "ADJ",
        "VERB_FIN_IND",
        "VERB_FIN_OTHER",
        "VERB_NONFIN_NO_CLITIC",
        "VERB_ATTACHED_CLITIC",
        "ADV_FUNCTION",
    ):
        require(audit["single_strata"][stratum]["selected"] == 10, f"{stratum} quota")
    require(audit["single_strata"]["PRON_OBJECT_REFLEXIVE"]["selected"] == 6, "pronoun selected")
    require(audit["mwe"]["selected"] == 20, "MWE selected")

    reproducibility = json.loads(
        (BASE_DIR / "repro" / "reproducibility.json").read_text(encoding="utf-8")
    )
    require(reproducibility["status"] == "BLOCKED", "reproducibility status")
    require(reproducibility["byte_identical"] is True, "reproducibility identity")
    require(reproducibility["final_input_emitted"] is False, "reproducibility input flag")
    for name, hashes in reproducibility["runs"].items():
        require(hashes["run1_sha256"] == hashes["run2_sha256"], f"repro {name}")
        require(sha256(BASE_DIR / name) == hashes["run1_sha256"], f"root hash {name}")

    print(
        json.dumps(
            {
                "status": "OK",
                "blocked": "PRON_OBJECT_REFLEXIVE",
                "required": 10,
                "selected": 6,
                "missing": 4,
                "pronoun_lemmas": dict(sorted(pronoun_lemmas.items())),
                "theoretical_max_under_cap": maximum,
                "source_commit": "6364fa8cf5420ff7156e6b383d25936d759c68a3",
                "eligible_sentences": len(eligible),
                "no_final_input": True,
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (Failure, InputError) as exc:
        print(f"VALIDATION FAILED: {exc}", file=sys.stderr)
        sys.exit(1)
