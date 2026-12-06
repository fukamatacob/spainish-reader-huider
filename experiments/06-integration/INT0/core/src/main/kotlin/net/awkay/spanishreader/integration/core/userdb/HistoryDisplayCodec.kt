package net.awkay.spanishreader.integration.core.userdb

import net.awkay.spanishreader.integration.core.language.contract.DictionarySenseRef
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import org.json.JSONArray
import org.json.JSONObject

/** Version 1 stores bounded slices, with source offsets block-local and target offsets target-local. */
internal object HistoryDisplayCodec {
    const val VERSION = 1

    fun binding(request: LexicalLookupRequest): String = occurrence(request).apply {
        put("contextStart", request.contextStartInBlock)
        put("context", request.contextText)
        put("requestKind", request.kind.name)
        put("tap", request.originalTapUtf16)
        put("hint", request.tokenHint?.json())
        put("selection", request.selectedSpan?.json())
    }.toString()

    fun occurrenceKey(request: LexicalLookupRequest, display: HistoryDisplay): String = occurrence(request).apply {
        put("kind", checkNotNull(display.detectedKind).name)
        put("segments", display.sourceSegments.json())
    }.toString()

    private fun occurrence(request: LexicalLookupRequest) = JSONObject().apply {
        put("contentHash", request.contentHash)
        put("model", request.documentModelVersion)
        put("documentId", request.documentId)
        put("revision", request.blocksRevision)
        put("blockId", request.blockId)
        put("blockHash", request.blockTextHash)
        put("sourceLanguage", request.sourceLanguageTag)
        put("targetLanguage", request.targetLanguageTag)
    }

    fun evidence(display: HistoryDisplay, legacyProjection: LookupAcknowledgement?): String = JSONObject().apply {
        if (display.part == HistoryDisplayPart.DICTIONARY) {
            put("legacyProjection", legacyProjection?.let { ack ->
                JSONObject().put("id", ack.sessionId).put("payload", CanonicalHash.displayPayload(
                    listOf(ack.displayPayloadHash(), ack.contextSentence, ack.resultSource.name,
                        ack.trigger.name, ack.occurredAt.toString()) + ack.candidates.map { it.candidate.normalizedLemma },
                ))
            } ?: JSONObject.NULL)
        }
        put("segments", display.sourceSegments.json())
        put("partSelection", display.partSelection.name)
        put("slot", display.slot)
        put("provenance", display.provenance.json())
        put("partProvenance", display.partProvenance.json())
        put("detectedKind", display.detectedKind?.name)
        put("detectedForm", display.detectedForm)
        put("detection", display.detectionProvenance?.json())
        put("sense", display.dictionaryRef?.json())
        put("target", display.targetEvidence?.json { value ->
            put("text", value.targetText)
            put("hash", value.targetTextHash)
            put("segments", value.segments.json())
        })
        put("morphology", display.morphology?.json { analyses ->
            put("analyses", JSONArray(analyses.map { analysis ->
                JSONObject().put("lemma", analysis.lemma).put("pos", analysis.pos)
                    .put("features", JSONObject(analysis.features.toSortedMap()))
                    .put("span", analysis.sourceSpan?.json())
            }))
        })
        put("multiword", display.multiword?.json { value ->
            put("canonical", value.canonicalForm)
            put("segments", value.sourceSegments.json())
        })
        display.engine?.let { engine ->
            put("engine", JSONObject().apply {
                put("implementation", engine.implementation)
                put("version", engine.implementationVersion)
                put("generation", engine.resourceGeneration)
                put("legacyVersion", engine.legacyVersion)
            })
        }
        when (val disposition = display.disposition) {
            is LexicalDisposition.Ambiguous -> put("reason", disposition.reason)
            is LexicalDisposition.Abstain -> put("issue", disposition.issue.json())
            is LexicalDisposition.Error -> put("issue", disposition.issue.json())
            LexicalDisposition.Selected -> Unit
        }
    }.toString()

    fun disposition(value: LexicalDisposition): String = when (value) {
        LexicalDisposition.Selected -> "SELECTED"
        is LexicalDisposition.Ambiguous -> "AMBIGUOUS"
        is LexicalDisposition.Abstain -> "ABSTAIN"
        is LexicalDisposition.Error -> "ERROR"
    }

    fun sourceSegments(encoded: String): List<LexicalSpan> {
        val array = JSONObject(encoded).getJSONArray("segments")
        return (0 until array.length()).map { array.getJSONObject(it).span() }
    }

    fun requestSpans(encoded: String): List<LexicalSpan> {
        val value = JSONObject(encoded)
        val context = value.getString("context")
        val start = value.getInt("contextStart")
        return listOfNotNull(
            LexicalSpan(start, start + context.length, context),
            value.optJSONObject("hint")?.span(),
            value.optJSONObject("selection")?.span(),
        )
    }

    private fun List<LexicalSpan>.json() = JSONArray(map { it.json() })
    private fun LexicalSpan.json() = JSONObject().put("start", startUtf16).put("end", endUtf16).put("text", surface)
    private fun JSONObject.span() = LexicalSpan(getInt("start"), getInt("end"), getString("text"))
    private fun LexicalIssue.json() = JSONObject().put("code", code.name).put("detail", detail).put("retryable", retryable)
    private fun DictionarySenseRef.json() = JSONObject().put("namespace", namespace).put("id", opaqueId)
        .put("version", resourceVersion).put("kind", kind.name)

    private fun LexicalProvenance.json() = JSONObject().put("role", role.name)
        .put("implementation", implementation).put("version", implementationVersion)
        .put("resource", resource?.let { JSONObject().put("id", it.id).put("version", it.version) })

    private fun <T> LexicalPart<T>.json(write: JSONObject.(T) -> Unit): JSONObject = when (this) {
        is LexicalPart.Available -> JSONObject().put("provenance", provenance.json()).apply {
            write(value)
        }
        is LexicalPart.Absent -> JSONObject().put("absence", reason.name).put("provenance", provenance?.json())
    }
}
