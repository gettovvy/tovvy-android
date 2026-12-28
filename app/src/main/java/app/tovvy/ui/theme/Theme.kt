package app.tovvy.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.tovvy.R

/** Brand tokens: marketing/app-design/design-system.md §2. Money is never red or green. */
object Brand {
    val Jamun = Color(0xFF24132E)
    val Guava = Color(0xFFFF7A8A)       // accent only: never text, never under white text, no full screens
    val GuavaDeep = Color(0xFFBF2A4C)   // links, eyebrows, badge, destructive text. Never amounts
    val Marigold = Color(0xFFFFC53D)    // only on Jamun
    val RoseMilk = Color(0xFFFFE8E3)
    val RoseMilk2 = Color(0xFFFFF5F2)
    val Settled = Color(0xFF17805A)     // only the "Sorted" state
    val Ink2 = Color(0xFF5E4C66)
    val OnJamun2 = Color(0xFFE5D5EA)
    val Outline = Color(0xFF8E7A8C)
    val Line = Color(0xFFF0E2DF)
    val Skeleton = Color(0xFFF6ECEA)
    val DisabledBg = Color(0xFFEDE3E6)
    val Chart = listOf(Color(0xFF24132E), Color(0xFFBF2A4C), Color(0xFFFF7A8A), Color(0xFF7A5E8C),
        Color(0xFFF6CFC7), Color(0xFFD9C9D3), Color(0xFFEADFE4), Color(0xFFF3ECEE))
}

private val Colors = lightColorScheme(
    primary = Brand.Jamun, onPrimary = Color.White,
    primaryContainer = Brand.Jamun, onPrimaryContainer = Color.White,
    secondary = Brand.GuavaDeep, onSecondary = Color.White,
    secondaryContainer = Brand.RoseMilk, onSecondaryContainer = Brand.Jamun,
    tertiary = Brand.Marigold, onTertiary = Brand.Jamun,
    tertiaryContainer = Brand.RoseMilk, onTertiaryContainer = Brand.Jamun,
    background = Color.White, onBackground = Brand.Jamun,
    surface = Color.White, onSurface = Brand.Jamun,
    surfaceVariant = Brand.RoseMilk2, onSurfaceVariant = Brand.Ink2,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Brand.RoseMilk2, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Brand.RoseMilk,
    outline = Brand.Outline, outlineVariant = Brand.Line,
    error = Brand.GuavaDeep, onError = Color.White, errorContainer = Brand.RoseMilk, onErrorContainer = Brand.Jamun,
    inverseSurface = Brand.Jamun, inverseOnSurface = Color.White, inversePrimary = Brand.Marigold,
    scrim = Brand.Jamun,
)

private fun baloo(w: Int) = Font(R.font.baloo2, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private fun fig(w: Int) = Font(R.font.figtree, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Baloo2 = FontFamily(baloo(600), baloo(700), baloo(800))
val Figtree = FontFamily(fig(500), fig(600), fig(700), fig(800))

private val Trim = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)
private fun b(size: Int, lh: Int, w: Int = 800, track: Double = 0.0) =
    Trim.copy(fontFamily = Baloo2, fontWeight = FontWeight(w), fontSize = size.sp, lineHeight = lh.sp, letterSpacing = track.em)
private fun f(size: Int, lh: Int, w: Int = 500) =
    Trim.copy(fontFamily = Figtree, fontWeight = FontWeight(w), fontSize = size.sp, lineHeight = lh.sp)

private val Type = Typography(
    displayLarge = b(44, 48, track = -0.015), displayMedium = b(36, 40, track = -0.01),
    displaySmall = b(30, 34, track = -0.01), headlineLarge = b(28, 32, track = -0.01),
    headlineMedium = b(24, 28), headlineSmall = b(20, 24, 700),
    titleLarge = f(18, 24, 700), titleMedium = f(16, 22, 700), titleSmall = f(14, 20, 700),
    bodyLarge = f(16, 24), bodyMedium = f(14, 20), bodySmall = f(12, 16),
    labelLarge = f(16, 20, 700), labelMedium = f(13, 16, 700), labelSmall = f(12, 16, 700),
)

/** Styles M3 has no role for. Money always uses tabular figures. */
object TovvyText {
    val TipTitle = b(25, 28, track = -0.01)
    val AppBarTitle = b(26, 30, track = -0.01)
    val RowAmount = f(16, 22, 700).copy(fontFeatureSettings = "tnum")
    val OwedAmount = b(20, 24).copy(fontFeatureSettings = "tnum")
    val SectionAmount = b(22, 26).copy(fontFeatureSettings = "tnum")
    val HeroAmount = b(44, 48, track = -0.015).copy(fontFeatureSettings = "tnum")
    val DetailAmount = b(48, 52, track = -0.015).copy(fontFeatureSettings = "tnum")
    val ChipLabel = b(16, 18)
    val ChipText = f(15, 20, 700)
    val Body15 = f(15, 22)
}

private val TovvyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TovvyTheme(content: @Composable () -> Unit) {
    // Beta ships light only (design-system §2.6).
    MaterialTheme(colorScheme = Colors, typography = Type, shapes = TovvyShapes, content = content)
}
