#!/usr/bin/env python3
"""Audit PoC 02 Spanish->English candidates for the fixed INT1 contexts.

This is a research audit, not a quality acceptance run. It checks the whole
candidate chain (form, lemma/POS, sense, top-1) and records gloss readability
signals. It does not implement contextual selection and does not use AI.
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import sqlite3
import sys
import unicodedata
from collections import Counter
from pathlib import Path

POS = {
    "n": "NOUN", "noun": "NOUN", "propn": "NOUN", "prop": "NOUN", "proper noun": "NOUN",
    "v": "VERB", "verb": "VERB", "aux": "VERB", "auxiliary": "VERB",
    "adj": "ADJ", "adjective": "ADJ", "ordinaladjective": "ADJ", "possessiveadjective": "ADJ",
    "adv": "ADV", "adverb": "ADV",
    "pron": "PRON", "pn": "PRON", "pronoun": "PRON", "personalpronoun": "PRON",
    "indefinitepronoun": "PRON", "interrogativepronoun": "PRON",
    "possessivepronoun": "PRON", "relativepronoun": "PRON",
    "det": "DET", "determiner": "DET", "article": "DET",
    "prep": "ADP", "preposition": "ADP", "adp": "ADP",
    "conj": "CONJ", "conjunction": "CONJ", "cconj": "CONJ", "sconj": "CONJ",
    "part": "PART", "particle": "PART", "num": "NUM", "numeral": "NUM",
    "intj": "INTJ", "interjection": "INTJ", "expression": "EXPR", "phrase": "EXPR",
}
TECHNICAL = re.compile(
    r"\b(chemistry|computing|anatomy|botany|law|linguistics|sports|military|obsolete|"
    r"archaic|heraldry|nautical|medicine|religion|biology|geology|physics|mathematics|"
    r"grammar|typography|printing|music|zoology|astronomy|politics|economy|finance)\b",
    re.IGNORECASE,
)
STRESS = re.compile("[\u0300-\u036f]")


def norm(value: str) -> str:
    value = unicodedata.normalize("NFC", value or "").lower().replace("ё", "е")
    value = STRESS.sub("", value)
    value = re.sub(r"[^\w\sáéíóúüñ-]", " ", value, flags=re.UNICODE)
    return re.sub(r"\s+", " ", value).strip()


def family(value: str) -> str:
    return POS.get((value or "").strip().lower(), (value or "").strip().upper())


def matches(gloss: str, expected: list[str]) -> bool:
    g = norm(gloss)
    return any(e and (e == g or e in g) for e in (norm(x) for x in expected))


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", type=Path, action="append", required=True)
    parser.add_argument("--poc02-db", type=Path, required=True)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()

    # Import the real PoC 02 lookup/normalizer rather than reimplementing its index.
    poc_root = args.poc02_db.resolve().parents[2]
    sys.path.insert(0, str(poc_root))
    from etl.lookup import lookup  # type: ignore

    rows = []
    for path in args.corpus:
        rows.extend(csv.DictReader(path.open(encoding="utf-8"), delimiter="\t"))

    connection = sqlite3.connect(f"file:{args.poc02_db}?mode=ro", uri=True)
    connection.row_factory = sqlite3.Row
    connection.execute("PRAGMA query_only=ON")

    out_rows = []
    c = Counter()
    for row in rows:
        expected_lemma = norm(row["expected_lemma"])
        expected_pos = family(row["expected_pos"])
        expected_lemma_en = [x for x in row["expected_lemma_en"].split("|") if x.strip()]
        expected_context_en = [x for x in row["expected_context_en"].split("|") if x.strip()]
        result = lookup(connection, row["target"], limit=50)
        candidates = result["candidates"]
        senses = []
        for candidate in candidates:
            for sense in candidate.get("senses", []):
                senses.append({
                    "lemma": norm(candidate["lemma"]),
                    "pos": family(candidate.get("upos") or candidate.get("pos") or ""),
                    "gloss": sense.get("gloss") or "",
                })
        form_found = bool(candidates)
        lemma_found = any(norm(candidate["lemma"]) == expected_lemma for candidate in candidates)
        lemma_pos_found = any(
            norm(candidate["lemma"]) == expected_lemma
            and family(candidate.get("upos") or candidate.get("pos") or "") == expected_pos
            for candidate in candidates
        )
        sense_with_expected_pos = any(
            s["lemma"] == expected_lemma and s["pos"] == expected_pos
            and matches(s["gloss"], expected_lemma_en)
            for s in senses
        )
        sense_any_pos = any(
            s["lemma"] == expected_lemma and matches(s["gloss"], expected_lemma_en)
            for s in senses
        )
        context_sense_found = any(
            s["lemma"] == expected_lemma and s["pos"] == expected_pos
            and matches(s["gloss"], expected_context_en)
            for s in senses
        )
        top = candidates[0] if candidates else None
        top_senses = top.get("senses", []) if top else []
        top_gloss = (top_senses[0].get("gloss") if top_senses else "") or ""
        top_lemma = norm(top["lemma"]) if top else ""
        top_pos = family((top.get("upos") or top.get("pos") or "") if top else "")
        top_lemma_pos_correct = top_lemma == expected_lemma and top_pos == expected_pos
        top_lexical_correct = (
            top_lemma_pos_correct
            and matches(top_gloss, expected_lemma_en)
            and row.get("expected_outcome") != "ambiguous"
        )
        top_context_correct = (
            top_lemma_pos_correct
            and matches(top_gloss, expected_context_en)
            and row.get("expected_outcome") != "ambiguous"
        )
        ambiguous_expected = row.get("expected_outcome") == "ambiguous"
        wrong_lemma = (
            not top_lemma_pos_correct
            and (sense_with_expected_pos or sense_any_pos)
            and row.get("expected_outcome") == "resolved"
        )
        wrong_sense = (
            top_lemma_pos_correct
            and not top_lexical_correct
            and sense_with_expected_pos
            and row.get("expected_outcome") == "resolved"
        )
        wrong = wrong_lemma or wrong_sense
        ambiguous = len(candidates) > 1 or len(senses) > 1
        missing_english = not any(s["gloss"] for s in senses)
        missing_expected_meaning = not sense_any_pos
        gloss_flags = []
        if len(top_gloss) > 140:
            gloss_flags.append("long")
        if TECHNICAL.search(top_gloss):
            gloss_flags.append("technical")
        if ";" in top_gloss or "(" in top_gloss:
            gloss_flags.append("parenthetical")
        if not top_gloss:
            gloss_flags.append("empty")
        key = "priority" if row.get("priority_review") == "yes" else "other"
        c["items"] += 1
        c[f"{key}_items"] += 1
        c["form_found"] += form_found
        c["lemma_found"] += lemma_found
        c["lemma_pos_found"] += lemma_pos_found
        c["sense_any_pos"] += sense_any_pos
        c["sense_with_expected_pos"] += sense_with_expected_pos
        c["context_sense_found"] += context_sense_found
        c["top1_lemma_pos_correct"] += top_lemma_pos_correct
        c["top1_lexical_correct"] += top_lexical_correct
        c["top1_context_correct"] += top_context_correct
        c["wrong_lemma"] += wrong_lemma
        c["wrong_sense"] += wrong_sense
        c["wrong_selection"] += wrong
        c["ambiguous"] += ambiguous
        c["missing_english"] += missing_english
        c["missing_expected_meaning"] += missing_expected_meaning
        c[f"{key}_top1_lexical_correct"] += top_lexical_correct
        c[f"{key}_wrong_selection"] += wrong
        c[f"{key}_sense_any_pos"] += sense_any_pos
        c[f"{key}_missing_expected_meaning"] += missing_expected_meaning
        out_rows.append({
            "id": row["id"],
            "category": row["category"],
            "sentence": row["sentence"],
            "target": row["target"],
            "expected_lemma": row["expected_lemma"],
            "expected_pos": row["expected_pos"],
            "expected_english": row["expected_lemma_en"],
            "expected_context_english": row["expected_context_en"],
            "expected_outcome": row["expected_outcome"],
            "priority": row["priority_review"],
            "form_found": int(form_found),
            "lemma_found": int(lemma_found),
            "lemma_pos_found": int(lemma_pos_found),
            "sense_any_pos": int(sense_any_pos),
            "sense_with_expected_pos": int(sense_with_expected_pos),
            "context_sense_found": int(context_sense_found),
            "top1_lemma_pos_correct": int(top_lemma_pos_correct),
            "top1_lexical_correct": int(top_lexical_correct),
            "top1_context_correct": int(top_context_correct),
            "wrong_lemma": int(wrong_lemma),
            "wrong_sense": int(wrong_sense),
            "wrong_selection": int(wrong),
            "ambiguous": int(ambiguous),
            "ambiguous_expected": int(ambiguous_expected),
            "missing_english": int(missing_english),
            "missing_expected_meaning": int(missing_expected_meaning),
            "candidate_count": len(candidates),
            "sense_count": len(senses),
            "top1_lemma": top_lemma,
            "top1_pos": top_pos,
            "top1_gloss": top_gloss,
            "gloss_flags": ",".join(gloss_flags),
            "candidate_sample": " || ".join(
                f"{norm(x['lemma'])}/{family(x.get('upos') or x.get('pos') or '')}: {s.get('gloss') or ''}"
                for x in candidates[:3] for s in x.get("senses", [])[:3]
            )[:1200],
        })
    connection.close()

    if args.out:
        with args.out.open("w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(out_rows[0]), delimiter="\t", lineterminator="\n")
            w.writeheader()
            w.writerows(out_rows)
        print(f"wrote {args.out}")

    print(json.dumps({k: c[k] for k in (
        "items", "priority_items", "form_found", "lemma_found", "lemma_pos_found",
        "sense_any_pos", "sense_with_expected_pos", "context_sense_found",
        "top1_lemma_pos_correct", "top1_lexical_correct", "top1_context_correct",
        "wrong_lemma", "wrong_sense", "wrong_selection", "ambiguous",
        "missing_english", "missing_expected_meaning",
        "priority_top1_lexical_correct", "priority_wrong_selection",
        "priority_sense_any_pos", "priority_missing_expected_meaning",
    )}, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
