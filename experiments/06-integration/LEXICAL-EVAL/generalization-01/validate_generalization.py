#!/usr/bin/env python3
"""Complete-dataset validator for LEXICAL-GENERALIZATION-01-A2.

The validator reads the actual JSONL records, re-parses the pinned source and
checks every record against the approved protocol and the original UD
annotations. It writes the final manifest only after all checks pass.
"""

from __future__ import annotations

import argparse
import collections
import hashlib
import json
import sys
import unicodedata
from pathlib import Path
from typing import Any

from generalization_core import (
    PRONOUN_INVENTORY,
    STRATA,
    STRATUM_LABELS,
    all_fixed_token_ids,
    candidate_hash,
    fixed_expressions,
    mwt_has_verb_and_clitic,
    normalize_lemma,
    normalize_surface,
    parse_conllu,
    pronoun_is_object_or_reflexive,
    pronoun_surface_key,
    read_jsonl,
    sha256_bytes,
    standalone_clitic_inventory,
    surface_has_foreign,
    tokens_have_foreign,
    utf16_slice,
)

BASE_DIR = Path(__file__).resolve().parent
SOURCE_DIR = BASE_DIR / ".ud-source"
SOURCE_FILES = {
    "train": "es_gsd-ud-train.conllu",
    "dev": "es_gsd-ud-dev.conllu",
    "test": "es_gsd-ud-test.conllu",
}
SOURCE_HASHES = {
    "es_gsd-ud-train.conllu": "9e527de0e45dca4a8ef00105a3ebd102da941964b35f01916a6baa6288130f7b",
    "es_gsd-ud-dev.conllu": "704fb19afc0a34cff476e1a70351b7026c4364f862e8e8388b02873852567c22",
    "es_gsd-ud-test.conllu": "ecce253f44bffaa9803ae7ec0c10911c13e4f1fc3cb439dbd1db2cebe0a12741",
}
SOURCE_COMMIT = "6364fa8cf5420ff7156e6b383d25936d759c68a3"
SOURCE_TREE = "8e204a96b3b71ef276525f17728561c224ff081d"
PREVIOUS = BASE_DIR / "../v2/dev-input.jsonl"
PREVIOUS_SHA = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
META_KEYS = {
    "schema_version",
    "dataset",
    "case_id",
    "input_mode",
    "pair_id",
    "stratum",
    "stratum_label",
    "source",
    "sentence",
    "sentence_sha256",
    "tap",
    "given_span",
    "target",
    "compound",
    "mwe_pair",
    "candidate_hash",
    "selection_rank",
    "fixed_participation",
    "foreign",
}
SOURCE_KEYS = {
    "repository_url",
    "release",
    "commit",
    "tree",
    "split",
    "file",
    "sent_id",
    "sentence_index",
    "line_start",
    "line_end",
}
TOKEN_KEYS = {"id", "form", "lemma", "upos", "xpos", "feats", "head", "deprel", "deps", "misc"}
TARGET_BASE_KEYS = {"kind", "token_id", "surface", "start_utf16", "end_utf16", "syntactic_words"}
COMPOUND_KEYS = {
    "surface",
    "start_utf16",
    "end_utf16",
    "normalized_surface",
    "head_token_id",
    "member_token_ids",
    "members",
}
MWE_PAIR_KEYS = {"pair_id", "member", "expression_surface"}
INPUT_KEYS = {
    "schema_version",
    "dataset",
    "case_id",
    "language",
    "input_mode",
    "sentence",
    "tap",
    "given_span",
}
COMBINING = {"Mn", "Mc", "Me"}
MAX_CAP = 2


class Failure(AssertionError):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise Failure(message)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def u16_to_cp(text: str) -> dict[int, int]:
    result = {0: 0}
    value = 0
    for index, char in enumerate(text, start=1):
        value += 2 if ord(char) > 0xFFFF else 1
        result[value] = index
    return result


