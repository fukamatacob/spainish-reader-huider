import json, hashlib, pathlib, sys, collections as C
root=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);tech=root/'tech/RUN1';ref=root/'ref';ver=root/'ver'
def h(b):return hashlib.sha256(b).hexdigest()
def canon(x):return json.dumps(x,ensure_ascii=False,sort_keys=True,separators=(',',':')).encode()
def rows(p):return list(map(json.loads,p.read_text().splitlines()))
def idx(p,key='case_id'):
    a=rows(p);d={x[key]:x for x in a};assert len(d)==len(a);return d
def check(p,s):assert h(p.read_bytes())==s,(p,s)
check(ver/'verdicts.jsonl','843ae95635268bd4bf9b16595deb433f393d8a54cfdb9944db2d97e7ed6ca2ec')
check(tech/'scoring/private-mapping.json','830fbf688672aaabc9bff4741910fcd1d2666720a0416f0aea9169d90e8cdc7b')
check(tech/'scoring/scoring-view.jsonl','d8b9b3e74f0ccfa67796f79cc63fffbca73433f25e0b9b36c7210715e9aa7907')
seal=json.loads((out/'RESCORE-SEAL.json').read_text());check(out/'rescore-verdicts.jsonl',seal['verdicts_sha256']);check(out/'rescore-view.jsonl',seal['view_sha256']);check(out/'oracle.jsonl',seal['oracle_sha256'])
R=idx(tech/'records.jsonl'); F=idx(ref/'references-final.jsonl'); V=idx(ver/'verdicts.jsonl'); M=idx(tech/'scoring/private-mapping.json'); views=idx(tech/'scoring/scoring-view.jsonl','opaque_id'); A=idx(out/'control.jsonl'); B=idx(out/'oracle.jsonl'); newv=idx(out/'rescore-verdicts.jsonl','opaque_id'); newview=idx(out/'rescore-view.jsonl','opaque_id'); newmap=idx(out/'rescore-mapping.jsonl');assert len(R)==120 and set(R)==set(F)==set(V)==set(M)==set(A)==set(B);assert set(views)=={m['opaque_id'] for m in M.values()};assert set(newv)==set(newview)=={m['opaque_id'] for m in newmap.values()};assert set(newmap)=={cid for cid,b in B.items() if b['needs_semantic_rescore']}
for oid,v in newv.items():assert v['view_record_sha256']==h(canon(newview[oid]))
result=[]
for cid,r in R.items():
    a,b,f,v=A[cid],B[cid],F[cid],V[cid]; view=views[M[cid]['opaque_id']]; assert v['opaque_id']==M[cid]['opaque_id'] and v['view_record_sha256']==h(canon(view)) and v['reference_record_sha256']==h(canon(f)) and v['input_record_sha256']==f['input_record_sha256']==r['input_record_sha256'];assert view['sentence']==r['sentence'] and view['tap']==r['tap'] and view['selected_unit']==a['source_span']['surface'] and view['primary_translation']==a['extraction']['primary_translation']==v['primary_translation'] and view['status']==a['extraction']['status']==v['status'] and v['selected_unit']==view['selected_unit'];assert v['direct_equivalent']==f['direct_equivalent'];
    if cid in newmap:
        oid=newmap[cid]['opaque_id'];nv=newv[oid];w=newview[oid];assert w['sentence']==r['sentence'] and w['tap']==r['tap'] and w['selected_unit']==b['source_span']['surface'] and w['status']==b['extraction']['status'] and w['primary_translation']==b['extraction']['primary_translation']
        vv=nv['verdict'];reason=nv['rationale']
    else:
        assert a['source_span']==b['source_span'] and a['extraction']==b['extraction'];vv=v['verdict'];reason=v['rationale']
    i=int(cid.split('-')[1]); stratum=('ordinary' if i<=80 else 'ADP/SCONJ/CCONJ' if i<=90 else 'AUX/PRON' if i<=100 else 'MWT_VERB_AUX_PRON' if i<=110 else 'fixed/compound')
    result.append(dict(case_id=cid,direct_equivalent=f['direct_equivalent'],stratum=stratum,baseline_verdict=v['verdict'],oracle_verdict=vv,oracle_rationale=reason,rescored=cid in newmap,baseline_boundary_exact=a['source_span']==f['oracle_unit_span'],oracle_boundary_exact=b['source_span']==f['oracle_unit_span'],indices_changed=a['source_indices']!=b['source_indices'],translation_changed=a['extraction']['primary_translation']!=b['extraction']['primary_translation'],status_changed=a['extraction']['status']!=b['extraction']['status'],baseline_status=a['extraction']['status'],oracle_status=b['extraction']['status'],baseline_reason=a['extraction']['abstention_reason'],oracle_reason=b['extraction']['abstention_reason']))
