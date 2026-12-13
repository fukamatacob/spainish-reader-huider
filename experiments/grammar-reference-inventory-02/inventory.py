"""Reconcile a frozen private PCIC tree with an independently authored proposal."""
from collections import Counter, defaultdict
from pathlib import Path
from urllib.parse import quote
import argparse
import csv
import hashlib
import json
import re

PAGES = ("a1-a2", "b1-b2", "c1-c2")
LEVELS = ("A1", "A2", "B1", "B2", "C1", "C2")
P1 = Path("experiments/grammar-reference-design-01")
HERE = Path(__file__).parent
PCIC = "https://cvc.cervantes.es/ensenanza/biblioteca_ele/plan_curricular/niveles/02_gramatica_inventario_"
IN_FLIGHT = {"scope.negative-concord", "coordination.ni", "coordination.contrast", "scope.only-even"}
LAUNCH_LEGACY = {"agreement.nominal", "determiner.identifiability", "address.systems",
                 "mood.directives", "argument.governed-prep", "preposition.por-para"}
DISPOSITIONS = {"mapped", "held", "other-capability", "excluded"}

LEVEL_PATTERN = re.compile(r"[abc][12]$", re.I)
REFERENCE = re.compile(r"^(?:\[\s*)?v\.\s", re.I)
PARADIGM = re.compile(r"^(?:formas? regulares|paradigma|desinencias|terminaciones|síncopa|morfema|formación del|[ivx]+\. conjugación)", re.I)
LEXICAL_LIST = re.compile(r"^(?:gentilicios|hipocorísticos|nombres de pila|apellidos|adverbios léxicos|numerales cardinales)", re.I)
SCAFFOLD = {"forma", "modo", "valores / significado", "distribución sintáctica",
            "presencia / ausencia", "naturaleza del antecedente", "modificadores", "irregularidades"}
RELATIONS = {"contrast", "related", "narrower-than"}


def need(condition, message):
    if not condition:
        raise ValueError(message)


def table(name):
    with (HERE / (name + ".tsv")).open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream, delimiter="\t"))


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")


def group(section, location):
    return {"section": section, "location": location}