def check_span(text: str, span: Any, label: str) -> None:
    require(isinstance(span, dict), f"{label}: span is not an object")
    require(set(span) == {"surface", "start_utf16", "end_utf16"}, f"{label}: span keys")
    surface = span["surface"]
    start = span["start_utf16"]
    end = span["end_utf16"]
    require(isinstance(surface, str) and surface, f"{label}: empty surface")
    require(isinstance(start, int) and isinstance(end, int), f"{label}: non-integer offsets")
    require(0 <= start < end, f"{label}: invalid range")
    require(utf16_slice(text, start, end) == surface, f"{label}: UTF-16 slice mismatch")
    mapping = u16_to_cp(text)
    require(start in mapping and end in mapping, f"{label}: boundary inside surrogate pair")
    start_cp = mapping[start]
    end_cp = mapping[end]
    require(
        not (surface and unicodedata.category(surface[0]) in COMBINING),
        f"{label}: starts with combining mark",
    )
    if start_cp > 0:
        require(
            unicodedata.category(text[start_cp - 1]) not in COMBINING,
            f"{label}: starts inside a combining sequence",
        )
    if end_cp < len(text):
        require(
            unicodedata.category(text[end_cp]) not in COMBINING,
            f"{label}: ends inside a combining sequence",
        )


def token_record(token: Any) -> dict[str, Any]:
    return {
        "id": token.id,
        "form": token.form,
        "lemma": token.lemma,
        "upos": token.upos,
        "xpos": token.xpos,
        "feats": token.feats,
        "head": token.head,
        "deprel": token.deprel,
        "deps": token.deps,
        "misc": token.misc,
    }


def check_token_record(metadata: Any, token: Any, label: str) -> None:
    require(isinstance(metadata, dict), f"{label}: token metadata not object")
    require(set(metadata) == TOKEN_KEYS, f"{label}: token metadata keys")
    require(metadata == token_record(token), f"{label}: token annotation mismatch")


def load_source() -> dict[tuple[str, str], Any]:
    result = {}
    for split in ("train", "dev", "test"):
        path = SOURCE_DIR / SOURCE_FILES[split]
        require(path.exists(), f"missing source {path.name}")
        require(sha256(path) == SOURCE_HASHES[path.name], f"source hash {path.name}")
        for index, sentence in enumerate(parse_conllu(path, split)):
            sentence.source_index = index
            key = (split, sentence.sent_id)
            require(key not in result, f"duplicate source sentence key {key}")
            result[key] = sentence
    return result


def check_input(record: dict[str, Any], expected_id: str) -> None:
    require(set(record) == INPUT_KEYS, f"{expected_id}: input keys")
    require(record["schema_version"] == "lexical-eval-generalization-input-v1", f"{expected_id}: schema")
    require(record["dataset"] == "lexical-eval-generalization-v1", f"{expected_id}: dataset")
    require(record["case_id"] == expected_id, f"{expected_id}: case ID")
    require(record["language"] == "es", f"{expected_id}: language")
    require(record["input_mode"] in {"tap_only", "given_span"}, f"{expected_id}: mode")
    require(isinstance(record["sentence"], str) and record["sentence"], f"{expected_id}: sentence")
    check_span(record["sentence"], record["tap"], f"{expected_id}: tap")
    if record["input_mode"] == "tap_only":
        require(record["given_span"] is None, f"{expected_id}: tap_only given_span")
    else:
        require(isinstance(record["given_span"], dict), f"{expected_id}: given_span missing")
        check_span(record["sentence"], record["given_span"], f"{expected_id}: given_span")


