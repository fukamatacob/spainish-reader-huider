#!/usr/bin/env python3
"""Build LEXICAL-GENERALIZATION-01-A or stop with a precise BLOCKED audit.

The builder is deterministic and model-free. It never reads previous
predictions, previous extracted spans, gold or semantic-review error lists.
"""

from __future__ import annotations

import argparse
import collections
import hashlib
import json
import re
import sys
import unicodedata
from pathlib import Path
from typing import Any

from generalization_core import (
    DATASET,
    FIXED_PREFIX,
    META_SCHEMA_VERSION,
    SCHEMA_VERSION,
    SPLITS,
    STRATA,
    STRATUM_LABELS,
    InputError,
    Sentence,
    SurfaceToken,
    candidate_hash,
    canonical_json,
    fixed_expressions,
    fixed_token_ids_for_sentence,
    is_lexical,
    max_under_cap,
    mwt_has_verb_and_clitic,
    normalize_lemma,
    normalize_surface,
    parse_conllu,
    pronoun_is_object_or_reflexive,
    read_jsonl,
    sha256_bytes,
    target_lemma,
)

BASE_DIR = Path(__file__).resolve().parent
SOURCE_DIR = BASE_DIR / ".ud-source"
SOURCE_REPO = "https://github.com/UniversalDependencies/UD_Spanish-GSD.git"
SOURCE_RELEASE = "UD 2.18"
SOURCE_TAG = "r2.18"
SOURCE_COMMIT = "6364fa8cf5420ff7156e6b383d25936d759c68a3"
SOURCE_TREE = "8e204a96b3b71ef276525f17728561c224ff081d"
SOURCE_DOCUMENTATION = "https://universaldependencies.org/treebanks/es_gsd/index.html"
PREVIOUS_DEV_INPUT = BASE_DIR / "../v2/dev-input.jsonl"
PREVIOUS_DEV_SHA256 = "55745bd11ce77c4159ac5ec80e54ef6848baedd35bdb69965c42f31d718b3725"
SOURCE_FILES = {
    "train": "es_gsd-ud-train.conllu",
    "dev": "es_gsd-ud-dev.conllu",
    "test": "es_gsd-ud-test.conllu",
}
EXPECTED_SOURCE_HASHES = {
    "es_gsd-ud-train.conllu": "9e527de0e45dca4a8ef00105a3ebd102da941964b35f01916a6baa6288130f7b",
    "es_gsd-ud-dev.conllu": "704fb19afc0a34cff476e1a70351b7026c4364f862e8e8388b02873852567c22",
    "es_gsd-ud-test.conllu": "ecce253f44bffaa9803ae7ec0c10911c13e4f1fc3cb439dbd1db2cebe0a12741",
}
QUOTAS = {
    "NOUN": 10,
    "ADJ": 10,
    "VERB_FIN_IND": 10,
    "VERB_FIN_OTHER": 10,
    "VERB_NONFIN_NO_CLITIC": 10,
    "VERB_ATTACHED_CLITIC": 10,
    "PRON_OBJECT_REFLEXIVE": 10,
    "ADV_FUNCTION": 10,
}
MWE_PAIR_COUNT = 20
MAX_LEMMA_OCCURRENCES = 2
CONTROL_OR_FORMAT = {"Cc", "Cf", "Cs"}


def block(message: str) -> None:
    raise SystemExit(f"BLOCKED: {message}")


def source_file_info() -> list[dict[str, Any]]:
    result = []
    for split in SPLITS:
        path = SOURCE_DIR / SOURCE_FILES[split]
        data = path.read_bytes()
        digest = sha256_bytes(data)
        if EXPECTED_SOURCE_HASHES[path.name] != digest:
            block(f"source hash mismatch for {path.name}: {digest}")
        result.append(
            {
                "split": split,
                "path": path.name,
                "bytes": len(data),
                "sha256": digest,
                "sentences": None,
            }
        )
    return result


def sentence_valid_text(sentence: Sentence) -> tuple[bool, str | None]:
    if not sentence.text or sentence.text != sentence.text.strip():
        return False, "invalid_trim"
    for char in sentence.text:
        if unicodedata.category(char) in CONTROL_OR_FORMAT:
            return False, "invalid_control_format"
    return True, None


