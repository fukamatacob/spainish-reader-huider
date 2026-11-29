#!/usr/bin/env python3
"""Measure ordinary-text form coverage of the internal INT1 English pack.

This is a research measurement, not an acceptance test. It does not tune the
pack. Supply text that is not the INT1 tuning corpus.
"""

from __future__ import annotations

import argparse
import csv
import re
import unicodedata
from collections import Counter
from pathlib import Path

TOKEN = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)?", re.UNICODE)


def fold(value: str) -> str:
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


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--pack", type=Path, required=True)
    parser.add_argument("--text", type=Path, required=True)
    parser.add_argument("--expressions", type=Path)
    parser.add_argument("--top-missing", type=int, default=40)
    args = parser.parse_args()

    forms: set[str] = set()
    with args.pack.open(encoding="utf-8") as source:
        for row in csv.DictReader(source, delimiter="\t"):
            forms.add(row["form"])
    folded_forms = {fold(form) for form in forms}

    expressions: set[str] = set()
    if args.expressions and args.expressions.is_file():
        with args.expressions.open(encoding="utf-8") as source:
            for row in csv.DictReader(source, delimiter="\t"):
                expression = (row.get("expression") or "").strip()
                if expression:
                    expressions.add(fold(expression))

    text = args.text.read_text(encoding="utf-8")
    tokens = [fold(token) for token in TOKEN.findall(text)]
    counts = Counter(tokens)
    covered = {token for token in counts if token in forms or token in folded_forms}

    # A token covered only by a real multiword expression is reported
    # separately; it is not a standalone dictionary meaning.
    expression_tokens: set[str] = set()
    for expression in expressions:
        if expression and re.search(
            r"(?<![\wáéíóúüñ])" + re.escape(expression) + r"(?![\wáéíóúüñ])",
            fold(text),
        ):
            expression_tokens.update(TOKEN.findall(expression))

    total = len(tokens)
    unique = len(counts)
    word_covered = sum(count for token, count in counts.items() if token in covered)
    expression_only = {
        token for token in counts
        if token not in covered and token in expression_tokens
    }
    expression_covered = sum(counts[token] for token in expression_only)
    missing = [(token, count) for token, count in counts.most_common() if token not in covered]

    print(f"text={args.text}")
    print(f"tokens={total} unique={unique}")
    print(
        f"word_covered={word_covered} ({word_covered / total:.1%}) "
        f"expression_only={expression_covered} ({expression_covered / total:.1%}) "
        f"missing={total - word_covered - expression_covered} "
        f"({(total - word_covered - expression_covered) / total:.1%})",
    )
    print(f"missing_types={len(missing)}")
    for token, count in missing[: args.top_missing]:
        print(f"  {token}\t{count}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
