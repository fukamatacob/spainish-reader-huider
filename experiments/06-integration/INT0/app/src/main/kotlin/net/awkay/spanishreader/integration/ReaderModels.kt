package net.awkay.spanishreader.integration

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.Block
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.poc05a.document.TocEntry

data class ReaderParagraph(
    val index: Int,
    val blockId: String,
    val text: String,
    /** Stored document this block belongs to; filled by the loader. */
    val documentId: String = "",
    /** Stored block ordinal, used by the canonical encounter sentence key. */
    val blockOrdinal: Int = index,
    /** Stored `block_text_hash`, so an encounter cannot claim a changed block. */
    val blockTextHash: String = "",
    val rich: Block? = null,
) {
    val isReadingAnchor: Boolean get() = text.isNotBlank() && rich?.type != net.awkay.spanishreader.poc05a.document.BlockType.THEMATIC_BREAK
}

data class ReaderDocument(
    val title: String,
    val paragraphs: List<ReaderParagraph>,
    val tokens: List<ReaderToken>,
    val navigation: List<RichNavigationEntry> = emptyList(),
) {
    private val tokensByParagraph: Map<Int, List<ReaderToken>> = tokens.groupBy { it.blockIndex }

    fun tokensIn(paragraphIndex: Int): List<ReaderToken> =
        tokensByParagraph[paragraphIndex].orEmpty()

    /**
     * Returns only a token whose own UTF-16 range contains [charOffset]. Whitespace and
     * punctuation must not snap to a nearby word; the Reader may additionally accept
     * offset - 1 only when the tap is inside that glyph's layout box.
     */
    fun tokenAt(paragraphIndex: Int, charOffset: Int): ReaderToken? =
        tokensIn(paragraphIndex).firstOrNull { charOffset in it.startUtf16 until it.endUtf16 }

    fun readableParagraph(index: Int): ReaderParagraph? =
        (index.coerceAtLeast(0) until paragraphs.size).firstNotNullOfOrNull { paragraphs[it].takeIf(ReaderParagraph::isReadingAnchor) }
            ?: ((index - 1).coerceAtMost(paragraphs.lastIndex) downTo 0).firstNotNullOfOrNull {
                paragraphs[it].takeIf(ReaderParagraph::isReadingAnchor)
            }

    fun paragraphForBlock(blockId: String): Int? =
        paragraphs.firstOrNull { it.blockId == blockId }?.index

    companion object {
        fun from(document: Document, blocks: List<net.awkay.spanishreader.integration.core.userdb.StoredBlock> = emptyList()): ReaderDocument {
            val rich = document.sourceKind in setOf(SourceKind.MARKDOWN, SourceKind.EPUB, SourceKind.FB2)
            val storedById = blocks.associateBy { it.blockId }
            val paragraphs = mutableListOf<ReaderParagraph>()
            val tokens = mutableListOf<ReaderToken>()
            document.chapters.flatMap { it.blocks }.forEachIndexed { index, block ->
                val stored = storedById[block.id]
                paragraphs += ReaderParagraph(
                    index = index,
                    blockId = block.id,
                    text = block.text,
                    documentId = stored?.documentId.orEmpty(),
                    blockOrdinal = stored?.ordinal ?: block.index,
                    blockTextHash = stored?.blockTextHash.orEmpty(),
                    rich = block.takeIf { rich },
                )
                ReaderTokenizer.tokenize(index, block.text).forEach { token ->
                    tokens += token.copy(index = tokens.size)
                }
            }
            val chapters = document.chapters.mapNotNull { chapter ->
                chapter.blocks.firstOrNull { it.text.isNotBlank() }?.let { chapter.id to it.id }
            }.toMap()
            val navigation = if (rich) buildList {
                fun addEntries(entries: List<TocEntry>, depth: Int) {
                    entries.forEach { entry ->
                        val blockId = entry.blockId ?: chapters[entry.chapterId]
                        if (blockId != null) add(RichNavigationEntry(entry.title, blockId, depth))
                        addEntries(entry.children, depth + 1)
                    }
                }
                addEntries(document.toc, 0)
                if (isEmpty() && document.chapters.size > 1) document.chapters.forEach { chapter ->
                    chapters[chapter.id]?.let { add(RichNavigationEntry(chapter.title, it, 0)) }
                }
            } else emptyList()
            return ReaderDocument(document.title, paragraphs, tokens, navigation)
        }
    }
}

data class ReaderSettings(
    val fontSizeSp: Float = 20f,
    val serif: Boolean = true,
)

/** True only when the three rectangles share one positive-area region. */
fun hasPositiveJointIntersection(a: Rect, b: Rect, c: Rect): Boolean {
    val left = maxOf(a.left, b.left, c.left)
    val right = minOf(a.right, b.right, c.right)
    val top = maxOf(a.top, b.top, c.top)
    val bottom = minOf(a.bottom, b.bottom, c.bottom)
    return right > left && bottom > top
}

