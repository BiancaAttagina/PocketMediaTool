package com.pocketmedia.tool

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CameraEnhance
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocketmedia.tool.model.MediaTab
import com.pocketmedia.tool.model.TaskStatus
import com.pocketmedia.tool.ui.MainViewModel
import com.pocketmedia.tool.ui.screens.AudioScreen
import com.pocketmedia.tool.ui.screens.ImageScreen
import com.pocketmedia.tool.ui.screens.RawScreen
import com.pocketmedia.tool.ui.screens.TasksScreen
import com.pocketmedia.tool.ui.screens.VideoScreen
import com.pocketmedia.tool.ui.theme.PocketMediaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PocketMediaTheme {
                PocketMediaRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PocketMediaRoot(vm: MainViewModel = viewModel()) {
    val activeTab by vm.activeTab.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val toastMsg by vm.snackbarMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val runningCount = tasks.count { it.status == TaskStatus.RUNNING }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 静默处理，拒绝后仍可正常处理文件 */ }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        if (perms.isNotEmpty()) permissionLauncher.launch(perms.toTypedArray())
    }

    LaunchedEffect(toastMsg) {
        val msg = toastMsg ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.consumeSnackbar()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val subtitle = when (activeTab) {
                        MediaTab.IMAGE -> "图片转换 / 压缩 / 切片"
                        MediaTab.RAW -> "RAW 解码转正常 JPEG"
                        MediaTab.VIDEO -> "视频转换 / 目标大小 / 分段"
                        MediaTab.AUDIO -> "音频转换 / 目标大小 / 分段"
                        MediaTab.TASKS -> "任务进度与导出结果"
                    }
                    Text("口袋媒体工具 · $subtitle")
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                MediaTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        MediaTab.IMAGE -> Icons.Default.Image
                        MediaTab.RAW -> Icons.Default.CameraEnhance
                        MediaTab.VIDEO -> Icons.Default.Videocam
                        MediaTab.AUDIO -> Icons.Default.AudioFile
                        MediaTab.TASKS -> Icons.Default.TaskAlt
                    }
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { vm.selectTab(tab) },
                        icon = {
                            if (tab == MediaTab.TASKS && runningCount > 0) {
                                BadgedBox(badge = { Badge { Text(runningCount.toString()) } }) {
                                    Icon(icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (activeTab) {
                MediaTab.IMAGE -> ImageScreen(vm)
                MediaTab.RAW -> RawScreen(vm)
                MediaTab.VIDEO -> VideoScreen(vm)
                MediaTab.AUDIO -> AudioScreen(vm)
                MediaTab.TASKS -> TasksScreen(vm)
            }
        }
    }
}
