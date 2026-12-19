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
        GroupLabel("通用")
        Panel {
            Pick("外观", listOf(0, 1, 2), vm.theme, { listOf("跟随系统", "浅色", "深色")[it] }) {
                vm.theme = it
                vm.preferences.edit().putInt("theme", it).apply()
            }
            DividerLine()
            Line("帮助与保存位置", action = { help = true })
        }
        GroupLabel("版本与更新")
        Panel {
            Line("版本", value = BuildConfig.VERSION_NAME)
            DividerLine()
            Line(
                if (checking) "正在检查…" else "检查更新",
                result.ifBlank { null },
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
                                        vm.presentRelease(tag, true) ->
                                            "发现正式版 $tag".also { available = tag }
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
            DividerLine()
            Toggle("打开时检查更新", vm.atLaunch) { vm.setLaunchUpdates(it) }
            DividerLine()
            Toggle("每天检查并通知", updates) {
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
            DividerLine()
            Line(
                "GitHub 发布页",
                if (BuildConfig.BUILD_TYPE == "release") "下载 APK 后按系统提示安装" else "测试版与正式版分开安装",
                action = { open(available?.let { "$RELEASES/tag/$it" } ?: RELEASES) },
            )
        }
        GroupLabel("支持")
        Panel {
            Line("反馈问题", "GitHub 反馈公开可见，请勿填写私人信息或上传原片。", action = { open("$REPO/issues/new") })
            DividerLine()
            Line("源代码与开源许可", action = { notices = true })
        }
        Small(
            "文件在本机处理。检查更新只向 GitHub 查询正式版，不上传文件或记录。",
            Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
        )
    }
    if (notices)
        Licenses({ notices = false }) {
            val version = BuildConfig.VERSION_NAME
            open(if (BuildConfig.DEBUG) REPO else "$RELEASES/tag/v$version")
        }
    if (help)
        AlertDialog(
            onDismissRequest = { help = false },
            title = { Heading("使用帮助") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("从「音频」「照片」「视频」选择操作，或先选文件再处理。视频一次一个，其他类型一次最多 100 个。")
                    Text("提交后可以返回首页添加任务，或切换到其他应用。任务按顺序处理，点首页左上角「处理历史」可查看进度和结果。请勿强行停止应用，若系统中断任务需重新处理。")
                    Text(
                        "图片和 RAW 存在 Pictures/PocketMedia，视频在 Movies/PocketMedia，音频在 Music/PocketMedia。"
                    )
                    Text("在「照片」底部打开「RAW 原片」。RAW 转换会参考机内照片调整亮度。拖动曝光滑杆可调节明暗，轻点 EV 数值归零。选择「提取机内照片」可直接使用相机写入的画面。")
                    Text("压缩音频时，每个文件都必须符合上限，1 MB 按 100 万字节计算。照片、视频和分段大小为估算值。建议预留原文件大小两倍的空间。清空记录不会删除导出的文件。")
                }
            },
            confirmButton = { TextButton({ help = false }) { Text("知道了") } },
        )
}

@Composable
private fun DividerLine() = HorizontalDivider(thickness = .5.dp, color = colors.outlineVariant)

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
        title = { Heading(selected?.removeSuffix(".txt") ?: "源代码与开源许可") },
        text = {
            key(selected) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val name = selected
                    if (name == null) {
                        Line("本版本的源代码", icon = Icons.Rounded.Code, action = repo)
                        Small("格式转换 · GPLv3\nFFmpegKit Full GPL 8.1.9 · LibRaw 0.22.3 · AndroidX")
                        names.forEach { file ->
                            Line(file.removeSuffix(".txt"), action = { selected = file })
                        }
                    } else {
                        val license =
                            remember(name) {
                                assets.open("notices/$name").bufferedReader().use { it.readText() }
                            }
                        remember(license) { license.split("\n\n────────────\n\n") }
                            .forEachIndexed { index, section ->
                                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 12.dp))
                                Small(section)
                            }
                    }
                }
            }
        },
        confirmButton = { TextButton({ back() }) { Text(if (selected == null) "关闭" else "返回") } },
    )
}
