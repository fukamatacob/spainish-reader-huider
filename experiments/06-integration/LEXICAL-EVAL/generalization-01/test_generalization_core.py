#!/usr/bin/env python3
"""Unit tests for CoNLL-U parsing, offsets, MWT and fixed groups."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from generalization_core import (
    InputError,
    candidate_hash,
    fixed_expressions,
    fixed_token_ids_for_sentence,
    max_under_cap,
    mwt_has_verb_and_clitic,
    normalize_lemma,
    normalize_surface,
    parse_conllu,
    target_lemma,
    utf16_slice,
)


def write_conllu(text: str) -> Path:
    handle = tempfile.NamedTemporaryFile(
        "w", suffix=".conllu", delete=False, encoding="utf-8"
    )
    handle.write(text)
    handle.close()
    return Path(handle.name)


MWT_SENTENCE = """# sent_id = test-1
# text = Dámelo, por favor.
1-2\tDámelo\t_\t_\t_\t_\t_\t_\t_\tSpaceAfter=No
1\tda\tdar\tVERB\t_\tMood=Imp|VerbForm=Fin\t0\troot\t_\t_
2\tme\tél\tPRON\t_\tCase=Acc,Dat|Reflex=Yes\t1\tobj\t_\t_
3\t,\t,\tPUNCT\t_\t_\t1\tpunct\t_\t_
4\tpor\tpor\tADP\t_\t_\t5\tcase\t_\t_
5\tfavor\tfavor\tNOUN\t_\t_\t1\tobl\t_\tSpaceAfter=No
6\t.\t.\tPUNCT\t_\t_\t1\tpunct\t_\t_
"""


COMBINING_SENTENCE = """# sent_id = test-2
# text = cafe\u0301 😀 fin
1\tcafe\u0301\tcafé\tNOUN\t_\t_\t0\troot\t_\t_
2\t😀\temoji\tSYM\t_\t_\t1\tpunct\t_\t_
3\tfin\tfin\tNOUN\t_\t_\t1\tconj\t_\t_
"""


FIXED_SENTENCE = """# sent_id = test-3
# text = sin embargo fin
1\tsin\tsin\tADP\t_\t_\t0\troot\t_\t_
2\tembargo\tembargo\tNOUN\t_\t_\t1\tfixed\t_\t_
3\tfin\tfin\tNOUN\t_\t_\t1\tconj\t_\t_
"""


class ParsingTests(unittest.TestCase):
    def test_mwt_space_after_and_utf16(self) -> None:
        path = write_conllu(MWT_SENTENCE)
        try:
            sentence = parse_conllu(path, "train")[0]
        finally:
            path.unlink()
        self.assertEqual(len(sentence.surface_tokens), 5)
        self.assertEqual(sentence.surface_tokens[0].form, "Dámelo")
        self.assertTrue(sentence.surface_tokens[0].is_mwt)
        self.assertFalse(sentence.surface_tokens[0].space_after)
        self.assertEqual(sentence.token_by_id["2"].mwt_id, "1-2")
        self.assertTrue(mwt_has_verb_and_clitic(sentence, sentence.surface_tokens[0]))
        self.assertEqual(target_lemma(sentence, sentence.surface_tokens[0]), "dar")
        for surface in sentence.surface_tokens:
            self.assertEqual(
                utf16_slice(sentence.text, surface.start_utf16, surface.end_utf16),
                surface.form,
            )

    def test_combining_marks_and_supplementary_code_point(self) -> None:
        path = write_conllu(COMBINING_SENTENCE)
        try:
            sentence = parse_conllu(path, "train")[0]
        finally:
            path.unlink()
        self.assertEqual(sentence.surface_tokens[0].form, "cafe\u0301")
        self.assertEqual(sentence.surface_tokens[1].form, "😀")
        self.assertEqual(sentence.surface_tokens[1].start_utf16, 6)
        self.assertEqual(sentence.surface_tokens[1].end_utf16, 8)
        self.assertEqual(utf16_slice(sentence.text, 6, 8), "😀")

    def test_token_starting_with_combining_mark_is_rejected(self) -> None:
        text = COMBINING_SENTENCE.replace("cafe\u0301", "\u0301cafe")
        text = text.replace("# text = cafe\u0301", "# text = \u0301cafe")
        path = write_conllu(text)
        try:
            with self.assertRaises(InputError):
                parse_conllu(path, "train")
        finally:
            path.unlink()

    def test_split_surrogate_pair_is_rejected(self) -> None:
        with self.assertRaises(InputError):
            utf16_slice("😀", 1, 2)

    def test_space_after_no_is_enforced(self) -> None:
        text = MWT_SENTENCE.replace("SpaceAfter=No\n1\tda", "\n1\tda", 1)
        # Remove the MWT's SpaceAfter=No while the text still has no space
        # before the comma.
        text = text.replace("1-2\tDámelo\t_\t_\t_\t_\t_\t_\t_\t\n", "1-2\tDámelo\t_\t_\t_\t_\t_\t_\t_\t_\n")
        path = write_conllu(text)
        try:
            with self.assertRaises(InputError):
                parse_conllu(path, "train")
        finally:
            path.unlink()

    def test_fixed_expression(self) -> None:
        path = write_conllu(FIXED_SENTENCE)
        try:
            sentence = parse_conllu(path, "train")[0]
        finally:
            path.unlink()
        expressions = fixed_expressions(sentence)
        self.assertEqual(len(expressions), 1)
        expression = expressions[0]
        self.assertEqual(expression.surface, "sin embargo")
        self.assertEqual(expression.head_token_id, 1)
        self.assertEqual(fixed_token_ids_for_sentence(sentence), {1, 2})


class HashingTests(unittest.TestCase):
    def test_candidate_hash_is_stable_and_rankable(self) -> None:
        first = candidate_hash("train", "es-train-001-s1", "5")
        self.assertEqual(first, candidate_hash("train", "es-train-001-s1", "5"))
        self.assertNotEqual(first, candidate_hash("train", "es-train-001-s1", "6"))
        self.assertRegex(first, r"^[0-9a-f]{64}$")

    def test_normalization(self) -> None:
        self.assertEqual(normalize_lemma("  Café "), "café")
        self.assertEqual(normalize_surface("  Sin   EMBARGO "), "sin embargo")

    def test_lemma_cap_math(self) -> None:
        self.assertEqual(max_under_cap({"él": 3776, "yo": 364, "tú": 113}, 2), 6)
        self.assertEqual(max_under_cap({"a": 0, "b": 1, "c": 3}, 2), 3)


if __name__ == "__main__":
    unittest.main(verbosity=2)
