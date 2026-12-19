package com.pocketmedia.tool.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketmedia.tool.BuildConfig
import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

enum class Page {
    HOME,
    TASKS,
    SETTINGS,
    EDIT,
}

val tools = listOf(MediaTab.IMAGE, MediaTab.RAW, MediaTab.VIDEO, MediaTab.AUDIO)
val MediaTab.actionName
    get() =
        when (this) {
            MediaTab.IMAGE -> "图片处理"
            MediaTab.RAW -> "RAW 转换"
            MediaTab.VIDEO -> "视频处理"
            MediaTab.AUDIO -> "音频处理"
            MediaTab.TASKS -> "处理记录"
        }

fun detect(file: SelectedFile): MediaTab? {
    val ext = Formatters.extension(file.displayName)
    val type = file.mimeType.orEmpty()
    return when {
        ext in
            setOf(
                "arw",
                "dng",
                "nef",
                "nrw",
                "cr2",
                "cr3",
                "orf",
                "raf",
                "rw2",
                "pef",
                "srw",
                "raw",
                "3fr",
                "rwl",
                "sr2",
                "x3f",
                "iiq",
                "erf",
            ) || type.contains("dng") || type.contains("sony-arw") -> MediaTab.RAW
        type.startsWith("image/") ||
            ext in
                setOf(
                    "jpg",
                    "jpeg",
                    "heic",
                    "png",
                    "tif",
                    "tiff",
                    "bmp",
                    "gif",
                    "avif",
                    "webp",
                    "heif",
                ) -> MediaTab.IMAGE
        type.startsWith("audio/") ||
            ext in setOf("m4a", "mp3", "wav", "opus", "flac", "aac", "ogg", "amr", "aiff", "wma") ->
            MediaTab.AUDIO
        type.startsWith("video/") ||
            ext in
                setOf(
                    "mov",
                    "mp4",
                    "webm",
                    "m4v",
                    "mkv",
                    "avi",
                    "wmv",
                    "flv",
                    "ts",
                    "m2ts",
                    "3gp",
                ) -> MediaTab.VIDEO
        else -> null
    }
}

class Draft(val tool: MediaTab) {
    var files by mutableStateOf(emptyList<SelectedFile>())
    var info by mutableStateOf<MediaInfo?>(null)
    var image by mutableStateOf(ImageTaskConfig())
    var raw by mutableStateOf(RawTaskConfig())
    var video by mutableStateOf(VideoTaskConfig(mode = VideoMode.CONVERT))
    var audio by mutableStateOf(AudioTaskConfig())
    val destination
        get() =
            when (tool) {
                MediaTab.AUDIO -> OutputKind.AUDIO
                MediaTab.VIDEO ->
                    if (video.mode == VideoMode.CONVERT && video.outputFormat.isAudioOnly)
                        OutputKind.AUDIO
                    else OutputKind.VIDEO
                else -> OutputKind.IMAGE
            }

    fun request(): MediaTaskRequest {
        val title =
            if (files.size == 1) files.first().displayName else "${tool.label} · ${files.size} 个文件"
        return when (tool) {
            MediaTab.IMAGE ->
                MediaTaskRequest.ImageBatch(title = title, files = files, config = image)
            MediaTab.RAW -> MediaTaskRequest.RawBatch(title = title, files = files, config = raw)
            MediaTab.AUDIO ->
                MediaTaskRequest.AudioBatch(title = title, files = files, config = audio)
            MediaTab.VIDEO ->
                MediaTaskRequest.VideoJob(title = title, files = files, config = video)
            else -> error("Unsupported tool")
        }
    }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val context
        get() = getApplication<Application>()

    val tasks = TaskRunnerService.tasks
    private val events = Channel<String>(Channel.BUFFERED)
    val messages = events.receiveAsFlow()

    fun say(text: String) {
        events.trySend(text)
    }

    val preferences = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var atLaunch by mutableStateOf(preferences.getBoolean("atLaunch", !BuildConfig.DEBUG))
        private set

    var offer by mutableStateOf<String?>(null)
        private set

    private var lastCheck: Long? = null
    private var checkJob: Job? = null

