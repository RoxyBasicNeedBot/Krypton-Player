package dev.roxy.kryptonplayer.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.desktop.core.DesktopAppContainer
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.inter_medium
import dev.roxy.kryptonplayer.desktop.resources.inter_regular
import dev.roxy.kryptonplayer.desktop.resources.inter_semibold
import org.jetbrains.compose.resources.Font

/**
 * Exact Mochi Obsidian + Pitch-Black AMOLED tokens replicated from Android `Color.kt` & `NextColors.kt`.
 */
object MochiPalette {
    val PitchBlack = Color(0xFF000000)
    val ContainerLow = Color(0xFF0B0B0D)
    val Container = Color(0xFF121215)
    val SurfaceVariant = Color(0xFF141519)
    val ContainerHigh = Color(0xFF191A1F)
    val ContainerHighest = Color(0xFF23242B)
    val OnSurface = Color(0xFFF5F5F7)
    val OnSurfaceVariant = Color(0xFFA1A4AE)
    val Seed = Color(0xFFE8EAED)

    val DockChrome = Color(0xFF101114)
    val DockBorder = Color(0xFF2C2F3A).copy(alpha = 0.55f)
    val CardBorder = Color.White.copy(alpha = 0.08f)
    val CardBorderHover = Color.White.copy(alpha = 0.20f)
    val Divider = Color(0xFF23252D)

    val RatingGold = Color(0xFFFFD700)
    val Coral = Color(0xFFED5564)
    val ExploreCanvas = Color(0xFF07090E)
    val CloudCanvas = Color(0xFF07080A)
    val SheetBackground = Color(0xFF0D0D10)
    val CardSurface = Color(0xFF1A1B20)
    val ElevatedSurface = Color(0xFF23242A)

    val AmberLaser = Color(0xFFFFD54F)
    val AmberCore = Color(0xFFFFFBEB)
    val AmberHalo = Color(0xFFF59E0B)
    val EmeraldHud = Color(0xFF00E676)
    val DestructiveSurface = Color(0xFF231619)
    val DestructiveAccent = Color(0xFFFF7A7A)
}

@Immutable
data class DesktopThemePalette(
    val id: String,
    val name: String,
    val primary: Color,
    val secondary: Color = primary,
    val tertiary: Color = primary,
    val neutral: Color = primary,
)

object DesktopThemePalettes {
    val Default = DesktopThemePalette(
        id = "default",
        name = "Obsidian Monochrome",
        primary = Color(0xFFE8EAED),
        secondary = Color(0xFFC7C9D1),
        tertiary = Color(0xFFA8C7FA),
        neutral = Color(0xFF16161B),
    )
    val CoralRed = DesktopThemePalette("coral_red", "Coral Red", Color(0xFFED5564))
    val OceanBlue = DesktopThemePalette("ocean_blue", "Ocean Blue", Color(0xFF4A90D9))
    val ArcticBlue = DesktopThemePalette("arctic_blue", "Arctic Blue", Color(0xFF00BFFF))
    val MidnightNavy = DesktopThemePalette("midnight_navy", "Midnight Navy", Color(0xFF2C3E50))
    val SkyBlue = DesktopThemePalette("sky_blue", "Sky Blue", Color(0xFF87CEEB))
    val CobaltBlue = DesktopThemePalette("cobalt_blue", "Cobalt Blue", Color(0xFF0047AB))
    val ElectricBlue = DesktopThemePalette("electric_blue", "Electric Blue", Color(0xFF7DF9FF))
    val EmeraldGreen = DesktopThemePalette("emerald_green", "Emerald Green", Color(0xFF2ECC71))
    val TealWave = DesktopThemePalette("teal_wave", "Teal Wave", Color(0xFF1ABC9C))
    val ForestGreen = DesktopThemePalette("forest_green", "Forest Green", Color(0xFF228B22))
    val SpotifyGreen = DesktopThemePalette("spotify_green", "Spotify Green", Color(0xFF1DB954))
    val MintFresh = DesktopThemePalette("mint_fresh", "Mint Fresh", Color(0xFF98FF98))
    val SageGreen = DesktopThemePalette("sage_green", "Sage Green", Color(0xFF9CAF88))
    val SunsetOrange = DesktopThemePalette("sunset_orange", "Sunset Orange", Color(0xFFE67E22))
    val GoldenHour = DesktopThemePalette("golden_hour", "Golden Hour", Color(0xFFF39C12))
    val WarmAmber = DesktopThemePalette("warm_amber", "Warm Amber", Color(0xFFFFBF00))
    val TangerineBlast = DesktopThemePalette("tangerine_blast", "Tangerine Blast", Color(0xFFFF9800))
    val Peach = DesktopThemePalette("peach", "Peach", Color(0xFFFFDAB9))
    val Mango = DesktopThemePalette("mango", "Mango", Color(0xFFFF8243))
    val RoyalPurple = DesktopThemePalette("royal_purple", "Royal Purple", Color(0xFF9B59B6))
    val LavenderDream = DesktopThemePalette("lavender_dream", "Lavender Dream", Color(0xFFB39DDB))
    val YouTubeRed = DesktopThemePalette("youtube_red", "YouTube Red", Color(0xFFFF0000))
    val Cyberpunk = DesktopThemePalette("cyberpunk", "Cyberpunk", Color(0xFFFF00FF))
    val Synthwave = DesktopThemePalette("synthwave", "Synthwave", Color(0xFFFF6EC7))
    val Charcoal = DesktopThemePalette("charcoal", "Charcoal", Color(0xFF36454F))

