import copy
from pathlib import Path
import unittest

from inventory import classify, counts, read, validate, audit_tree


class InventoryTest(unittest.TestCase):
    def setUp(self):
        self.catalog={f"test.{x}": {
            "id":f"test.{x}","state":"new","stage":"core","variants":["meaning"],
            "relations":[{"type":"related","target":f"test.{(x+1)%50}"}],
        } for x in range(50)}
        # The real global equivalence is validated by the full-snapshot run.
        for id,variant in [("tense.future-time","future-perfect-time"),("tense.anterior","future-anterior")]:
            self.catalog[id]={"id":id,"state":"new","stage":"core","variants":[variant],
                              "relations":[{"type":"related","target":"test.0"}]}
        self.crosswalk=[{"prior_id":f"test.{x}","target":f"test.{x}"} for x in range(50)]
        self.source={
            "page":"a1-a2","tables":[{"id":"p11t","category":"p1","cells":[
            {"headers":"p11a1","level":"A1","records":[
                {"id":"source-1","tag":"li","text":"Una categoría inventada","cell":0,"line":4,"column":3,"parent":None},
                {"id":"source-2","tag":"li","text":"Otra categoría inventada","cell":0,"line":5,"column":3,"parent":None},
            ]}]}],
            "regions":[{"tag":"table","children":[{"tag":"td","children":[
                {"tag":"li","pos":[4,3],"children":["Una categoría inventada"]},
                {"tag":"li","pos":[5,3],"children":["Otra categoría inventada"]},
            ]}]}],
        }
        self.rows=[
            {"id":"source-1","topics":["test.0"],"disposition":"mapped","section":"p1","level":"A1",
             "reason":"fixture","role":"body"},
            {"id":"source-2","topics":["test.0"],"disposition":"mapped","section":"p1","level":"A2",
             "reason":"fixture","role":"body"},
        ]

    def check(self,rows=None,catalog=None,report=None):
        rows=self.rows if rows is None else rows
        catalog=self.catalog if catalog is None else catalog
        report=counts(rows,catalog) if report is None else report
        validate([self.source],rows,catalog,self.crosswalk,report)

    def test_variant_and_levels_not_double_counted(self):
        self.check()
        report=counts(self.rows,self.catalog)
        self.assertEqual(report["levels"]["A2"]["cumulative_articles"],1)
        self.assertEqual(report["article_variant_slots"]-report["variants"],1)

    def test_absent_disposition(self):
        with self.assertRaisesRegex(ValueError,"unmapped"):
            self.check(self.rows[:1])

    def test_duplicate_disposition(self):
        with self.assertRaisesRegex(ValueError,"duplicate disposition"):
            self.check(self.rows+[self.rows[0]])

    def test_dangling_topic(self):
        rows=copy.deepcopy(self.rows)
        rows[0]["topics"]=["missing.topic"]
        with self.assertRaisesRegex(ValueError,"dangling disposition"):
            self.check(rows,report=counts(self.rows,self.catalog))

    def test_dangling_relation(self):
        self.catalog["test.0"]["relations"][0]["target"]="missing.topic"
        with self.assertRaisesRegex(ValueError,"dangling relation"):
            self.check()

    def test_corrupt_aggregation(self):
        report=counts(self.rows,self.catalog)
        report["levels"]["A2"]["cumulative_articles"]+=1
        with self.assertRaisesRegex(ValueError,"aggregation mismatch"):
            self.check(report=report)

    def test_raw_tree_reconciliation_detects_unowned_content(self):
        self.assertEqual(audit_tree(self.source)["independent_tree_records"],2)
        self.source["regions"][0]["children"][0]["children"].append("Texto fuera de un bloque")
        with self.assertRaisesRegex(ValueError,"tree mismatch"):
            audit_tree(self.source)

    def test_orphaned_legacy_id(self):
        self.crosswalk[0]["target"]="test.1"
        with self.assertRaisesRegex(ValueError,"legacy id change"):
            self.check()

    def test_classification_crossref_and_content_conflict(self):
        route={"topics":"test.0","mode":"map"}
        u={"text":"[v. ficha sintética]", "role":"body","level_conflict":False}
        self.assertEqual(classify(u,route,None,[],None)[1],"cross-reference-only")
        u.update(text="Construcción de ejemplo",level_conflict=True)
        self.assertEqual(classify(u,route,None,[],None)[:2],("held","source-level-conflict"))

    def test_difficult_decisions_are_linkable(self):
        examples=read(Path(__file__).with_name("cases.json"))
        self.assertGreaterEqual(len(examples),10)
        self.assertIn("split",{r["path"] for r in examples})
        self.assertIn("merge",{r["path"] for r in examples})
        self.assertIn("hold",{r["path"] for r in examples})


if __name__=="__main__":
    unittest.main()
