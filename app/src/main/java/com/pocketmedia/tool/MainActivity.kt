package com.pocketmedia.tool

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.*
import com.pocketmedia.tool.ui.components.*
import com.pocketmedia.tool.ui.screens.*
import com.pocketmedia.tool.ui.theme.PocketMediaTheme

class MainActivity : ComponentActivity() {
    private val vm by viewModels<MainViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) route(intent)
        setContent {
            val dark =
                when (vm.theme) {
                    1 -> false
                    2 -> true
                    else -> isSystemInDarkTheme()
                }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(0, 0) { dark }
                enableEdgeToEdge(bars, bars)
            }
            PocketMediaTheme(dark) { PocketMediaRoot(vm) }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.checkOnOpen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route(intent)
    }

    private fun route(intent: Intent) {
        if (intent.action == TaskRunnerService.OPEN_TASKS) {
            vm.navigate(Page.TASKS)
            vm.selectedTask = intent.getStringExtra("id")
            return
        }
        // A share only opens the editor. Never consume a private URI or export without a tap.
        if (intent.action !in setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) return
        val files =
            runCatching {
                    if (intent.action == Intent.ACTION_SEND) {
                        listOfNotNull(
                            IntentCompat.getParcelableExtra(
                                intent,
                                Intent.EXTRA_STREAM,
                                Uri::class.java,
                            )
                        )
                    } else {
                        IntentCompat.getParcelableArrayListExtra(
                                intent,
                                Intent.EXTRA_STREAM,
                                Uri::class.java,
                            )
                            .orEmpty()
                    }
                }
                .getOrNull()
                .orEmpty()
        if (
            files.isEmpty() ||
                files.size > 100 ||
                files.any {
                    it.scheme != "content" ||
                        it.authority == "$packageName.fileprovider" ||
                        checkUriPermission(
                            it,
                            android.os.Process.myPid(),
                            android.os.Process.myUid(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        ) != PackageManager.PERMISSION_GRANTED
                }
        ) {
            android.widget.Toast.makeText(
                    this,
                    "无法读取分享内容，请从首页选择文件",
                    android.widget.Toast.LENGTH_LONG,
                )
                .show()
            return
        }
        vm.navigate(Page.HOME)
        vm.load(files)
    }
}