def load_sentences() -> tuple[list[Sentence], dict[str, Any]]:
    if not SOURCE_DIR.exists():
        block(f"pinned source checkout missing: {SOURCE_DIR}")
    files = source_file_info()
    sentences: list[Sentence] = []
    by_split: dict[str, int] = {}
    for split in SPLITS:
        parsed = parse_conllu(SOURCE_DIR / SOURCE_FILES[split], split)
        by_split[split] = len(parsed)
        sentences.extend(parsed)
    for item in files:
        item["sentences"] = by_split[item["split"]]
    if len(sentences) != 16013:
        block(f"unexpected source sentence count: {len(sentences)}")
    return sentences, {"files": files, "by_split": by_split, "total": len(sentences)}


def previous_sentences() -> set[str]:
    data = PREVIOUS_DEV_INPUT.read_bytes()
    if sha256_bytes(data) != PREVIOUS_DEV_SHA256:
        block("previous frozen development input hash changed")
    return {record["sentence"] for record in read_jsonl(PREVIOUS_DEV_INPUT)}


def filter_sentences(
    sentences: list[Sentence], previous: set[str]
) -> tuple[list[Sentence], dict[str, Any]]:
    counts = collections.Counter()
    eligible: list[Sentence] = []
    for sentence in sentences:
        valid, reason = sentence_valid_text(sentence)
        if not valid:
            counts[reason] += 1
            continue
        if not (5 <= len(sentence.surface_tokens) <= 35):
            counts["length_outside_5_35"] += 1
            continue
        if sentence.text in previous:
            counts["previous_dev_overlap"] += 1
            continue
        eligible.append(sentence)
    texts = [sentence.text for sentence in eligible]
    duplicate_texts = len(texts) - len(set(texts))
    return eligible, {
        "total_source_sentences": len(sentences),
        "eligible_sentences": len(eligible),
        "unique_eligible_sentence_texts": len(set(texts)),
        "duplicate_eligible_sentence_texts": duplicate_texts,
        "rejected_sentences": dict(sorted(counts.items())),
        "previous_dev_unique_sentences": len(previous),
        "previous_dev_exact_overlap": counts["previous_dev_overlap"],
        "length_definition": "5-35 orthographic surface tokens, including punctuation",
    }


def select_mwe(
    eligible: list[Sentence],
) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    candidates = []
    skipped = collections.Counter()
    for sentence in eligible:
        for expression in fixed_expressions(sentence):
            head_surface = sentence.token_by_id[str(expression.head_token_id)].surface_index
            tap_options = [
                surface
                for surface in expression.surface_tokens
                if surface.index != head_surface and is_lexical(surface.form)
            ]
            if not tap_options:
                skipped["no_non_head_lexical_tap"] += 1
                continue
            tap_options.sort(
                key=lambda surface: (
                    candidate_hash(sentence.split, sentence.sent_id, surface.token_id),
                    surface.token_id,
                )
            )
            tap = tap_options[0]
            candidates.append(
                {
                    "kind": "mwe",
                    "split": sentence.split,
                    "sent_id": sentence.sent_id,
                    "source_text": sentence.text,
                    "expression": expression.surface,
                    "normalized_expression": expression.normalized_surface,
                    "head_token_id": str(expression.head_token_id),
                    "tap": tap.form,
                    "tap_token_id": tap.token_id,
                    "hash": candidate_hash(
                        sentence.split, sentence.sent_id, str(expression.head_token_id)
                    ),
                    "expression_start_utf16": expression.start_utf16,
                    "expression_end_utf16": expression.end_utf16,
                }
            )
    candidates.sort(
        key=lambda item: (
            item["hash"],
            item["split"],
            item["sent_id"],
            item["head_token_id"],
        )
    )
    selected = []
    used_sentences: set[str] = set()
    used_expressions: set[str] = set()
    rejected = collections.Counter()
    for candidate in candidates:
        if len(selected) >= MWE_PAIR_COUNT:
            break
        if candidate["normalized_expression"] in used_expressions:
            rejected["duplicate_expression"] += 1
            continue
        if candidate["source_text"] in used_sentences:
            rejected["sentence_reuse"] += 1
            continue
        used_expressions.add(candidate["normalized_expression"])
        used_sentences.add(candidate["source_text"])
        selected.append(candidate)
    return selected, {
        "raw_candidates": len(candidates),
        "distinct_normalized_expressions": len(
            {candidate["normalized_expression"] for candidate in candidates}
        ),
        "selected": len(selected),
        "required": MWE_PAIR_COUNT,
        "rejected_during_selection": dict(sorted(rejected.items())),
        "skipped_before_ranking": dict(sorted(skipped.items())),
        "selected_candidates": [public_candidate(item) for item in selected],
    }


