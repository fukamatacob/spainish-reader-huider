"""Generate the partial semantic revision from the frozen structural experiment."""
import argparse
from collections import Counter
import csv
import hashlib
import json
import re
from pathlib import Path
import subprocess
import sys
import tempfile

import inventory as base

HERE = Path(__file__).parent
EXTRACTOR = "34b15c9024dba8a40d6143fcfdfb9ca4a1df0dda26a616d934905f6c8bb0eaad"
B08_SHA = "af9bef818f32afa0c130159db8f394b9f1f58282"
B08_FILES = {
    "batch.json": "5f59366bd33c52f258a6b7d8532a1d2a31cae6b45075655d9dd2cc2b94ea114c",
    "source-map.json": "97b152f8196e4eeb8f439cd679bfee6e248ff45572b146a290272e08c3773331",
}
B08_ROOT = "experiments/grammar-reference-authoring-b08"
B08_REVIEW = "https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7682916206"
VARIANT_ALIAS = {
    "tense.future-time.future-perfect-time": "tense.anterior.future-anterior",
    "tense.future-time.planned-prospective": "aspect.prospective.prospective",
    "clause.impersonal.subjectless-obligation": "modal.hay-que.impersonal-obligation",
    "tense.present-frames.scheduled": "tense.future-time.futurate-present",
}
ACCEPTED_READINGS = {
    "adverb.endpoint": {"continue", "change-realized", "change-pending", "cessation"},
    "tense.perfect-current": {"current-interval", "regional-continuative", "regional-closed-period"},
}


def read_table(name):
    with (HERE / f"{name}.tsv").open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream, delimiter="\t"))


def reextract(prior, target):
    executable = HERE / "prior-extractor.py"
    base.need(hashlib.sha256(executable.read_bytes()).hexdigest() == EXTRACTOR,
              "prior extractor hash differs")
    output = target / "reextracted"
    subprocess.run([sys.executable, str(executable), str(prior / ".local"), str(output)], check=True)
    pages = []
    for page in base.PAGES:
        file = page + ".json"
        fresh = base.read(output / file)
        base.need(fresh == base.read(prior / ".local/extracted" / file),
                  f"fresh raw index differs for {page}")
        pages.append(fresh)
    return pages


def revise(catalog, crosswalk, frozen, boundaries, edits, priorities):
    by_id = {row["id"]: row for row in catalog}
    base.need(len(by_id) == len(catalog), "duplicate catalog ID")
    legacy = {row["prior_id"]: row for row in crosswalk}
    base.need(len(legacy) == len(crosswalk) and legacy.keys() == frozen.keys(), "frozen legacy ID mismatch")
    for topic, row in by_id.items():
        row["entry_kind"] = "article"
        if topic in frozen:
            base.need(row["scope"] == frozen[topic]["scope"], "frozen legacy scope mismatch")
    for boundary in boundaries:
        topic = boundary["id"]
        row = by_id[topic]
        targets = boundary["targets"].split()
        action = boundary["action"]
        base.need(action in {"index", "redirect", "share", "keep", "extend"}
                  and targets and set(targets) <= by_id.keys(), f"bad boundary {topic}")
        row["semantic_boundary"] = boundary
        if action in {"index", "redirect"}:
            row["entry_kind"] = action
            row["navigation_targets"] = targets
            row["former_variants"] = row["variants"]
            row["variants"] = []
        if topic in legacy:
            legacy[topic].update(decision={"index":"comparison-index", "redirect":"merge"}.get(action, action),
                                 resolved_targets=targets, reason=boundary["rationale"])
    for edit in edits:
        row = by_id[edit["id"]]
        remove = set(edit["remove"].split())
        add = edit["add"].split()
        base.need(remove <= set(row["variants"]) and not set(add) & set(row["variants"]),
                  f"bad variant edit {edit['id']}")
        row["variants"] = [v for v in row["variants"] if v not in remove] + add
        row["article_note"] = edit["article_note"]
    for row in priorities:
        base.need(row["stage"] in {"launch", "core", "extension"} and row["reason"], "bad priority")
        by_id[row["id"]].update(stage=row["stage"], reading_priority=row["reason"])
    active = {f"{t['id']}.{v}": (t["id"], v) for t in catalog for v in t["variants"]}
    base.need(set(VARIANT_ALIAS) | set(VARIANT_ALIAS.values()) <= active.keys()
              and not set(VARIANT_ALIAS) & set(VARIANT_ALIAS.values()), "invalid equivalence configuration")
    for topic in catalog:
        if topic["entry_kind"] in {"index", "redirect"}:
            base.need(all(by_id[t]["entry_kind"] == "article" for t in topic["navigation_targets"]),
                      "navigation target is not an article")
    for topic, variants in ACCEPTED_READINGS.items():
        base.need(variants <= set(by_id[topic]["variants"]) and by_id[topic]["state"]=="accepted-research",
                  "accepted variant evidence without accepted article")
    return by_id, active


