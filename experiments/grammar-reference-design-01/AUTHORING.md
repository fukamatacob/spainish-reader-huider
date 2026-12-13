# Contract v1 and batch instructions

This version is a research interchange format in UTF-8 JSON. It defines
author/reviewer boundaries and leaves product storage, retrieval and UI open.

## Inputs and outputs

TL freezes `catalog.json`, `source-map.json`, `batches.json` and this rubric
by commit. A worker gets exactly one batch entry with its topic subset,
source entries and claim ledger, plus the minimal neighboring topic IDs needed
for contrasts. Send original paraphrased claim notes and URLs. Keep PCIC HTML,
complete derivative inventories, verbatim third-party examples and closed sets
outside batch inputs. Use only a permitted provider route after GO. Do not send
a user's reading text.

Return one JSON object with `version: 1`, `batch_id`, `entries` and `cases`.
Types and examples are in the two pilot JSON files. Return unresolved material
claims separately to the coordinator as `topic ID / claim ID / proposed wording /
evidence and reason / requested decision`. Hold that topic and the affected
batch rather than filling gaps or uploading other sources. Supported statements
should not depend on a held claim.

- **Entry**: immutable topic `id`; `pattern`; `function` connecting form to
  interpretation; `usage` (material conditions and limits); `example` and
  `contrast` with original `es` and `en`, and `contrast.distinction`;
  `claim_ids` covering the non-held claims in that topic's map; `uncertainty`
  for actual boundaries; `regional_scope` only with evidence. Related topic
  edges live in the catalog. Keep a single accessible substantive explanation
  in English. A topic can occur at any reading level.
- **Case**: development ID, original `es`, idiomatic `en`, sentence-specific
  `explanation`, `status`, and one or more `links`. Link offsets are
  half-open Unicode code point indices on the exact `es` string, with literal
  `text`, topic and claim IDs. Independent support checks follow those IDs.
  `role: contrast` marks a deliberately non-target counterpart inside an
  otherwise linked comparison. `multiple` means several applicable topics.
  `ambiguous` has at least two distinct `readings` and keeps the decision
  open. `negative` records a focus span without a topic, meaning negative for
  the target topic only. No topic may pass with only negative, contrast or
  ambiguous cases.
- **Source map**: `supported` means the cited passage directly supports the
  proposition. `inference` is a constrained application of stated findings;
  a reviewer must validate the inference. `unverified` stays out of
  reference/occurrence claims and has an explicit hold reason. A source
  marked `index` or `unavailable` cannot substantiate a claim.
- **IDs and relations**: retain the ID across wording revisions. A material
  split keeps an explicit migration proposal for TL and never silently reuses
  one ID for two scopes. `narrower-than` is directed; `contrast` and `related`
  are edges and need no mirrored rows. PCIC pointers track source coverage,
  independent of concept namespaces and CEFR metadata.

## Worker prompt

> Work only on the supplied batch IDs. For each, connect the actual Spanish
> form to the meaning a person needs when reading, in one accessible English
> explanation. Preserve the named contrast and limits. Write new Spanish
> examples and faithful English translations. Do not invent completion,
> ownership, gender of an unknown referent, intent, or agency. Preserve
> explicit gender in the explanation when English leaves it unmarked. Do not
> assign a region without an approved source claim. Generate a linked case for
> each topic and the requested difficult controls within the batch's case
> range. Address split/merge issues by reporting them; keep the topic IDs
> unchanged. Report unsupported points to the coordinator and omit them from
> explanatory text. Return the v1 JSON envelope only for completed topics;
> send unresolved flags separately.

## Ordered production gate

1. **Prepare** (Codex/TL): verify and freeze the claim ledger, split/merge
   boundaries and discriminating contrasts. Every first-tranche topic has an
   exact source packet. Use batch focus plus the existing pilot to select one
   negative or ambiguity case where natural; never assign an artificial ambiguity.
2. **Draft** (DeepSeek, after authorization): original prose, examples,
   translations, links and offsets from the fixed packet. No new topic design,
   unsupervised source hunting or decision about blocked claims.
3. **Check** (deterministic):
   `python3 validate.py --batch B01 --submission path/to/batch.json`.
   Examine exact set, required fields, literal spans, duplicate text, links,
   evidence IDs, appropriate states. Structural PASS cannot verify authorship,
   grammatical support, or translation.
4. **Review independently** (linguist/TL): for every entry and contextual case,
   mark **accept unchanged**, **minor editorial correction**, **substantive
   correction**, or **reject/unresolved**. Read the actual cited passage,
   mark directly supported vs inference, then match the reference claim to the
   example. Check form, meaning, constraints, contrast, idiomatic bilingual
   text, dialect and occurrence scope. An erroneous rule or translation,
   unsupported source, missing essential contrast or premature disambiguation
   is substantive. Record item/claim IDs, excerpt location (no copied prose
   required), evidence verdict, correction and disposition.
5. **Correct only affected items**. Use DeepSeek for mechanical edits under
   reviewed constraints. Route inconsistent sources, new semantic splits,
   regional generalizations, and any correction that changes interpretation
   to TL/Codex. Retain revision provenance and prior verdict. Run structural
   checks again and independently review changed claims and cases. No item
   with unresolved substantive error enters the approved reference.
6. **Approve** (TL only): approve the exact batch and source-map revision,
   defer remaining claims explicitly, and record a change-triggered
   maintenance path. Production integration and runtime evaluation are separate.

Plan B01–B04 in `batches.json` is a candidate first wave. B01 was exercised
locally using pilot entries in the exact submission envelope. No batch has
been sent to a provider. Compare independent review burden on B01 before
scheduling B02–B04.
