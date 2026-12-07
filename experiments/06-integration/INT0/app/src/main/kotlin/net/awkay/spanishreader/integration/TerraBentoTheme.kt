package net.awkay.spanishreader.integration

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ReaderColors {
    val paper = Color(0xFFF8F3EB)
    val clay = Color(0xFFEDE3D7)
    val terracotta = Color(0xFFDCC0AD)
    val burntOrange = Color(0xFFA94E23)
    val orangeTint = Color(0xFFF2D8C1)
    val ink = Color(0xFF342C26)
    val inkMuted = Color(0xFF786B61)
    val outline = Color(0xFFD9CBBB)
    val floating = Color(0xFFFFFDF9)
    val focus = Color(0xFFBFD9F3)
    val learningHigh = Color(0xFFF3E7BC)
    val learningMid = Color(0xFFF6EDCF)
    val learningLow = Color(0xFFF8F2DE)
    val progressTrack = Color(0xFFDCD1C3)
    val error = Color(0xFF8A3A2A)

    /** Approved Terra Bento surface for the Continue reading card. */
    val continueSurface = Color(0xFFE9DBCD)
}

/**
 * Bundled Terra Bento typefaces.
 *
 * Both families ship as static instance TTF files that were instanced from the
 * official OFL variable fonts published by Google Fonts. Licenses are kept in
 * `assets/licenses/` and travel with the APK.
 */
object ReaderFonts {
    /** UI, buttons, popover, labels and metadata. Manrope, OFL 1.1. */
    val ui = FontFamily(
        Font(R.font.manrope_regular, FontWeight.Normal, FontStyle.Normal),
        Font(R.font.manrope_medium, FontWeight.Medium, FontStyle.Normal),
        Font(R.font.manrope_semibold, FontWeight.SemiBold, FontStyle.Normal),
        Font(R.font.manrope_bold, FontWeight.Bold, FontStyle.Normal),
    )

    /** Book text and book headlines. Literata, OFL 1.1. */
    val book = FontFamily(
        Font(R.font.literata_regular, FontWeight.Normal, FontStyle.Normal),
        Font(R.font.literata_semibold, FontWeight.SemiBold, FontStyle.Normal),
    )

    /**
     * Aa Serif/Sans keeps its meaning for the reader body: serif is Literata, and
     * the sans alternative is Manrope, so both choices are real bundled families.
     */
    fun reader(serif: Boolean): FontFamily = if (serif) book else ui
}

private val LightColors = lightColorScheme(
    primary = ReaderColors.burntOrange,
    onPrimary = Color.White,
    primaryContainer = ReaderColors.orangeTint,
    onPrimaryContainer = ReaderColors.burntOrange,
    background = ReaderColors.paper,
    onBackground = ReaderColors.ink,
    surface = ReaderColors.floating,
    onSurface = ReaderColors.ink,
    surfaceVariant = ReaderColors.clay,
    onSurfaceVariant = ReaderColors.inkMuted,
    outline = ReaderColors.outline,
    error = ReaderColors.error,
)

/**
 * Screen and section headlines are book faces; UI roles are Manrope. Sizes follow
 * DESIGN_SYSTEM.md: screen title 26-30 sp, section 20-21 sp, body 14-16 sp,
 * metadata 12-13 sp.
 */
private val Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = ReaderFonts.book,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        color = ReaderColors.ink,
    ),
    headlineSmall = TextStyle(
        fontFamily = ReaderFonts.book,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        color = ReaderColors.ink,
    ),
    titleMedium = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        color = ReaderColors.ink,
    ),
    bodyLarge = TextStyle(
        fontFamily = ReaderFonts.book,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 33.sp,
        color = ReaderColors.ink,
    ),
    bodyMedium = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = ReaderColors.ink,
    ),
    labelMedium = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = ReaderColors.inkMuted,
    ),
)

@Composable
fun TerraBentoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, typography = Typography, content = content)
}

/**
 * Reader body style. The default is 20 sp with the approved 1.65 line height
 * (33 sp); the user's size setting scales the body and keeps that ratio.
 */
fun readerTextStyle(settings: ReaderSettings): TextStyle {
    val family = ReaderFonts.reader(settings.serif)
    return TextStyle(
        fontFamily = family,
        fontSize = settings.fontSizeSp.sp,
        lineHeight = (settings.fontSizeSp * 1.65f).sp,
        color = ReaderColors.ink,
    )
}

/** Reader document headline: book face, 28-30 sp per the design system. */
fun readerTitleStyle(): TextStyle = TextStyle(
    fontFamily = ReaderFonts.book,
    fontWeight = FontWeight.Normal,
    fontSize = 28.sp,
    lineHeight = 37.sp,
    color = ReaderColors.ink,
)

/**
 * Library-specific typographic roles.
 *
 * They are kept separate from the global [Typography] on purpose: the global roles
 * feed the accepted Reader and Vocabulary screens, and changing them there would be
 * an unrequested regression. These roles follow DESIGN_SYSTEM.md §"Типографика":
 * screen title 26-30 sp semibold, section title 20-21 sp semibold, UI 14-16 sp,
 * metadata 12-13 sp, book title 26-30 sp book face.
 */
