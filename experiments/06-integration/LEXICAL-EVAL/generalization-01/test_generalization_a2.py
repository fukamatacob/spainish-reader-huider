#!/usr/bin/env python3
"""A2-specific tests: pronoun surface cap, foreign/fixed filters, materialization."""

from __future__ import annotations

import collections
import tempfile
import unittest
from pathlib import Path

from build_generalization import (
    QUOTAS,
    build,
    select_pronoun_stratum,
    select_stratum,
)
from generalization_core import (
    PRONOUN_INVENTORY,
    Token,
    all_fixed_token_ids,
    fixed_expressions,
    parse_conllu,
    pronoun_surface_key,
    standalone_clitic_inventory,
    surface_has_foreign,
    tokens_have_foreign,
)

BASE_DIR = Path(__file__).resolve().parent


def token(form: str, feats: dict[str, str] | None = None) -> Token:
    return Token(
        id="1",
        form=form,
        lemma=form,
        upos="PRON",
        xpos="_",
        feats=feats or {},
        head="0",
        deprel="root",
        deps="_",
        misc={},
        line_no=1,
        int_id=1,
        mwt_id=None,
    )


def single_candidate(surface: str, lemma: str, sentence: str, index: int) -> dict:
    return {
        "split": "train",
        "sent_id": f"sent-{sentence}",
        "token_id": str(index + 1),
        "source_text": sentence,
        "pronoun_surface": pronoun_surface_key(surface),
        "surface": surface,
        "lemma": lemma,
        "upos": "PRON",
        "feats": {"Case": "Acc", "Person": "3"},
        "deprel": "obj",
        "hash": f"{index:064x}",
    }


def write_conllu(text: str) -> Path:
    handle = tempfile.NamedTemporaryFile("w", suffix=".conllu", delete=False, encoding="utf-8")
    handle.write(text)
    handle.close()
    return Path(handle.name)


class PronounSurfaceTests(unittest.TestCase):
    def test_same_lemma_different_surfaces_allowed(self) -> None:
        candidates = [
            single_candidate(surface, "él", f"sentence-{index}", index)
            for index, surface in enumerate(
                ["lo", "la", "los", "las", "le", "les", "se", "lo", "la", "los"]
            )
        ]
        selected, audit = select_pronoun_stratum(
            candidates,
            10,
            set(),
            {"lo": 2, "la": 2, "los": 2, "las": 1, "le": 1, "les": 1, "se": 1},
            {"él": 10},
        )
        self.assertEqual(len(selected), 10)
        self.assertEqual(audit["selected_lemma_distribution"], {"él": 10})
        self.assertNotIn("lemma_cap", audit["rejected_during_selection"])

    def test_third_same_surface_rejected(self) -> None:
        candidates = [
            single_candidate("me", "yo", f"sentence-{index}", index)
            for index in range(3)
        ]
        selected, audit = select_pronoun_stratum(
            candidates, 10, set(), {"me": 3}, {"yo": 3}
        )
        self.assertEqual(len(selected), 2)
        self.assertEqual(audit["rejected_during_selection"]["pronoun_surface_cap"], 1)

    def test_surface_cap_is_case_insensitive(self) -> None:
        candidates = [
            single_candidate("Se", "él", "s1", 1),
            single_candidate("se", "él", "s2", 2),
            single_candidate("SE", "él", "s3", 3),
        ]
        selected, audit = select_pronoun_stratum(
            candidates, 10, set(), {"se": 3}, {"él": 3}
        )
        self.assertEqual(len(selected), 2)
        self.assertEqual(audit["selected_surface_distribution"], {"se": 2})
        self.assertEqual(audit["rejected_during_selection"]["pronoun_surface_cap"], 1)

    def test_non_pronoun_lemma_cap_unchanged(self) -> None:
        candidates = [
            {
                "split": "train",
                "sent_id": f"sentence-{index}",
                "token_id": str(index + 1),
                "source_text": f"sentence-{index}",
                "lemma": "casa",
                "surface": "casa",
                "upos": "NOUN",
                "feats": {},
                "deprel": "root",
                "hash": f"{index:064x}",
            }
            for index in range(3)
        ]
        selected, audit = select_stratum(candidates, 10, set(), collections.Counter(), "NOUN")
        self.assertEqual(len(selected), 2)
        self.assertEqual(audit["rejected_during_selection"]["lemma_cap"], 1)

    def test_stressed_pronouns_are_not_in_inventory(self) -> None:
        self.assertIn("me", PRONOUN_INVENTORY)
        self.assertNotIn("mí", PRONOUN_INVENTORY)
        self.assertTrue(standalone_clitic_inventory(token("me")))
        self.assertFalse(standalone_clitic_inventory(token("mí")))