    val allPalettes: List<DesktopThemePalette> = listOf(
        Default,
        CoralRed,
        OceanBlue,
        ArcticBlue,
        MidnightNavy,
        SkyBlue,
        CobaltBlue,
        ElectricBlue,
        EmeraldGreen,
        TealWave,
        ForestGreen,
        SpotifyGreen,
        MintFresh,
        SageGreen,
        SunsetOrange,
        GoldenHour,
        WarmAmber,
        TangerineBlast,
        Peach,
        Mango,
        RoyalPurple,
        LavenderDream,
        YouTubeRed,
        Cyberpunk,
        Synthwave,
        Charcoal,
    )

    fun findById(id: String): DesktopThemePalette? = allPalettes.find { it.id == id }
}

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val MochiDarkScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF0D0D10),
    primaryContainer = Color(0xFF27282E),
    onPrimaryContainer = Color(0xFFF4F5F8),
    secondary = Color(0xFFC7C9D1),
    onSecondary = Color(0xFF1A1B20),
    secondaryContainer = Color(0xFF202127),
    onSecondaryContainer = Color(0xFFE6E8EE),
    tertiary = Color(0xFFA8C7FA),
    onTertiary = Color(0xFF0A2447),
    tertiaryContainer = Color(0xFF1C2D46),
    onTertiaryContainer = Color(0xFFD6E4FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = MochiPalette.PitchBlack,
    onBackground = MochiPalette.OnSurface,
    surface = MochiPalette.PitchBlack,
    onSurface = MochiPalette.OnSurface,
    surfaceVariant = MochiPalette.SurfaceVariant,
    onSurfaceVariant = MochiPalette.OnSurfaceVariant,
    outline = Color(0xFF3E4049),
    outlineVariant = Color(0xFF1F2128),
    scrim = MochiPalette.PitchBlack,
    inverseSurface = Color(0xFFF2F3F7),
    inverseOnSurface = Color(0xFF0A0A0C),
    inversePrimary = Color(0xFF2B2C32),
    surfaceDim = MochiPalette.PitchBlack,
    surfaceBright = Color(0xFF1B1C22),
    surfaceContainerLowest = MochiPalette.PitchBlack,
    surfaceContainerLow = MochiPalette.ContainerLow,
    surfaceContainer = MochiPalette.Container,
    surfaceContainerHigh = MochiPalette.ContainerHigh,
    surfaceContainerHighest = MochiPalette.ContainerHighest,
)

/**
 * Shared guard so single-key playback shortcuts (`Space`, `F`, `M`, `S`, `A`, `I`)
 * stay suspended while the user types inside any search box or input field.
 */
class DesktopKeyboardInputGuard {
    var activeInputCount by mutableStateOf(0)
}

val LocalDesktopContainer = staticCompositionLocalOf<DesktopAppContainer> {
    error("LocalDesktopContainer not provided")
}
val LocalBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }
val LocalLiquidGlassBlurEnabled = staticCompositionLocalOf { true }
val LocalLiquidGlassBlurRadius = staticCompositionLocalOf { 22f }
val LocalAccentColor = staticCompositionLocalOf { MochiPalette.Seed }
val LocalKeyboardInputGuard = staticCompositionLocalOf { DesktopKeyboardInputGuard() }

