package com.soodoh.browse.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

val LocalSoodohColors = staticCompositionLocalOf { LightSoodohColors }
val LocalSoodohGlassEnabled = staticCompositionLocalOf { false }

/**
 * Pure Jetpack Compose soodoh-ui theme.
 * Supports full Light & Dark themes and applies the brand orange (#FA500F) to text
 * selection handles/background across all inputs.
 */
@Composable
fun SoodohTheme(
    preference: ThemePreference = ThemePreference.LIGHT,
    frostedGlassEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = when (preference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val soodohColors = if (isDark) DarkSoodohColors else LightSoodohColors
    val selectionColors = remember(soodohColors.brand500) {
        TextSelectionColors(
            handleColor = soodohColors.brand500,
            backgroundColor = soodohColors.brand500.copy(alpha = 0.24f),
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalSoodohColors provides soodohColors,
        LocalSoodohGlassEnabled provides frostedGlassEnabled,
        LocalTextSelectionColors provides selectionColors,
    ) {
        content()
    }
}

object Soodoh {
    val colors: SoodohColors
        @Composable get() = LocalSoodohColors.current

    val glassEnabled: Boolean
        @Composable get() = LocalSoodohGlassEnabled.current

    val tokens: SoodohColors
        @Composable get() = LocalSoodohColors.current
}
