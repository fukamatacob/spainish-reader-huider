#!/usr/bin/env python3
import hashlib, json, pathlib, sys, random, zipfile, re
P=pathlib.Path
ROOT=P(sys.argv[1]); OUT=P(sys.argv[2]); CORE=P(__file__).with_name('simalign_core.py')
def sha(b): return hashlib.sha256(b).hexdigest()
def canon(x): return json.dumps(x,ensure_ascii=False,sort_keys=True,separators=(',',':')).encode()
def require(x,msg):
    if not x: raise RuntimeError(msg)
def read(p,expected):
    b=p.read_bytes();require(sha(b)==expected, f'hash mismatch {p.name}');return b
def rows(b): return [json.loads(x) for x in b.splitlines()]
def index(seq,key):
    d={r[key]:r for r in seq};require(len(d)==len(seq)==120,'not unique 120 '+key);return d
def save(name,seq):
    b=b''.join(canon(x)+b'\n' for x in seq);(OUT/name).write_bytes(b);return sha(b)
require(sha(CORE.read_bytes())=='cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080','core mismatch')
import simalign_core as c
require(P(c.__file__).resolve()==CORE.resolve(),'core origin')
tech=ROOT/'tech/RUN1'; ref=ROOT/'ref'; ver=ROOT/'ver'
runner=ROOT/'src/A104R1F/executor-package/source/run_semdev.py'
read(runner,'565f75cae637bff52cae6b5c3ec1f6293ed42621181cd5c792125651978a4332')
records=rows(read(tech/'records.jsonl','bee7e5a5c5f87c709dc119123ce76f2fa5e8a2b4927cf203f0656549cbc01bd9'))
R=index(records,'case_id')
inputs=[{k:r[k] for k in ('case_id','sentence','tap')} for r in records]
require(sha(b''.join(canon(x)+b'\n' for x in inputs))=='bb1750fb5e4eaa8b839fc3ba377a2666b4747f99a416702e3f65c03706f68dd1','input aggregate mismatch')
def span_indices(r,span):
    s=c.parse_source_span(r['sentence'],span,'source')
    ix=c.overlapping_source_indices(r['alignment']['source_tokens'],s['start'],s['end'])
    require(any(c.is_lexical(r['alignment']['source_tokens'][i]['surface']) for i in ix),'no lexical token')
    return ix
def extract(r,ix):
    a=r['alignment']; target=r['mt']['mt_text']
    e=c.extract_target_span(target,a['target_tokens'],a['word_inter_pairs'],len(a['source_tokens']),ix)
    primary=None
    if e['status']=='OK':
        s=e['target_span'];primary=s['surface'];require(c.utf16_slice(target,s['start'],s['end'])==primary and primary.strip() and c.is_lexical(primary),'invalid primary')
    e['primary_translation']=primary
    return e
controls=[]
for r,i in zip(records,inputs):
    cid=r['case_id']; a=r['alignment']; mt=r['mt']; s=r['source_selection']['selected_span']
    require(sha(canon(i))==r['input_record_sha256'],cid+' input hash')
    require(c.sha256_text(r['sentence'])==r['sentence_sha256'] and c.model_input_sha256(r)==r['model_input_sha256'],cid+' model input hash')
    require(mt['status']=='OK' and mt['mt_provenance']=='bergamot_probe.translation',cid+' MT provenance')
    c.verify_frozen_mt(mt)
    require(c.tokenize(r['sentence'])==a['source_tokens'] and c.tokenize(mt['mt_text'])==a['target_tokens'],cid+' tokenization')
    require(sha(json.dumps(a['word_inter_pairs'],ensure_ascii=False,sort_keys=True,allow_nan=False).encode('utf-8'))==a['word_inter_pairs_sha256'],cid+' pair hash')
    ix=span_indices(r,s);require(ix==a['selected_source_indices'],cid+' source indices')
    e=extract(r,ix);require(e==r['extraction'],cid+' control extraction mismatch')
    controls.append({'case_id':cid,'input_record_sha256':r['input_record_sha256'],'source_span':s,'source_indices':ix,'extraction':e})
control_hash=save('control.jsonl',controls)
print('CONTROL_OK 120/120 sha256='+control_hash,flush=True)
# Oracle reference read only after the control result is frozen.
refs=rows(read(ref/'references-final.jsonl','f2e2f20aa620ee101a7c141b00da46c47b79d0f8f0e4edcbfaf0a400d7330612')); F=index(refs,'case_id')
read(ref/'RUBRIC-FINAL.md','b0782bc09bd246bb31c3175b839f3da9f6185537e75619974dc954c2ecec7970')
read(ref/'DENOMINATORS.json','9eb2833329e19c5255bb15f454b2698585c35ec9fd4c9f849898437a97e63eb7')
require(set(F)==set(R),'reference ids')
oracles=[]; views=[]
for r,control in zip(records,controls):
    cid=r['case_id'];f=F[cid]; span=f['oracle_unit_span'];tap=r['tap']
    require(f['input_record_sha256']==r['input_record_sha256'],cid+' ref input hash')
    require(span['start_utf16']<=tap['start_utf16']<tap['end_utf16']<=span['end_utf16'],cid+' oracle containment')
    ix=span_indices(r,span);e=extract(r,ix)
    changed=span!=control['source_span'] or e['status']!=control['extraction']['status'] or e['primary_translation']!=control['extraction']['primary_translation']
    oracles.append({'case_id':cid,'input_record_sha256':r['input_record_sha256'],'reference_record_sha256':sha(canon(f)),'source_span':span,'source_indices':ix,'extraction':e,'needs_semantic_rescore':changed})
    if changed:
        views.append({'case_id':cid,'sentence':r['sentence'],'tap':tap,'selected_unit':span['surface'],'status':e['status'],'primary_translation':e['primary_translation'],'reference':{k:f[k] for k in ('direct_equivalent','contextual_sense','acceptable_english_examples','semantic_constraints','ambiguity_or_non_equivalence_reason')}})
# Fixed seed and opaque IDs, no baseline results or technical diagnostics in scoring view.
random.Random('RH-ORACLE-SPAN-REPLAY-01').shuffle(views)
maprows=[]
for n,v in enumerate(views,1):
    cid=v.pop('case_id');v['opaque_id']=f'OR-{n:03}';maprows.append({'opaque_id':v['opaque_id'],'case_id':cid})
print('ORACLE_SEALED',save('oracle.jsonl',oracles),flush=True)
print('VIEW_SEALED',save('rescore-view.jsonl',views),'count',len(views),flush=True)
save('rescore-mapping.jsonl',maprows)