def review(rows, decisions, variants):
    by_id = {u["id"]: u for u in rows}
    updates = {}
    evidence = []
    summary = Counter()
    for d in decisions:
        loc = d["locator"]
        v = d["variants"].split()
        state = d["disposition"]
        base.need(loc not in updates and loc in by_id and by_id[loc]["role"] == "body",
                  f"duplicate or unknown review locator {loc}")
        base.need(len(v) == len(set(v)) and set(v) <= variants.keys() and d["reason"]
                  and state in base.DISPOSITIONS and (bool(v) == (state in {"mapped", "held"})),
                  f"bad review decision {loc}")
        old = by_id[loc]
        role = ("illustrative-phase-mention" if "phase items are attestations" in d["reason"]
                else d.get("evidence_role") or "passage-judgment")
        base.need(role in {"illustrative-phase-mention", "source-list-mention", "passage-judgment"},
                  f"bad evidence role {loc}")
        updates[loc] = d
        summary[old["disposition"]] += 1
        evidence.append({**d, "variants":v, "pcic":base.PCIC+old["page"]+".htm#"+old["table"],
                         "line":old["line"], "column":old["column"], "level":old["level"], "section":old["section"],
                         "prior_disposition":old["disposition"],
                         "review_status":"adjudicated-hold" if state=="held" else "adjudicated",
                         "evidence_role":role})
    return updates, evidence, summary


def grouped_reviews(source, reviewed):
    """Recognize two closed content classes; never inherit a decision to children."""
    groups = {}
    for u in source:
        if u["role"] != "body" or u["id"] in reviewed:
            continue
        if u["text"] in base.SCAFFOLD:
            rule = "exact-organizational-label"
            reason = "The complete direct text is a scope label; descendants keep their own judgments."
        elif re.fullmatch(r"\[v\. [^\[\]]+\]\.?", u["text"]):
            rule = "whole-block-cross-reference"
            reason = "The entire block points elsewhere and contains no example or additional assertion."
        else:
            continue
        bucket = groups.setdefault((u["page"], u["table"], rule), {"ids": [], "reason": reason})
        bucket["ids"].append(u["id"])
    by_id, evidence = {}, []
    for (page, table, rule), group in sorted(groups.items()):
        locators = sorted(group["ids"])
        for locator in locators:
            by_id[locator] = {"disposition":"excluded", "variants":"", "reason":group["reason"], "group":rule}
        evidence.append({"rule":rule, "decision":"excluded", "review_status":"adjudicated-group",
                         "reason":group["reason"], "count":len(locators),
                         "source":base.PCIC+page+".htm#"+table,
                         "first_locator":locators[0], "last_locator":locators[-1],
                         "locator_sha256":hashlib.sha256("\n".join(locators).encode()).hexdigest()})
    return by_id, evidence


def additions(catalog, decisions):
    by_id = {row["id"]: row for row in catalog}
    for row in decisions:
        topic = row["id"]
        targets = row["relations"].split()
        base.need(topic not in by_id and targets and set(targets) <= by_id.keys() and row["why"], "bad new scope")
        entry = {
            "id":topic, "entry_kind":"article", "label":row["label"], "family":row["family"],
            "stage":row["stage"], "state":"new", "scope":row["scope"], "variants":row["variants"].split(),
            "relations":[{"type":"contrast","target":target} for target in targets],
            "reading_priority":row["why"], "frequency":"unknown", "difficulty":"unmeasured",
            "source_sections":[], "section_candidates":[], "pcic_refs":[], "academic_refs":[],
            "prior_evidence_files":[], "prior_batch":None, "evidence_status":"semantic-review-addition",
        }
        by_id[topic] = entry
        catalog.append(entry)


