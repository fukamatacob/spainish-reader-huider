#!/usr/bin/env python3
"""Build a provisional INT1 Spanish→Russian pack for internal prototyping only.

Not a distribution build. Sources remain external and retain their own licences.
The pack deliberately contains dictionary meanings, not generated inflected
Russian forms. Expressions are not fabricated; missing expression data stays
missing.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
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
    value = unicodedata.normalize("NFC", value or "").lower().replace("ё", "е")
    value = STRESS.sub("", value)
    value = re.sub(r"[^\w\sáéíóúüñ-]", " ", value, flags=re.UNICODE)
    return re.sub(r"\s+", " ", value).strip()


def family(value: str) -> str:
    value = (value or "").strip().lower()
    if value in {"n", "noun", "propn", "prop", "proper noun"}: return "NOUN"
    if value in {"v", "verb", "aux", "auxiliary"}: return "VERB"
    if value in {"adj", "adjective", "ordinaladjective", "possessiveadjective"}: return "ADJ"
    if value in {"adv", "adverb"}: return "ADV"
    if value in {"pron", "pn", "pronoun", "personalpronoun", "indefinitepronoun",
                 "interrogativepronoun", "possessivepronoun", "relativepronoun"}: return "PRON"
    if value in {"det", "determiner", "article"}: return "DET"
    if value in {"prep", "preposition", "adp"}: return "ADP"
    if value in {"conj", "conjunction", "cconj", "sconj"}: return "CONJ"
    if value in {"part", "particle"}: return "PART"
    if value in {"num", "numeral"}: return "NUM"
    if value in {"intj", "interjection"}: return "INTJ"
    if value in {"expression", "phrase", "proverb"}: return "EXPR"
    return value.upper()


def load_freedict(path: Path):
    root = ET.parse(path).getroot()
    by_lemma = defaultdict(list)
    for entry in root.findall(".//t:entry", TEI):
        orth = entry.find(".//t:form/t:orth", TEI)
        pos = entry.find(".//t:gramGrp/t:pos", TEI)
        if orth is None or not orth.text:
            continue
        glosses = []
        for quote in entry.findall('.//t:cit[@type="trans"]/t:quote', TEI):
            value = "".join(quote.itertext()).strip()
            if value and value not in glosses:
                glosses.append(value)
        if glosses:
            by_lemma[(norm(orth.text), family(pos.text if pos is not None else ""))].append(glosses)
    return by_lemma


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
            pos = family(entry.get("pos", ""))
            if not word:
                continue
            glosses = []
            for sense in entry.get("senses", []):
                glosses.extend(g for g in (sense.get("glosses") or []) if g)
            if not glosses:
                continue
            payload = (glosses, entry.get("senses", []))
            by_lemma[(norm(word), pos)].append(payload)
            for form in entry.get("forms", []):
                value = form.get("form")
                if value:
                    by_form[norm(value)].append(payload)
    return by_lemma, by_form


def meaning_id(*parts: str) -> str:
    return hashlib.sha256("|".join(parts).encode("utf-8")).hexdigest()[:32]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", type=Path, action="append", required=True)
    parser.add_argument("--freedict", type=Path, required=True)
    parser.add_argument("--kaikki", type=Path, required=True)
    parser.add_argument("--poc02-db", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    rows = []
    for corpus in args.corpus:
        rows.extend(csv.DictReader(corpus.open(encoding="utf-8"), delimiter="\t"))
    forms = {norm(r["target"]) for r in rows if r["expected_pos"] != "EXPR"}
    fd = load_freedict(args.freedict)
    kk_lemma, kk_form = load_kaikki(args.kaikki)

    connection = sqlite3.connect(f"file:{args.poc02_db}?mode=ro", uri=True)
    try:
        placeholders = ",".join("?" for _ in forms)
        form_rows = connection.execute(
            f"SELECT normalized_form, normalized_lemma, upos FROM forms WHERE normalized_form IN ({placeholders})",
            tuple(sorted(forms)),
        ).fetchall()
    finally:
        connection.close()

    by_form = defaultdict(list)
    for form, lemma, upos in form_rows:
        key = (norm(form), norm(lemma), family(upos or ""))
        if key not in by_form[norm(form)]:
            by_form[norm(form)].append(key)

    out = []
    seen = set()
    forms_with_meaning = set()
    expressions_without_meaning = []

    def add(form: str, lemma: str, pos: str, gloss: str, source: str, version: str,
            license_id: str, region: str | None = None, tags: str = ""):
        key = (form, lemma, pos, gloss, source)
        if key in seen:
            return
        seen.add(key)
        forms_with_meaning.add(form)
        out.append({
            "meaning_id": meaning_id(source, version, form, lemma, pos, gloss),
            "form": form,
            "lemma": lemma,
            "pos": pos.lower(),
            "upos": pos,
            "russian": gloss,
            "contextual_russian": "",
            "english": "",
            "sense_label": "",
            "region": region or "",
            "register": "",
            "tags": tags,
            "source_id": source,
            "source_version": version,
            "license_id": license_id,
        })

    for row in rows:
        form = norm(row["target"])
        if row["expected_pos"] == "EXPR":
            expressions_without_meaning.append(row["id"])
            continue
        for _, lemma, pos in by_form.get(form, []):
            for glosses in fd.get((lemma, pos), []):
                for gloss in glosses:
                    add(form, lemma, pos, gloss, "freedict-spa-rus", "2025.11.23", "CC-BY-SA-3.0")
            for payload in kk_lemma.get((lemma, pos), []):
                glosses, senses = payload
                for gloss in glosses:
                    add(form, lemma, pos, gloss, "kaikki-ru-wiktionary", "2026-11-01", "CC-BY-SA-4.0+GFDL")
            for payload in kk_form.get(form, []):
                glosses, senses = payload
                for gloss in glosses:
                    add(form, lemma, pos, gloss, "kaikki-ru-wiktionary", "2026-11-01", "CC-BY-SA-4.0+GFDL")

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(out[0]) if out else [
            "meaning_id", "form", "lemma", "pos", "upos", "russian",
            "contextual_russian", "english", "sense_label", "region", "register",
            "tags", "source_id", "source_version", "license_id",
        ], delimiter="\t", lineterminator="\n")
        writer.writeheader()
        writer.writerows(out)

    summary = {
        "input_rows": len(rows),
        "unique_non_expression_forms": len(forms),
        "forms_with_meaning": len(forms_with_meaning - {norm(r["target"]) for r in rows if r["expected_pos"] == "EXPR"}),
        "meaning_rows": len(out),
        "expression_rows_without_meaning": len(expressions_without_meaning),
        "sources": dict(Counter(r["source_id"] for r in out)),
        "licenses": dict(Counter(r["license_id"] for r in out)),
    }
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
