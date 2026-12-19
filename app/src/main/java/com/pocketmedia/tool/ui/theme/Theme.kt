package com.pocketmedia.tool.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private fun palette(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val paper = if (dark) Color(0xff191a1d) else Color.White
    val page = if (dark) Color(0xff0d0e10) else Color(0xfff6f6f7)
    val ink = if (dark) Color(0xfffafafa) else Color(0xff121316)
    val muted = if (dark) Color(0xffacacb2) else Color(0xff696b71)
    val track = if (dark) Color(0xff39393d) else Color(0xffeff0f2)
    val edge = if (dark) Color(0xff3b3b40) else Color(0xffdcdce0)
    val accent = if (dark) Color(0xff69adff) else Color(0xff075fc5)
    return base.copy(
        primary = accent,
        onPrimary = if (dark) Color.Black else Color.White,
        primaryContainer = track,
        onPrimaryContainer = ink,
        secondary = ink,
        onSecondary = paper,
        secondaryContainer = track,
        onSecondaryContainer = ink,
        tertiary = muted,
        tertiaryContainer = track,
        onTertiaryContainer = ink,
        background = page,
        onBackground = ink,
        surface = paper,
        onSurface = ink,
        surfaceTint = Color.Transparent,
        surfaceVariant = track,
        onSurfaceVariant = muted,
        surfaceContainerLowest = paper,
        surfaceContainerLow = paper,
        surfaceContainer = paper,
        surfaceContainerHigh = paper,
        surfaceContainerHighest = track,
        surfaceBright = paper,
        surfaceDim = track,
        outline = muted,
        outlineVariant = edge,
        inverseSurface = ink,
        inverseOnSurface = paper,
        inversePrimary = paper,
        error = if (dark) Color(0xffff6961) else Color(0xffc52a21),
    )
}

private val day = palette(false)
private val night = palette(true)

@Composable
fun PocketMediaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) night else day, content = content)
}