def public_candidate(candidate: dict[str, Any]) -> dict[str, Any]:
    return {
        key: candidate[key]
        for key in (
            "split",
            "sent_id",
            "expression",
            "head_token_id",
            "tap",
            "tap_token_id",
            "hash",
        )
        if key in candidate
    }


def single_candidates(
    eligible: list[Sentence], excluded_sentences: set[str]
) -> tuple[dict[str, list[dict[str, Any]]], dict[str, Any]]:
    strata: dict[str, list[dict[str, Any]]] = {stratum: [] for stratum in STRATA}
    strata["ADV"] = []
    strata["FUNC"] = []
    counts = collections.Counter()
    fixed_ids_by_sentence: dict[str, set[int]] = {}
    for sentence in eligible:
        if sentence.text in excluded_sentences:
            continue
        fixed_ids = fixed_token_ids_for_sentence(sentence)
        fixed_ids_by_sentence[sentence.sent_id] = fixed_ids
        for surface in sentence.surface_tokens:
            if surface.is_mwt:
                if not mwt_has_verb_and_clitic(sentence, surface):
                    continue
                if any(int(token_id) in fixed_ids for token_id in surface.syntactic_ids):
                    counts["attached_clitic_in_fixed_expression"] += 1
                    continue
                verb_tokens = [
                    sentence.token_by_id[token_id]
                    for token_id in surface.syntactic_ids
                    if sentence.token_by_id[token_id].upos == "VERB"
                ]
                if any(token.feats.get("Typo") == "Yes" for token in verb_tokens):
                    counts["typo_target"] += 1
                    continue
                strata["VERB_ATTACHED_CLITIC"].append(
                    single_candidate(
                        sentence,
                        surface,
                        target_lemma(sentence, surface),
                        surface.form,
                        "VERB",
                        {},
                        "MWT",
                    )
                )
                continue
            token = sentence.token_by_id[surface.syntactic_ids[0]]
            if token.int_id in fixed_ids:
                counts["fixed_expression_target"] += 1
                continue
            if token.feats.get("Typo") == "Yes":
                counts["typo_target"] += 1
                continue
            stratum = None
            if token.upos == "NOUN":
                stratum = "NOUN"
            elif token.upos == "ADJ":
                stratum = "ADJ"
            elif (
                token.upos == "VERB"
                and token.feats.get("VerbForm") == "Fin"
                and token.feats.get("Mood") == "Ind"
            ):
                stratum = "VERB_FIN_IND"
            elif (
                token.upos == "VERB"
                and token.feats.get("VerbForm") == "Fin"
                and token.feats.get("Mood")
                and token.feats.get("Mood") != "Ind"
            ):
                stratum = "VERB_FIN_OTHER"
            elif token.upos == "VERB" and token.feats.get("VerbForm") in {"Inf", "Ger", "Part"}:
                stratum = "VERB_NONFIN_NO_CLITIC"
            elif pronoun_is_object_or_reflexive(token):
                stratum = "PRON_OBJECT_REFLEXIVE"
            elif token.upos == "ADV":
                stratum = "ADV"
            elif token.upos in {"ADP", "SCONJ", "CCONJ", "DET"}:
                stratum = "FUNC"
            if stratum:
                strata[stratum].append(
                    single_candidate(
                        sentence,
                        surface,
                        normalize_lemma(token.lemma),
                        token.form,
                        token.upos,
                        token.feats,
                        token.deprel,
                    )
                )
    for name in strata:
        strata[name].sort(
            key=lambda item: (
                item["hash"],
                item["split"],
                item["sent_id"],
                item["token_id"],
            )
        )
    return strata, {"construction_rejections": dict(sorted(counts.items()))}


