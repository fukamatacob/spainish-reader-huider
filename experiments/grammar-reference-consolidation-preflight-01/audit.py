import collections as C
import difflib
import hashlib
import importlib.util
import itertools
import json
from pathlib import Path
import re
import subprocess
import sys
from urllib.parse import urlparse

BASE = "00a5eed839e15285ed9118e01a7d3c0de9a843da"
CAT = "4df5e15598b897c0e55e17a3b9d2aa5b5591cb99"
PILOT = "041cbf24b5760ed90f3a938eb574c71b5935ffe3"
DESIGN = "experiments/grammar-reference-design-01"
INV = "experiments/grammar-reference-inventory-02"
ISSUE = "https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-"

def git(*args):
    return subprocess.check_output(["git", *args])

def read(sha, path):
    return json.loads(git("show", f"{sha}:{path}"))

spec = importlib.util.spec_from_file_location("frozen", f"{DESIGN}/validate.py")
v = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v)
pins = json.loads(Path(__file__).with_name("checkpoints.json").read_text())
catalog = read(CAT, f"{INV}/catalog.json")
queue = read(CAT, f"{INV}/queue.json")
byid = {r["id"]:r for r in catalog["topics"]}
launch = {k for k,r in byid.items() if r["stage"]=="launch" and r["entry_kind"]=="article"}
maps, checks, records, sources = {}, [], {}, C.defaultdict(list)
variants = C.defaultdict(list)
for t in byid.values():
    for key in t["variants"]:
        if isinstance(key, str):
            variants[key].append(t["id"])

def blob(sha,path):
    return git("rev-parse",f"{sha}:{path}").decode().strip()

def run(name, fn, *args):
    try:
        fn(*args)
        checks.append([name,"PASS"])
    except (ValueError, KeyError, TypeError, IndexError) as error:
        checks.append([name,"FAIL",str(error)])

def inspect(batch, sha, decision, directory, entry_file, case_file):
    epath, cpath, spath = [f"{directory}/{f}" for f in (entry_file,case_file,"source-map.json")]
    draft = batch=="pilot"
    entries=read(sha,epath)["entries"]
    cases=read(sha,cpath)["cases"]
    if batch == "B05":
        # TL packet and committed report provide claim IDs; there is no JSON ledger.
        packet = {"aspect.recent":["recent","boundary","negation"], "aspect.repeat":["repetition","restoration","lexical"], "aspect.stop":["cessation","endpoint","negation"], "modal.hay-que":["necessity","impersonal","clitics"]}
        spath=f"{directory}/REPORT.md"
        source={"sources":{},"topics":[{"topic":t,"claims":[{"id":k,"status":"packet-only","sources":[]} for k in keys]} for t,keys in packet.items()]}
        checks.append([batch,"LIMITATION","JSON source map absent; claim-ID overlay from TL packet #7678283531 and accepted REPORT Sources/Claim coverage"])
    else:
        source=read(sha,spath)
    expected={e["id"] for e in entries}
    ledger={x["topic"]:x for x in source["topics"] if x["topic"] in expected}
    run(batch,v.validate_submission,entries,cases,byid,ledger,expected)
    neg_errors=[]
    negative_shapes=C.Counter()
    b34_focus={"P34-C13": (0, 14), "P34-C14": (0, 14), "P34-C15": (0, 20)}
    for c in cases:
        for i,l in enumerate(c["links"]):
            if c["status"] != "negative":
                continue
            keys = ",".join(sorted(l))
            negative_shapes[keys] += 1
            invalid_keys = set(l) != {"start", "end", "text"}
            if invalid_keys or l.get("topic") is not None or l.get("role","match")!="match":
                neg_errors.append([c["id"],i,sorted(l)])
            if batch == "B34" and c["id"] in b34_focus:
                if set(l) != {"start", "end", "text"} or (l["start"], l["end"]) != b34_focus[c["id"]]:
                    neg_errors.append([c["id"], i, "B34 FIX contract"])

    source_errors=[]
    for topic, row in ledger.items():
        ids=[c["id"] for c in row["claims"]]
        if len(set(ids))!=len(ids): source_errors.append([topic,"duplicate claims"])
        for c in row["claims"]:
            refs=c["sources"]
            if batch != "B05" and (c["status"] not in {"supported","inference","unverified"} or (c["status"]=="unverified" and (refs or not c.get("hold_reason"))) or (c["status"]!="unverified" and (not refs or any(source["sources"].get(ref,{}).get("access")!="direct" for ref in refs)))):
                source_errors.append([topic,c["id"],"invalid source refs or status"])
    for sid, val in source["sources"].items():
        if val.get("access") not in {"direct","index","unavailable"} or not all(val.get(k) for k in ("url","section","supports","limit")) or urlparse(val["url"]).scheme!="https":
            source_errors.append([sid,"invalid metadata"])
        sources[sid].append((batch,val))
    for e in entries:
        t=e["id"]
        links=[{"case":c["id"],"status":c["status"],"link_indices":[i for i,l in enumerate(c["links"]) if l.get("topic")==t]} for c in cases if any(l.get("topic")==t for l in c["links"])]
        maps.setdefault(t,[]).append(dict(batch=batch,sha=sha,decision=ISSUE+str(decision),state="draft" if draft else "accepted",stage=byid.get(t,{}).get("stage"),entry=epath,cases=cpath,source_map=spath,blobs={p:blob(sha,p) for p in sorted({epath,cpath,spath})},claims=[{k:c[k] for k in ("id","status","sources")} for c in ledger.get(t,{}).get("claims",[])],examples=[f"{t}.example",f"{t}.contrast"],evidence=links))
    records[batch]=(entries,cases)
    checks.append([batch,dict(entries=len(entries),cases=len(cases),statuses=dict(C.Counter(c["status"] for c in cases)),spans=sum(len(c["links"]) for c in cases),claims=sum(len(x["claims"]) for x in ledger.values()),sources=len(source["sources"]),negative_key_shapes=dict(negative_shapes),negative_allowlist_errors=neg_errors,source_errors=source_errors)])