def reconcile_b08(topics, crosswalk, queue):
    files = {}
    for name, digest in B08_FILES.items():
        raw = subprocess.check_output(["git", "show", f"{B08_SHA}:{B08_ROOT}/{name}"], cwd=HERE)
        base.need(hashlib.sha256(raw).hexdigest() == digest, f"B08 hash mismatch: {name}")
        files[name] = json.loads(raw)
    ids = {e["id"] for e in files["batch.json"]["entries"]}
    source_ids = {t["topic"] for t in files["source-map.json"]["topics"]}
    base.need(ids == source_ids == base.IN_FLIGHT and all(topics[t]["state"] == "in-flight" for t in ids),
              "B08 overlay does not match frozen reservations")
    for topic in ids:
        topics[topic].update(state="accepted-research", accepted_checkpoint=B08_SHA,
                             acceptance_decision=B08_REVIEW,
                             b08_variant_coverage="accepted entry; verify individual variant coverage",
                             accepted_source_map=f"{B08_SHA}:{B08_ROOT}/source-map.json")
    for row in crosswalk:
        if row["prior_id"] in ids:
            row.update(baseline_state=row["state"], state="accepted-research", accepted_checkpoint=B08_SHA)
    for row in queue["consolidation"]:
        if row["id"] in ids:
            row.update(disposition="accepted-research", accepted_checkpoint=B08_SHA)