def authored(repo, table_sections):
    legacy = read(repo / P1 / "catalog.json")["topics"]
    drafts = set(e["id"] for e in read(repo / P1 / "pilot-reference.json")["entries"])
    accepted = {e["id"]: batch for batch in ("05", "06", "07")
                for e in read(repo / f"experiments/grammar-reference-authoring-b{batch}/batch.json")["entries"]}
    in_flight = IN_FLIGHT
    need((len(legacy), len(accepted), len(drafts), len(in_flight)) == (50, 16, 12, 4), "legacy baseline")
    need(not (drafts & accepted.keys() or drafts & in_flight or accepted.keys() & in_flight), "prior state overlap")
    old_variants = {r["id"]: r["variants"] for r in table("legacy-variants")}
    routes = {r["table"]: r for r in table("routes")}
    legacy_routes = defaultdict(set)
    for rule in table("routes") + table("subroutes"):
        for topic in rule["topics"].split():
            legacy_routes[topic].add(rule["table"])
    for rule in table("signals"):
        legacy_routes[rule["topic"]].update(rule["tables"].split(","))
    result, crosswalk = {}, []
    for t in legacy:
        id = t["id"]
        state = ("draft-pilot" if id in drafts else "accepted-research" if id in accepted else
                 "in-flight" if id in in_flight else "legacy-unassigned")
        stage = "launch" if state != "legacy-unassigned" or id in LAUNCH_LEGACY else "core"
        if id in {"agreement.quantified-head", "sequence.order", "mood.stance"}:
            stage = "extension"
        result[id] = {
            "id": id, "label": t["label"], "family": t["family"], "scope": t["scope"],
            "stage": stage, "state": state, "variants": old_variants[id].split(";"),
            "relations": t["relations"], "source_sections": sorted(set(t["pcic_sections"])),
            "section_candidates": sorted(legacy_routes[id]),
            "reading_priority": t["priority_reason"], "boundary": t["boundary_or_gap"],
            "prior_batch": "B"+accepted[id] if state == "accepted-research" else "B08" if state == "in-flight" else None,
            "frequency": "unknown", "difficulty": t["difficulty"],
        }
        decision = "keep" if state != "legacy-unassigned" or stage == "launch" else "defer"
        crosswalk.append({"prior_id": id, "target": id, "state": state, "decision": decision,
                          "reason": "Preserve the frozen scope and ID. Separate contrast topics have their own IDs."
                          if decision=="keep" else "Preserve ID and scope; author after launch contrasts, with additional sources."})
    for t in table("topics"):
        id = t["id"]
        need(id not in result, f"duplicate article {id}")
        pointers = [x.strip() for x in t["pcic"].split(",")]
        result[id] = {
            "id": id, "label": t["label"],
            "family": t["family"], "scope": t["scope"], "stage": t["stage"], "state": "new",
            "source_sections": sorted({table_sections[p] for p in pointers}),
            "section_candidates": pointers, "variants": t["variants"].split(";"),
            "relations": [{"type":"contrast" if len(t["links"].split())==1 else "related",
                           "target":target} for target in t["links"].split()],
            "reading_priority": {
                "launch":"Affects actor, referent, stance, temporal viewpoint or core translation.",
                "core":"Adds a recurring reading distinction after foundational contrasts.",
                "extension":"Adds narrower scope, marked register or greater context dependence.",
            }[t["stage"]],
            "boundary": "Scope is the reading distinction above; no paradigm, frequency or dialect-wide claim.",
            "frequency": "unknown", "difficulty": "unmeasured", "prior_batch": None,
        }
    need(len(crosswalk)==50 and len({r["prior_id"] for r in crosswalk})==50, "legacy crosswalk")
    return result, crosswalk, routes


def normalized(text):
    return " ".join(text.split()).casefold()


def units(data):
    page = data["page"]
    for t in data["tables"]:
        for c in t["cells"]:
            raw_level = c["level"]
            header = LEVEL_PATTERN.search(c.get("headers") or "")
            conflict = raw_level and (raw_level.lower() not in page or header and header.group().upper()!=raw_level)
            title = None
            for r in c["records"]:
                key = r["id"]
                if r["tag"].startswith("h"):
                    title = re.match(r"^(\d+\.\d+\.\d+)\.", r["text"])
                    title = title.group(1) if title else None
                u = dict(id=key,page=page,table=t["id"],section=t["category"],
                         cell=r["cell"],line=r["line"],column=r["column"],level=None if conflict else raw_level,
                         visible_level=raw_level, header=c.get("headers"), level_conflict=bool(conflict),
                         role="heading" if r["tag"].startswith("h") else "body",
                         heading=title, text=normalized(r["text"]), parent=r["parent"])
                yield u


def audit_tree(page):
    """Reconcile the extracted index against the separately preserved ordered tree."""
    expected = []
    unowned = []
    table_count = 0

    def visit(node, in_cell=False, owned=False):
        if isinstance(node, str):
            if in_cell and not owned and node.strip():
                unowned.append(node)
            return
        in_cell = in_cell or node["tag"] == "td"
        if in_cell and node["tag"] in {"li", "p", "h4", "h5", "h6", "dt", "dd"}:
            expected.append(tuple(node["pos"]))
            owned = True
        for child in node["children"]:
            visit(child, in_cell, owned)

    for node in page["regions"]:
        if isinstance(node, dict) and node["tag"] == "table":
            table_count += 1
            visit(node)
    actual = [(u["line"], u["column"]) for u in units(page)]
    need(Counter(expected) == Counter(actual) and not unowned and table_count == len(page["tables"]),
         f"{page['page']}: source index/tree mismatch")
    return {"independent_tree_records": len(expected), "unowned_nonblank_fragments": len(unowned)}