object LibraryType {
    /** Screen title "Reader Huider": Manrope Semibold 28 sp. */
    val screenTitle = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = ReaderColors.ink,
    )

    /** Book title inside Continue reading: Literata 27 sp. */
    val bookTitle = TextStyle(
        fontFamily = ReaderFonts.book,
        fontWeight = FontWeight.Normal,
        fontSize = 27.sp,
        lineHeight = 35.sp,
        color = ReaderColors.ink,
    )

    /** Section headings: Manrope Semibold 20 sp. */
    val sectionTitle = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ReaderColors.ink,
    )

    /** Row title and primary UI text: Manrope Medium 16 sp. */
    val rowTitle = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = ReaderColors.ink,
    )

    /** Secondary UI text and bento subtitles: Manrope Regular 14 sp. */
    val ui = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = ReaderColors.ink,
    )

    /** Metadata (word count, percent, labels): Manrope 13 sp. */
    val meta = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        color = ReaderColors.inkMuted,
    )

    /** Small label above a title, e.g. "Continue reading": Manrope 12 sp. */
    val label = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = ReaderColors.inkMuted,
    )
}

/**
 * Typographic roles shared by the Vocabulary list, the Vocabulary card and the
 * Reader FullCard.
 *
 * These three surfaces show the same three things in the same order: a saved or
 * selected word, its translation, and secondary lexical metadata. Sharing the
 * roles keeps that hierarchy identical without introducing a component framework:
 * every surface still composes its own layout from Text and the existing tokens.
 */
object WordCardType {
    /**
     * The saved unit or the selected surface form. Literata, as the book face, so
     * the word reads as the source text rather than as a UI label.
     */
    val wordHeadline = TextStyle(
        fontFamily = ReaderFonts.book,
        fontWeight = FontWeight.Normal,
        fontSize = 30.sp,
        lineHeight = 38.sp,
        color = ReaderColors.ink,
    )

    /** List row lemma: Manrope Semibold 19 sp, the first level of the row. */
    val rowLemma = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        color = ReaderColors.ink,
    )

    /**
     * The resolved translation. It is the main information on both the Reader
     * FullCard and the Vocabulary card, so it is Manrope Medium 19 sp with room to
     * wrap instead of a caption.
     */
    val translation = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 27.sp,
        color = ReaderColors.ink,
    )

    /** An alternative meaning on its own row: readable, but one step down. */
    val alternative = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = ReaderColors.ink,
    )

    /** Small section label above a grouped block ("Forms", "Saved contexts"). */
    val sectionLabel = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = ReaderColors.inkMuted,
    )

    /**
     * Terra Compact meaning text inside a part-of-speech block: Manrope 18 sp,
     * enough authority to read as the translation but smaller than the surface
     * form so a card with several meanings still stays short.
     */
    val compactMeaning = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = ReaderColors.ink,
    )

    /** The resolved primary meaning: same family, one step stronger. */
    val compactPrimary = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = ReaderColors.ink,
    )

    /** Left grammar column of a Compact block: Manrope 12 sp, muted. */
    val grammarLabel = TextStyle(
        fontFamily = ReaderFonts.ui,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = ReaderColors.inkMuted,
    )

    /** Compact card headline: Literata 28 sp for the selected surface form. */
    val compactHeadline = TextStyle(
        fontFamily = ReaderFonts.book,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = ReaderColors.ink,
    )
}

/**
 * Compact popover text. The popover is UI, not book text: Manrope 16 sp with a
 * 22 sp line height, medium weight so a single short gloss reads as a label
 * rather than a paragraph. Used by the resolved quick popover only.
 */
fun readerPopoverStyle(): TextStyle = TextStyle(
    fontFamily = ReaderFonts.ui,
    fontWeight = FontWeight.Medium,
    fontSize = 16.sp,
    lineHeight = 22.sp,
    color = ReaderColors.ink,
)

// Air roles are local to the Reader sheet. Library and Vocabulary retain their own scales.
internal object AirType {
    val headword = LibraryType.bookTitle.copy(fontSize = 29.sp, lineHeight = 34.sp)
    val source = LibraryType.bookTitle.copy(fontSize = 19.sp, lineHeight = 26.sp)
    val contextual = LibraryType.ui.copy(fontSize = 23.sp, lineHeight = 29.sp, color = ReaderColors.ink)
    val sentence = contextual.copy(fontSize = 19.sp, lineHeight = 26.sp)
    val meaning = contextual.copy(fontSize = 16.sp, lineHeight = 22.sp)
    val body = meaning.copy(fontSize = 14.sp, lineHeight = 20.sp)
    val title = meaning.copy(fontWeight = FontWeight.SemiBold)
    val meta = LibraryType.meta.copy(fontSize = 11.sp, lineHeight = 15.sp)
    val label = meta.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
}