def build(prior, target, private):
    target.mkdir(parents=True, exist_ok=True)
    private.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as work:
        scratch = Path(work)
        pages = reextract(prior, scratch)
        print("PASS: three fresh raw-to-index outputs equal pinned earlier indexes", flush=True)
        public = scratch / "baseline"
        subprocess.run([sys.executable, str(HERE / "inventory.py"), "--prior", str(prior),
                        "--out", str(scratch), "--public", str(public)], check=True)
        catalog = base.read(public / "catalog.json")["topics"]
        crosswalk = base.read(public / "legacy-crosswalk.json")["rows"]
        previous_queue = base.read(public / "queue.json")
        structural = base.read(public / "counts.json")
        ledger = base.read(scratch / "source-dispositions.local.json")

    frozen = {t["id"]:t for t in base.read(HERE.parents[1] / base.P1 / "catalog.json")["topics"]}
    additions(catalog, read_table("new-topics"))
    topics, variants = revise(catalog, crosswalk, frozen, read_table("boundaries"),
                              read_table("variant-edits"), read_table("priorities"))
    reconcile_b08(topics, crosswalk, previous_queue)
    decisions, evidence, reviewed = review(ledger, read_table("review"), variants)
    links = {}
    diagnostics = {r["id"]:r["reason"] for r in read_table("diagnostics")}
    base.need(set(diagnostics) <= variants.keys() and all(diagnostics.values()), "unknown reading diagnostic")
    for d in evidence:
        if d["disposition"] != "mapped":
            continue
        for v in d["variants"]:
            links.setdefault(v, []).append({"locator":d["locator"], "source":d["pcic"], "level":d["level"],
                                           "role":"passage-judgment" if d["evidence_role"]=="illustrative-phase-mention"
                                           and not v.startswith("adverb.endpoint.") else d["evidence_role"]})
    articles = [t for t in catalog if t["entry_kind"] == "article"]
    for row in articles:
        if row["evidence_status"] == "semantic-review-addition":
            references = [e for v in row["variants"] for e in links.get(f"{row['id']}.{v}", [])]
            row["pcic_refs"] = sorted({e["source"] for e in references})
            row["section_candidates"] = sorted({url.rsplit("#",1)[1] for url in row["pcic_refs"]})
            row["source_sections"] = sorted({int(x[1:]) for e in evidence for x in [e["section"]]
                    if any(variants[v][0] == row["id"] for v in e["variants"])})
            base.need(bool(row["pcic_refs"]), "new scope without reviewed evidence")
    for topic in catalog:
        topic["variant_records"] = []
        for v in topic["variants"]:
            key = f"{topic['id']}.{v}"
            canonical = VARIANT_ALIAS.get(key, key)
            accepted = v in ACCEPTED_READINGS.get(topic["id"], set())
            topic["variant_records"].append({
                "id":key, "canonical":canonical,
                "inventory_role":"recognition-diagnostic" if canonical in diagnostics else "candidate-reading",
                "role_reason":diagnostics.get(canonical), "pcic_evidence":links.get(key, []),
                "accepted_claim_evidence":("experiments/grammar-reference-authoring-b07/source-map.json"
                                           if accepted else None),
                "accepted_content_status":"covered-by-accepted-claim" if accepted else
                "verify-coverage-or-extend" if topic["state"]=="accepted-research" else "proposed",
                "pcic_status":"reviewed-locator" if key in links else "no-variant-level-review",
            })
    groups, group_evidence = grouped_reviews((u for p in pages for u in base.units(p)), decisions)
    decisions.update(groups)
    summary = Counter()
    per_level = {}
    per_section = {}
    for row in ledger:
        if row["role"] != "body":
            continue
        edit = decisions.get(row["id"])
        status = ("adjudicated-group" if "group" in edit else "adjudicated") if edit else "unreviewed-baseline"
        disposition = edit["disposition"] if edit else row["disposition"]
        summary[(status, disposition)] += 1
        per_level.setdefault(row["level"] or "unassigned", Counter())[(status, disposition)] += 1
        per_section.setdefault(row["section"], Counter())[(status, disposition)] += 1
        row.update(semantic_status=status, semantic_disposition=disposition)
        if edit:
            row["semantic_variants"] = edit["variants"].split()
            row["semantic_reason"] = edit["reason"]
    flatten = lambda counts: {f"{key[0]}/{key[1]}": value for key, value in counts.items()}
    distinct = {VARIANT_ALIAS.get(k,k) for k in variants}
    by_group = {}
    for group in previous_queue["groups"]:
        for item in group["items"]:
            t = topics[item["id"]]
            if t["entry_kind"] == "article":
                by_group.setdefault((t["stage"], t["family"]), []).append(item)
    for row in articles:
        if row["evidence_status"] == "semantic-review-addition":
            by_group.setdefault((row["stage"], row["family"]), []).append({
                "id":row["id"], "route":"Codex scope review before drafting",
                "source_need":"Confirm academic evidence and contrast at reviewed passages"})
    queued = [i["id"] for items in by_group.values() for i in items]
    base.need(len(queued) == len(set(queued)) and set(queued) ==
              {t["id"] for t in articles if t["state"] in {"new", "legacy-unassigned"}}, "queue mismatch")
    base.need(sum(summary.values()) == structural["body_units"], "semantic count mismatch")
    base.need(not any(status == "unreviewed-baseline" for status, _ in summary),
              "unreviewed body remains in final snapshot")
    stage = {"launch":0, "core":1, "extension":2}
    queue = {**previous_queue, "version":2,
             "groups":[{"stage":s,"family":f,"items":items}
                       for (s,f),items in sorted(by_group.items(), key=lambda p:(stage[p[0][0]],p[0][1]))],
             "navigation_only":[t["id"] for t in catalog if t["entry_kind"] != "article"]}
    cumulative = {}
    for idx, level in enumerate(base.LEVELS):
        allowed = set(base.LEVELS[:idx+1])
        cumulative[level] = len({VARIANT_ALIAS.get(k,k) for k, entries in links.items()
                                 if any(e["level"] in allowed for e in entries)})
    base.write(target / "catalog.json", {"version":2, "topics":catalog})
    base.write(target / "legacy-crosswalk.json", {"version":2, "rows":crosswalk})
    base.write(target / "queue.json", queue)
    samples = {}
    for entry in evidence:
        if entry["disposition"] == "held":
            continue
        key = (entry["level"], entry["section"], entry["disposition"])
        samples.setdefault(key, []).append(entry)
    sample_rows = [min(rows, key=lambda e:hashlib.sha256(e["locator"].encode()).hexdigest())
                   for rows in samples.values()]
    sample_rows.extend(e for e in evidence if e["disposition"]=="held")
    base.write(target / "decision-evidence.json", {"version":2,
                "selection":"One stable-hash sample per level, major section and reviewed disposition, plus all holds.",
                "rows":sorted(sample_rows, key=lambda e:e["locator"]), "groups":group_evidence})
    base.write(private / "review-evidence.local.json", evidence)
    base.write(target / "counts.json", {
        "baseline_structural":structural, "semantic_body_counts":flatten(summary),
        "semantic_levels":{k:flatten(v) for k,v in per_level.items()},
        "semantic_sections":{k:flatten(v) for k,v in per_section.items()},
        "individually_reviewed_by_prior_disposition":dict(reviewed), "article_candidates":len(articles),
        "navigation_only":len(catalog)-len(articles), "distinct_candidate_variants":len(distinct),
        "variant_associations":len(variants), "equivalences":VARIANT_ALIAS,
        "recognition_diagnostics":len(distinct & diagnostics.keys()),
        "candidate_reading_variants":len(distinct - diagnostics.keys()),
        "reviewed_evidence_roles":dict(Counter(e["role"] for entries in links.values() for e in entries)),
        "reviewed_distinct_variants_cumulative_by_pcic_level":cumulative,
        "article_stages":dict(Counter(t["stage"] for t in articles)),
        "article_states":dict(Counter(t["state"] for t in articles)),
        "articles_with_proposed_new_authoring":len(queued),
    })
    base.write(private / "semantic-ledger.local.json", ledger)
    print(f"PASS: semantic revision {len(articles)} candidate articles, {len(distinct)} candidate variants, "
          f"{len(evidence)} individual reviews and {len(groups)} grouped dispositions")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--prior", type=Path, required=True)
    cli.add_argument("--public", type=Path, required=True)
    cli.add_argument("--out", type=Path, required=True)
    args = cli.parse_args()
    build(args.prior, args.public, args.out)