Y=[r for r in result if r['direct_equivalent']=='YES'];assert len(Y)==114
assert C.Counter(r['direct_equivalent'] for r in result)=={'YES':114,'NO':5,'AMBIGUOUS':1}
assert C.Counter(r['baseline_verdict'] for r in Y)=={'CORRECT':78,'PARTIAL':8,'INCORRECT':7,'ABSTAIN':21}
assert sum(r['baseline_boundary_exact'] for r in Y)==98 and sum(r['baseline_boundary_exact'] for r in result)==103
assert sum(r['baseline_verdict']!='CORRECT' and not r['baseline_boundary_exact'] for r in Y)==12
D=json.loads((ref/'DENOMINATORS.json').read_text());assert C.Counter(r['stratum'] for r in Y)=={k:v['YES'] for k,v in D['by_stratum'].items()}
def met(seq,key):
 c=C.Counter(r[key+'_verdict'] for r in seq);n=len(seq);delivered=sum(c[x] for x in ['CORRECT','PARTIAL','INCORRECT']);return dict(n=n,counts=dict(c),correct=c['CORRECT'],delivered=delivered,strict=c['CORRECT']/n,coverage=delivered/n,selective=c['CORRECT']/delivered if delivered else None)
def matrix(seq):return {a:dict(C.Counter(r['oracle_verdict'] for r in seq if r['baseline_verdict']==a)) for a in sorted(set(r['baseline_verdict'] for r in seq))}
def trans(seq):return {'gains':sum(r['baseline_verdict']!='CORRECT' and r['oracle_verdict']=='CORRECT' for r in seq),'regressions':sum(r['baseline_verdict']=='CORRECT' and r['oracle_verdict']!='CORRECT' for r in seq),'abstain_resolved':sum(r['baseline_verdict']=='ABSTAIN' and r['oracle_verdict']!='ABSTAIN' for r in seq),'new_abstain':sum(r['baseline_verdict']!='ABSTAIN' and r['oracle_verdict']=='ABSTAIN' for r in seq)}
metrics={'baseline':met(Y,'baseline'),'oracle':met(Y,'oracle'),'matrix':matrix(Y),'transitions':trans(Y),'all_technical_status':{k:dict(C.Counter(r[k+'_status'] for r in result)) for k in ['baseline','oracle']},'strata':{k:{m:met([r for r in Y if r['stratum']==k],m) for m in ['baseline','oracle']} for k in D['by_stratum']},'enrichment':{m:met([r for r in Y if r['stratum']!='ordinary'],m) for m in ['baseline','oracle']},'non_yes':{k:matrix([r for r in result if r['direct_equivalent']==k]) for k in ['NO','AMBIGUOUS']},'boundary':{k:{'all':sum(r[k+'_boundary_exact'] for r in result),'yes':sum(r[k+'_boundary_exact'] for r in Y)} for k in ['baseline','oracle']},'changed':{k:sum(r[k] for r in result) for k in ['rescored','indices_changed','translation_changed','status_changed']},'wrong_boundary_yes':{'n':sum(not r['baseline_boundary_exact'] for r in Y),'same_primary_and_status':sum(not r['baseline_boundary_exact'] and not r['translation_changed'] and not r['status_changed'] for r in Y)},'oracle_abstention_reasons_yes':dict(C.Counter(r['oracle_reason'] for r in Y if r['oracle_status']=='ABSTAIN'))}
(out/'paired-verdicts.jsonl').write_bytes(b''.join(canon(x)+b'\n' for x in result));(out/'metrics.json').write_text(json.dumps(metrics,ensure_ascii=False,indent=2,sort_keys=True)+'\n');print(json.dumps(metrics,ensure_ascii=False,indent=2));print('CHANGED CASES (private):');
for r in result:
 if r['rescored']:
  cid=r['case_id'];print(cid,r['direct_equivalent'],r['baseline_verdict'],'->',r['oracle_verdict'],repr(A[cid]['source_span']['surface']),'=>',repr(B[cid]['source_span']['surface']),repr(A[cid]['extraction']['primary_translation']),'->',repr(B[cid]['extraction']['primary_translation']),r['oracle_reason'])
