"""Contract regression checks with controlled invalid mutations."""
from copy import deepcopy
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

from validate import Invalid, material, validate_catalog, validate_submission


class ContractTest(unittest.TestCase):
    def setUp(self):
        self.home=Path(__file__).parent
        self.catalog,self.evidence,self.plan,self.entries,self.cases=material(self.home)
        self.topics,self.maps,self.batches=validate_catalog(self.catalog,self.evidence,self.plan)

    def verify(self):
        validate_submission(self.entries,self.cases,self.topics,self.maps,set(self.maps))

    def test_pilot(self):
        self.verify()
        self.assertEqual(len(self.entries),12)

    def test_real_batch_envelope_from_pilot(self):
        spec=self.batches["B01"]
        topics=set(spec["topics"])
        ids={"C01","C02","C03","C04","C09","C15"}
        data={"version":1,"batch_id":"B01","entries":[e for e in self.entries if e["id"] in topics],
              "cases":[c for c in self.cases if c["id"] in ids]}
        with TemporaryDirectory() as work:
            submission=Path(work)/"submission.json"
            submission.write_text(json.dumps(data),encoding="utf-8")
            cmd=[sys.executable,str(self.home/"validate.py"),"--batch","B01","--submission",str(submission)]
            good=subprocess.run(cmd,capture_output=True,text=True)
            self.assertEqual(good.returncode,0,good.stderr)
            data["entries"].pop()
            submission.write_text(json.dumps(data),encoding="utf-8")
            bad=subprocess.run(cmd,capture_output=True,text=True)
            self.assertNotEqual(bad.returncode,0)
            self.assertIn("missing or extra entries",bad.stderr)

    def test_duplicate_topic(self):
        self.catalog["topics"].append(deepcopy(self.catalog["topics"][0]))
        with self.assertRaisesRegex(Invalid,"duplicate id"):
            validate_catalog(self.catalog,self.evidence,self.plan)

    def test_dangling_relation(self):
        self.catalog["topics"][0]["relations"][0]["target"]="missing.topic"
        with self.assertRaisesRegex(Invalid,"bad relation"):
            validate_catalog(self.catalog,self.evidence,self.plan)

    def test_index_does_not_support_claim(self):
        self.evidence["sources"]["soler"]["access"]="index"
        with self.assertRaisesRegex(Invalid,"directly consulted"):
            validate_catalog(self.catalog,self.evidence,self.plan)

    def test_incomplete_claim_coverage(self):
        self.entries[0]["claim_ids"].pop()
        with self.assertRaisesRegex(Invalid,"claim coverage"):
            self.verify()

    def test_bad_span(self):
        self.cases[0]["links"][0]["end"]+=1
        with self.assertRaisesRegex(Invalid,"invalid occurrence span"):
            self.verify()

    def test_negative_cannot_have_topic(self):
        case=next(c for c in self.cases if c["status"]=="negative")
        case["links"][0].update(topic="aspect.habit",claim_ids=["meaning"])
        with self.assertRaisesRegex(Invalid,"status and links disagree"):
            self.verify()

    def test_ambiguity_requires_alternatives(self):
        case=next(c for c in self.cases if c["status"]=="ambiguous")
        case["readings"].pop()
        with self.assertRaisesRegex(Invalid,"status and links disagree"):
            self.verify()

    def test_unverified_claim_cannot_be_occurrence_evidence(self):
        self.cases[0]["links"][0]["claim_ids"]=["analysis"]
        with self.assertRaisesRegex(Invalid,"occurrence claim support"):
            self.verify()

    def test_duplicate_normalized_spanish_example(self):
        self.entries[1]["example"]["es"]=self.entries[0]["example"]["es"].upper()
        with self.assertRaisesRegex(Invalid,"duplicated example"):
            self.verify()


if __name__=="__main__":
    unittest.main()
