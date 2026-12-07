package com.zhijian.schedule.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val LocalCourseColors = staticCompositionLocalOf { ThemePresets.classic.light }
val LocalCoursePreset = staticCompositionLocalOf { ThemePresets.classic }
val LocalIsDark = staticCompositionLocalOf { false }
val LocalGridStyle = staticCompositionLocalOf { GridStyles.EDITORIAL }

/** 当前皮肤：皮肤层（core/ui/skin）与共享组件按它分派画法 */
val LocalPersonality = staticCompositionLocalOf { Personality.CLASSIC }

/** 0=跟随系统 1=亮 2=暗 */
@Composable
fun CourseTheme(
    presetId: String,
    darkMode: Int,
    accentIndex: Int = 0,
    gridStyle: String = GridStyles.EDITORIAL,
    content: @Composable () -> Unit,
) {
    val isDark =
        when (darkMode) {
            1 -> false
            2 -> true
            else -> isSystemInDarkTheme()
        }
    val preset = remember(presetId) { ThemePresets.byId(presetId) }
    val personality = preset.personality
    // 强调色：色板跟着 Personality 走，下标越界一律落到该性格的默认色
    val colors = remember(preset, accentIndex, isDark) { preset.colorsFor(accentIndex, isDark) }
    val scheme = remember(colors, isDark) { colors.toColorScheme(isDark) }
    val shapes =
        remember(preset.radius) {
            Shapes(
                extraSmall = RoundedCornerShape(preset.radius.blockDp.dp),
                small = RoundedCornerShape(preset.radius.blockDp.dp),
                medium = RoundedCornerShape(preset.radius.cardDp.dp),
                large = RoundedCornerShape(preset.radius.cardDp.dp),
                extraLarge = RoundedCornerShape(preset.radius.sheetDp.dp),
            )
        }
    val typography = remember(preset.typography.serifTitle) { buildTypography(preset.typography.serifTitle) }

    CompositionLocalProvider(
        LocalCourseColors provides colors,
        LocalCoursePreset provides preset,
        LocalIsDark provides isDark,
        LocalGridStyle provides gridStyle,
        LocalPersonality provides personality,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = shapes,
            typography = typography,
            content = content,
        )
    }
}

private fun CourseColors.toColorScheme(isDark: Boolean): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        background = bg,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = textMuted,
        outline = border,
        outlineVariant = border,
        secondaryContainer = surfaceVariant,
        onSecondaryContainer = text,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceVariant,
        inverseSurface = text,
        inverseOnSurface = bg,
    )
}

/** 标题字体：衬线体只给 serifTitle 的皮肤用；两套内置皮肤都是 false，所以默认走 M3 原字体 */
private fun buildTypography(serif: Boolean): Typography {
    val base = Typography()
    if (!serif) return base
    val serifFamily = FontFamily.Serif
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = serifFamily),
        displayMedium = base.displayMedium.copy(fontFamily = serifFamily),
        displaySmall = base.displaySmall.copy(fontFamily = serifFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = serifFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = serifFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = serifFamily),
        titleLarge = base.titleLarge.copy(fontFamily = serifFamily, fontWeight = FontWeight.SemiBold),
    )
}
