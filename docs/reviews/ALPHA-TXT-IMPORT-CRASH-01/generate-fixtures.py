#!/usr/bin/env python3
"""Generator for the synthetic fixtures used to locate the crash threshold.

    python3 generate-fixtures.py <output-dir>

Deterministic and self-checking: it prints the SHA-256 of every file it writes,
and the hashes match the table in REPORT.md / fixtures.txt. The reproduction of
the crash does NOT depend on these files being byte-identical, but keeping them
reproducible means the threshold evidence can be re-derived without publishing
them.

The generation groups below replay the exact order the files were produced in
during the session. A single `Random(7)` is shared inside a group, so the order
matters; that is why this is not simply "one RNG per file".
"""
import hashlib
import pathlib
import random
import sys

WORDS = "el niño comió una manzana en el mercado la ventana estaba abierta y el café caliente".split()
SEED = 7

# Groups as they were generated. Each tuple is (filename, target characters).
GROUPS = [
    [("mid-150k.txt", 150_000)],
    [("mid-50k.txt", 50_000), ("mid-80k.txt", 80_000), ("mid-100k.txt", 100_000)],
    [("mid-110k.txt", 110_000), ("mid-120k.txt", 120_000), ("mid-130k.txt", 130_000)],
    [("mid-70k.txt", 70_000), ("mid-75k.txt", 75_000)],
]

# One paragraph, no line breaks: proves the crash is rendered height, not the
# number of paragraphs. Produced right after the 70k/75k group, same RNG.
ONE_PARAGRAPH = ("one-paragraph-700k.txt", 120_000)


def paragraphs(rng: random.Random, target: int) -> str:
    """Short sentences, a blank line every 12, until roughly `target` characters."""
    out: list[str] = []
    total = 0
    i = 0
    while total < target:
        line = " ".join(rng.choice(WORDS) for _ in range(9)).capitalize() + "."
        out.append(line)
        total += len(line) + 1
        i += 1
        if i % 12 == 0:
            out.append("")
            total += 1
    return "\n".join(out)


def main() -> int:
    dest = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    dest.mkdir(parents=True, exist_ok=True)

    written = []
    for group in GROUPS:
        rng = random.Random(SEED)
        for name, target in group:
            text = paragraphs(rng, target)
            path = dest / name
            path.write_text(text, encoding="utf-8")
            written.append(path)

    # Continue the last group's RNG so the bytes match the original run.
    name, words = ONE_PARAGRAPH
    text = " ".join(rng.choice(WORDS) for _ in range(words))
    path = dest / name
    path.write_text(text, encoding="utf-8")
    written.append(path)

    for path in written:
        data = path.read_bytes()
        text = data.decode("utf-8")
        print(
            f"{path.name}: {len(text)} chars, {len(text.encode('utf-16-le')) // 2} UTF-16 units, "
            f"{text.count(chr(10)) + 1} lines, sha256 {hashlib.sha256(data).hexdigest()}"
        )
    return 0


if __name__ == "__main__":
    sys.exit(main())
