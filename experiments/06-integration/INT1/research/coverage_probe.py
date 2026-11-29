#!/usr/bin/env python3
"""Preliminary source/coverage probe for the fixed INT1 corpus.

This is a research tool, not an acceptance evaluator. It checks whether the
expected lemma/POS and an expected Russian gloss are present in FreeDict and
Kaikki, and whether PoC 02 has the target form. It does not judge translation
quality or perform WSD.
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import sqlite3
import unicodedata
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from pathlib import Path

TEI = {"t": "http://www.tei-c.org/ns/1.0"}
STRESS = re.compile("[\u0300-\u036f]")


def norm(value: str) -> str:
    value = unicodedata.normalize("NFC", value or "").lower()
    value = value.replace("ё", "е")
    value = STRESS.sub("", value)
    value = re.sub(r"[^\w\sáéíóúüñ-]", " ", value, flags=re.UNICODE)
    return re.sub(r"\s+", " ", value).strip()


def pos_norm(value: str) -> str:
    return (value or "").strip().lower()


def pos_family(value: str) -> str:
    """Map source/corpus POS spellings to a small comparison family."""
    value = pos_norm(value)
    if value in {"n", "noun", "proper noun", "propn"}:
        return "NOUN"
    if value in {"v", "verb", "aux", "auxiliary"}:
        return "VERB"
    if value in {"adj", "adjective", "ordinaladjective", "possessiveadjective"}:
        return "ADJ"
    if value in {"adv", "adverb"}:
        return "ADV"
    if value in {"pron", "pn", "pronoun", "personalpronoun", "indefinitepronoun",
                 "interrogativepronoun", "possessivepronoun", "relativepronoun"}:
        return "PRON"
    if value in {"det", "determiner", "article", "possessiveadjective"}:
        return "DET"
    if value in {"prep", "preposition", "adp"}:
        return "ADP"
    if value in {"conj", "conjunction", "cconj", "sconj"}:
        return "CONJ"
    if value in {"part", "particle"}:
        return "PART"
    if value in {"num", "numeral"}:
        return "NUM"
    if value in {"intj", "interjection"}:
        return "INTJ"
    if value in {"expression", "phrase", "proverb"}:
        return "EXPR"
    return value.upper()


def expected_values(row: dict) -> list[str]:
    return [x.strip() for x in row["expected_ru"].split("|") if x.strip()]


def gloss_matches(glosses: list[str], expected: list[str]) -> bool:
    normalized = [norm(g) for g in glosses]
    for value in expected:
        target = norm(value)
        if not target:
            continue
        if any(target == g or target in g for g in normalized):
            return True
    return False


def load_freedict(path: Path):
    root = ET.parse(path).getroot()
    by_lemma = defaultdict(list)
    by_form = defaultdict(list)
    for entry in root.findall(".//t:entry", TEI):
        orth = entry.find(".//t:form/t:orth", TEI)
        pos = entry.find(".//t:gramGrp/t:pos", TEI)
        if orth is None or not orth.text:
            continue
        glosses = []
        for quote in entry.findall('.//t:cit[@type="trans"]/t:quote', TEI):
            value = "".join(quote.itertext()).strip()
            if value:
                glosses.append(value)
        key = (norm(orth.text), pos_family(pos.text if pos is not None else ""))
        by_lemma[key].extend(glosses)
        by_form[norm(orth.text)].extend(glosses)
    return by_lemma, by_form


def load_kaikki(path: Path):
    by_lemma = defaultdict(list)
    by_form = defaultdict(list)
    with path.open(encoding="utf-8") as handle:
        for line in handle:
            if not line.strip():
                continue
            try:
                entry = json.loads(line)
            except json.JSONDecodeError:
                continue
            word = entry.get("word")
            pos = pos_family(entry.get("pos", ""))
            if not word:
                continue
            glosses = []
            for sense in entry.get("senses", []):
                glosses.extend(g for g in (sense.get("glosses") or []) if g)
            by_lemma[(norm(word), pos)].extend(glosses)
            by_form[norm(word)].extend(glosses)
            for form in entry.get("forms", []):
                value = form.get("form")
                if value:
                    by_form[norm(value)].extend(glosses)
    return by_lemma, by_form


def load_poc_forms(db: Path, targets: set[str]):
    result = {}
    connection = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
    try:
        placeholders = ",".join("?" for _ in targets)
        query = (
            "SELECT normalized_form, normalized_lemma, upos FROM forms "
            f"WHERE normalized_form IN ({placeholders})"
        )
        for form, lemma, upos in connection.execute(query, tuple(sorted(targets))):
            result.setdefault(norm(form), []).append((norm(lemma), pos_family(upos or "")))
    finally:
        connection.close()
    return result


def source_presence(by_lemma, by_form, lemma: str, pos: str, target: str, expected: list[str]):
    lemma_glosses = list(by_lemma.get((norm(lemma), pos_family(pos)), []))
    form_glosses = list(by_form.get(norm(target), []))
    glosses = lemma_glosses or form_glosses
    return bool(lemma_glosses), bool(form_glosses), gloss_matches(glosses, expected), glosses[:4]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", type=Path, required=True)
    parser.add_argument("--freedict", type=Path, required=True)
    parser.add_argument("--kaikki", type=Path, required=True)
    parser.add_argument("--poc02-db", type=Path, required=True)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()

    rows = list(csv.DictReader(args.corpus.open(encoding="utf-8"), delimiter="\t"))
    fd_lemma, fd_form = load_freedict(args.freedict)
    kk_lemma, kk_form = load_kaikki(args.kaikki)
    poc = load_poc_forms(args.poc02_db, {norm(r["target"]) for r in rows})

    out_rows = []
    counts = Counter()
    for row in rows:
        expected = expected_values(row)
        lemma, pos = row["expected_lemma"], row["expected_pos"]
        target = norm(row["target"])
        fd_lemma_ok, fd_form_ok, fd_expected, fd_glosses = source_presence(
            fd_lemma, fd_form, lemma, pos, target, expected)
        kk_lemma_ok, kk_form_ok, kk_expected, kk_glosses = source_presence(
            kk_lemma, kk_form, lemma, pos, target, expected)
        forms = poc.get(target, [])
        form_lemma = any(l == norm(lemma) for l, _ in forms)
        form_ok = any(l == norm(lemma) and p == pos_family(pos) for l, p in forms)
        counts["items"] += 1
        counts["priority"] += row["priority_review"] == "yes"
        counts["freedict_lemma"] += fd_lemma_ok
        counts["freedict_form"] += fd_form_ok
        counts["freedict_expected"] += fd_expected
        counts["kaikki_lemma"] += kk_lemma_ok
        counts["kaikki_form"] += kk_form_ok
        counts["kaikki_expected"] += kk_expected
        counts["poc_form_lemma"] += form_lemma
        counts["poc_form_expected"] += form_ok
        counts["combined_expected"] += fd_expected or kk_expected
        if row["priority_review"] == "yes":
            counts["priority_freedict_expected"] += fd_expected
            counts["priority_kaikki_expected"] += kk_expected
            counts["priority_combined_expected"] += fd_expected or kk_expected
        out_rows.append({
            "id": row["id"],
            "target": row["target"],
            "expected_lemma": lemma,
            "expected_pos": pos,
            "expected_ru": row["expected_ru"],
            "freedict_lemma": int(fd_lemma_ok),
            "freedict_form": int(fd_form_ok),
            "freedict_expected": int(fd_expected),
            "kaikki_lemma": int(kk_lemma_ok),
            "kaikki_form": int(kk_form_ok),
            "kaikki_expected": int(kk_expected),
            "poc_form_lemma": int(form_lemma),
            "poc_form_expected": int(form_ok),
            "freedict_sample": " | ".join(fd_glosses),
            "kaikki_sample": " | ".join(kk_glosses),
            "poc_forms": " | ".join(f"{l}/{p}" for l, p in forms[:4]),
        })

    print("Preliminary exact/normalized probe; not WSD or translation-quality acceptance")
    for key in ("items", "priority", "freedict_lemma", "freedict_form",
                "freedict_expected", "kaikki_lemma", "kaikki_form",
                "kaikki_expected", "poc_form_lemma", "poc_form_expected", "combined_expected",
                "priority_freedict_expected", "priority_kaikki_expected",
                "priority_combined_expected"):
        print(f"{key}={counts[key]}")
    if args.out:
        with args.out.open("w", encoding="utf-8", newline="") as handle:
            writer = csv.DictWriter(handle, fieldnames=list(out_rows[0]), delimiter="\t",
                                    lineterminator="\n")
            writer.writeheader()
            writer.writerows(out_rows)
        print(f"wrote {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
