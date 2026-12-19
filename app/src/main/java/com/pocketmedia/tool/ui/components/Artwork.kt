package com.pocketmedia.tool.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pocketmedia.tool.model.MediaTab

@Composable
fun ToolArt(tab: MediaTab, modifier: Modifier) {
    Icon(
        when (tab) {
            MediaTab.IMAGE -> Icons.Outlined.Image
            MediaTab.RAW -> Icons.Outlined.CameraAlt
            MediaTab.AUDIO -> Icons.Outlined.GraphicEq
            MediaTab.VIDEO -> Icons.Outlined.Movie
            else -> Icons.Outlined.History
        },
        null,
        modifier,
        tint = colors.onSurface,
    )
}
