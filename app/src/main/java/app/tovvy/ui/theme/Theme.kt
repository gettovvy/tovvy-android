package app.tovvy.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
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

/**
 * Brand tokens by role, light + dark: marketing/app-design/design-system.md §2. Money is never red or green.
 * Guava is accent only (never text). Marigold only on Hero. GuavaDeep: links, eyebrows, destructive text, never amounts.
 */
@Immutable
class BrandColors(
    val dark: Boolean,
    val bg: Color, val surface: Color, val surface2: Color, val raised: Color,
    val ink: Color, val ink2: Color,
    val primary: Color, val onPrimary: Color,
    val hero: Color, val onHero: Color, val onHero2: Color,
    val marigold: Color, val guava: Color, val guavaDeep: Color, val settled: Color,
    val outline: Color, val line: Color, val skeleton: Color, val disabledBg: Color, val scrim: Color,
    val chart: List<Color>,
)

val LightBrand = BrandColors(
    dark = false,
    bg = Color(0xFFFFFFFF), surface = Color(0xFFFFE8E3), surface2 = Color(0xFFFFF5F2), raised = Color(0xFFFFFFFF),
    ink = Color(0xFF24132E), ink2 = Color(0xFF5E4C66),
    primary = Color(0xFF24132E), onPrimary = Color(0xFFFFFFFF),
    hero = Color(0xFF24132E), onHero = Color(0xFFFFFFFF), onHero2 = Color(0xFFE5D5EA),
    marigold = Color(0xFFFFC53D), guava = Color(0xFFFF7A8A), guavaDeep = Color(0xFFBF2A4C), settled = Color(0xFF17805A),
    outline = Color(0xFF8E7A8C), line = Color(0xFFF0E2DF), skeleton = Color(0xFFF6ECEA), disabledBg = Color(0xFFEDE3E6), scrim = Color(0xFF24132E),
    chart = listOf(Color(0xFF24132E), Color(0xFFBF2A4C), Color(0xFFFF7A8A), Color(0xFF7A5E8C),
        Color(0xFFF6CFC7), Color(0xFFD9C9D3), Color(0xFFEADFE4), Color(0xFFF3ECEE)),
)

/** design-system.md §2.6 where it defines a role; Skeleton, DisabledBg and Chart are derived to match. */
val DarkBrand = BrandColors(
    dark = true,
    bg = Color(0xFF1A0E21), surface = Color(0xFF24132E), surface2 = Color(0xFF2E1C3A), raised = Color(0xFF2E1C3A),
    ink = Color(0xFFF7EEF3), ink2 = Color(0xFFCDBBD3),
    primary = Color(0xFFFFE8E3), onPrimary = Color(0xFF24132E),
    hero = Color(0xFF3A2547), onHero = Color(0xFFFFFFFF), onHero2 = Color(0xFFE5D5EA),
    marigold = Color(0xFFFFC53D), guava = Color(0xFFFF7A8A), guavaDeep = Color(0xFFFF8FA0), settled = Color(0xFF4CC79A),
    outline = Color(0xFF9A86A0), line = Color(0xFF3A2A45), skeleton = Color(0xFF2A1B31), disabledBg = Color(0xFF2E2234), scrim = Color(0xFF0A050D),
    chart = listOf(Color(0xFFE5D5EA), Color(0xFFFF8FA0), Color(0xFFFF7A8A), Color(0xFFB08FC4),
        Color(0xFF7A5E8C), Color(0xFF5A4266), Color(0xFF46334F), Color(0xFF3A2A45)),
)

val LocalBrand = staticCompositionLocalOf { LightBrand }

/** Role tokens for the current theme. Read in composable scope; hoist into a val before Canvas/drawBehind lambdas. */
object Brand {
    val isDark: Boolean @Composable @ReadOnlyComposable get() = LocalBrand.current.dark
    val Bg: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.bg
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.surface
    val Surface2: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.surface2
    val Ink: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.ink
    val Ink2: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.ink2
    val Primary: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.primary
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.onPrimary
    val Hero: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.hero
    val OnHero: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.onHero
    val OnHero2: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.onHero2
    val Marigold: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.marigold
    val Guava: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.guava
    val GuavaDeep: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.guavaDeep
    val Settled: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.settled
    val Outline: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.outline
    val Line: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.line
    val Skeleton: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.skeleton
    val DisabledBg: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.disabledBg
    /** Sheets, dialogs, menus: white in light, surfaceContainerHigh in dark. */
    val Raised: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.raised
    val Scrim: Color @Composable @ReadOnlyComposable get() = LocalBrand.current.scrim
    /** Content on Guava or Marigold fills: Jamun in both modes. */
    val OnAccent: Color get() = LightBrand.ink
    val Chart: List<Color> @Composable @ReadOnlyComposable get() = LocalBrand.current.chart
}

private fun scheme(b: BrandColors) = (if (b.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = b.primary, onPrimary = b.onPrimary,
    primaryContainer = b.hero, onPrimaryContainer = b.onHero,
    secondary = b.guavaDeep, onSecondary = b.bg,
    secondaryContainer = b.surface, onSecondaryContainer = b.ink,
    tertiary = b.marigold, onTertiary = LightBrand.ink,
    tertiaryContainer = b.surface, onTertiaryContainer = b.ink,
    background = b.bg, onBackground = b.ink,
    surface = b.bg, onSurface = b.ink,
    surfaceVariant = b.surface2, onSurfaceVariant = b.ink2,
    surfaceTint = Color.Transparent,
    surfaceBright = if (b.dark) b.surface2 else b.bg, surfaceDim = b.bg,
    surfaceContainerLowest = b.bg, surfaceContainerLow = if (b.dark) b.bg else b.surface2,
    surfaceContainer = if (b.dark) b.surface else b.bg,
    surfaceContainerHigh = b.raised, surfaceContainerHighest = if (b.dark) b.surface2 else b.surface,
    outline = b.outline, outlineVariant = b.line,
    error = b.guavaDeep, onError = b.bg, errorContainer = b.surface, onErrorContainer = b.ink,
    inverseSurface = b.hero, inverseOnSurface = b.onHero, inversePrimary = b.marigold,
    scrim = b.scrim,
)

private val LightScheme = scheme(LightBrand)
private val DarkScheme = scheme(DarkBrand)

/** Prefs.themeMode values. */
object ThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
    val all = listOf(SYSTEM, LIGHT, DARK)
}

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

/** Set by the activity: a full-screen light brand moment asks for dark system-bar icons while it's shown. */
val LocalLightScreen = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * §2.6: hero "brand moment" screens and cards stay Rose milk with Jamun ink in dark mode too.
 * [fullScreen] also switches the system-bar icons to dark while it's on screen.
 */
@Composable
fun BrandMoment(fullScreen: Boolean = false, content: @Composable () -> Unit) {
    if (fullScreen) {
        val setLight = LocalLightScreen.current
        DisposableEffect(Unit) { setLight(true); onDispose { setLight(false) } }
    }
    TovvyTheme(dark = false, content = content)
}

@Composable
fun isDarkTheme(mode: String): Boolean = when (mode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun TovvyTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBrand provides if (dark) DarkBrand else LightBrand) {
        val scheme = if (dark) DarkScheme else LightScheme
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = TovvyShapes) {
            // Text/Icon without an explicit colour inherit this (Compose's default is black, unreadable on dark).
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}
