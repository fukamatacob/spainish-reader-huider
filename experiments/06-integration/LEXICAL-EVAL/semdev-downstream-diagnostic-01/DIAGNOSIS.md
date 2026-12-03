# SEMDEV-DOWNSTREAM-DIAGNOSTIC-01 — TL diagnosis

Status COMPLETE / ACCEPTED WITH LIMITATIONS. Source: accepted ORACLE-SPAN-REPLAY-01, frozen #99/#104. All 31 residual non-CORRECT YES examined against actual source, saved Bergamot, frozen reference, oracle source indices and saved word pairs. No new model calls, no edits to matcher/extractor. One deterministic diagnostic run reproduced all 31 oracle extraction objects with original extractor and ran 12 explicitly synthetic reference-link interventions (not model outputs). Linguistic annotation is TL/AI, not blind or human validated. Existing verdicts unchanged. This is post hoc development diagnosis, not generalized causal accuracy.

## Contract
OVERT = contextual equivalent available as a contiguous complete token span in actual saved MT. OVERT_SPLIT = overt realization with lexical gaps outside intended unit; no safe exact contiguous span assumed. RECAST = adequate local source meaning realized via syntax/compound/zero/fused morphology, no separate acceptable token span. MT_DEFECT = locally inadequate lexical translation relative to frozen reference, including malformed lexical form; not a claim about whole sentence quality. UNCERTAIN = attribution unresolved. Target reference indices were manually annotated from actual text and frozen meaning; stored outputs/links were visible during review. Existing links tested by source-unit union. A missing target index is an observed alignment coverage deficit, not proof the aligner alone can recover it safely. Synthetic reference links replace the selected target endpoints and call the unchanged extractor; they cannot be used as candidate output or demonstrate semantic improvement of an algorithm.

| Class | Count |
|---|---:|
| OVERT |10|
| RECAST |10|
| MT_DEFECT |6|
| OVERT_SPLIT |2|
| UNCERTAIN |3|

OVERT 10: 4 no links, 4 incomplete links, 2 internal gaps; all 10 exact reference target envelopes returned OK using synthetic reference links. OVERT_SPLIT 2: both still ABSTAIN/DISCONTIGUOUS_TARGET_ALIGNMENT with synthetic exact reference links. No observed case with complete correct contiguous target links and an independently demonstrated pure extraction failure. Extractor's conservative gap policy contributes to two OVERT failures, but relaxing it alone cannot repair all gaps, and one split case crosses an external negation.

## Case-level derived evidence (no sentence/MT text)
IDs are SD01 suffixes; source and target indices zero-based. '-' means no asserted independent target span. Actual = saved links from oracle source union. Evidence is derived from source records, not raw corpus distribution.

| ID | Class | Ref target indices | Actual target indices | Diagnosis |
|---|---|---|---|---|
|0001|RECAST|-|-|Calendar relation juxtaposition|
|0015|OVERT|23|-|Finite perfect auxiliary preserves anteriority; contextual inflection|
|0023|MT_DEFECT|-|25|Unestablished possessive gender per frozen reference|
|0024|OVERT|27,28|27|Financial-crime term incomplete|
|0026|RECAST|-|-|Nominal compound, relation/article omitted|
|0028|OVERT|8,9|9|Manner expression missing first word|
|0034|RECAST|-|-|Natural bare nominal|
|0038|UNCERTAIN|-|20|Literal adjective may have appropriate/due sense; awkward, attribution uncertain|
|0046|MT_DEFECT|-|15|Nationality conveyed but malformed English person noun|
|0051|MT_DEFECT|-|22,24|Temporal contrast lost; gap repair not sufficient|
|0055|RECAST|-|-|Natural generic bare plural|
|0059|OVERT_SPLIT|2,4,5|5|Conditional obligation separated by external adverb; envelope acceptability uncertain|
|0061|OVERT|28,29,30|30|Prospective passive modifier; contextual natural realization|
|0067|MT_DEFECT|-|18|Taxonomic sense instead of figurative standing|
|0068|OVERT|12|-|Object pronoun present|
|0070|RECAST|-|8|Direct quotation instead of complementizer; punctuation-only|
|0082|RECAST|-|-|Membership expressed as nominal compound|
|0084|RECAST|-|-|Material relation expressed as nominal compound|
|0090|RECAST|-|-|Optional complementizer omitted|
|0093|OVERT|2|-|Object pronoun present|
|0094|MT_DEFECT|-|-|Object role becomes intransitive subject|
|0095|RECAST|-|-|Positive modal fused with external negation; no independent token|
|0096|OVERT_SPLIT|25,27,28,29|25,27,28|External negation inside target envelope|
|0101|UNCERTAIN|-|21|Theft victim implied by context but not explicitly attached; adequacy uncertain|
|0103|OVERT|39,40|-|Finite passive approval equivalent|
|0105|RECAST|-|-|Numerical endpoint encoded without separate reaching verb|
|0106|OVERT|4,5|5|Inchoative expression incomplete|
|0108|UNCERTAIN|-|20,21|Incomplete supply construction; contextual food makes sense inferable|
|0114|OVERT|0,1,2|0,2|Missing interior token|
|0116|MT_DEFECT|-|6,7|Exclusive just instead of emphatic negative inclusion|
|0117|OVERT|31,32,33,34,35|31,32,35|Missing interior tokens|

## Decision
Retain U-LONGEST and original extractor. Prioritize alignment recall at fixed MT with existing saved vectors; #102 E02 free-free recovery rejected for technical regression, #97 minimal phrase envelope not promoted; do not repeat or relax blanket gaps. Ten contiguous OVERT cases are a conditional opportunity (+10/114 if all correct and no regression, from oracle 83 to 93). Ten RECAST require another architecture (dictionary/contextual grammatical fallback), not forced alignment. MT defects and uncertain cases do not justify a model replacement now. OVERT_SPLIT needs separate representational design, deferred. SEMDEV is exposed development, no holdout claim; compare future candidate on actual U-LONGEST and all cases, oracle branch diagnostic only. No product gate change. 
