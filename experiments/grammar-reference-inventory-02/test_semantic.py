import copy
import unittest

from semantic import grouped_reviews, review, revise


class SemanticValidationTest(unittest.TestCase):
    def setUp(self):
        self.row = dict(id="fixture", page="a1-a2", table="p1t", role="body", level="A1",
                        line=12, column=3, disposition="held")
        self.decision = dict(locator="fixture", disposition="mapped", variants="t.variant", reason="contrast")
        self.variants = {"t.variant": ("t", "variant")}

    def test_decision_is_locatable(self):
        _, evidence, _ = review([self.row], [self.decision], self.variants)
        self.assertEqual(evidence[0]["prior_disposition"], "held")
        self.assertEqual(evidence[0]["line"], 12)

    def test_duplicate_semantic_decision_rejected(self):
        with self.assertRaisesRegex(ValueError, "duplicate"):
            review([self.row], [self.decision, self.decision], self.variants)

    def test_unrecognized_variant_rejected(self):
        bad = dict(self.decision, variants="t.missing")
        with self.assertRaisesRegex(ValueError, "bad review decision"):
            review([self.row], [bad], self.variants)

    def test_exclusion_cannot_claim_variant(self):
        bad = dict(self.decision, disposition="excluded")
        with self.assertRaisesRegex(ValueError, "bad review decision"):
            review([self.row], [bad], self.variants)

    def test_frozen_legacy_set_uses_ids_not_only_length(self):
        with self.assertRaisesRegex(ValueError, "frozen legacy ID mismatch"):
            revise([], [{"prior_id":"b"}], {"a":{}}, [], [], [])

    def test_preserve_existing_scope(self):
        topic = {"id":"a", "scope":"old"}
        amended = copy.deepcopy(topic)
        amended["scope"] = "new"
        with self.assertRaisesRegex(ValueError, "frozen legacy scope mismatch"):
            revise([amended], [{"prior_id":"a"}], {"a":topic}, [], [], [])

    def test_only_complete_reference_and_label_are_excluded(self):
        src = [dict(self.row, id="a", text="[v. gramática 2.]"),
               dict(self.row, id="b", text="[v. gramática 2.] additional assertion"),
               dict(self.row, id="c", text="forma"),
               dict(self.row, id="d", text="forma", parent="a")]
        results, evidence = grouped_reviews(src, {"d": {}})
        self.assertEqual(set(results), {"a", "c"})
        self.assertEqual(sum(r["count"] for r in evidence), 2)