@Composable
fun rememberKryptonFontFamily(useSystemFont: Boolean = false): FontFamily {
    if (useSystemFont) return FontFamily.SansSerif
    val regular = Font(Res.font.inter_regular, FontWeight.Normal)
    val medium = Font(Res.font.inter_medium, FontWeight.Medium)
    val semibold = Font(Res.font.inter_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.inter_semibold, FontWeight.Bold)
    return remember(regular, medium, semibold, bold) {
        FontFamily(regular, medium, semibold, bold)
    }
}

@Composable
fun rememberKryptonTypography(useSystemFont: Boolean = false): Typography {
    val fontFamily = rememberKryptonFontFamily(useSystemFont = useSystemFont)
    return remember(fontFamily) {
        Typography(
            displayLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 57.sp,
                lineHeight = 64.sp,
                letterSpacing = (-0.25).sp,
            ),
            displayMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 45.sp,
                lineHeight = 52.sp,
                letterSpacing = 0.sp,
            ),
            displaySmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
                lineHeight = 44.sp,
                letterSpacing = 0.sp,
            ),
            headlineLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 32.sp,
                lineHeight = 40.sp,
                letterSpacing = 0.sp,
            ),
            headlineMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = 0.sp,
            ),
            headlineSmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                letterSpacing = 0.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = 0.15.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp,
            ),
            titleSmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
            bodyLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.25.sp,
            ),
            bodyMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.2.sp,
            ),
            bodySmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.2.sp,
            ),
            labelLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
            labelMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.3.sp,
            ),
            labelSmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.3.sp,
            ),
        )
    }
}