def check_source(meta: dict[str, Any], source: Any, label: str) -> None:
    info = meta["source"]
    require(set(info) == SOURCE_KEYS, f"{label}: source keys")
    require(info["repository_url"].endswith("UD_Spanish-GSD.git"), f"{label}: repo")
    require(info["release"] == "UD 2.18", f"{label}: release")
    require(info["commit"] == SOURCE_COMMIT, f"{label}: commit")
    require(info["tree"] == SOURCE_TREE, f"{label}: tree")
    require(info["split"] == source.split, f"{label}: split")
    require(info["file"] == SOURCE_FILES[source.split], f"{label}: file")
    require(info["sent_id"] == source.sent_id, f"{label}: sent_id")
    require(info["sentence_index"] == source.source_index, f"{label}: sentence index")
    require(info["line_start"] == source.line_start, f"{label}: line start")
    require(info["line_end"] == source.line_end, f"{label}: line end")


def check_target(meta: dict[str, Any], source: Any, label: str) -> None:
    target = meta["target"]
    require(isinstance(target, dict), f"{label}: target not object")
    require(TARGET_BASE_KEYS.issubset(target), f"{label}: target required keys")
    require(target["kind"] in {"token", "mwt"}, f"{label}: target kind")
    require(isinstance(target["token_id"], str), f"{label}: token id")
    require(target["surface"] == target["surface"], f"{label}: surface")
    check_span(source.text, {
        "surface": target["surface"],
        "start_utf16": target["start_utf16"],
        "end_utf16": target["end_utf16"],
    }, f"{label}: target span")
    surfaces = [surface for surface in source.surface_tokens if surface.token_id == target["token_id"]]
    require(len(surfaces) == 1, f"{label}: target surface not unique")
    surface = surfaces[0]
    require(surface.form == target["surface"], f"{label}: target form")
    require(surface.start_utf16 == target["start_utf16"], f"{label}: target start")
    require(surface.end_utf16 == target["end_utf16"], f"{label}: target end")
    require(
        (surface.is_mwt and target["kind"] == "mwt")
        or ((not surface.is_mwt) and target["kind"] == "token"),
        f"{label}: target kind mismatch",
    )
    expected_tokens = [source.token_by_id[token_id] for token_id in surface.syntactic_ids]
    require(
        len(target["syntactic_words"]) == len(expected_tokens),
        f"{label}: syntactic word count",
    )
    for item, token in zip(target["syntactic_words"], expected_tokens):
        check_token_record(item, token, f"{label}: target constituent")
        if surface.is_mwt:
            require("start_utf16" not in item, f"{label}: component has artificial offset")
    if not surface.is_mwt:
        token = expected_tokens[0]
        require(target["lemma"] == token.lemma, f"{label}: target lemma")
        require(target["upos"] == token.upos, f"{label}: target upos")
        require(target["feats"] == token.feats, f"{label}: target feats")
        require(target["deprel"] == token.deprel, f"{label}: target deprel")