def load_config(routes):
    subroutes = {(r["table"], r["heading"]): r["topics"].split() for r in table("subroutes")}
    signal = defaultdict(list)
    for r in table("signals"):
        for tab in r["tables"].split(","):
            signal[tab].append((re.compile(r["fragment"],re.I), r["topic"]))
    return subroutes,signal


def classify(u, route, sub, signal, prior):
    text = u["text"]
    if u["role"]=="heading":
        return "excluded", "structural-heading", [], "explicit"
    if not text:
        return "excluded", "empty-block", [], "explicit"
    if text in SCAFFOLD:
        return "excluded", "organizational-label-only", [], "explicit"
    if REFERENCE.match(text):
        return "excluded", "cross-reference-only", [], "explicit"
    if u["level_conflict"]:
        return "held", "source-level-conflict", [], "explicit"
    if PARADIGM.match(text) and not re.search(r"valor|uso |significado|sentido|concordancia|interpretación",text):
        return "excluded","isolated-form-catalogue",[],"rule"
    matched = [topic for test,topic in signal if test.search(text)]
    if matched:
        return "mapped","explicit-construction-cue",sorted(set(matched)),"candidate"
    if LEXICAL_LIST.match(text):
        return "other-capability","lemma-gloss-lookup-when-present",[],"conditional"
    if sub:
        if len(sub)==1:
            return "mapped","scoped-subheading",sub,"candidate"
        if prior and prior["disposition"]=="mapped":
            inherited=sorted(set(prior["topics"]) & set(sub))
            if inherited:
                return "mapped","subheading-and-parent",inherited,"candidate"
        return "held","mixed-subheading",sub,"candidate"
    if prior and prior["disposition"]=="mapped" and prior["reason"]=="explicit-construction-cue":
        return "mapped","same-parent-candidate",prior["topics"],"candidate"
    if route["mode"]=="map":
        return "mapped","narrow-table-scope",route["topics"].split(),"candidate"
    return "held","mixed-table-needs-reading" if route["mode"]=="context" else "form-function-boundary",route["topics"].split(),"candidate"


def reconcile(data, routes):
    subroutes,signals=load_config(routes)
    results={}
    for u in units(data):
        tab=u["table"]
        need(tab in routes,f"unrouted table {tab}")
        route=routes[tab]
        state,reason,topics,confidence=classify(u,route,subroutes.get((tab,u["heading"])),signals[tab],results.get(u["parent"]))
        nid=u["id"]
        need(nid not in results, f"duplicate source unit {nid}")
        results[nid]={**{k:v for k,v in u.items() if k!="text"}, "disposition":state,"reason":reason,
                      "topics":topics, "confidence":confidence}
    return list(results.values())


def counts(ledger, catalog):
    body = [r for r in ledger if r["role"]=="body"]
    matrix={}
    cumulative=set()
    variants = {f"{t['id']}.{name}" for t in catalog.values() for name in t['variants']}
    equivalences = {r["alias"]:r["canonical"] for r in table("equivalences")}
    need(set(equivalences) <= variants and set(equivalences.values()) <= variants and
         not set(equivalences) & set(equivalences.values()),"invalid variant equivalence")
    def distinct(ids):
        selected={f"{t}.{v}" for t in ids for v in catalog[t]["variants"]}
        return len({equivalences.get(v,v) for v in selected})
    for level in LEVELS:
        rows=[r for r in body if r["level"]==level]
        topics={t for r in rows if r["disposition"]=="mapped" for t in r["topics"]}
        cumulative.update(topics)
        matrix[level]={"body_units":len(rows),"articles":len(topics),"cumulative_articles":len(cumulative),
                       "variants_planned_for_cumulative_articles":distinct(cumulative),
                       "unit_dispositions":dict(Counter(r["disposition"] for r in rows))}
    section_summary={}
    for sec in sorted({r["section"] for r in body},key=lambda x:int(x[1:])):
        rows=[r for r in body if r["section"]==sec]
        section_summary[sec]={"body_units":len(rows),"dispositions":dict(Counter(r["disposition"] for r in rows)),
                              "review_backlog_by_table":dict(Counter(r["table"] for r in rows if r["disposition"]=="held"))}
    return {"all_units":len(ledger),"headings":len(ledger)-len(body),"body_units":len(body),
            "body_dispositions":dict(Counter(r["disposition"] for r in body)),
            "body_reasons":dict(Counter(r["reason"] for r in body)),"levels":matrix,
            "body_level_unassigned":sum(r["level"] is None for r in body),"sections":section_summary,
            "topics":len(catalog),"article_variant_slots":len(variants),"variants":distinct(catalog),
            "topic_states":dict(Counter(r["state"] for r in catalog.values())),
            "topic_stages":dict(Counter(r["stage"] for r in catalog.values())),
            "variants_by_stage":{stage:sum(len(r["variants"]) for r in catalog.values() if r["stage"]==stage)
                                 for stage in ("launch","core","extension")}}