@Composable
fun PocketMediaRoot(vm: MainViewModel) {
    val tasks by vm.tasks.collectAsState()
    val state = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { vm.load(it) }
    val video =
        rememberLauncherForActivityResult(OpenDocument()) { it?.let { vm.load(listOf(it)) } }
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) { granted ->
            if (granted || Build.VERSION.SDK_INT >= 33) vm.submit()
            else vm.say("需要允许存储权限才能保存文件，请在设置中开启")
        }
    fun pick() {
        val tool = vm.draft.tool.takeIf { vm.page == Page.EDIT }
        runCatching {
                if (tool == MediaTab.VIDEO) video.launch(arrayOf("video/*"))
                else
                    picker.launch(
                        arrayOf(
                            when (tool) {
                                MediaTab.IMAGE -> "image/*"
                                MediaTab.AUDIO -> "audio/*"
                                else -> "*/*"
                            }
                        )
                    )
            }
            .onFailure { vm.say("请先启用系统文件选择器") }
    }
    fun submit() {
        val p =
            when {
                Build.VERSION.SDK_INT <= 28 -> Manifest.permission.WRITE_EXTERNAL_STORAGE
                Build.VERSION.SDK_INT >= 33 && !vm.preferences.getBoolean("asked", false) ->
                    Manifest.permission.POST_NOTIFICATIONS
                else -> null
            }
        if (
            p != null &&
                ContextCompat.checkSelfPermission(vm.context, p) !=
                    PackageManager.PERMISSION_GRANTED
        ) {
            vm.preferences.edit().putBoolean("asked", true).apply()
            permission.launch(p)
        } else vm.submit()
    }
    LaunchedEffect(vm) {
        vm.messages.collect {
            state.currentSnackbarData?.dismiss()
            state.showSnackbar(it)
        }
    }
    if (!vm.loading && vm.page in listOf(Page.HOME, Page.SETTINGS)) {
        vm.offer?.let { tag ->
            val stable = BuildConfig.BUILD_TYPE == "release"
            AlertDialog(
                onDismissRequest = { vm.dismissRelease() },
                title = { Heading(if (stable) "发现新版本 $tag" else "正式版 $tag 已发布") },
                text = {
                    Column {
                        Text("当前版本 ${BuildConfig.VERSION_NAME}")
                        Text(
                            if (stable) "将从 GitHub 下载 APK，打开文件后按系统提示确认安装。"
                            else "正式版与测试版分开安装，任务记录不互通。下载后请打开 APK 确认安装。",
                            Modifier.padding(top = 10.dp),
                        )
                        TextButton({ openRelease(vm, "$RELEASES/tag/$tag") }) { Text("查看更新说明") }
                        TextButton({ vm.dismissRelease(true) }) { Text("跳过此版") }
                    }
                },
                confirmButton = {
                    Button({ if (openRelease(vm, apkUrl(tag))) vm.dismissRelease() }) {
                        Text("下载 APK")
                    }
                },
                dismissButton = { TextButton({ vm.dismissRelease() }) { Text("稍后") } },
            )
        }
    }
    val edit = vm.page == Page.EDIT
    BackHandler(vm.page != Page.HOME || vm.loading) { vm.navigate(Page.HOME) }
    Scaffold(
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(state) },
        contentWindowInsets =
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        bottomBar = {
            Surface(color = colors.surface) {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    if (edit) {
                        val empty = vm.draft.files.isEmpty()
                        Button(
                            onClick = { if (empty) pick() else submit() },
                            enabled = !vm.loading,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 12.dp)
                                    .heightIn(min = 54.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = colors.onSurface,
                                    contentColor = colors.surface,
                                ),
                        ) {
                            Icon(if (empty) Icons.Rounded.Add else Icons.Rounded.FileDownload, null)
                            Spacer(Modifier.width(9.dp))
                            Text(
                                when {
                                    vm.loading -> "读取中…"
                                    empty -> "选择文件"
                                    else ->
                                        "导出" +
                                            if (vm.draft.files.size > 1) "（${vm.draft.files.size}）"
                                            else ""
                                },
                                fontSize = 16.sp,
                            )
                        }
                    } else {
                        NavigationBar(
                            containerColor = colors.surface,
                            windowInsets = WindowInsets(0),
                        ) {
                            listOf(
                                    Triple(Page.HOME, "转换", Icons.Outlined.SwapHoriz),
                                    Triple(Page.TASKS, "记录", Icons.Outlined.History),
                                    Triple(Page.SETTINGS, "设置", Icons.Outlined.Settings),
                                )
                                .forEach { (page, label, icon) ->
                                    NavigationBarItem(
                                        selected = vm.page == page,
                                        colors =
                                            NavigationBarItemDefaults.colors(
                                                selectedIconColor = colors.primary,
                                                selectedTextColor = colors.primary,
                                                indicatorColor =
                                                    androidx.compose.ui.graphics.Color.Transparent,
                                                unselectedIconColor = colors.onSurfaceVariant,
                                                unselectedTextColor = colors.onSurfaceVariant,
                                            ),
                                        onClick = { vm.navigate(page) },
                                        icon = {
                                            val n = tasks.count { it.active }
                                            if (page == Page.TASKS && n > 0)
                                                BadgedBox(
                                                    badge = { Badge { Text(n.toString()) } }
                                                ) {
                                                    Icon(icon, null)
                                                }
                                            else Icon(icon, null)
                                        },
                                        label = { Text(label, fontSize = 13.sp) },
                                    )
                                }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                if (vm.page != Page.HOME)
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 60.dp)
                            .padding(start = if (edit) 6.dp else 20.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (edit)
                            IconButton({ vm.navigate(Page.HOME) }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回首页")
                            }
                        Heading(
                            when (vm.page) {
                                Page.TASKS -> "处理记录"
                                Page.SETTINGS -> "设置"
                                else -> vm.draft.tool.actionName
                            },
                            Modifier.weight(1f),
                        )
                        if (edit)
                            TextButton({
                                val d = vm.draft
                                vm.draft =
                                    Draft(d.tool).also {
                                        it.files = d.files
                                        it.info = d.info
                                    }
                            }) {
                                Text("重置")
                            }
                    }
                when (vm.page) {
                    Page.HOME -> Home(vm, tasks, ::pick)
                    Page.EDIT -> Editor(vm, ::pick)
                    Page.TASKS -> TasksScreen(vm, tasks)
                    Page.SETTINGS -> Settings(vm)
                }
            }
        }
    }
}

private fun openRelease(vm: MainViewModel, url: String): Boolean =
    runCatching {
            vm.context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }
        .getOrElse {
            vm.say("没有可用的浏览器")
            false
        }