def check_single_stratum(meta: dict[str, Any], source: Any, label: str) -> None:
    stratum = meta["stratum"]
    require(stratum in STRATA, f"{label}: unknown stratum")
    target = meta["target"]
    surfaces = [surface for surface in source.surface_tokens if surface.token_id == target["token_id"]]
    surface = surfaces[0]
    fixed_ids = all_fixed_token_ids(source)
    if surface.is_mwt:
        require(stratum == "VERB_ATTACHED_CLITIC", f"{label}: MWT in wrong stratum")
        tokens = [source.token_by_id[token_id] for token_id in surface.syntactic_ids]
        require(mwt_has_verb_and_clitic(source, surface), f"{label}: MWT not verb+clitic")
        require(not any(token.int_id in fixed_ids for token in tokens), f"{label}: fixed MWT")
        require(not tokens_have_foreign(tokens), f"{label}: foreign MWT")
        require(
            not any(
                token.feats.get("Typo") == "Yes" and token.upos == "VERB"
                for token in tokens
            ),
            f"{label}: typo MWT",
        )
        return
    require(stratum != "VERB_ATTACHED_CLITIC", f"{label}: standalone in MWT stratum")
    token = source.token_by_id[target["token_id"]]
    require(token.mwt_id is None, f"{label}: standalone token inside MWT")
    require(token.int_id not in fixed_ids, f"{label}: fixed target")
    require(not surface_has_foreign(source, surface), f"{label}: foreign target")
    require(token.feats.get("Typo") != "Yes", f"{label}: typo target")
    if stratum == "NOUN":
        require(token.upos == "NOUN", f"{label}: NOUN")
    elif stratum == "ADJ":
        require(token.upos == "ADJ", f"{label}: ADJ")
    elif stratum == "VERB_FIN_IND":
        require(
            token.upos == "VERB"
            and token.feats.get("VerbForm") == "Fin"
            and token.feats.get("Mood") == "Ind",
            f"{label}: finite indicative",
        )
    elif stratum == "VERB_FIN_OTHER":
        require(
            token.upos == "VERB"
            and token.feats.get("VerbForm") == "Fin"
            and token.feats.get("Mood")
            and token.feats.get("Mood") != "Ind",
            f"{label}: finite other",
        )
    elif stratum == "VERB_NONFIN_NO_CLITIC":
        require(
            token.upos == "VERB"
            and token.feats.get("VerbForm") in {"Inf", "Ger", "Part"},
            f"{label}: non-finite",
        )
    elif stratum == "PRON_OBJECT_REFLEXIVE":
        require(token.upos == "PRON", f"{label}: PRON upos")
        require(pronoun_is_object_or_reflexive(token), f"{label}: PRON deprel/case")
        require(standalone_clitic_inventory(token), f"{label}: PRON inventory")
        require(
            target.get("pronoun_surface") == pronoun_surface_key(token.form),
            f"{label}: PRON surface key",
        )
    elif stratum == "ADV_FUNCTION":
        require(
            token.upos == "ADV"
            or token.upos in {"ADP", "SCONJ", "CCONJ", "DET"},
            f"{label}: ADV/function upos",
        )


def check_mwe(meta: dict[str, Any], source: Any, label: str) -> None:
    require(meta["stratum"] == "MWE_FIXED", f"{label}: MWE stratum")
    require(meta["pair_id"] is not None, f"{label}: MWE pair id")
    compound = meta["compound"]
    require(isinstance(compound, dict), f"{label}: compound missing")
    require(set(compound) == COMPOUND_KEYS, f"{label}: compound keys")
    check_span(
        source.text,
        {
            "surface": compound["surface"],
            "start_utf16": compound["start_utf16"],
            "end_utf16": compound["end_utf16"],
        },
        f"{label}: compound span",
    )
    require(compound["normalized_surface"] == normalize_surface(compound["surface"]), f"{label}: normalized compound")
    expression_matches = [
        expression
        for expression in fixed_expressions(source)
        if expression.surface == compound["surface"]
        and [str(token_id) for token_id in expression.token_ids] == compound["member_token_ids"]
        and str(expression.head_token_id) == compound["head_token_id"]
    ]
    require(len(expression_matches) == 1, f"{label}: compound is not one eligible fixed expression")
    expression = expression_matches[0]
    require(
        len(compound["members"]) == len(expression.token_ids),
        f"{label}: compound member count",
    )
    for item, token_id in zip(compound["members"], expression.token_ids):
        check_token_record(item, source.token_by_id[str(token_id)], f"{label}: compound member")
        require(item["feats"].get("Foreign") != "Yes", f"{label}: foreign compound member")
    require(2 <= len(expression.surface_tokens) <= 5, f"{label}: compound word count")
    require(compound["head_token_id"] in compound["member_token_ids"], f"{label}: head not member")

    target = meta["target"]
    surfaces = [surface for surface in source.surface_tokens if surface.token_id == target["token_id"]]
    require(len(surfaces) == 1, f"{label}: tap surface")
    tap_surface = surfaces[0]
    head_surface = source.token_by_id[compound["head_token_id"]].surface_index
    require(tap_surface.index != head_surface, f"{label}: tap is head")
    require(tap_surface.index in {surface.index for surface in expression.surface_tokens}, f"{label}: tap outside compound")
    require(tap_surface.form == target["surface"], f"{label}: tap form")
    require(any(char.isalnum() for char in tap_surface.form), f"{label}: tap not lexical")

    pair = meta["mwe_pair"]
    require(isinstance(pair, dict) and set(pair) == MWE_PAIR_KEYS, f"{label}: mwe_pair keys")
    require(pair["pair_id"] == meta["pair_id"], f"{label}: pair id")
    require(pair["member"] == meta["input_mode"], f"{label}: pair member")
    require(pair["expression_surface"] == compound["surface"], f"{label}: pair expression")

    if meta["input_mode"] == "tap_only":
        require(meta["given_span"] is None, f"{label}: MWE tap_only given_span")
    else:
        require(meta["given_span"] == {
            "surface": compound["surface"],
            "start_utf16": compound["start_utf16"],
            "end_utf16": compound["end_utf16"],
        }, f"{label}: MWE given_span")
        require(
            compound["start_utf16"] <= target["start_utf16"]
            and target["end_utf16"] <= compound["end_utf16"],
            f"{label}: tap not contained in given_span",
        )