class ForeignAndFixedTests(unittest.TestCase):
    def test_foreign_constituent_of_mwt(self) -> None:
        text = """# sent_id = foreign-mwt
# text = Dámelo.
1-2\tDámelo\t_\t_\t_\t_\t_\t_\t_\tSpaceAfter=No
1\tda\tdar\tVERB\t_\tVerbForm=Fin\t0\troot\t_\t_
2\tme\tél\tPRON\t_\tCase=Acc|Foreign=Yes\t1\tobj\t_\t_
3\t.\t.\tPUNCT\t_\t_\t1\tpunct\t_\t_
"""
        path = write_conllu(text)
        try:
            sentence = parse_conllu(path, "train")[0]
        finally:
            path.unlink()
        self.assertTrue(surface_has_foreign(sentence, sentence.surface_tokens[0]))
        self.assertTrue(tokens_have_foreign(sentence.tokens))

    def test_foreign_member_of_mwe(self) -> None:
        text = """# sent_id = foreign-mwe
# text = sin embargo fin
1\tsin\tsin\tADP\t_\t_\t0\troot\t_\t_
2\tembargo\tembargo\tNOUN\t_\tForeign=Yes\t1\tfixed\t_\t_
3\tfin\tfin\tNOUN\t_\t_\t1\tconj\t_\t_
"""
        path = write_conllu(text)
        try:
            sentence = parse_conllu(path, "train")[0]
        finally:
            path.unlink()
        expressions = fixed_expressions(sentence)
        self.assertEqual(len(expressions), 1)
        members = [sentence.token_by_id[str(token_id)] for token_id in expressions[0].token_ids]
        self.assertTrue(tokens_have_foreign(members))

    def test_fixed_endpoints_outside_eligible_mwe_group(self) -> None:
        text = """# sent_id = fixed-noncontig
# text = a x b
1\ta\ta\tADP\t_\t_\t0\troot\t_\t_
2\tx\tx\tNOUN\t_\t_\t1\tconj\t_\t_
3\tb\tb\tNOUN\t_\t_\t1\tfixed\t_\t_
"""
        path = write_conllu(text)
        try:
            sentence = parse_conllu(path, "train")[0]
        finally:
            path.unlink()
        self.assertEqual(fixed_expressions(sentence), [])
        self.assertEqual(all_fixed_token_ids(sentence), {1, 3})


@unittest.skipUnless((BASE_DIR / ".ud-source").exists(), "pinned UD source not present")
class MaterializationTests(unittest.TestCase):
    def test_successful_complete_dataset(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            code = build(out)
            self.assertEqual(code, 0)
            input_path = out / "generalization-input.jsonl"
            metadata_path = out / "reviewer-metadata.jsonl"
            self.assertTrue(input_path.exists())
            self.assertTrue(metadata_path.exists())
            self.assertFalse((out / "generalization-input.manifest.json").exists())
            self.assertEqual(len(input_path.read_text(encoding="utf-8").splitlines()), 120)
            self.assertEqual(len(metadata_path.read_text(encoding="utf-8").splitlines()), 120)

    def test_incomplete_quota_does_not_emit_success(self) -> None:
        original = QUOTAS["PRON_OBJECT_REFLEXIVE"]
        QUOTAS["PRON_OBJECT_REFLEXIVE"] = 100
        try:
            with tempfile.TemporaryDirectory() as tmp:
                out = Path(tmp)
                code = build(out)
                self.assertEqual(code, 3)
                self.assertFalse((out / "generalization-input.jsonl").exists())
                self.assertFalse((out / "reviewer-metadata.jsonl").exists())
                self.assertFalse((out / "generalization-input.manifest.json").exists())
        finally:
            QUOTAS["PRON_OBJECT_REFLEXIVE"] = original


if __name__ == "__main__":
    unittest.main(verbosity=2)
