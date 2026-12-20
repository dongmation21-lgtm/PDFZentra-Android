package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.model.AppTheme
import java.util.EnumMap

@Immutable
data class AppThemeTokens(
    val theme: AppTheme,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val cardBackground: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val accent: Color,
    val accentGlow: Color,
    val border: Color,
    val borderGlow: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val iconBackground: Color,
    val heroGradient: Brush,
    val cardGradient: Brush,
    val isDark: Boolean
)

val LocalAppThemeTokens = staticCompositionLocalOf {
    appThemeTokens(AppTheme.DARK_BLUE)
}

val MaterialTheme.appTokens: AppThemeTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalAppThemeTokens.current

private val tokenCache = EnumMap<AppTheme, AppThemeTokens>(AppTheme::class.java)
private val colorSchemeCache = EnumMap<AppTheme, ColorScheme>(AppTheme::class.java)

fun appThemeTokens(theme: AppTheme): AppThemeTokens =
    synchronized(tokenCache) { tokenCache.getOrPut(theme) { createAppThemeTokens(theme) } }

private fun createAppThemeTokens(theme: AppTheme): AppThemeTokens {
    return when (theme) {
        AppTheme.DARK_BLUE -> AppThemeTokens(
            theme = theme,
            background = DarkBlueBg,
            surface = DarkBlueSurface,
            surfaceVariant = DarkBlueSurfaceVariant,
            cardBackground = DarkBlueCard,
            primary = DarkBluePrimary,
            onPrimary = Color.White,
            secondary = DarkBlueSecondary,
            onSecondary = Color.White,
            accent = DarkBlueAccent,
            accentGlow = DarkBlueSecondary,
            border = DarkBlueBorder,
            borderGlow = DarkBlueBorderGlow,
            textPrimary = DarkBlueTextPrimary,
            textSecondary = DarkBlueTextSecondary,
            textMuted = DarkBlueTextMuted,
            iconBackground = Color(0xFF162547),
            heroGradient = Brush.linearGradient(
                listOf(
                    Color(0xFF11234E),
                    Color(0xFF0D1B3B),
                    Color(0xFF080F1E)
                )
            ),
            cardGradient = Brush.linearGradient(
                listOf(
                    Color(0xFF142445),
                    Color(0xFF101D38)
                )
            ),
            isDark = true
        )
        AppTheme.LIGHT_PROFESSIONAL -> AppThemeTokens(
            theme = theme,
            background = LightProBg,
            surface = LightProSurface,
            surfaceVariant = LightProSurfaceVariant,
            cardBackground = LightProCard,
            primary = LightProPrimary,
            onPrimary = Color.White,
            secondary = LightProSecondary,
            onSecondary = Color.White,
            accent = LightProAccent,
            accentGlow = Color(0xFF3B82F6),
            border = LightProBorder,
            borderGlow = LightProBorderGlow,
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textMuted = Color(0xFF94A3B8),
            iconBackground = Color(0xFFEFF6FF),
            heroGradient = Brush.linearGradient(
                listOf(
                    Color(0xFFEBF3FF),
                    Color(0xFFDBEAFE),
                    Color(0xFFF0FDF4)
                )
            ),
            cardGradient = Brush.linearGradient(
                listOf(
                    Color(0xFFFFFFFF),
                    Color(0xFFF8FAFC)
                )
            ),
            isDark = false
        )
        AppTheme.GOLD_RED -> AppThemeTokens(
            theme = theme,
            background = GoldRedBg,
            surface = GoldRedSurface,
            surfaceVariant = GoldRedSurfaceVariant,
            cardBackground = GoldRedCard,
            primary = GoldRedPrimary,
            onPrimary = Color(0xFF1A1208),
            secondary = GoldRedSecondary,
            onSecondary = Color.White,
            accent = GoldRedAccent,
            accentGlow = Color(0xFFF59E0B),
            border = GoldRedBorder,
            borderGlow = GoldRedBorderGlow,
            textPrimary = Color(0xFFFFFBEB),
            textSecondary = Color(0xFFD4C4B5),
            textMuted = Color(0xFF8C7B6D),
            iconBackground = Color(0xFF2C201C),
            heroGradient = Brush.linearGradient(
                listOf(
                    Color(0xFF351710),
                    Color(0xFF22110D),
                    Color(0xFF140B09)
                )
            ),
            cardGradient = Brush.linearGradient(
                listOf(
                    Color(0xFF251A1A),
                    Color(0xFF1A1212)
                )
            ),
            isDark = true
        )
        AppTheme.EMERALD_GRAPHITE -> AppThemeTokens(
            theme = theme,
            background = EmeraldGraphiteBg,
            surface = EmeraldGraphiteSurface,
            surfaceVariant = EmeraldGraphiteSurfaceVariant,
            cardBackground = EmeraldGraphiteCard,
            primary = EmeraldGraphitePrimary,
            onPrimary = Color.White,
            secondary = EmeraldGraphiteSecondary,
            onSecondary = Color.White,
            accent = EmeraldGraphiteAccent,
            accentGlow = EmeraldGraphiteSecondary,
            border = EmeraldGraphiteBorder,
            borderGlow = EmeraldGraphiteBorderGlow,
            textPrimary = EmeraldGraphiteTextPrimary,
            textSecondary = EmeraldGraphiteTextSecondary,
            textMuted = EmeraldGraphiteTextMuted,
            iconBackground = Color(0xFF1A2823),
            heroGradient = Brush.linearGradient(
                listOf(
                    Color(0xFF1B2421),
                    Color(0xFF151B19),
                    Color(0xFF101413)
                )
            ),
            cardGradient = Brush.linearGradient(
                listOf(
                    Color(0xFF1B221F),
                    Color(0xFF171D1B)
                )
            ),
            isDark = true
        )
    }
}