def single_candidate(
    sentence: Sentence,
    surface: SurfaceToken,
    lemma: str,
    target_surface: str,
    upos: str,
    feats: dict[str, str],
    deprel: str,
) -> dict[str, Any]:
    return {
        "kind": "single",
        "split": sentence.split,
        "sent_id": sentence.sent_id,
        "source_text": sentence.text,
        "token_id": surface.token_id,
        "surface": target_surface,
        "lemma": lemma,
        "upos": upos,
        "feats": feats,
        "deprel": deprel,
        "hash": candidate_hash(sentence.split, sentence.sent_id, surface.token_id),
    }


def select_stratum(
    candidates: list[dict[str, Any]],
    quota: int,
    used_sentences: set[str],
    lemma_counts: collections.Counter[str],
    stratum: str,
) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    selected = []
    rejected = collections.Counter()
    for candidate in candidates:
        if len(selected) >= quota:
            break
        if candidate["source_text"] in used_sentences:
            rejected["sentence_reuse"] += 1
            continue
        lemma = candidate["lemma"]
        if lemma_counts[lemma] >= MAX_LEMMA_OCCURRENCES:
            rejected["lemma_cap"] += 1
            continue
        selected.append(candidate)
        used_sentences.add(candidate["source_text"])
        lemma_counts[lemma] += 1
    if len(selected) < quota:
        rejected["quota_shortfall"] += quota - len(selected)
    return selected, {
        "stratum": stratum,
        "candidate_count": len(candidates),
        "distinct_sentence_texts": len({candidate["source_text"] for candidate in candidates}),
        "selected": len(selected),
        "required": quota,
        "rejected_during_selection": dict(sorted(rejected.items())),
        "selected_candidates": [public_single(item) for item in selected],
    }


def public_single(candidate: dict[str, Any]) -> dict[str, Any]:
    return {
        key: candidate[key]
        for key in ("split", "sent_id", "token_id", "surface", "lemma", "upos", "feats", "deprel", "hash")
    }


def pronoun_lemma_counts(eligible: list[Sentence]) -> collections.Counter[str]:
    counts: collections.Counter[str] = collections.Counter()
    for sentence in eligible:
        fixed_ids = fixed_token_ids_for_sentence(sentence)
        for surface in sentence.surface_tokens:
            if surface.is_mwt:
                continue
            token = sentence.token_by_id[surface.syntactic_ids[0]]
            if token.int_id in fixed_ids or token.feats.get("Typo") == "Yes":
                continue
            if pronoun_is_object_or_reflexive(token):
                counts[normalize_lemma(token.lemma)] += 1
    return counts


