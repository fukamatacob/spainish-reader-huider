"""Structural gate for the proposed grammar reference authoring contract."""
import argparse
from collections import Counter
import json
from pathlib import Path
import re
from time import perf_counter
import unicodedata
from urllib.parse import urlparse


class Invalid(ValueError):
    pass


def require(condition, message):
    if not condition:
        raise Invalid(message)


def verify_text(rows, fields):
    for row in rows:
        for field in fields:
            item = row.get(field)
            require(isinstance(item, str) and item.strip() and
                    item.strip().lower() not in {"tbd", "todo", "n/a", "placeholder"},
                    f"{row.get('id', row.get('topic'))}: missing {field}")


def unique(rows, key="id"):
    verify_text(rows, (key,))
    result = {row[key]: row for row in rows}
    require(len(result) == len(rows), f"duplicate {key}")
    return result


def normalized(text):
    return " ".join(unicodedata.normalize("NFC", text).casefold().split()).rstrip(".!?。")


def validate_catalog(catalog, evidence, plan):
    topics = unique(catalog["topics"])
    sources = evidence["sources"]
    for id, source in sources.items():
        verify_text([source], ("section", "supports", "limit"))
        url = urlparse(source["url"])
        require(url.scheme == "https" and url.netloc and source["access"] in {"direct", "index", "unavailable"},
                f"{id}: bad source")
    first = set()
    for id, topic in topics.items():
        verify_text([topic], ("label", "family", "scope", "priority_reason", "boundary_or_gap"))
        require(re.fullmatch(r"[a-z][a-z-]+(?:\.[a-z][a-z-]+)+", id), f"{id}: invalid stable id")
        require(topic["difficulty"] in {"low", "medium", "high"}, f"{id}: difficulty")
        require(topic["stage"] in {"first", "deferred"}, f"{id}: stage")
        require(topic["observed_frequency"] is None, f"{id}: v1 has no frequency measurements")
        require(set(topic["pcic_sections"]) <= set(range(1,16)), f"{id}: section")
        require(set(topic["source_ids"]) <= sources.keys(), f"{id}: bad source id")
        require(bool(topic["relations"]), f"{id}: orphan topic")
        edges = [(edge["type"], edge["target"]) for edge in topic["relations"]]
        for kind, target in edges:
            require(kind in {"related", "contrast", "narrower-than"} and target in topics and target != id,
                    f"{id}: bad relation")
        require(len(edges) == len(set(edges)), f"{id}: duplicate relation")
        if topic["stage"] == "first":
            first.add(id)
            require(topic["source_status"] == "claim-mapped", f"{id}: no claim map")
        else:
            require(topic["source_status"] == "section-only", f"{id}: invalid deferred evidence")
    require(len({normalized(x["label"]) for x in topics.values()}) == len(topics), "duplicate label")
    sections = {s["section"]: s for s in catalog["pcic_major_sections"]}
    require(len(catalog["pcic_major_sections"]) == len(sections) == 15 and
            sections.keys() == set(range(1,16)), "missing/duplicate section")
    for number, item in sections.items():
        require(item["status"] in {"covered", "partial", "gap", "deferred", "inaccessible"} and item["limit"],
                f"{number}: section status")
        require(set(item["topics"]) == {id for id, t in topics.items() if number in t["pcic_sections"]},
                f"{number}: inconsistent section topics")
        require(len(item["urls"]) == 3, f"{number}: incomplete page pointers")
    maps = unique(evidence["topics"], "topic")
    require(maps.keys() == first, "first tranche and source map differ")
    for id, binding in maps.items():
        require(bool(binding["claims"]), f"{id}: no claims")
        for claim_id, claim in unique(binding["claims"]).items():
            verify_text([claim], ("claim",))
            status = claim["status"]
            refs = claim["sources"]
            require(status in {"supported", "inference", "unverified"}, f"{id}/{claim_id}: state")
            require(set(refs) <= sources.keys(), f"{id}/{claim_id}: dangling source")
            if status != "unverified":
                require(refs and all(sources[r]["access"] == "direct" for r in refs),
                        f"{id}/{claim_id}: claim lacks directly consulted source")
            else:
                require(not refs and claim.get("hold_reason"), f"{id}/{claim_id}: unverified claim needs hold reason")
    batches = unique(plan["batches"])
    assigned = [topic for batch in batches.values() for topic in batch["topics"]]
    require(set(assigned)==first and len(assigned)==len(first), "missing or repeated batch scope")
    for id, batch in batches.items():
        verify_text([batch], ("focus",))
        require(batch["entry_count"]==len(batch["topics"]) and
                len(batch["topics"]) <= batch["context_count_min"] <= batch["context_count_max"],
                f"{id}: batch counts")
        require(batch["source_refs"].keys()==set(batch["topics"]), f"{id}: bad batch source pointers")
        for t, refs in batch["source_refs"].items():
            expected={r for claim in maps[t]["claims"] for r in claim["sources"]}
            require(refs and set(refs)==expected==set(topics[t]["source_ids"]), f"{t}: batch/source map mismatch")
    return topics,maps,batches


