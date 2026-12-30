package com.soodoh.browse.ui.theme

import android.app.Activity
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

val LocalSoodohColors = staticCompositionLocalOf { LightSoodohColors }
val LocalSoodohGlassEnabled = staticCompositionLocalOf { false }
val LocalSoodohReducedMotion = staticCompositionLocalOf { false }

private fun readReducedMotion(context: android.content.Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

/**
 * Pure Jetpack Compose soodoh-ui theme.
 * Supports full Light & Dark themes, live system reduced-motion detection,
 * and applies the brand orange (#FA500F) to text selection handles/background across all inputs.
 */
@Composable
fun SoodohTheme(
    preference: ThemePreference = ThemePreference.LIGHT,
    frostedGlassEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var reducedMotion by remember(context) { mutableStateOf(readReducedMotion(context)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reducedMotion = readReducedMotion(context)
            }
        }
        runCatching { resolver.registerContentObserver(uri, false, observer) }
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }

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
        LocalSoodohReducedMotion provides reducedMotion,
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

    val reducedMotion: Boolean
        @Composable get() = LocalSoodohReducedMotion.current

    val tokens: SoodohColors
        @Composable get() = LocalSoodohColors.current
}