def build(out_dir: Path) -> int:
    sentences, source_counts = load_sentences()
    previous = previous_sentences()
    eligible, filter_counts = filter_sentences(sentences, previous)
    all_pronoun_lemmas = pronoun_lemma_counts(eligible)
    mwe_selected, mwe_audit = select_mwe(eligible)
    used_sentences = {item["source_text"] for item in mwe_selected}
    strata, candidate_audit = single_candidates(eligible, used_sentences)

    lemma_counts: collections.Counter[str] = collections.Counter()
    selected_single: dict[str, list[dict[str, Any]]] = {}
    single_audit: dict[str, Any] = {}
    for stratum in STRATA:
        if stratum == "ADV_FUNCTION":
            adv, adv_audit = select_stratum(
                strata["ADV"], 5, used_sentences, lemma_counts, "ADV"
            )
            func, func_audit = select_stratum(
                strata["FUNC"], 5, used_sentences, lemma_counts, "ADV_FUNCTION_FUNCTION_WORDS"
            )
            selected_single[stratum] = adv + func
            single_audit[stratum] = {
                "label": STRATUM_LABELS[stratum],
                "required": QUOTAS[stratum],
                "selected": len(adv) + len(func),
                "substrata": [adv_audit, func_audit],
            }
        else:
            selected, audit = select_stratum(
                strata[stratum], QUOTAS[stratum], used_sentences, lemma_counts, stratum
            )
            selected_single[stratum] = selected
            single_audit[stratum] = {
                "label": STRATUM_LABELS[stratum],
                **audit,
            }

    missing = []
    for stratum in STRATA:
        required = QUOTAS[stratum]
        got = len(selected_single[stratum])
        if got < required:
            missing.append(
                {
                    "stratum": stratum,
                    "required": required,
                    "selected": got,
                    "missing": required - got,
                }
            )

    pronoun_lemmas = collections.Counter(
        candidate["lemma"] for candidate in strata["PRON_OBJECT_REFLEXIVE"]
    )
    pronoun_max = max_under_cap(dict(pronoun_lemmas), MAX_LEMMA_OCCURRENCES)
    if missing:
        pronoun_missing = next(
            (item for item in missing if item["stratum"] == "PRON_OBJECT_REFLEXIVE"), None
        )
        if pronoun_missing:
            pronoun_missing["cause"] = (
                "Only normalized UD lemmas "
                + ", ".join(sorted(pronoun_lemmas))
                + f" are available; with max {MAX_LEMMA_OCCURRENCES} per lemma the "
                + f"theoretical maximum is {pronoun_max}, below the required 10."
            )
            pronoun_missing["lemma_counts"] = dict(sorted(pronoun_lemmas.items()))
            pronoun_missing["lemma_counts_all_eligible"] = dict(
                sorted(all_pronoun_lemmas.items())
            )
            pronoun_missing["theoretical_max_under_cap"] = pronoun_max
            pronoun_missing["theoretical_max_all_eligible"] = max_under_cap(
                dict(all_pronoun_lemmas), MAX_LEMMA_OCCURRENCES
            )

    total_single = sum(len(items) for items in selected_single.values())
    total_records = total_single + len(mwe_selected) * 2
    audit = {
        "schema_version": "lexical-eval-generalization-selection-audit-v1",
        "dataset": DATASET,
        "status": "BLOCKED" if missing else "OK",
        "task": "LEXICAL-GENERALIZATION-01-A",
        "source_revision": SOURCE_COMMIT,
        "source_release": SOURCE_RELEASE,
        "selection_prefix": FIXED_PREFIX,
        "source_counts": source_counts,
        "filters": filter_counts,
        "mwe": mwe_audit,
        "single_strata": single_audit,
        "candidate_construction": candidate_audit,
        "totals": {
            "selected_single_word_records": total_single,
            "selected_mwe_pairs": len(mwe_selected),
            "selected_mwe_records": len(mwe_selected) * 2,
            "projected_total_records": total_records,
            "required_total_records": 120,
            "missing_records": 120 - total_records,
            "projected_unique_sentences": len(used_sentences),
            "required_unique_sentences": 100,
            "missing_sentences": 100 - len(used_sentences),
            "tap_only_projected": total_single + len(mwe_selected),
            "given_span_projected": len(mwe_selected),
        },
        "lemma_counts_selected_single": dict(sorted(lemma_counts.items())),
        "lemma_cap": MAX_LEMMA_OCCURRENCES,
        "missing_quotas": missing,
        "blocked_reason": (
            "Cannot satisfy the fixed 120-record composition without relaxing the "
            "lemma cap, strata, corpus or manual substitution. No final dataset was emitted."
            if missing
            else None
        ),
    }

    out_dir.mkdir(parents=True, exist_ok=True)
    license_dir = out_dir / "licenses"
    license_dir.mkdir(parents=True, exist_ok=True)
    for license_name in ("UD-Spanish-GSD-LICENSE.txt", "UD-Spanish-GSD-README.md", "CC-BY-SA-4.0.txt"):
        source_license = BASE_DIR / "licenses" / license_name
        target_license = license_dir / license_name
        if source_license.resolve() != target_license.resolve():
            target_license.write_bytes(source_license.read_bytes())
    (out_dir / "selection-audit.json").write_bytes(
        json.dumps(audit, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8") + b"\n"
    )
    write_provenance(out_dir, source_counts, audit)
    write_protocol(out_dir, audit)
    print(
        json.dumps(
            {
                "status": audit["status"],
                "missing_quotas": missing,
                "selected_single": total_single,
                "selected_mwe_pairs": len(mwe_selected),
                "projected_total_records": total_records,
                "projected_unique_sentences": len(used_sentences),
                "out_dir": str(out_dir),
            },
            ensure_ascii=False,
            sort_keys=True,
        )
    )
    return 0 if not missing else 3


def write_provenance(out_dir: Path, source_counts: dict[str, Any], audit: dict[str, Any]) -> None:
    license_dir = out_dir / "licenses"
    # The licence files are authored by this repository, not copied from the
    # source clone at run time, so the build stays reproducible without it.
    provenance = {
        "schema_version": "lexical-eval-generalization-source-provenance-v1",
        "dataset": DATASET,
        "task": "LEXICAL-GENERALIZATION-01-A",
        "report_status": audit["status"],
        "source": {
            "repository_url": SOURCE_REPO,
            "documentation_url": SOURCE_DOCUMENTATION,
            "release": SOURCE_RELEASE,
            "release_tag": SOURCE_TAG,
            "commit": SOURCE_COMMIT,
            "tree": SOURCE_TREE,
            "retrieval": f"git clone --branch {SOURCE_TAG} --depth 1 {SOURCE_REPO} .ud-source",
            "files": source_counts["files"],
            "sentence_counts": source_counts["by_split"],
            "total_sentences": source_counts["total"],
        },
        "license": {
            "id": "CC-BY-SA-4.0",
            "name": "Creative Commons Attribution-ShareAlike 4.0 International",
            "url": "https://creativecommons.org/licenses/by-sa/4.0/",
            "treebank_license_file": {
                "path": "licenses/UD-Spanish-GSD-LICENSE.txt",
                "sha256": sha256_bytes((BASE_DIR / "licenses" / "UD-Spanish-GSD-LICENSE.txt").read_bytes()),
            },
            "license_text": {
                "path": "licenses/CC-BY-SA-4.0.txt",
                "sha256": sha256_bytes((BASE_DIR / "licenses" / "CC-BY-SA-4.0.txt").read_bytes()),
            },
            "attribution": (
                "Universal Dependencies Spanish-GSD treebank, release 2.18, commit "
                f"{SOURCE_COMMIT}, {SOURCE_REPO.rsplit('.git', 1)[0]}, licensed "
                "CC BY-SA 4.0. Selection and metadata transformations for Reader "
                "Huider are by the Reader Huider project; no sentence text was "
                "rewritten, paraphrased or generated."
            ),
            "underlying_content_note": (
                "The treebank README states that the CC BY-SA permission applies "
                "to the UD annotations and that Google claims no ownership or "
                "copyright of the underlying content. No separate legal conclusion "
                "is made here."
            ),
        },
        "publication": {
            "status": "NO_FINAL_DATASET_EMITTED",
            "reason": "Selection is BLOCKED by the fixed pronoun quota under the lemma cap.",
            "corpus_sentences_committed": False,
            "note": (
                "Only tooling, source identifiers, counts and word-form metadata are "
                "in this checkpoint. The local .ud-source checkout is ignored and "
                "not published."
            ),
        },
        "hashes": {
            "selection_audit_sha256": sha256_bytes((out_dir / "selection-audit.json").read_bytes()),
        },
    }
    (out_dir / "source-provenance.json").write_bytes(
        json.dumps(provenance, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8") + b"\n"
    )


def write_protocol(out_dir: Path, audit: dict[str, Any]) -> None:
    protocol = {
        "schema_version": "lexical-eval-generalization-selection-protocol-v1",
        "dataset": DATASET,
        "task": "LEXICAL-GENERALIZATION-01-A",
        "status": audit["status"],
        "source": {
            "repository_url": SOURCE_REPO,
            "release": SOURCE_RELEASE,
            "tag": SOURCE_TAG,
            "commit": SOURCE_COMMIT,
            "tree": SOURCE_TREE,
            "documentation_url": SOURCE_DOCUMENTATION,
        },
        "candidate_hash": {
            "prefix": FIXED_PREFIX,
            "canonical_serialization": (
                "UTF-8 JSON array [prefix, split, sent_id, selected_token_id] with "
                "ensure_ascii=False and separators=(',', ':')"
            ),
            "algorithm": "SHA-256",
            "ordering": "ascending lowercase hexadecimal hash; tie-break by split, sent_id, token_id",
            "selected_token_id": (
                "CoNLL-U integer ID for a standalone token; MWT ID (for example "
                "'1-2') for an attached-clitic orthographic form; head token ID for "
                "an MWE expression candidate; tap token ID for tap selection"
            ),
        },
        "eligibility_filters": {
            "sentence_text": "non-empty, no leading/trailing whitespace, no Cc/Cf/Cs characters",
            "sentence_length": "5-35 orthographic surface tokens, including punctuation; MWT counts as one",
            "surface_mapping": "every orthographic surface must match # text exactly; SpaceAfter=No is honored",
            "utf16": "half-open UTF-16 offsets at code-point boundaries; no split surrogate pairs",
            "previous_dev_overlap": f"exact sentence text excluded; previous file SHA-256 {PREVIOUS_DEV_SHA256}",
            "duplicate_sentences": "not allowed in the selected dataset, except the intentional MWE pair",
            "typo_tokens": "tokens with FEATS Typo=Yes are not eligible targets",
            "fixed_targets": "single-word targets participating in a UD fixed group are excluded",
            "mwt_single_word": "only the attached-clitic stratum may target an MWT; other single-word strata require standalone orthographic tokens",
        },
        "normalization": {
            "lemma": "NFC, strip, casefold",
            "expression_surface": "NFC, strip, casefold, collapse internal whitespace",
            "sentence_uniqueness": "exact original sentence text",
        },
        "mwe_selection": {
            "selection_order": "first, before all single-word strata",
            "identification": "connected components of CoNLL-U deprel=fixed edges; one top head; contiguous orthographic span; 2-5 orthographic words",
            "surface_completeness": "every surface token in the span must be fully accounted for; every MWT word must belong to the component",
            "distinct_expression": "at most one occurrence of the same normalized expression surface",
            "sentence_reuse": "one selected expression per sentence",
            "tap": "a non-head lexical orthographic word inside the expression; lowest candidate hash among non-head options",
            "pair": "tap_only and given_span use identical sentence and tap; given_span is the complete expression span",
        },
        "single_word_strata": {
            "NOUN": "UPOS NOUN, standalone, not in a fixed expression, lemma cap",
            "ADJ": "UPOS ADJ, standalone, not in a fixed expression, lemma cap",
            "VERB_FIN_IND": "UPOS VERB, VerbForm=Fin, Mood=Ind, standalone, not fixed",
            "VERB_FIN_OTHER": "UPOS VERB, VerbForm=Fin, Mood present and not Ind, standalone, not fixed",
            "VERB_NONFIN_NO_CLITIC": "UPOS VERB, VerbForm in Inf/Ger/Part, standalone, not in an MWT, not fixed",
            "VERB_ATTACHED_CLITIC": "MWT containing at least one VERB and one PRON clitic (Case Acc/Dat or Reflex=Yes); target is the entire orthographic MWT; no fixed participation",
            "PRON_OBJECT_REFLEXIVE": "standalone PRON with Case Acc/Dat or Reflex=Yes and deprel obj/iobj/obl:arg/expl*; not fixed",
            "ADV_FUNCTION": "5 ADV plus 5 ADP/SCONJ/CCONJ/DET, standalone, not fixed, lemma cap",
        },
        "quotas": {
            "single_word_per_stratum": 10,
            "single_word_total": 80,
            "mwe_pairs": MWE_PAIR_COUNT,
            "mwe_records": 40,
            "total_records": 120,
            "unique_sentences": 100,
            "tap_only": 100,
            "given_span": 20,
            "max_lemma_occurrences_across_single_word_cases": MAX_LEMMA_OCCURRENCES,
        },
        "ordering": {
            "mwe": "MWE groups selected first; final IDs for pairs are assigned after single-word strata",
            "single_word": "strata in this order: " + ", ".join(STRATA),
            "adv_function": "5 ADV selected first, then 5 function words, each by ascending hash",
            "final_ids": "GEN-0001..GEN-0080 single-word in stratum order; GEN-0081..GEN-0120 MWE pairs, tap_only then given_span",
        },
        "failure_policy": (
            "If any fixed quota cannot be satisfied, stop with BLOCKED and report the exact "
            "missing quota and eligibility counts. Do not relax filters, strata, lemma cap, "
            "corpus or manual substitution."
        ),
        "model_isolation": (
            "No translation, alignment, tokenizer, prompt or model inference is used. "
            "UD morphology and dependencies are selection metadata, not linguistic gold."
        ),
    }
    (out_dir / "selection-protocol.json").write_bytes(
        json.dumps(protocol, ensure_ascii=False, sort_keys=True, indent=2).encode("utf-8") + b"\n"
    )


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out-dir", type=Path, default=BASE_DIR)
    args = parser.parse_args()
    return build(args.out_dir)


if __name__ == "__main__":
    sys.exit(main())
