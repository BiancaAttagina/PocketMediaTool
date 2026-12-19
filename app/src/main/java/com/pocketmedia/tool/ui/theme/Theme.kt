package com.pocketmedia.tool.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val day =
    lightColorScheme(
        primary = Color(0xff0B6757),
        onPrimary = Color.White,
        primaryContainer = Color(0xffDCF1E7),
        onPrimaryContainer = Color(0xff0A5647),
        secondary = Color(0xff346E60),
        secondaryContainer = Color(0xffD9EFE5),
        onSecondaryContainer = Color(0xff104F42),
        background = Color(0xffF5F6F2),
        onBackground = Color(0xff172F2A),
        surface = Color.White,
        onSurface = Color(0xff172F2A),
        surfaceVariant = Color(0xffEFF3EF),
        onSurfaceVariant = Color(0xff586963),
        outline = Color(0xff778781),
        outlineVariant = Color(0xffDFE7E1),
    )
private val night =
    darkColorScheme(
        primary = Color(0xff8DDEBF),
        onPrimary = Color(0xff063C30),
        primaryContainer = Color(0xff194D42),
        onPrimaryContainer = Color(0xffB4F6DA),
        secondary = Color(0xff95D6BC),
        secondaryContainer = Color(0xff234F45),
        onSecondaryContainer = Color(0xffC1F5E8),
        background = Color(0xff101916),
        onBackground = Color(0xffF1F5EF),
        surface = Color(0xff1B2824),
        onSurface = Color(0xffF1F5EF),
        surfaceVariant = Color(0xff283731),
        onSurfaceVariant = Color(0xffB5C5BD),
        outlineVariant = Color(0xff364740),
    )

@Composable
fun PocketMediaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) night else day, content = content)
}