    fun setLaunchUpdates(enabled: Boolean) {
        atLaunch = enabled
        preferences.edit().putBoolean("atLaunch", enabled).apply()
        if (!enabled) {
            checkJob?.cancel()
            offer = null
        }
    }

    internal fun checkOnOpen(fetch: suspend () -> String? = ::checkRelease) {
        if (!atLaunch || offer != null || checkJob?.isActive == true) return
        val now = android.os.SystemClock.elapsedRealtime()
        // Ignore rotations and short trips to system pickers.
        if (lastCheck?.let { now - it < 60_000L } == true) return
        lastCheck = now
        checkJob =
            viewModelScope.launch {
                val tag = runCatching { fetch() }.getOrNull() ?: return@launch
                if (isActive && atLaunch) presentRelease(tag, false)
            }
    }

    fun presentRelease(tag: String, manual: Boolean): Boolean {
        val skip = if (manual) null else preferences.getString("skipRelease", null)
        if (!shouldOffer(tag, BuildConfig.VERSION_CODE, BuildConfig.BUILD_TYPE == "release", skip))
            return false
        offer = tag
        return true
    }

    fun dismissRelease(skip: Boolean = false) {
        if (skip) preferences.edit().putString("skipRelease", offer).apply()
        offer = null
    }

    var theme by mutableIntStateOf(preferences.getInt("theme", 0))
    var page by mutableStateOf(Page.HOME)
    var draft by mutableStateOf(Draft(MediaTab.IMAGE))
    var loading by mutableStateOf(false)
    var selectedTask by mutableStateOf<String?>(null)
    private var loadingJob: Job? = null

    fun edit(tool: MediaTab) {
        draft = Draft(tool)
        page = Page.EDIT
    }

    fun navigate(to: Page) {
        loadingJob?.cancel()
        loading = false
        selectedTask = null
        page = to
    }

    fun load(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size > 100) return say("一次最多处理 100 个文件，请分批选择")
        val expected = if (page == Page.EDIT) draft.tool else null
        loadingJob?.cancel()
        loading = true
        loadingJob =
            viewModelScope.launch {
                try {
                    val files =
                        withContext(Dispatchers.IO) {
                            uris.distinct().map {
                                ensureActive()
                                require(it.scheme == "content")
                                StorageHelper.querySelectedFile(context, it)
                            }
                        }
                    val tool =
                        expected
                            ?: detect(files.first())
                            ?: return@launch say("无法识别文件类型，请从下方工具手动选择")
                    if (
                        files.any {
                            detect(it) != tool &&
                                !(tool == MediaTab.RAW &&
                                    detect(it) in listOf(null, MediaTab.IMAGE))
                        }
                    ) {
                        return@launch say("请只选择同一类型的${tool.label}文件")
                    }
                    if (tool == MediaTab.VIDEO && files.size > 1)
                        return@launch say("视频需要逐个处理，请只选择一个")
                    val metadata =
                        if (tool == MediaTab.VIDEO || tool == MediaTab.AUDIO)
                            MediaProbe.probeUriFast(context, files.first())
                        else null
                    if (expected == null) edit(tool)
                    draft.files = files
                    draft.info = metadata
                    val duration = metadata?.durationMs ?: 0
                    if (duration > 0) {
                        draft.video =
                            draft.video.copy(startMs = 0, endMs = minOf(30_000L, duration))
                        draft.audio =
                            draft.audio.copy(startMs = 0, endMs = minOf(60_000L, duration))
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    say("无法读取文件，请先保存到本机再选择")
                } finally {
                    if (isActive) loading = false
                }
            }
    }

    fun submit() {
        if (loading || page != Page.EDIT || draft.files.isEmpty()) return
        if (!TaskRunnerService.enqueue(context, draft.request())) return say("无法启动任务，请检查队列或后台运行权限")
        navigate(Page.TASKS)
        selectedTask = tasks.value.firstOrNull { it.status == TaskStatus.QUEUED }?.id
    }

    fun retry(id: String) {
        if (TaskRunnerService.retry(context, id)) {
            selectedTask = tasks.value.firstOrNull { it.status == TaskStatus.QUEUED }?.id
        } else say("任务无法重新启动，请重新选取文件")
    }
}
