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
    RESULT,
}

val homeTabs = listOf(MediaTab.AUDIO, MediaTab.IMAGE, MediaTab.VIDEO)

val MediaTab.homeTab: MediaTab
    get() = if (this == MediaTab.RAW) MediaTab.IMAGE else this

internal fun restoredTab(saved: String?): MediaTab =
    MediaTab.entries.firstOrNull { it.name == saved }?.homeTab?.takeIf { it in homeTabs }
        ?: MediaTab.AUDIO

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

class Draft(val operation: Operation) {
    val tool
        get() = operation.type

    var files by mutableStateOf(emptyList<SelectedFile>())
    var info by mutableStateOf<MediaInfo?>(null)
    var image by mutableStateOf(ImageTaskConfig())
    var raw by mutableStateOf(RawTaskConfig())
    var video by mutableStateOf(VideoTaskConfig(mode = VideoMode.CONVERT))
    var audio by mutableStateOf(AudioTaskConfig())
    var audioMetadata by mutableStateOf<Map<SelectedFile, MediaInfo>>(emptyMap())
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
        val inputName = if (files.size == 1) files.first().displayName else "${files.size} 个文件"
        val title = "${operation.title} · $inputName"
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
        checkJob = viewModelScope.launch {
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
    var draft by mutableStateOf(Draft(Operation.PHOTO_FORMAT))
        private set

    var category by mutableStateOf(restoredTab(preferences.getString("category", null)))
        private set

    private val inputs = mutableStateMapOf<MediaTab, Selection>()
    val input
        get() = inputs[category]

    private val drafts = mutableMapOf<Operation, Draft>()
    var fromHistory by mutableStateOf(false)
        private set

    private var pickType: MediaTab? = null
    private var pickAction: Operation? = null
    var loading by mutableStateOf(false)
    var selectedTask by mutableStateOf<String?>(null)
    var backgroundTask by mutableStateOf<String?>(null)
        private set
    private var loadingJob: Job? = null

    fun choose(tab: MediaTab) {
        if (loading || tab.homeTab !in homeTabs) return
        category = tab
        preferences.edit().putString("category", tab.homeTab.name).apply()
    }

    fun clearFiles() {
        inputs.remove(category)
        operations(category).forEach { drafts.remove(it) }
        if (draft.tool == category) draft = Draft(Operation.PHOTO_FORMAT)
    }

    fun remove(file: SelectedFile) {
        val remaining = draft.files - file
        if (remaining.isEmpty()) return
        val info = if (draft.files.first() == file) null else draft.info
        inputs[category] = Selection(remaining, info)
        operations(category).forEach { op ->
            drafts[op]?.let {
                it.files = remaining
                it.info = info
            }
        }
        if (category == MediaTab.AUDIO && info == null) {
            val current = input
            viewModelScope.launch {
                val newInfo =
                    runCatching { MediaProbe.probeUriFast(context, remaining.first()) }.getOrNull()
                        ?: return@launch
                if (inputs[MediaTab.AUDIO] === current) {
                    inputs[MediaTab.AUDIO] = Selection(remaining, newInfo)
                    operations(MediaTab.AUDIO).forEach { op ->
                        drafts[op]?.let { d ->
                            d.info = newInfo
                            if (
                                op.trim &&
                                    newInfo.durationMs > 0 &&
                                    d.audio.endMs > newInfo.durationMs
                            )
                                d.audio =
                                    d.audio.copy(
                                        startMs = 0,
                                        endMs = minOf(60000L, newInfo.durationMs),
                                    )
                        }
                    }
                }
            }
        }
    }

    fun edit(op: Operation, reset: Boolean = false) {
        val selection = inputs[op.type] ?: return
        if (loading || op.type != category) return
        if (reset) drafts.remove(op)
        draft = drafts.getOrPut(op) { op.newDraft(selection.files, selection.info) }
        page = Page.EDIT
    }

    fun navigate(to: Page) {
        loadingJob?.cancel()
        loading = false
        if (to == Page.HOME) {
            // Records are newest first. The last submitted job will finish last.
            tasks.value.firstOrNull { it.active }?.let { backgroundTask = it.id }
        }
        if (to == Page.TASKS) backgroundTask = null
        selectedTask = null
        page = to
    }

    fun addAnother() {
        navigate(Page.HOME)
        if (category == MediaTab.RAW) choose(MediaTab.IMAGE)
    }

    fun dismissCompletion(id: String) {
        if (backgroundTask == id) backgroundTask = null
    }

    fun result(id: String, history: Boolean = true) {
        navigate(Page.RESULT)
        dismissCompletion(id)
        selectedTask = id
        fromHistory = history
    }

    fun back() {
        when {
            loading -> {
                loadingJob?.cancel()
                loading = false
            }
            page == Page.RESULT && fromHistory -> navigate(Page.TASKS)
            page == Page.HOME && category == MediaTab.RAW -> choose(MediaTab.IMAGE)
            page == Page.HOME -> clearFiles()
            else -> navigate(Page.HOME)
        }
    }

    fun preparePicker(type: MediaTab?, op: Operation?) {
        pickType = type
        pickAction = op
    }

    fun picked(uris: List<Uri>) {
        val expected = pickType
        val op = pickAction
        preparePicker(null, null)
        if (uris.isNotEmpty()) load(uris, expected, op)
    }

    fun load(uris: List<Uri>, expected: MediaTab? = null, op: Operation? = null) {
        if (uris.isEmpty()) return
        if (uris.size > 100) return say("一次最多处理 100 个文件，请分批选择")
        loadingJob?.cancel()
        loading = true
        loadingJob = viewModelScope.launch {
            try {
                val files =
                    withContext(Dispatchers.IO) {
                        uris.distinct().map {
                            ensureActive()
                            require(it.scheme == "content")
                            StorageHelper.querySelectedFile(context, it)
                        }
                    }
                val firstType = detect(files.first())
                val tool =
                    if (expected == MediaTab.IMAGE && op == null && firstType == MediaTab.RAW)
                        MediaTab.RAW
                    else expected ?: firstType ?: return@launch say("无法识别文件，请从首页选择对应类型")
                if (
                    files.any {
                        val kind = detect(it)
                        kind != tool &&
                            !(tool == MediaTab.RAW && kind == null && expected == MediaTab.RAW)
                    }
                ) {
                    val types = files.mapTo(mutableSetOf(), ::detect)
                    return@launch say(
                        if (MediaTab.RAW in types && MediaTab.IMAGE in types)
                            "普通照片和 RAW 原片请分开选择"
                        else if (firstType == MediaTab.RAW && tool != MediaTab.RAW)
                            "这是 RAW 原片，请打开「照片」底部的「RAW 原片」"
                        else if (firstType != null && firstType != tool)
                            "选中的是${firstType.title}，请切换到「${firstType.title}」"
                        else "请只选择同一类型的${tool.title}文件"
                    )
                }
                if (tool == MediaTab.VIDEO && files.size > 1) return@launch say("视频需要逐个处理，请只选择一个")
                val metadata =
                    when (tool) {
                        MediaTab.VIDEO,
                        MediaTab.AUDIO -> MediaProbe.probeUriFast(context, files.first())
                        MediaTab.IMAGE ->
                            withContext(Dispatchers.IO) { photoInfo(context, files.first()) }
                        else -> null
                    }
                ensureActive()
                acceptFiles(
                    tool,
                    Selection(files, metadata),
                    op ?: Operation.RAW_DEVELOP.takeIf { tool == MediaTab.RAW && expected == null },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                say("无法读取文件，请先保存到本机再选择")
            } finally {
                if (isActive) loading = false
            }
        }
    }

    internal fun acceptFiles(tool: MediaTab, selection: Selection, op: Operation?) {
        require(selection.files.isNotEmpty() && (op == null || tool == op.type))
        loading = false
        choose(tool)
        clearFiles()
        inputs[tool] = selection
        if (op != null) edit(op) else page = Page.HOME
    }

    fun submit() {
        if (loading || page != Page.EDIT || draft.files.isEmpty()) return
        if (draft.operation.trim && (draft.info?.durationMs ?: 100L) in 1L..99L)
            return say("截取片段至少需要 0.1 秒")
        draft.audioPreflight()?.let {
            if (it.pending) return say("正在读取录音时长，请稍候")
            if (it.blocked) return say("当前上限过小，请提高上限或更换格式")
        }
        val task = draft.request()
        if (TaskRunnerService.queueFull) return say("等待队列已满，请稍后再添加任务")
        if (!TaskRunnerService.enqueue(context, task)) return say("无法启动任务，请检查后台运行权限后重试")
        result(task.id, false)
    }

    fun retry(id: String) {
        if (TaskRunnerService.retry(context, id)) {
            tasks.value.firstOrNull()?.let { result(it.id, fromHistory) }
        } else say("任务无法重新启动，请重新选取文件")
    }
}

private fun photoInfo(context: Context, file: SelectedFile): MediaInfo? =
    runCatching {
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(file.uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
            val rotated =
                runCatching {
                        context.contentResolver.openInputStream(file.uri)?.use {
                            androidx.exifinterface.media.ExifInterface(it).rotationDegrees % 180 !=
                                0
                        }
                    }
                    .getOrNull() == true
            MediaInfo(
                width = if (rotated) opts.outHeight else opts.outWidth,
                height = if (rotated) opts.outWidth else opts.outHeight,
                sizeBytes = file.sizeBytes,
            )
        }
        .getOrNull()
