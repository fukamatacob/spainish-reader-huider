# ORACLE-SPAN-REPLAY-01 — accepted with limitations

Owner decision 2026-12-03: retain U-LONGEST; close #119–120; do not promote D1–D3. GitHub is the primary research exchange. SEMDEV is development, not blind holdout. This public repository contains derived diagnostics only; underlying news-text redistribution rights remain unresolved (#99), so sentence/MT text and raw text-bearing archives are not uploaded. No credentials or blind holdout.

## Frozen identities
H 2cd640810fa6f1552f3e43ba5aae07af2b2d54cb; accepted local runner R1 e2912c97399ad03a23100266e866ee8054c91fb0, tree b1e881e412e88eaeb43429f2dc8d2ec2913bcc12.
- TECHNICAL-EVIDENCE archive f2364b7dcc0b62e9ba00c25cea515f70fcaff37c12748425bb0ac24db0e0fbd5 (49098017 B)
- SEMDEV-B-TL-ADJUDICATED archive 1b4393c5162475182a8b0ed02678729096d3c35dd3c8397046cdd12bc22ba7b4
- VERDICTS-SEALED archive 57062f618fa2b0d1e9690476eca3f3af079ada7f71ae94cf430a12dbe0b4b624
- STAGE-A-R1-FINAL archive 396f80100dcde1dd2032a6d62bc15244a7388f5c8ac0d1c7804f4f198f75de0a
- records.jsonl bee7e5a5c5f87c709dc119123ce76f2fa5e8a2b4927cf203f0656549cbc01bd9
- references-final.jsonl f2e2f20aa620ee101a7c141b00da46c47b79d0f8f0e4edcbfaf0a400d7330612
- rubric b0782bc09bd246bb31c3175b839f3da9f6185537e75619974dc954c2ecec7970
- extractor cae79b3120b5dc0e2490993cb8d633549187f3d057bf90f411046900a548d080, blob 858459545fafbc73e73dec6f0508c423227c177e
- runner 565f75cae637bff52cae6b5c3ec1f6293ed42621181cd5c792125651978a4332
- original result archive ORACLE-SPAN-REPLAY-01-PRIVATE.tar.gz, 54864 B, 40435c84c836e2d7be8c5c4f5e7e24dff75d91b3f68b82f9f4c75190f73167d2. 23/23 manifest verified. Keep original bytes unchanged in existing private storage.

## Protocol
Four original archives, 188/188 outer sums verified in prior TL review. Control 120/120 full extraction equality. Replace only selected source indices with frozen oracle span indices. Same saved MT, tokenization, mutual ArgMax word links and original extractor. All 120 replayed; 17 changed source spans rescored, 103 unchanged verdicts retained. 14 changed designated primary, eight changed technical status. No MT/ONNX calls. Original result archive contains actual scripts and raw evidence; this Markdown is a readable derived report, not replacement of original files.

## Results
| YES N114 | Baseline | Oracle |
|---|---:|---:|
| CORRECT |78|83|
| PARTIAL |8|7|
| INCORRECT |7|5|
| ABSTAIN |21|19|
| ERROR/MISSING |0|0|
| Strict |68.42%|72.81%|
| Coverage |93/114|95/114|
| Selective |78/93|83/95|
| Exact source boundary |98/114|114/114|

Transitions (rows baseline, columns oracle CORRECT/PARTIAL/INCORRECT/ABSTAIN):
CORRECT 77/0/0/1; PARTIAL 1/7/0/0; INCORRECT 2/0/3/2; ABSTAIN 3/0/2/16.
6 gains, 1 regression, net +5/114 (+4.39 pp). Ordinary 58/75 ->59/75; enrichment 20/39 ->24/39; ADP/SCONJ/CCONJ 6/10 ->7/10; AUX/PRON 4/9 ->5/9; MWT_VERB_AUX_PRON 5/10 ->5/10; fixed/compound 5/10 ->7/10. NO5 unchanged (2 appropriate nontranslation, 3 unsupported gloss); AMBIGUOUS1 unjustified selection. All technical 97 OK/23 ABSTAIN ->99 OK/21 ABSTAIN. Residual 31 YES: 19 abstain (14 no links, 1 punctuation-only, 4 discontinuous), 7 partial, 5 incorrect. Source-boundary improvement is not a production method.

## Limitations
AI adjudicated development, no human or fresh holdout. Known method, aggregate exposure and one previous verdict exposed; not fully blind. Prior preflight serialization error stopped before extraction; corrected only digest format. Python/regex differ from Mac but exact 120 control matches. Strata from sequential IDs and frozen counts; original selection manifest not reopened during oracle replay. #104 historical evidence limitations remain. No release gate change. See #99 and #104 for provenance; #105/#117–120 for earlier diagnostic decisions. Source corpus UD Spanish-AnCora r2.17 f503b2dfb4bca0a4224668ca31a24f5b9092bd63, CC BY 4.0 treebank, Taulé, Martí, Recasens (2008), AnCora: Multilevel Annotated Corpora for Catalan and Spanish, LREC. Underlying news rights not established; no full text redistribution here.
