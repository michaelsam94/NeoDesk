package com.neodesk.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings

private val LightColors = lightColorScheme(
    primary = Brand400,
    onPrimary = Neutral100,
    primaryContainer = Brand50,
    onPrimaryContainer = Brand900,
    secondary = Neutral600,
    onSecondary = Neutral100,
    background = Neutral50,
    onBackground = Neutral900,
    surface = Neutral100,
    onSurface = Neutral900,
    surfaceVariant = Neutral50,
    onSurfaceVariant = Neutral600,
    outline = Neutral200,
    error = SemanticError,
    surfaceContainer = Neutral100,
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Brand900,
    primaryContainer = Brand900,
    onPrimaryContainer = Brand50,
    secondary = Neutral600,
    onSecondary = Neutral100,
    background = Neutral950,
    onBackground = Neutral100,
    surface = DarkSurface,
    onSurface = Neutral100,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = Neutral200,
    outline = DarkSurfaceContainer,
    error = SemanticError,
    surfaceContainer = DarkSurfaceContainer,
)

val LocalMotionEnabled = staticCompositionLocalOf { true }

@Composable
fun NeoDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme -> dynamicDarkColorScheme(context)
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    CompositionLocalProvider(LocalMotionEnabled provides (scale > 0f)) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
