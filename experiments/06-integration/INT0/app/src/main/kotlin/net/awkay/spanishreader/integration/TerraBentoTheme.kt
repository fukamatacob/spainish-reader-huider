package net.awkay.spanishreader.integration

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
    val progressTrack = Color(0xFFDCD1C3)
    val error = Color(0xFF8A3A2A)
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

private val Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = ReaderColors.ink,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        color = ReaderColors.ink,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        color = ReaderColors.ink,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 20.sp,
        lineHeight = 33.sp,
        color = ReaderColors.ink,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = ReaderColors.ink,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = ReaderColors.inkMuted,
    ),
)

@Composable
fun TerraBentoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, typography = Typography, content = content)
}

fun readerTextStyle(settings: ReaderSettings): TextStyle {
    val family = if (settings.serif) FontFamily.Serif else FontFamily.SansSerif
    return TextStyle(
        fontFamily = family,
        fontSize = settings.fontSizeSp.sp,
        lineHeight = (settings.fontSizeSp * 1.65f).sp,
        color = ReaderColors.ink,
    )
}
