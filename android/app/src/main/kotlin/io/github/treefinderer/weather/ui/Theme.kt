package io.github.treefinderer.weather.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.treefinderer.weather.calc.AqiBand

// The website's tokens (style.css) in Material's roles, as set by docs/design/0013-android-app.md.
private val LightColors = lightColorScheme(
    background = Color(0xFFF5F5F7), onBackground = Color(0xFF1D1D1F),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1D1D1F),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE8E8ED), surfaceVariant = Color(0xFFE8E8ED), onSurfaceVariant = Color(0xFF6E6E73),
    primary = Color(0xFF0066CC), onPrimary = Color(0xFFFFFFFF), tertiary = Color(0xFF0066CC), onTertiary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0071E3), onPrimaryContainer = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF0071E3), onSecondaryContainer = Color(0xFFFFFFFF),
    outline = Color(0xFF86868B), outlineVariant = Color(0xFFD2D2D7),
    error = Color(0xFFB3261E), onError = Color(0xFFFFFFFF), surfaceTint = Color.Transparent,
)

private val DarkColors = darkColorScheme(
    background = Color(0xFF000000), onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF1C1C1E), onSurface = Color(0xFFF5F5F7),
    surfaceContainerLowest = Color(0xFF1C1C1E), surfaceContainerLow = Color(0xFF1C1C1E),
    surfaceContainer = Color(0xFF2C2C2E), surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF2C2C2E), surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFFA1A1A6),
    primary = Color(0xFF2997FF), onPrimary = Color(0xFF000000), tertiary = Color(0xFF2997FF), onTertiary = Color(0xFF000000),
    primaryContainer = Color(0xFF0071E3), onPrimaryContainer = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF0071E3), onSecondaryContainer = Color(0xFFFFFFFF),
    outline = Color(0xFF7C7C80), outlineVariant = Color(0xFF38383A),
    error = Color(0xFFFF6961), onError = Color(0xFF000000), surfaceTint = Color.Transparent,
)

/** Colours Material has no role for. */
@Immutable
data class WxColors(
    val dark: Boolean,
    val topBar: Color,
    val chartDay: Color,
    val chartNight: Color,
    val chartGrid: Color,
    val chartText: Color,
    val segTrack: Color,
    val chartDaylight: Color,
    val chartSunshine: Color,
    val birch: Color,
    /** The second city of a comparison. */
    val chartCompare: Color,
    /** A day when the sources are far apart. */
    val chartGap: Color,
    /** Behind a marked row. */
    val softFill: Color,
    /** Behind the table row whose picture shows. */
    val pickFill: Color,
    val ok: Color,
    /** A thin edge that keeps a pale swatch visible. */
    val swatchRing: Color,
    private val bands: List<Color>,
) {
    fun band(band: AqiBand): Color = bands[band.ordinal]
}

private val LightWx = WxColors(
    dark = false, topBar = Color(0xFFFFFFFF), chartDay = Color(0xFFC2410C), chartNight = Color(0xFF3B5BDB),
    chartGrid = Color(0xFFE5E5EA), chartText = Color(0xFF6E6E73), segTrack = Color(0xFFE8E8ED),
    chartDaylight = Color(0xFFA16207), chartSunshine = Color(0xFF4D7C0F), birch = Color(0xFF7D2181), ok = Color(0xFF1E7A3A),
    chartCompare = Color(0xFF0F766E), chartGap = Color(0xFFA21CAF), softFill = Color(0xFFF5F5F7), pickFill = Color(0xFFEEF4FD),
    swatchRing = Color.Black.copy(alpha = 0.3f),
    bands = listOf(Color(0xFF0E8FA0), Color(0xFF2F9A5C), Color(0xFFA88600), Color(0xFFD83A3A), Color(0xFF960032), Color(0xFF7D2181)),
)
private val DarkWx = WxColors(
    dark = true, topBar = Color(0xFF161617), chartDay = Color(0xFFFFA94D), chartNight = Color(0xFF91A7FF),
    chartGrid = Color(0xFF38383A), chartText = Color(0xFFA1A1A6), segTrack = Color(0xFF1C1C1E),
    chartDaylight = Color(0xFFFCD34D), chartSunshine = Color(0xFF84CC16), birch = Color(0xFFB87FD6), ok = Color(0xFF30D158),
    chartCompare = Color(0xFF2DD4BF), chartGap = Color(0xFFE879F9), softFill = Color(0xFF2C2C2E), pickFill = Color(0xFF14304D),
    swatchRing = Color.White.copy(alpha = 0.4f),
    bands = listOf(Color(0xFF50D8E6), Color(0xFF5CC98A), Color(0xFFE8C547), Color(0xFFFF5C5C), Color(0xFFE0457A), Color(0xFFB87FD6)),
)

private val LocalWxColors = staticCompositionLocalOf { LightWx }

private fun style(size: Int, line: Int, weight: FontWeight, tracking: TextUnit = 0.sp) = TextStyle(
    fontFamily = FontFamily.Default, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking,
    // Figures of one width, so numbers line up and don't shift when they change.
    fontFeatureSettings = "tnum",
)

private val WxTypography = Typography(
    displaySmall = style(44, 48, FontWeight.Medium, (-1).sp),
    headlineMedium = style(28, 34, FontWeight.Bold, (-0.25).sp),
    headlineSmall = style(28, 32, FontWeight.Medium, (-0.25).sp),
    titleLarge = style(20, 26, FontWeight.Bold),
    titleMedium = style(17, 22, FontWeight.Medium),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(15, 20, FontWeight.Medium),
    labelMedium = style(14, 18, FontWeight.Medium),
    labelSmall = style(12, 16, FontWeight.Normal),
)

private val WxShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(22.dp),
)

object WxTheme {
    /** Welcome's title, and its sections' titles. */
    val heroTitle = style(40, 44, FontWeight.Bold, (-1).sp)
    val bandTitle = style(26, 32, FontWeight.Bold, (-0.25).sp)

    val colors: WxColors
        @Composable get() = LocalWxColors.current
}

@Composable
fun WeatherTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalWxColors provides if (dark) DarkWx else LightWx) {
        MaterialTheme(if (dark) DarkColors else LightColors, WxShapes, WxTypography, content)
    }
}
