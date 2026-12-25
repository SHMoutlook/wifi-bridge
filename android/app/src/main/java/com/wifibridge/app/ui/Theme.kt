package com.wifibridge.app.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView

/** 极简黑白灰：没有任何彩色，层级只靠明度、字重和留白区分 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF141414),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE9E9E9),
    onPrimaryContainer = Color(0xFF141414),
    secondary = Color(0xFF5C5C5C),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF4F4F4),
    onBackground = Color(0xFF141414),
    surface = Color(0xFFFCFCFC),
    onSurface = Color(0xFF141414),
    surfaceVariant = Color(0xFFECECEC),
    onSurfaceVariant = Color(0xFF707070),
    outline = Color(0x1A000000),
    outlineVariant = Color(0x0F000000),
    error = Color(0xFF2B2B2B),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFEDEDED),
    onPrimary = Color(0xFF121212),
    primaryContainer = Color(0xFF2B2B2B),
    onPrimaryContainer = Color(0xFFF2F2F2),
    secondary = Color(0xFFA0A0A0),
    onSecondary = Color(0xFF121212),
    background = Color(0xFF0C0C0C),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF141414),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFF969696),
    outline = Color(0x24FFFFFF),
    outlineVariant = Color(0x14FFFFFF),
    error = Color(0xFFD6D6D6),
    onError = Color(0xFF121212),
)

@Composable
fun WiFiBridgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}