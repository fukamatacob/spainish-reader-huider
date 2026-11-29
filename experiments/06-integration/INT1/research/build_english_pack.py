#!/usr/bin/env python3
"""Build an internal English pack derived from PoC 02 (read-only).

Not a distribution build. The source database is not modified. The pack keeps
real form/lemma/POS/sense/regional/frequency data and provenance fields; it is a
subset of PoC 02 for the C prototype, not a final packaging decision.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import gzip
import json
import re
import sqlite3
import unicodedata
from pathlib import Path

META = re.compile(
    r"^(senses relating|figurative senses|literal senses|senses|used in|the name|alternative form|alternative spelling|"
    r"form of|plural of|feminine of|masculine of|inflection of|obsolete form|"
    r"misspelling|abbreviation of|initialism of|acronym of|clipping of|"
    r"diminutive of|augmentative of)\b",
    re.IGNORECASE,
)
TECHNICAL = re.compile(
    r"\b(chemistry|computing|anatomy|botany|law|linguistics|sports|military|obsolete|"
    r"archaic|heraldry|nautical|medicine|religion|biology|geology|physics|mathematics|"
    r"grammar|typography|printing|music|zoology|astronomy|politics|economy|finance)\b",
    re.IGNORECASE,
)
TOKEN = re.compile(r"[\wáéíóúüñ]+", re.UNICODE)
SEMANTIC_PAREN = re.compile(
    r"\s*\((rather|also|not|now|then|again|still|yet|only|even|very|too|more|less|although|though)\)",
    re.IGNORECASE,
)
FUNCTION_POS = {"PREP", "ADP", "CONJ", "CCONJ", "SCONJ", "PART", "PRON", "DET", "INTJ", "X", "NUM"}


def norm(value: str) -> str:
    value = unicodedata.normalize("NFC", value or "").lower().replace("ё", "е")
    value = re.sub(r"[\u0300-\u036f]", "", value)
    value = re.sub(r"[^\w\sáéíóúüñ-]", " ", value, flags=re.UNICODE)
    return re.sub(r"\s+", " ", value).strip()


def fold_query(value: str) -> str:
    value = unicodedata.normalize("NFC", value or "").lower()
    return "".join(
        {
            "á": "a", "à": "a", "ä": "a", "â": "a", "ã": "a",
            "é": "e", "è": "e", "ë": "e", "ê": "e",
            "í": "i", "ì": "i", "ï": "i", "î": "i",
            "ó": "o", "ò": "o", "ö": "o", "ô": "o", "õ": "o",
            "ú": "u", "ù": "u", "ü": "u", "û": "u",
            "ç": "c",
        }.get(character, character)
        for character in value
    )


def family(value: str) -> str:
    value = (value or "").strip().lower()
    if value in {"n", "noun"}: return "NOUN"
    if value in {"propn", "prop", "proper noun"}: return "PROPN"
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


def json_list(value: str | None) -> list[str]:
    try:
        data = json.loads(value or "[]")
        return [str(x) for x in data] if isinstance(data, list) else []
    except Exception:
        return []


def select_gloss(raw: str | None, glosses_json: str | None, tags: list[str]) -> str | None:
    values = []
    for value in ([raw] if raw else []) + json_list(glosses_json):
        value = (value or "").strip()
        if value and value not in values:
            values.append(value)
    values = [v for v in values if not META.search(v)]
    if not values:
        return None
    values = [SEMANTIC_PAREN.sub(lambda match: " " + match.group(1), value) for value in values]
    shortened = []
    for value in values:
        prefix = value.split(" (", 1)[0].strip().rstrip(";,")
        shortened.append(prefix if len(prefix) >= 2 else value)
    values = shortened
    # Prefer short, non-technical, learner-readable source wording. This is a
    # selection rule over real records, not a generated translation.
    def score(v: str):
        return (
            1 if TECHNICAL.search(v) else 0,
            len(v) > 160,
            len(v),
        )
    return sorted(values, key=score)[0][:240]


def meaning_id(*parts: str) -> str:
    return hashlib.sha256("|".join(parts).encode("utf-8")).hexdigest()[:32]


def read_targets(paths: list[Path]) -> tuple[set[str], set[str]]:
    all_targets: set[str] = set()
    content_targets: set[str] = set()
    for path in paths:
        for row in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t"):
            target = norm(row["target"])
            all_targets.add(target)
            if family(row.get("expected_pos", "")) not in FUNCTION_POS:
                content_targets.add(target)
    all_targets.discard("")
    content_targets.discard("")
    return all_targets, content_targets


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", type=Path, action="append", default=[])
    parser.add_argument("--poc02-db", type=Path, required=True)
    parser.add_argument("--top-forms", type=int, default=20000)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--expressions-out", type=Path)
    parser.add_argument("--forms-out", type=Path)
    parser.add_argument("--form-small-lexeme", type=int, default=20)
    args = parser.parse_args()

    conn = sqlite3.connect(f"file:{args.poc02_db}?mode=ro", uri=True)
    conn.row_factory = sqlite3.Row

    corpus_targets, content_targets = read_targets(args.corpus)
    selected = set(corpus_targets)
    for row in conn.execute(
        "SELECT normalized_form FROM frequency ORDER BY count DESC LIMIT ?",
        (args.top_forms,),
    ):
        selected.add(norm(row["normalized_form"]))
    selected.discard("")

    # One source-backed dominant analysis per surface form. The ranker uses it
    # only as a prior; context rules and the source sense order still decide.
    frequency: dict[str, tuple[str, str]] = {}
    for row in conn.execute(
        "SELECT normalized_form, lemma, pos, count FROM frequency ORDER BY count DESC"
    ):
        key = norm(row["normalized_form"])
        if key and key not in frequency:
            frequency[key] = (row["lemma"] or "", row["pos"] or "")

    conn.execute("CREATE TEMP TABLE selected_forms(normalized_form TEXT PRIMARY KEY)")
    conn.executemany(
        "INSERT OR IGNORE INTO selected_forms(normalized_form) VALUES (?)",
        [(x,) for x in sorted(selected)],
    )
    rows = conn.execute(
        """
        SELECT f.normalized_form AS form, f.lemma AS form_lemma,
               f.upos AS form_upos, f.pos AS form_pos,
               l.uid AS lexeme_uid, l.lemma AS lemma, l.upos AS upos, l.pos AS pos,
               s.uid AS sense_uid, s.sense_index AS sense_index,
               s.gloss AS gloss, s.glosses_json AS glosses_json,
               s.tags_json AS tags_json, s.regional_tags_json AS regional_tags_json
        FROM forms f
        JOIN form_lexemes fl ON fl.form_id = f.id
        JOIN lexemes l ON l.id = fl.lexeme_id
        JOIN senses s ON s.lexeme_id = l.id
        WHERE f.normalized_form IN (SELECT normalized_form FROM selected_forms)
        ORDER BY f.normalized_form, l.lemma, s.sense_index
        """
    )
    out = []
    seen = set()
    for row in rows:
        form = norm(row["form"])
        lemma = row["lemma"] or row["form_lemma"]
        pos = family(row["upos"] or row["pos"] or row["form_upos"] or row["form_pos"] or "")
        tags = json_list(row["tags_json"])
        regions = json_list(row["regional_tags_json"])
        translation = select_gloss(row["gloss"], row["glosses_json"], tags)
        if translation:
            # Real source gloss keywords make sense-level ranking possible
            # without hardcoding individual test sentences.
            tags = tags + [w for w in re.findall(r"[a-zA-Z]{3,}", translation.lower()) if w not in {"the", "and", "for", "with", "that", "this", "from", "into", "something", "someone"}]
        if not form or not lemma or not translation:
            continue
        key = (form, norm(lemma), pos, translation, row["sense_uid"])
        if key in seen:
            continue
        seen.add(key)
        freq_lemma, freq_pos = frequency.get(form, ("", ""))
        out.append({
            "meaning_id": meaning_id("poc02", form, row["lexeme_uid"] or "", row["sense_uid"] or "", translation),
            "form": form,
            "lemma": lemma,
            "pos": pos.lower(),
            "upos": pos,
            "translation": translation,
            "contextual_translation": "",
            "sense_label": "",
            "region": ", ".join(regions),
            "register": "",
            "tags": ",".join(tags + regions),
            "source_id": "poc02",
            "source_version": "poc02-v0",
            "license_id": "unresolved",
            "sense_index": row["sense_index"] if row["sense_index"] is not None else "",
            "lexeme_uid": row["lexeme_uid"] or "",
            "frequency_lemma": freq_lemma,
            "frequency_pos": freq_pos,
        })

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(out[0]), delimiter="\t", lineterminator="\n")
        w.writeheader()
        w.writerows(out)

    expression_rows = []
    form_index_rows = 0
    if args.forms_out:
        form_index_rows = build_form_index(
            conn, out, args.forms_out, args.form_small_lexeme,
        )

    if args.expressions_out:
        expression_rows = build_expressions(conn, content_targets)
        args.expressions_out.parent.mkdir(parents=True, exist_ok=True)
        with args.expressions_out.open("w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(expression_rows[0]), delimiter="\t", lineterminator="\n")
            w.writeheader()
            w.writerows(expression_rows)

    conn.close()
    print(json.dumps({
        "selected_forms": len(selected),
        "meaning_rows": len(out),
        "expression_rows": len(expression_rows),
        "form_index_rows": form_index_rows,
        "content_targets": len(content_targets),
    }, ensure_ascii=False, indent=2))
    return 0


def build_form_index(
    conn: sqlite3.Connection,
    pack_rows: list[dict[str, str]],
    out_path: Path,
    small_lexeme: int,
) -> int:
    """Source-backed forms for lexemes already present in the pack.

    The file contains real form -> lemma/POS links from PoC 02, one plain TSV
    sorted by form. Accent-folded shadow rows are derived only for unambiguous
    keys. No lemmatisation is inferred in the app.
    """
    lexemes = {row["lexeme_uid"] for row in pack_rows if row["lexeme_uid"]}
    conn.execute("CREATE TEMP TABLE selected_lexemes(uid TEXT PRIMARY KEY)")
    conn.executemany(
        "INSERT OR IGNORE INTO selected_lexemes(uid) VALUES (?)",
        [(x,) for x in sorted(lexemes)],
    )
    conn.execute(
        """
        CREATE TEMP TABLE small_lexemes AS
        SELECT fl.lexeme_id AS lexeme_id, COUNT(DISTINCT f.normalized_form) AS n
        FROM form_lexemes fl
        JOIN forms f ON f.id = fl.form_id
        JOIN lexemes l ON l.id = fl.lexeme_id
        WHERE l.uid IN (SELECT uid FROM selected_lexemes)
        GROUP BY fl.lexeme_id
        """
    )
    rows = conn.execute(
        """
        SELECT f.normalized_form AS form, f.uid AS form_uid,
               l.lemma AS lemma, l.upos AS upos, l.pos AS pos, l.uid AS lexeme_uid
        FROM forms f
        JOIN form_lexemes fl ON fl.form_id = f.id
        JOIN lexemes l ON l.id = fl.lexeme_id
        JOIN selected_lexemes sl ON sl.uid = l.uid
        LEFT JOIN small_lexemes small ON small.lexeme_id = l.id
        WHERE EXISTS (
                  SELECT 1 FROM frequency q
                  WHERE q.normalized_form = f.normalized_form
              )
           OR COALESCE(small.n, 0) <= ?
        """,
        (small_lexeme,),
    )
    links: dict[tuple[str, str, str, str], str] = {}
    for row in rows:
        form = row["form"] or ""
        lemma = row["lemma"] or ""
        upos = row["upos"] or ""
        pos = row["pos"] or ""
        if not form or not lemma:
            continue
        key = (form, lemma, upos, pos)
        # Lexeme UID is the stable provenance pointer; the form row can be
        # recovered by (form, lemma, POS) from the read-only source.
        source_key = row["lexeme_uid"] or ""
        if key not in links or source_key < links[key]:
            links[key] = source_key
    folded_groups: dict[str, set[tuple[str, str, str]]] = {}
    for form, lemma, upos, pos in links:
        folded_groups.setdefault(fold_query(form), set()).add((lemma, upos, pos))
    # One form-sorted file covers exact and accentless lookup. A folded shadow
    # row is derived only when the folded key is unambiguous and does not
    # collide with an exact form, so unaccented input cannot pick a homograph.
    exact_forms = {form for form, _, _, _ in links}
    surfaces: dict[tuple[str, str, str, str], tuple[str, str]] = {}
    for (form, lemma, upos, pos), source_key in links.items():
        surfaces[(form, lemma, upos, pos)] = (source_key, "exact")
    for folded_key, meaning_set in folded_groups.items():
        if folded_key in exact_forms or len(meaning_set) != 1:
            continue
        lemma, upos, pos = next(iter(meaning_set))
        source_key = links.get((folded_key, lemma, upos, pos))
        if source_key is None:
            source_key = next(
                key for (form, lemma_, upos_, pos_), key in links.items()
                if (lemma_, upos_, pos_) == (lemma, upos, pos)
                and fold_query(form) == folded_key
            )
        surfaces[(folded_key, lemma, upos, pos)] = (source_key, "folded")
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(["form", "lemma", "upos", "pos", "match", "source_key"])
        for (form, lemma, upos, pos), (source_key, match) in sorted(surfaces.items()):
            w.writerow([form, lemma, upos, pos, match, source_key])
    return len(links)


def build_expressions(conn: sqlite3.Connection, content_targets: set[str]) -> list[dict[str, str]]:
    """Use real multiword forms whose tokens include a corpus content target,
    plus the real expressions table. No synthetic variants are created."""
    multiword = [
        row["normalized_form"]
        for row in conn.execute(
            "SELECT DISTINCT normalized_form FROM forms WHERE instr(normalized_form, ' ') > 0"
        )
    ]
    selected_phrases = {
        value for value in multiword
        if set(TOKEN.findall(norm(value))) & content_targets
    }
    if not selected_phrases:
        return []
    conn.execute("CREATE TEMP TABLE selected_phrases(normalized_form TEXT PRIMARY KEY)")
    conn.executemany(
        "INSERT OR IGNORE INTO selected_phrases(normalized_form) VALUES (?)",
        [(x,) for x in sorted(selected_phrases)],
    )
    rows = conn.execute(
        """
        SELECT f.normalized_form AS normalized_form, f.form AS expression,
               f.uid AS form_uid, l.lemma AS lemma, l.upos AS upos,
               s.uid AS sense_uid, s.sense_index AS sense_index,
               s.gloss AS gloss, s.glosses_json AS glosses_json,
               s.tags_json AS tags_json, s.regional_tags_json AS regional_tags_json
        FROM forms f
        JOIN form_lexemes fl ON fl.form_id = f.id
        JOIN lexemes l ON l.id = fl.lexeme_id
        JOIN senses s ON s.lexeme_id = l.id
        WHERE f.normalized_form IN (SELECT normalized_form FROM selected_phrases)
        ORDER BY f.normalized_form, l.lemma, s.sense_index
        """
    )
    out: list[dict[str, str]] = []
    seen: set[tuple[str, str]] = set()
    for row in rows:
        expression = (row["expression"] or "").strip()
        normalized = norm(row["normalized_form"])
        meaning = select_gloss(row["gloss"], row["glosses_json"], json_list(row["tags_json"]))
        if family(row["upos"]) == "PROPN":
            continue
        if not expression or not normalized or not meaning:
            continue
        key = (normalized, norm(meaning))
        if key in seen:
            continue
        seen.add(key)
        out.append({
            "expression": expression,
            "normalized_expression": normalized,
            "meaning": meaning,
            "pos": family(row["upos"]),
            "lemma": row["lemma"] or normalized,
            "source_id": "poc02",
            "source_version": "poc02-v0",
            "license_id": "unresolved",
            "source_key": meaning_id("poc02-expression", row["form_uid"] or "", row["sense_uid"] or "", meaning),
        })

    # Real expressions table rows add phrases that are absent from the forms
    # subset. Duplicates already covered by a real multiword form are skipped.
    for row in conn.execute(
        "SELECT uid, phrase, normalized_phrase, pos, meaning FROM expressions "
        "WHERE meaning IS NOT NULL AND meaning <> '' ORDER BY length(phrase)"
    ):
        phrase = (row["phrase"] or "").strip()
        normalized = norm(row["normalized_phrase"] or phrase)
        meaning = select_gloss(row["meaning"], None, [])
        pos = family(row["pos"] or "expression")
        if pos == "PROPN":
            continue
        if not phrase or not normalized or not meaning:
            continue
        key = (normalized, norm(meaning))
        if key in seen:
            continue
        seen.add(key)
        out.append({
            "expression": phrase,
            "normalized_expression": normalized,
            "meaning": meaning,
            "pos": pos,
            "lemma": phrase,
            "source_id": "poc02",
            "source_version": "poc02-v0",
            "license_id": "unresolved",
            "source_key": row["uid"] or meaning_id("poc02-expression", phrase, meaning),
        })
    return out


if __name__ == "__main__":
    raise SystemExit(main())