def check_metadata(
    meta: dict[str, Any],
    inp: dict[str, Any],
    source: Any,
    expected_id: str,
) -> None:
    require(set(meta) == META_KEYS, f"{expected_id}: metadata keys")
    require(meta["schema_version"] == "lexical-eval-generalization-metadata-v1", f"{expected_id}: metadata schema")
    require(meta["dataset"] == "lexical-eval-generalization-v1", f"{expected_id}: dataset")
    require(meta["case_id"] == expected_id, f"{expected_id}: metadata case ID")
    require(meta["input_mode"] == inp["input_mode"], f"{expected_id}: mode")
    require(meta["sentence"] == inp["sentence"] == source.text, f"{expected_id}: sentence")
    require(meta["sentence_sha256"] == sha256_bytes(source.text.encode("utf-8")), f"{expected_id}: sentence hash")
    require(meta["tap"] == inp["tap"], f"{expected_id}: tap")
    require(meta["given_span"] == inp["given_span"], f"{expected_id}: given_span")
    check_source(meta, source, expected_id)
    check_target(meta, source, expected_id)
    require(meta["fixed_participation"] in {True, False}, f"{expected_id}: fixed flag")
    require(meta["foreign"] is False, f"{expected_id}: foreign flag")
    require(isinstance(meta["selection_rank"], int) and meta["selection_rank"] >= 1, f"{expected_id}: rank")
    if meta["stratum"] == "MWE_FIXED":
        check_mwe(meta, source, expected_id)
        require(meta["fixed_participation"] is True, f"{expected_id}: MWE fixed flag")
        require(
            meta["candidate_hash"]
            == candidate_hash(source.split, source.sent_id, meta["compound"]["head_token_id"]),
            f"{expected_id}: MWE candidate hash",
        )
    else:
        require(meta["pair_id"] is None, f"{expected_id}: single pair id")
        require(meta["compound"] is None, f"{expected_id}: single compound")
        require(meta["mwe_pair"] is None, f"{expected_id}: single mwe_pair")
        require(meta["input_mode"] == "tap_only", f"{expected_id}: single input mode")
        require(meta["given_span"] is None, f"{expected_id}: single given_span")
        check_single_stratum(meta, source, expected_id)
        require(meta["fixed_participation"] is False, f"{expected_id}: single fixed flag")
        require(
            meta["candidate_hash"]
            == candidate_hash(source.split, source.sent_id, meta["target"]["token_id"]),
            f"{expected_id}: single candidate hash",
        )


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dir", type=Path, default=BASE_DIR)
    parser.add_argument("--write-manifest", action="store_true")
    args = parser.parse_args()
    dataset_dir: Path = args.dir

    protocol = json.loads((dataset_dir / "selection-protocol.json").read_text(encoding="utf-8"))
    provenance = json.loads((dataset_dir / "source-provenance.json").read_text(encoding="utf-8"))
    audit = json.loads((dataset_dir / "selection-audit.json").read_text(encoding="utf-8"))
    require(protocol["status"] == "READY_FOR_VALIDATION", "protocol not ready for validation")
    require(provenance["report_status"] == "READY_FOR_VALIDATION", "provenance not ready")
    require(audit["status"] == "READY_FOR_VALIDATION", "audit not ready")
    require(provenance["source"]["commit"] == SOURCE_COMMIT, "source commit")
    require(provenance["source"]["tree"] == SOURCE_TREE, "source tree")
    for name, expected in SOURCE_HASHES.items():
        require(sha256(SOURCE_DIR / name) == expected, f"source hash {name}")

    previous = read_jsonl(PREVIOUS)
    require(sha256(PREVIOUS) == PREVIOUS_SHA, "previous dev input hash")
    previous_texts = {record["sentence"] for record in previous}
    source_map = load_source()

    input_path = dataset_dir / "generalization-input.jsonl"
    metadata_path = dataset_dir / "reviewer-metadata.jsonl"
    input_bytes = input_path.read_bytes()
    metadata_bytes = metadata_path.read_bytes()
    inputs = read_jsonl(input_path)
    metadata = read_jsonl(metadata_path)
    require(len(inputs) == 120, "input record count")
    require(len(metadata) == 120, "metadata record count")
    expected_ids = [f"GEN-{number:04d}" for number in range(1, 121)]
    require([record["case_id"] for record in inputs] == expected_ids, "input ID order")
    require([record["case_id"] for record in metadata] == expected_ids, "metadata ID order")
    require(len({record["case_id"] for record in inputs}) == 120, "input unique IDs")
    require(len({record["case_id"] for record in metadata}) == 120, "metadata unique IDs")

    for expected_id, inp, meta in zip(expected_ids, inputs, metadata):
        check_input(inp, expected_id)
        source_info = meta["source"]
        key = (source_info["split"], source_info["sent_id"])
        require(key in source_map, f"{expected_id}: source sentence missing")
        check_metadata(meta, inp, source_map[key], expected_id)

    require(
        sum(1 for record in inputs if record["input_mode"] == "tap_only") == 100,
        "tap_only count",
    )
    require(
        sum(1 for record in inputs if record["input_mode"] == "given_span") == 20,
        "given_span count",
    )
    require(len({record["sentence"] for record in inputs}) == 100, "unique sentence count")
    require(not ({record["sentence"] for record in inputs} & previous_texts), "previous dev overlap")

    single_by_stratum = collections.Counter(
        meta["stratum"] for meta in metadata if meta["stratum"] != "MWE_FIXED"
    )
    require(sum(single_by_stratum.values()) == 80, "single word count")
    for stratum in STRATA:
        require(single_by_stratum[stratum] == 10, f"{stratum} count")
    adv_count = sum(
        1
        for meta in metadata
        if meta["stratum"] == "ADV_FUNCTION" and meta["target"]["upos"] == "ADV"
    )
    function_count = sum(
        1
        for meta in metadata
        if meta["stratum"] == "ADV_FUNCTION"
        and meta["target"]["upos"] in {"ADP", "SCONJ", "CCONJ", "DET"}
    )
    require(adv_count == 5 and function_count == 5, "ADV/function split")

    # One sentence per single case; an MWE pair is the only repeated sentence.
    by_sentence: dict[str, list[dict[str, Any]]] = collections.defaultdict(list)
    for record in metadata:
        by_sentence[record["sentence"]].append(record)
    require(len(by_sentence) == 100, "sentence groups")
    for sentence, group in by_sentence.items():
        if len(group) == 1:
            require(group[0]["stratum"] != "MWE_FIXED", "single MWE sentence")
        elif len(group) == 2:
            require(all(item["stratum"] == "MWE_FIXED" for item in group), "non-MWE duplicate sentence")
            require(group[0]["pair_id"] == group[1]["pair_id"], "pair id mismatch")
            require(
                {group[0]["input_mode"], group[1]["input_mode"]} == {"tap_only", "given_span"},
                "pair modes",
            )
            require(group[0]["tap"] == group[1]["tap"], "pair tap mismatch")
            require(group[0]["compound"] == group[1]["compound"], "pair compound mismatch")
        else:
            require(False, f"duplicate sentence group of {len(group)}")

    pairs: dict[str, list[dict[str, Any]]] = collections.defaultdict(list)
    for record in metadata:
        if record["stratum"] == "MWE_FIXED":
            pairs[record["pair_id"]].append(record)
    require(len(pairs) == 20, "MWE pair count")
    for pair_id, group in pairs.items():
        require(len(group) == 2, f"{pair_id}: pair size")
        require({group[0]["input_mode"], group[1]["input_mode"]} == {"tap_only", "given_span"}, f"{pair_id}: modes")
        require(group[0]["sentence"] == group[1]["sentence"], f"{pair_id}: sentence")
        require(group[0]["tap"] == group[1]["tap"], f"{pair_id}: tap")

    # Single-word diversity: non-pronoun lemma cap, pronoun surface cap.
    non_pronoun_lemmas: collections.Counter[str] = collections.Counter()
    pronoun_surfaces: collections.Counter[str] = collections.Counter()
    for record in metadata:
        if record["stratum"] == "MWE_FIXED":
            continue
        if record["stratum"] == "PRON_OBJECT_REFLEXIVE":
            key = pronoun_surface_key(record["target"]["surface"])
            require(key in PRONOUN_INVENTORY, "pronoun inventory")
            pronoun_surfaces[key] += 1
        else:
            non_pronoun_lemmas[normalize_lemma(record["target"]["lemma"])] += 1
    require(max(non_pronoun_lemmas.values(), default=0) <= MAX_CAP, "non-pronoun lemma cap")
    require(max(pronoun_surfaces.values(), default=0) <= MAX_CAP, "pronoun surface cap")
    require(set(pronoun_surfaces) <= PRONOUN_INVENTORY, "pronoun inventory set")

    # Rank ordering within each single stratum.
    for stratum in STRATA:
        ranks = [
            record["selection_rank"]
            for record in metadata
            if record["stratum"] == stratum
        ]
        require(ranks == list(range(1, 11)), f"{stratum}: ranks")
    for pair_id, group in pairs.items():
        require({item["selection_rank"] for item in group} == {group[0]["selection_rank"]}, f"{pair_id}: pair rank")

    if (dataset_dir / "build-metadata.json").exists():
        build_metadata = json.loads((dataset_dir / "build-metadata.json").read_text(encoding="utf-8"))
        require(build_metadata["status"] == "PENDING_VALIDATION", "build metadata status")
        require(
            build_metadata["files"]["generalization-input.jsonl"]["sha256"] == sha256_bytes(input_bytes),
            "build input hash",
        )
        require(
            build_metadata["files"]["reviewer-metadata.jsonl"]["sha256"] == sha256_bytes(metadata_bytes),
            "build metadata hash",
        )

    if args.write_manifest:
        source_sentence_counts = collections.Counter(split for split, _ in source_map)
        tooling = {
            "build_generalization.py": sha256(BASE_DIR / "build_generalization.py"),
            "generalization_core.py": sha256(BASE_DIR / "generalization_core.py"),
            "validate_generalization.py": sha256(BASE_DIR / "validate_generalization.py"),
            "generalization-input.schema.json": sha256(BASE_DIR / "generalization-input.schema.json"),
            "selection-audit.json": sha256(dataset_dir / "selection-audit.json"),
            "selection-protocol.json": sha256(dataset_dir / "selection-protocol.json"),
            "source-provenance.json": sha256(dataset_dir / "source-provenance.json"),
        }
        manifest = {
            "schema_version": "lexical-eval-generalization-manifest-v1",
            "dataset": "lexical-eval-generalization-v1",
            "task": "LEXICAL-GENERALIZATION-01-A2",
            "status": "VALIDATED",
            "source": {
                "repository_url": "https://github.com/UniversalDependencies/UD_Spanish-GSD.git",
                "release": "UD 2.18",
                "commit": SOURCE_COMMIT,
                "tree": SOURCE_TREE,
                "files": [
                    {
                        "path": name,
                        "sha256": digest,
                        "sentences": source_sentence_counts[split],
                    }
                    for split, name in (
                        ("train", "es_gsd-ud-train.conllu"),
                        ("dev", "es_gsd-ud-dev.conllu"),
                        ("test", "es_gsd-ud-test.conllu"),
                    )
                    for digest in (SOURCE_HASHES[name],)
                ],
            },
            "files": {
                "generalization-input.jsonl": {
                    "sha256": sha256_bytes(input_bytes),
                    "bytes": len(input_bytes),
                    "records": len(inputs),
                },
                "reviewer-metadata.jsonl": {
                    "sha256": sha256_bytes(metadata_bytes),
                    "bytes": len(metadata_bytes),
                    "records": len(metadata),
                },
            },
            "counts": {
                "records": 120,
                "unique_sentences": 100,
                "single_word_records": 80,
                "mwe_pairs": 20,
                "mwe_records": 40,
                "tap_only_records": 100,
                "given_span_records": 20,
                "single_word_by_stratum": dict(sorted(single_by_stratum.items())),
            },
            "diversity": {
                "pronoun_surface_counts_selected": dict(sorted(pronoun_surfaces.items())),
                "non_pronoun_lemma_max": max(non_pronoun_lemmas.values(), default=0),
                "pronoun_surface_max": max(pronoun_surfaces.values(), default=0),
                "non_pronoun_lemma_counts_selected": dict(sorted(non_pronoun_lemmas.items())),
            },
            "ids": {"first": "GEN-0001", "last": "GEN-0120"},
            "hashes": tooling,
            "validation": {
                "status": "PASS",
                "validator": "validate_generalization.py",
                "validator_sha256": sha256(BASE_DIR / "validate_generalization.py"),
                "checks": [
                    "source hashes and revision",
                    "exact input/metadata counts and IDs",
                    "source sentence and UD annotation identity",
                    "UTF-16 and combining-mark boundaries",
                    "single-word strata and diversity caps",
                    "pronoun inventory and surface cap",
                    "Foreign=Yes exclusion",
                    "all fixed-edge endpoint exclusion",
                    "MWE fixed expression and pair identity",
                    "sentence uniqueness and previous-dev exclusion",
                ],
            },
            "publication": {
                "dataset_artifacts": "LOCAL_ONLY",
                "public_branch": "tooling, documentation, non-sentence audit metadata and hashes only",
                "full_corpus_committed": False,
            },
        }
        (dataset_dir / "generalization-input.manifest.json").write_text(
            json.dumps(manifest, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
            encoding="utf-8",
        )

    print(
        json.dumps(
            {
                "status": "OK",
                "records": len(inputs),
                "metadata_records": len(metadata),
                "unique_sentences": len(by_sentence),
                "single_word": 80,
                "mwe_pairs": len(pairs),
                "tap_only": 100,
                "given_span": 20,
                "pronoun_surfaces": dict(sorted(pronoun_surfaces.items())),
                "non_pronoun_lemma_max": max(non_pronoun_lemmas.values(), default=0),
                "manifest": (args.write_manifest),
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Failure as exc:
        print(f"VALIDATION FAILED: {exc}", file=sys.stderr)
        sys.exit(1)