def validate(pages, ledger, catalog, crosswalk, metrics):
    expected=[u["id"] for page in pages for u in units(page)]
    actual=[r["id"] for r in ledger]
    need(len(expected)==len(set(expected)),"duplicate source input")
    need(len(actual)==len(set(actual)),"duplicate disposition")
    need(set(actual)==set(expected),"unmapped or extra source units")
    for r in ledger:
        state=r["disposition"]
        need(state in DISPOSITIONS and r["reason"],"invalid disposition")
        if state=="mapped":
            need(r["topics"],"empty mapping")
        need(set(r["topics"])<=catalog.keys(),"dangling disposition topic")
        need(state in {"mapped","held"} or not r["topics"],"excluded unit claimed as topic")
    for id,row in catalog.items():
        need(row["variants"] and len(row["variants"])==len(set(row["variants"])),f"{id}: bad variants")
        need(all(e["type"] in RELATIONS and e["target"] in catalog and e["target"]!=id for e in row["relations"]),
             f"{id}: dangling relation")
        need(bool(row["relations"]),f"{id}: orphan article")
    need(len(crosswalk)==50 and len({r["prior_id"] for r in crosswalk})==50,"legacy mapping incomplete")
    need(all(r["prior_id"]==r["target"] and r["target"] in catalog for r in crosswalk),"silent legacy id change")
    need(metrics==counts(ledger,catalog),"aggregation mismatch")


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prior",type=Path,required=True,help="prior feasibility directory with local extracts")
    parser.add_argument("--out",type=Path,required=True,help="unpublished evidence directory")
    parser.add_argument("--public",type=Path,required=True,help="original proposal and aggregates only")
    args=parser.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    args.public.mkdir(parents=True,exist_ok=True)
    previous=read(args.prior/"provenance.json")
    hashes={x["file"].removesuffix(".html"):x["sha256"] for x in previous["source"]}
    pages=[]
    for page in PAGES:
        file=args.prior/".local/extracted"/(page+".json")
        d=read(file)
        raw=args.prior/".local"/(page+".html")
        need(hashlib.sha256(raw.read_bytes()).hexdigest()==hashes[page]==d["hash"],f"changed snapshot {file}")
        categories={t["category"] for t in d["tables"]}
        need(categories=={f"p{i}" for i in range(1,16)},f"missing category {page}")
        pages.append(d)
    table_sections={t["id"]: int(t["category"][1:]) for page in pages for t in page["tables"]}
    catalog,crosswalk,routes=authored(HERE.parents[1],table_sections)
    need(set(routes)=={t["id"] for page in pages for t in page["tables"]},"table policy coverage mismatch")
    ledger=[r for page in pages for r in reconcile(page,routes)]
    parents={r["parent"] for r in ledger if r["parent"]}
    for r in ledger:
        r["structure"]="heading" if r["role"]=="heading" else "parent" if r["id"] in parents else "leaf"
    metrics=counts(ledger,catalog)
    validate(pages,ledger,catalog,crosswalk,metrics)
    metrics["tree_accounting"]={p["page"]:audit_tree(p) for p in pages}
    metrics["inputs"]={"pages":len(pages),"tables":sum(len(x["tables"]) for x in pages),
                       "cells":sum(len(t["cells"]) for p in pages for t in p["tables"]),"sha256":hashes,
                       "navigation":sum(len(p["ignored"]) for p in pages)}
    metrics["record_structure"]=dict(Counter(r["structure"] for r in ledger))
    sources=defaultdict(list)
    for case in read(HERE/"cases.json"):
        need(case["path"] in {"merge","split","hold"} and set(case["topics"]) <= catalog.keys(),
             f"{case['id']}: difficult case has dangling reference")
    for row in table("academic"):
        row["url"]=quote(row["url"],safe=":/%?#=&")
        for topic in row["topics"].split():
            need(topic in catalog,f"dangling academic citation {topic}")
            sources[topic].append(row["id"])
    found=defaultdict(set)
    for row in ledger:
        if row["disposition"]=="mapped":
            for topic in row["topics"]:
                found[topic].add((row["page"],row["table"]))
    direct_refs=defaultdict(list)
    for batch in ("06", "07"):
        source=HERE.parents[1]/f"experiments/grammar-reference-authoring-b{batch}/source-map.json"
        data=read(source)
        rows=data.get("topics",[])
        for row in rows:
            if "topic" in row:
                direct_refs[row["topic"]].append(str(source.relative_to(HERE.parents[1])))
    design_map=read(HERE.parents[1]/P1/"source-map.json")
    for row in design_map["topics"]:
        direct_refs[row["topic"]].append(str(P1/"source-map.json"))
    for id,row in catalog.items():
        row["academic_refs"]=sources[id]
        row["prior_evidence_files"]=direct_refs[id]
        if row["prior_batch"] and row["state"]=="accepted-research":
            row["prior_evidence_files"].append(f"experiments/grammar-reference-authoring-b{row['prior_batch'][1:]}/batch.json")
        row["pcic_refs"]=[PCIC+p+".htm#"+t for p,t in sorted(found[id])]
        row["evidence_status"]="routed-candidate" if found[id] else "scope-only"
        if not found[id] and sources[id]:
            row["evidence_status"]="academic-extension-candidate"
        row["source_gap"]="No located PCIC match in the routed snapshot; not an absence claim." if not found[id] else None
    write(args.out/"source-dispositions.local.json",ledger)
    write(args.public/"catalog.json",{"version":1,"topics":list(catalog.values())})
    write(args.public/"legacy-crosswalk.json",{"version":1,"rows":crosswalk})
    write(args.public/"counts.json",metrics)
    groups=defaultdict(list)
    for id,row in catalog.items():
        if row["state"] in {"new","legacy-unassigned"}:
            groups[(row["stage"],row["family"])].append({
                "id":id,
                "route":"Codex scope review before drafting" if row["evidence_status"]!="routed-candidate" or
                        row["stage"]=="extension" or row["difficulty"]=="high"
                        else "Verify exact passage then draft with DeepSeek",
                "source_need":"Resolve PCIC or academic source and boundary" if not row["pcic_refs"] else
                              "Verify specific subsection and discrimination for authoring",
            })
    ranked={"launch":0,"core":1,"extension":2}
    write(args.public/"queue.json",{
        "version":1,"state":"proposed-awaiting-tl",
        "consolidation":[{"id":id,"disposition":r["state"],"batch":r["prior_batch"]}
                         for id,r in catalog.items() if r["state"] not in {"new","legacy-unassigned"}],
        "groups":[{"stage":stage,"family":family,"items":items}
                  for (stage,family),items in sorted(groups.items(),key=lambda x:(ranked[x[0][0]],x[0][1]))],
    })
    print(f"PASS: {metrics['all_units']} record dispositions; {metrics['topics']} articles / {metrics['variants']} variants; 50 legacy IDs")


if __name__=="__main__":
    main()
