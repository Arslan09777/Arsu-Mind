package app.arsumind.android.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp

object ArsuSpacing {
    val grid = 4.dp
    val inlineGap = 8.dp
    val rowGap = 12.dp
    val horizontalMargin = 16.dp
    val cardPadding = 16.dp
    val sectionGap = 24.dp
    val minTouch = 48.dp
    val primaryButtonHeight = 52.dp
    val bubbleRadius = 18.dp
    val composerRadius = 24.dp
    val sheetTopRadius = 28.dp
    val tabletBreakpoint = 840.dp
    val tabletDrawerWidth = 300.dp
    val tabletChatMaxWidth = 760.dp
}

private val ArsuShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object ArsuTheme {
    val colors: ArsuColors
        @Composable
        @ReadOnlyComposable
        get() = LocalArsuColors.current

    val strings: AppStrings
        @Composable
        @ReadOnlyComposable
        get() = LocalAppStrings.current
}

@Composable
fun ArsuMindTheme(
    themeMode: ThemeMode = ThemeMode.MIDNIGHT,
    language: AppLanguage = AppLanguage.EN,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val colors = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) MidnightColors else LightColors
        ThemeMode.LIGHT -> LightColors
        ThemeMode.MIDNIGHT -> MidnightColors
        ThemeMode.AMOLED -> AmoledColors
    }

    val colorScheme = if (colors.isDark) {
        darkColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            secondary = colors.cyanFocus,
            onSecondary = colors.canvas,
            background = colors.canvas,
            onBackground = colors.primaryText,
            surface = colors.surface,
            onSurface = colors.primaryText,
            surfaceVariant = colors.raisedSheet,
            onSurfaceVariant = colors.secondaryText,
            error = colors.errorBlocked,
            onError = colors.canvas,
            outline = colors.divider,
            outlineVariant = colors.divider
        )
    } else {
        lightColorScheme(
            primary = colors.primary,
            onPrimary = colors.onPrimary,
            secondary = colors.cyanFocus,
            onSecondary = colors.surface,
            background = colors.canvas,
            onBackground = colors.primaryText,
            surface = colors.surface,
            onSurface = colors.primaryText,
            surfaceVariant = colors.raisedSheet,
            onSurfaceVariant = colors.secondaryText,
            error = colors.errorBlocked,
            onError = colors.surface,
            outline = colors.divider,
            outlineVariant = colors.divider
        )
    }

    CompositionLocalProvider(
        LocalArsuColors provides colors,
        LocalAppStrings provides AppStrings.forLanguage(language),
        LocalAppLanguage provides language
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ArsuMaterialTypography,
            shapes = ArsuShapes,
            content = content
        )
    }
}