def validate_submission(entries, cases, topics, maps, expected):
    indexed=unique(entries)
    require(set(indexed)==expected, "missing or extra entries")
    spans_for=set()
    original=set()
    for id,entry in indexed.items():
        verify_text([entry], ("pattern","function","usage","uncertainty"))
        example, contrast = entry["example"], entry["contrast"]
        verify_text([example,contrast], ("es","en"))
        verify_text([contrast], ("distinction",))
        for span in (example, contrast):
            key=normalized(span["es"])
            require(key not in original, f"{id}: duplicated example or contrast")
            original.add(key)
        expected_claims={r["id"] for r in maps[id]["claims"] if r["status"]!="unverified"}
        refs=entry["claim_ids"]
        require(set(refs)==expected_claims and len(refs)==len(expected_claims), f"{id}: claim coverage or unresolved claim")
        if "regional_scope" in entry:
            verify_text([entry], ("regional_scope",))
            require("regional" in refs, f"{id}: regional assertion without claim")
    unique(cases)
    seen=set()
    for c in cases:
        verify_text([c], ("es","en","explanation"))
        require(c["explanation"] not in (e["function"] for e in entries), f"{c['id']}: reference copied into context")
        phrase=normalized(c["es"])
        require(phrase not in seen and phrase not in original, f"{c['id']}: duplicate Spanish example")
        seen.add(phrase)
        marks=[]
        for link in c["links"]:
            a,b=link["start"],link["end"]
            require(type(a)==type(b)==int and 0<=a<b<=len(c["es"]) and c["es"][a:b]==link["text"],
                    f"{c['id']}: invalid occurrence span")
            role=link.get("role","match")
            require(role in {"match","contrast"}, f"{c['id']}: invalid occurrence role")
            topic=link.get("topic")
            require(topic is None or topic in topics and topic in expected, f"{c['id']}: foreign topic")
            if topic is not None:
                backed={claim["id"] for claim in maps[topic]["claims"] if claim["status"]!="unverified"}
                claim_ids=link.get("claim_ids",[])
                require(claim_ids and set(claim_ids)<=backed and len(claim_ids)==len(set(claim_ids)),
                        f"{c['id']}: missing/invalid occurrence claim support")
            else:
                require("claim_ids" not in link, f"{c['id']}: negative occurrence claims")
            marks.append((a,b,topic))
            if role=="match" and topic is not None and c["status"]!="ambiguous":
                spans_for.add(topic)
        require(len(marks)==len(set(marks)) and bool(marks), f"{c['id']}: empty or duplicate occurrences")
        refs={m[2] for m in marks if m[2] is not None}
        status=c["status"]
        require((status=="linked" and len(refs)==1 or status=="multiple" and len(refs)>1 or
                 status=="negative" and not refs or status=="ambiguous" and refs and len(c.get("readings",[]))>=2),
                f"{c['id']}: status and links disagree")
        if status != "negative":
            require(all(m[2] is not None for m in marks), f"{c['id']}: nonnegative span without topic")
        if status=="ambiguous":
            readings=c["readings"]
            require(len(set(readings))==len(readings) and all(isinstance(s,str) and s.strip() for s in readings),
                    f"{c['id']}: malformed alternatives")
        else:
            require("readings" not in c, f"{c['id']}: settled case has unresolved readings")
    require(spans_for==expected, "topic lacks unambiguous positive occurrence")


def material(folder):
    def load(name):
        data=json.loads((folder/(name+".json")).read_text(encoding="utf-8"))
        require(data.get("version")==1,f"{name}: unsupported version")
        return data
    catalog,evidence,plan=(load(name) for name in ("catalog","source-map","batches"))
    entries,cases=load("pilot-reference")["entries"],load("pilot-context")["cases"]
    return catalog,evidence,plan,entries,cases


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--folder",type=Path,default=Path(__file__).parent)
    parser.add_argument("--batch")
    parser.add_argument("--submission",type=Path)
    args=parser.parse_args()
    start=perf_counter()
    catalog,evidence,plan,entries,cases=material(args.folder)
    topics,maps,batches=validate_catalog(catalog,evidence,plan)
    if args.batch:
        require(args.batch in batches and args.submission and args.submission.is_file(), "batch requires submission file")
        data=json.loads(args.submission.read_text(encoding="utf-8"))
        require(data.get("version")==1 and data.get("batch_id")==args.batch, "batch/version mismatch")
        spec=batches[args.batch]
        require(spec["context_count_min"]<=len(data["cases"])<=spec["context_count_max"], "batch case count")
        entries,cases=data["entries"],data["cases"]
        expected=set(spec["topics"])
    else:
        require(args.submission is None and 12<=len(cases)<=18, "invalid pilot run")
        expected=set(maps)
    validate_submission(entries,cases,topics,maps,expected)
    print(f"Structural PASS: {len(topics)} topics, {len(entries)} entries, {len(cases)} cases, {len(batches)} batch specs")
    print(f"statuses={dict(sorted(Counter(c['status'] for c in cases).items()))}")
    print(f"elapsed_ms={(perf_counter()-start)*1000:.2f}")


if __name__=="__main__":
    try:
        main()
    except (Invalid,KeyError,TypeError,AttributeError,IndexError,json.JSONDecodeError) as error:
        raise SystemExit(f"Structural rejection: {error}")