@Composable
fun KryptonDesktopTheme(
    container: DesktopAppContainer,
    appPreferences: ApplicationPreferences,
    backdrop: LayerBackdrop? = null,
    keyboardInputGuard: DesktopKeyboardInputGuard = remember { DesktopKeyboardInputGuard() },
    content: @Composable () -> Unit,
) {
    val activePalette = remember(appPreferences.customThemeValue) {
        DesktopThemePalettes.findById(appPreferences.customThemeValue) ?: DesktopThemePalettes.Default
    }

    val rawColorScheme = remember(
        activePalette,
        appPreferences.pureBlack,
        appPreferences.useHighContrastDarkTheme,
    ) {
        if (activePalette.id == DesktopThemePalettes.Default.id) {
            MochiDarkScheme
        } else {
            val style = if (activePalette.id == DesktopThemePalettes.Charcoal.id) {
                PaletteStyle.Neutral
            } else {
                PaletteStyle.TonalSpot
            }
            val dynamic = dynamicColorScheme(
                seedColor = activePalette.primary,
                isDark = true,
                isAmoled = appPreferences.pureBlack,
                style = style,
                contrastLevel = if (appPreferences.useHighContrastDarkTheme) 0.35 else 0.0,
            )
            if (appPreferences.pureBlack) {
                dynamic.copy(
                    background = MochiPalette.PitchBlack,
                    surface = MochiPalette.PitchBlack,
                    surfaceDim = MochiPalette.PitchBlack,
                    surfaceBright = Color(0xFF1A1B20),
                    surfaceContainerLowest = MochiPalette.PitchBlack,
                    surfaceContainerLow = MochiPalette.ContainerLow,
                    surfaceContainer = MochiPalette.Container,
                    surfaceContainerHigh = MochiPalette.ContainerHigh,
                    surfaceContainerHighest = MochiPalette.ContainerHighest,
                    surfaceVariant = MochiPalette.SurfaceVariant,
                    onBackground = MochiPalette.OnSurface,
                    onSurface = MochiPalette.OnSurface,
                    onSurfaceVariant = MochiPalette.OnSurfaceVariant,
                    outline = Color.White.copy(alpha = 0.16f),
                    outlineVariant = Color.White.copy(alpha = 0.08f),
                )
            } else {
                dynamic
            }
        }
    }

    val animatedColorScheme = animateColorScheme(rawColorScheme)
    val typography = rememberKryptonTypography(useSystemFont = appPreferences.useSystemFont)
    val blurEnabled = !appPreferences.disableBlur
    val blurRadius = appPreferences.blurRadius.coerceIn(4f, 48f)

    MaterialTheme(
        colorScheme = animatedColorScheme,
        typography = typography,
        shapes = ExpressiveShapes,
    ) {
        CompositionLocalProvider(
            LocalDesktopContainer provides container,
            LocalBackdrop provides backdrop,
            LocalLiquidGlassBlurEnabled provides blurEnabled,
            LocalLiquidGlassBlurRadius provides blurRadius,
            LocalAccentColor provides activePalette.primary,
            LocalKeyboardInputGuard provides keyboardInputGuard,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(animatedColorScheme.background)
                    .then(
                        if (appPreferences.enableMeshBackground) {
                            Modifier.background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        activePalette.primary.copy(alpha = 0.09f),
                                        Color(0xFF0A0C14).copy(alpha = 0.45f),
                                        Color.Transparent,
                                    ),
                                ),
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme {
    val spec = spring<Color>(stiffness = Spring.StiffnessLow)
    return ColorScheme(
        primary = animateColorAsState(target.primary, spec, label = "primary").value,
        onPrimary = animateColorAsState(target.onPrimary, spec, label = "onPrimary").value,
        primaryContainer = animateColorAsState(target.primaryContainer, spec, label = "primaryContainer").value,
        onPrimaryContainer = animateColorAsState(target.onPrimaryContainer, spec, label = "onPrimaryContainer").value,
        inversePrimary = animateColorAsState(target.inversePrimary, spec, label = "inversePrimary").value,
        secondary = animateColorAsState(target.secondary, spec, label = "secondary").value,
        onSecondary = animateColorAsState(target.onSecondary, spec, label = "onSecondary").value,
        secondaryContainer = animateColorAsState(target.secondaryContainer, spec, label = "secondaryContainer").value,
        onSecondaryContainer = animateColorAsState(target.onSecondaryContainer, spec, label = "onSecondaryContainer").value,
        tertiary = animateColorAsState(target.tertiary, spec, label = "tertiary").value,
        onTertiary = animateColorAsState(target.onTertiary, spec, label = "onTertiary").value,
        tertiaryContainer = animateColorAsState(target.tertiaryContainer, spec, label = "tertiaryContainer").value,
        onTertiaryContainer = animateColorAsState(target.onTertiaryContainer, spec, label = "onTertiaryContainer").value,
        background = animateColorAsState(target.background, spec, label = "background").value,
        onBackground = animateColorAsState(target.onBackground, spec, label = "onBackground").value,
        surface = animateColorAsState(target.surface, spec, label = "surface").value,
        onSurface = animateColorAsState(target.onSurface, spec, label = "onSurface").value,
        surfaceVariant = animateColorAsState(target.surfaceVariant, spec, label = "surfaceVariant").value,
        onSurfaceVariant = animateColorAsState(target.onSurfaceVariant, spec, label = "onSurfaceVariant").value,
        surfaceTint = animateColorAsState(target.surfaceTint, spec, label = "surfaceTint").value,
        inverseSurface = animateColorAsState(target.inverseSurface, spec, label = "inverseSurface").value,
        inverseOnSurface = animateColorAsState(target.inverseOnSurface, spec, label = "inverseOnSurface").value,
        error = animateColorAsState(target.error, spec, label = "error").value,
        onError = animateColorAsState(target.onError, spec, label = "onError").value,
        errorContainer = animateColorAsState(target.errorContainer, spec, label = "errorContainer").value,
        onErrorContainer = animateColorAsState(target.onErrorContainer, spec, label = "onErrorContainer").value,
        outline = animateColorAsState(target.outline, spec, label = "outline").value,
        outlineVariant = animateColorAsState(target.outlineVariant, spec, label = "outlineVariant").value,
        scrim = animateColorAsState(target.scrim, spec, label = "scrim").value,
        surfaceBright = animateColorAsState(target.surfaceBright, spec, label = "surfaceBright").value,
        surfaceDim = animateColorAsState(target.surfaceDim, spec, label = "surfaceDim").value,
        surfaceContainer = animateColorAsState(target.surfaceContainer, spec, label = "surfaceContainer").value,
        surfaceContainerLow = animateColorAsState(target.surfaceContainerLow, spec, label = "surfaceContainerLow").value,
        surfaceContainerLowest = animateColorAsState(target.surfaceContainerLowest, spec, label = "surfaceContainerLowest").value,
        surfaceContainerHigh = animateColorAsState(target.surfaceContainerHigh, spec, label = "surfaceContainerHigh").value,
        surfaceContainerHighest = animateColorAsState(target.surfaceContainerHighest, spec, label = "surfaceContainerHighest").value,
    )
}