run("frozen-v1-catalog",v.validate_catalog,*v.material(Path(DESIGN))[:3])
inspect("pilot",PILOT,7678267779,DESIGN,"pilot-reference.json","pilot-context.json")
ancestry={}
for batch,sha,decision in pins:
    path="experiments/grammar-reference-authoring-"+batch.lower()
    in_base=subprocess.run(["git","merge-base","--is-ancestor",sha,BASE]).returncode==0
    ancestry[batch]={"ancestor":in_base,"base_file_blobs":{}}
    for name in ("batch.json","source-map.json","REPORT.md"):
        p=f"{path}/{name}"
        r=subprocess.run(["git","rev-parse","--verify",f"{BASE}:{p}"],capture_output=True,text=True)
        ancestry[batch]["base_file_blobs"][name]="absent" if r.returncode else "same" if r.stdout.strip()==blob(sha,p) else "different"
    inspect(batch,sha,decision,path,"batch.json","batch.json")

def collisions(data):
    bins=C.defaultdict(list)
    for loc,tx in data:
        bins[v.normalized(tx)].append(loc)
    exact=[{"locations":locs,"text_sha256":hashlib.sha256(key.encode()).hexdigest()} for key,locs in bins.items() if len(locs)>1]
    near=[]
    for (a,ls),(b,rs) in itertools.combinations(bins.items(),2):
        if min(len(a.split()),len(b.split()))<4 or min(len(a),len(b))/max(len(a),len(b))<.87:
            continue
        matcher=difflib.SequenceMatcher(None,a,b,autojunk=False)
        if matcher.quick_ratio()<.87: continue
        score=matcher.ratio()
        if score>=.87: near.append({"locations":[*ls,*rs],"ratio":round(score,4)})
    return {"count":len(data),"exact":exact,"near":near}

full,parts,spans,case_ids,omitted,usage=[],[],[],C.defaultdict(list),[],[]
accepted_entries, accepted_cases=[],[]
for batch,(entries,cases) in records.items():
    if batch != "pilot":
        accepted_entries.extend(entries)
        accepted_cases.extend(cases)
    for e in entries:
        if e["id"] not in launch: continue
        for field in ("example","contrast"):
            full.append((f'{batch}:{e["id"]}.{field}',e[field]["es"]))
        usage.append((f'{batch}:{e["id"]}.usage',v.normalized(e["usage"])))
    for c in cases:
        topics={l["topic"] for l in c["links"] if l.get("topic")}
        if topics and not topics&launch:
            omitted.append([batch,c["id"],sorted(topics)])
            continue
        loc=f'{batch}:{c["id"]}'
        case_ids[c["id"]].append(loc)
        full.append((loc,c["es"]))
        spans.extend((f"{loc}.links[{i}]",l["text"]) for i,l in enumerate(c["links"]))
for loc,s in full:
    parts.extend((f"{loc}.component[{i}]",t) for i,t in enumerate(re.split(r"(?<=[.!?;])\s+|\s+/\s+",s)) if t.strip())
inline=[]
for loc,es in full:
    key=v.normalized(es)
    if len(key.split())>=4:
        inline.extend([loc,ul] for ul,line in usage if re.search(r"(?<!\w)"+re.escape(key)+r"(?!\w)",line))
def aggregate(name, entries, cases):
    ledger={e["id"]:{"claims":[{"id":c["id"],"status":c["status"]} for c in maps[e["id"]][0]["claims"]]} for e in entries}
    run(name,v.validate_submission,entries,cases,byid,ledger,set(ledger))

aggregate("accepted-aggregate",accepted_entries,accepted_cases)
pilot_entries,pilot_cases=records["pilot"]
launch_pilot_entries=[e for e in pilot_entries if e["id"] in launch]
omit_pilot={case for batch,case,_ in omitted if batch=="pilot"}
launch_pilot_cases=[c for c in pilot_cases if c["id"] not in omit_pilot]
aggregate("launch-pilot-aggregate",launch_pilot_entries,launch_pilot_cases)
aggregate("launch-aggregate",accepted_entries+launch_pilot_entries,accepted_cases+launch_pilot_cases)
result=dict(base=BASE,catalog=CAT,queue_ids=[i["id"] for g in queue["groups"] for i in g["items"]],
    coverage=dict(catalog_articles=sum(t["entry_kind"]=="article" for t in byid.values()),launch=len(launch),
        accepted=sum(any(x["state"]=="accepted" for x in maps.get(t,[])) for t in launch),
        drafts=sum(any(x["state"]=="draft" for x in maps.get(t,[])) for t in launch),
        missing=sorted(launch-maps.keys()),extra=sorted(maps.keys()-launch)),
    provenance=maps,ancestry=ancestry,checks=checks,
    duplicate_topic_ids=[t for t,m in maps.items() if len(m)>1],
    catalog_shared_variant_ids={k:v for k,v in variants.items() if len(v)>1},
    duplicate_case_ids={k:v for k,v in case_ids.items() if len(v)>1},
    off_launch_cases=omitted,
    source_id_conflicts={k:[{"batch":b,"url":s["url"],"section":s["section"],"access":s["access"]} for b,s in rows] for k,rows in sources.items() if len({json.dumps(s,sort_keys=True) for _,s in rows})>1},
    uniqueness=dict(full=collisions(full),components=collisions(parts),spans=collisions(spans),inline_full_record_hits=inline))
json.dump(result,sys.stdout,ensure_ascii=False,indent=2)
print()