fun themeColorScheme(theme: AppTheme): ColorScheme {
    val tokens = appThemeTokens(theme)
    return synchronized(colorSchemeCache) {
        colorSchemeCache.getOrPut(theme) { buildColorScheme(tokens) }
    }
}

private fun buildColorScheme(tokens: AppThemeTokens): ColorScheme {
    return if (tokens.isDark) {
        darkColorScheme(
            primary = tokens.primary,
            onPrimary = tokens.onPrimary,
            primaryContainer = tokens.border,
            onPrimaryContainer = tokens.textPrimary,
            secondary = tokens.secondary,
            onSecondary = tokens.onSecondary,
            tertiary = tokens.accent,
            background = tokens.background,
            onBackground = tokens.textPrimary,
            surface = tokens.surface,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = tokens.textSecondary,
            surfaceContainerLowest = tokens.background,
            surfaceContainerLow = tokens.surface,
            surfaceContainer = tokens.cardBackground,
            surfaceContainerHigh = tokens.surface,
            surfaceContainerHighest = tokens.surfaceVariant,
            outline = tokens.border,
            outlineVariant = tokens.borderGlow
        )
    } else {
        lightColorScheme(
            primary = tokens.primary,
            onPrimary = tokens.onPrimary,
            primaryContainer = Color(0xFFDBEAFE),
            onPrimaryContainer = tokens.primary,
            secondary = tokens.secondary,
            onSecondary = tokens.onSecondary,
            tertiary = tokens.accent,
            background = tokens.background,
            onBackground = tokens.textPrimary,
            surface = tokens.surface,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.surfaceVariant,
            onSurfaceVariant = tokens.textSecondary,
            surfaceContainerLowest = tokens.background,
            surfaceContainerLow = tokens.surface,
            surfaceContainer = tokens.cardBackground,
            surfaceContainerHigh = tokens.surface,
            surfaceContainerHighest = tokens.surfaceVariant,
            outline = tokens.border,
            outlineVariant = tokens.borderGlow
        )
    }
}

@Composable
fun MyApplicationTheme(
    appTheme: AppTheme = AppTheme.DARK_BLUE,
    content: @Composable () -> Unit
) {
    val tokens = remember(appTheme) { appThemeTokens(appTheme) }
    val colorScheme = remember(appTheme) { themeColorScheme(appTheme) }

    CompositionLocalProvider(
        LocalAppThemeTokens provides tokens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
