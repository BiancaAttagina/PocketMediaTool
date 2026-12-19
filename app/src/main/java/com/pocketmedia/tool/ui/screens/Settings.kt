package com.pocketmedia.tool.ui.screens

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.pocketmedia.tool.BuildConfig
import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun Settings(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updates by remember { mutableStateOf(vm.preferences.getBoolean("updates", false)) }
    var checking by remember { mutableStateOf(false) }
    var available by rememberSaveable { mutableStateOf<String?>(null) }
    var result by rememberSaveable { mutableStateOf("") }
    var notices by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { vm.say("没有可用的浏览器") }
    }
    fun schedule(enable: Boolean) {
        updates = enable
        scheduleUpdates(context, enable)
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) schedule(true) else vm.say("未开启通知，可在系统设置中允许后重试")
        }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Panel {
            Line("口袋媒体工具", "PocketMediaTool  ·  ${BuildConfig.VERSION_NAME}", Icons.Rounded.Widgets)
            Pick("外观", listOf(0, 1, 2), vm.theme, { listOf("跟随系统", "浅色", "深色")[it] }) {
                vm.theme = it
                vm.preferences.edit().putInt("theme", it).apply()
            }
            Line(
                "使用帮助与保存位置",
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                action = { help = true },
            )
        }
        Panel {
            Line(
                if (checking) "正在检查…" else "检查更新",
                result.ifBlank { "前往 GitHub 查询正式版" },
                Icons.Rounded.SystemUpdate,
                action = {
                    if (!checking)
                        scope.launch {
                            checking = true
                            available = null
                            try {
                                val tag = checkRelease()
                                result =
                                    when {
                                        tag == null -> "尚无可用的新版安装包"
                                        versionCode(tag)!! > BuildConfig.VERSION_CODE ||
                                            (versionCode(tag) == BuildConfig.VERSION_CODE &&
                                                BuildConfig.BUILD_TYPE != "release") ->
                                            "发现正式版 $tag，请打开下方发布页".also { available = tag }
                                        else -> "当前已是最新版本"
                                    }
                            } catch (_: Exception) {
                                result = "检查失败，请稍后重试或直接打开发布页"
                            } finally {
                                checking = false
                            }
                        }
                },
            )
            Toggle("新版本提醒", updates, "开启后每天联网检查一次，有新版时通知你，由你决定是否安装。") {
                when {
                    !it -> schedule(false)
                    context
                        .getSystemService(NotificationManager::class.java)
                        ?.areNotificationsEnabled() == true -> schedule(true)
                    Build.VERSION.SDK_INT >= 33 ->
                        permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else -> vm.say("请在系统设置中开启通知")
                }
            }
            Line(
                "GitHub 发布页",
                if (BuildConfig.BUILD_TYPE == "release") "下载 APK 后按系统提示安装"
                else "测试版与正式版分开安装，记录不互通。请只安装 v2 或更高版本。",
                Icons.AutoMirrored.Rounded.OpenInNew,
                action = { open(available?.let { "$RELEASES/tag/$it" } ?: RELEASES) },
            )
        }
        Panel {
            Line(
                "反馈问题",
                "GitHub 反馈公开可见，请勿填写私人信息或上传原片。",
                Icons.Rounded.Feedback,
                action = { open("$REPO/issues/new") },
            )
            Line(
                "源代码与开源许可",
                "LibRaw · FFmpegKit · AndroidX",
                Icons.Rounded.Code,
                action = { notices = true },
            )
        }
        Small(
            "媒体在本机处理。检查更新时只向 GitHub 查询版本，不上传文件或任务记录。打开外部链接及分享时由你选择是否继续。",
            Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
        )
    }
    if (notices) Licenses({ notices = false }, { open(REPO) })
    if (help)
        AlertDialog(
            onDismissRequest = { help = false },
            title = { Heading("使用帮助") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("选择同一类型的文件，设置格式和大小后点击「开始导出」。视频一次一个，其他类型一次最多 100 个。")
                    Text("任务可以在后台处理。系统中断后请重新选择文件。大小为估算目标，结果以任务记录为准。")
                    Text(
                        "图片和 RAW 存在 Pictures/PocketMedia，视频在 Movies/PocketMedia，音频在 Music/PocketMedia。"
                    )
                    Text("建议至少预留原文件大小两倍的空间。清空记录不会删除导出的文件。")
                }
            },
            confirmButton = { TextButton({ help = false }) { Text("知道了") } },
        )
}

@Composable
private fun Licenses(close: () -> Unit, repo: () -> Unit) {
    val assets = LocalContext.current.assets
    val names = remember { assets.list("notices").orEmpty().toList() }
    var selected by remember { mutableStateOf<String?>(null) }
    fun back() {
        if (selected == null) close() else selected = null
    }
    AlertDialog(
        onDismissRequest = { back() },
        title = { Heading(selected?.removeSuffix(".txt") ?: "开源组件") },
        text = {
            key(selected) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val name = selected
                    if (name == null) {
                        Line("GitHub 源代码", icon = Icons.Rounded.Code, action = repo)
                        Small("FFmpegKit Full GPL 8.1.9 · LibRaw 0.22.3 · AndroidX")
                        names.forEach { file ->
                            Line(file.removeSuffix(".txt"), action = { selected = file })
                        }
                    } else {
                        val license =
                            remember(name) {
                                assets.open("notices/$name").bufferedReader().use { it.readText() }
                            }
                        Small(license)
                    }
                }
            }
        },
        confirmButton = { TextButton({ back() }) { Text(if (selected == null) "关闭" else "返回") } },
    )
}
