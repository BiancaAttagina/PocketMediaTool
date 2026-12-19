package com.pocketmedia.tool.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*

@Composable
fun RawScreen(d: Draft) {
    val c = d.raw
    Panel {
        Choices(
            RawDecodeMode.entries,
            c.decodeMode,
            { if (it == RawDecodeMode.AUTO_DEVELOP) "完整显影" else "快速预览" },
        ) {
            d.raw = c.copy(decodeMode = it)
        }
        Small(
            if (c.decodeMode == RawDecodeMode.AUTO_DEVELOP) "从原始数据生成照片，适合保留细节。"
            else "优先读取相机内嵌的预览图，没有预览时自动显影。",
            Modifier.padding(top = 6.dp),
        )
        PictureOptions(d)
    }
    PictureAdvanced(d)
}