/**
 * Converts bounds measured inside a window into screen coordinates.
 *
 * The Reader window is not always at the screen origin (split screen, freeform,
 * insets), while a popup is its own window and Compose reports its children in that
 * popup's window space. Adding the window origin is what puts both into the one
 * system the admission check compares.
 */
fun toScreen(bounds: Rect, windowOrigin: Offset): Rect = bounds.translate(windowOrigin)

/**
 * True only when the candidate shares a positive area with both the visible window
 * region and its own popup ancestor. All three rectangles must already be in screen
 * coordinates; a shared edge with no area does not count as displayed.
 */
fun isCandidateAdmitted(candidateOnScreen: Rect, windowOnScreen: Rect, popupOnScreen: Rect): Boolean =
    hasPositiveJointIntersection(candidateOnScreen, windowOnScreen, popupOnScreen)

data class ReadingAnchor(
    val paragraphIndex: Int,
    val blockId: String,
    val offsetInBlockUtf16: Int,
)

data class ParagraphScrollTarget(
    val index: Int,
    /** The viewport is in this paragraph, so the caller should use its line for scrollY. */
    val within: Boolean,
    /** The viewport is in a gap and this target's last line is the nearest text above. */
    val atEnd: Boolean,
)

/**
 * Resolves the paragraph adjacent to the top edge of the Reader viewport. A viewport
 * can sit in the gap between paragraphs, above the first one, or in the bottom spacer;
 * none of those cases may silently fall back to the first block at offset zero.
 *
 * When the viewport is in a gap, the nearest paragraph boundary wins. Choosing the
 * preceding paragraph's last line avoids the observed "next paragraph jumps to the
 * top" shift when the previous line was still visible at the top of the screen.
 */
fun paragraphTargetAtScroll(
    paragraphs: List<ReaderParagraph>,
    topOf: (Int) -> Float?,
    heightOf: (Int) -> Float?,
    scrollY: Float,
): ParagraphScrollTarget? {
    for (paragraph in paragraphs) {
        val top = topOf(paragraph.index) ?: continue
        val height = heightOf(paragraph.index) ?: continue
        if (scrollY >= top && scrollY <= top + height) {
            return ParagraphScrollTarget(paragraph.index, within = true, atEnd = false)
        }
    }

    val next = paragraphs.firstOrNull { paragraph ->
        val top = topOf(paragraph.index) ?: return@firstOrNull false
        top > scrollY
    }
    val previous = paragraphs.lastOrNull { paragraph ->
        val top = topOf(paragraph.index) ?: return@lastOrNull false
        val height = heightOf(paragraph.index) ?: return@lastOrNull false
        top + height <= scrollY
    }
    if (next == null && previous == null) return paragraphs.firstOrNull()
        ?.let { ParagraphScrollTarget(it.index, within = false, atEnd = false) }
    if (next == null) {
        return previous?.let { ParagraphScrollTarget(it.index, within = false, atEnd = true) }
    }
    if (previous == null) {
        return ParagraphScrollTarget(next.index, within = false, atEnd = false)
    }
    val previousBottom = (topOf(previous.index) ?: 0f) + (heightOf(previous.index) ?: 0f)
    val nextTop = topOf(next.index) ?: 0f
    return if (scrollY - previousBottom <= nextTop - scrollY) {
        ParagraphScrollTarget(previous.index, within = false, atEnd = true)
    } else {
        ParagraphScrollTarget(next.index, within = false, atEnd = false)
    }
}

data class TranslationEntry(
    val lemma: String,
    val partOfSpeech: String,
    val primary: String,
    val alternatives: List<String>,
    val candidates: List<net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate> = emptyList(),
)

sealed interface LookupUi {
    data object Idle : LookupUi
    data class Loading(val key: String) : LookupUi
    data class Success(
        val entry: TranslationEntry,
        val fromCache: Boolean,
        val sessionId: String,
        val displayVersion: Int,
    ) : LookupUi
    data class Multiple(
        val entry: TranslationEntry,
        val fromCache: Boolean,
        val sessionId: String,
        val displayVersion: Int,
    ) : LookupUi
    data class Missing(val key: String) : LookupUi
    data class Failure(val message: String) : LookupUi
}

enum class AiAction { CLARIFY, TRANSLATE, GRAMMAR }

sealed interface AiUi {
    data object Idle : AiUi
    data object Loading : AiUi
    data class Success(val clarification: String, val alternatives: List<String>) : AiUi
    data object GrammarLoading : AiUi
    data class Grammar(val analysis: net.awkay.spanishreader.poc05d.llm.TeachingGrammarResponse) : AiUi
    data class Error(val message: String, val action: AiAction) : AiUi
}
