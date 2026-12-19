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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
            val darkTop = dark || vm.page == Page.HOME
            LaunchedEffect(dark, darkTop) {
                val bars = SystemBarStyle.auto(0, 0) { dark }
                enableEdgeToEdge(SystemBarStyle.auto(0, 0) { darkTop }, bars)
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
            intent.getStringExtra("id")?.let { vm.result(it) } ?: vm.navigate(Page.TASKS)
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
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { vm.picked(it) }
    val video = rememberLauncherForActivityResult(OpenDocument()) { vm.picked(listOfNotNull(it)) }
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) { granted ->
            if (granted || Build.VERSION.SDK_INT >= 33) vm.submit()
            else vm.say("需要允许存储权限才能保存文件，请在设置中开启")
        }
    fun pick(op: Operation?) {
        if (vm.loading) return
        val tool = op?.type ?: vm.category
        vm.preparePicker(tool, op)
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
            .onFailure {
                vm.preparePicker(null, null)
                vm.say("请先启用系统文件选择器")
            }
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
    val home = vm.page == Page.HOME
    val selected = tasks.firstOrNull { it.id == vm.selectedTask }
    BackHandler(!home || vm.loading || vm.input != null || vm.category == MediaTab.RAW) { vm.back() }
    Scaffold(
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(state) },
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Surface(color = if (home) colors.surface else colors.background) {
                Column(
                    Modifier.navigationBarsPadding()
                        .imePadding()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (home) MediaDock(vm)
                    if (edit) {
                        val d = vm.draft
                        Row(
                            Modifier.widthIn(max = 680.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val n = d.files.size
                            val action =
                                if (d.operation.trim) "导出片段"
                                else if (d.operation == Operation.VIDEO_EXTRACT) "提取" else "导出"
                            val prefix = if (tasks.any { it.active }) "排队" else ""
                            val check = d.audioPreflight()
                            val busy = vm.loading || check?.pending == true
                            val blocked = check?.blocked == true
                            PrimaryAction(
                                when {
                                    busy -> "正在读取…"
                                    blocked -> "请调整大小上限"
                                    else -> "$prefix$action ${d.outputName}" + if (n > 1) "  ·  $n 个" else ""
                                },
                                enabled = !busy && !blocked && n > 0,
                                action = ::submit,
                            )
                        }
                    }
                }
            }
        },
    ) { pad ->
        val safe =
            if (home) Modifier
            else
                Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    )
                )
        Box(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).then(safe),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = if (home) 1400.dp else 720.dp).fillMaxSize()) {
                if (!home) {
                    val title =
                        when (vm.page) {
                            Page.TASKS -> "处理历史"
                            Page.SETTINGS -> "设置"
                            Page.RESULT -> if (selected?.active == true) "任务进度" else "导出结果"
                            else -> vm.draft.operation.title
                        }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 64.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(vm::back) {
                            Icon(Icons.Rounded.ChevronLeft, "返回", Modifier.size(29.dp))
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(
                                title,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (edit) {
                            TextButton(
                                { vm.edit(vm.draft.operation, true) },
                                Modifier.width(52.dp),
                                contentPadding = PaddingValues(0.dp),
                                enabled = !vm.loading,
                            ) {
                                Text("重置")
                            }
                        } else if (vm.page == Page.RESULT && !vm.fromHistory) {
                            IconButton({ vm.navigate(Page.TASKS) }) {
                                Icon(Icons.Rounded.History, "处理历史")
                            }
                        } else Spacer(Modifier.width(48.dp))
                    }
                }
                when (vm.page) {
                    Page.HOME -> Home(vm, tasks, ::pick)
                    Page.EDIT -> key(vm.draft) { Editor(vm) { pick(vm.draft.operation) } }
                    Page.TASKS -> TasksScreen(vm, tasks)
                    Page.RESULT -> ResultScreen(vm, selected, tasks)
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
