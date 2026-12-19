package com.pocketmedia.tool.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketmedia.tool.engine.MediaProbe
import com.pocketmedia.tool.engine.StorageHelper
import com.pocketmedia.tool.engine.TaskRunnerService
import com.pocketmedia.tool.model.AudioTaskConfig
import com.pocketmedia.tool.model.ImageTaskConfig
import com.pocketmedia.tool.model.MediaInfo
import com.pocketmedia.tool.model.MediaTab
import com.pocketmedia.tool.model.MediaTaskRequest
import com.pocketmedia.tool.model.RawTaskConfig
import com.pocketmedia.tool.model.SelectedFile
import com.pocketmedia.tool.model.TaskRecord
import com.pocketmedia.tool.model.VideoTaskConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx get() = getApplication<Application>()

    private val _activeTab = MutableStateFlow(MediaTab.IMAGE)
    val activeTab: StateFlow<MediaTab> = _activeTab.asStateFlow()

    val tasks: StateFlow<List<TaskRecord>> = TaskRunnerService.tasks

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    // Image state
    private val _imageFiles = MutableStateFlow<List<SelectedFile>>(emptyList())
    val imageFiles: StateFlow<List<SelectedFile>> = _imageFiles.asStateFlow()
    private val _imageConfig = MutableStateFlow(ImageTaskConfig())
    val imageConfig: StateFlow<ImageTaskConfig> = _imageConfig.asStateFlow()

    // RAW state
    private val _rawFiles = MutableStateFlow<List<SelectedFile>>(emptyList())
    val rawFiles: StateFlow<List<SelectedFile>> = _rawFiles.asStateFlow()
    private val _rawConfig = MutableStateFlow(RawTaskConfig())
    val rawConfig: StateFlow<RawTaskConfig> = _rawConfig.asStateFlow()

    // Video state
    private val _videoFile = MutableStateFlow<SelectedFile?>(null)
    val videoFile: StateFlow<SelectedFile?> = _videoFile.asStateFlow()
    private val _videoInfo = MutableStateFlow<MediaInfo?>(null)
    val videoInfo: StateFlow<MediaInfo?> = _videoInfo.asStateFlow()
    private val _videoConfig = MutableStateFlow(VideoTaskConfig())
    val videoConfig: StateFlow<VideoTaskConfig> = _videoConfig.asStateFlow()

    // Audio state
    private val _audioFiles = MutableStateFlow<List<SelectedFile>>(emptyList())
    val audioFiles: StateFlow<List<SelectedFile>> = _audioFiles.asStateFlow()
    private val _audioInfoMap = MutableStateFlow<Map<Uri, MediaInfo>>(emptyMap())
    val audioInfoMap: StateFlow<Map<Uri, MediaInfo>> = _audioInfoMap.asStateFlow()
    private val _audioConfig = MutableStateFlow(AudioTaskConfig())
    val audioConfig: StateFlow<AudioTaskConfig> = _audioConfig.asStateFlow()

    fun selectTab(tab: MediaTab) {
        _activeTab.value = tab
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    private fun toast(msg: String) {
        _snackbarMessage.value = msg
    }

    fun setImageFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                uris.map { StorageHelper.querySelectedFile(ctx, it) }
            }
            _imageFiles.value = loaded
        }
    }

    fun clearImageFiles() {
        _imageFiles.value = emptyList()
    }

    fun updateImageConfig(transform: (ImageTaskConfig) -> ImageTaskConfig) {
        _imageConfig.value = transform(_imageConfig.value)
    }

    fun setRawFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                uris.map { StorageHelper.querySelectedFile(ctx, it) }
            }
            _rawFiles.value = loaded
        }
    }

    fun clearRawFiles() {
        _rawFiles.value = emptyList()
    }

    fun updateRawConfig(transform: (RawTaskConfig) -> RawTaskConfig) {
        _rawConfig.value = transform(_rawConfig.value)
    }

    fun setVideoFile(uri: Uri?) {
        if (uri == null) {
            _videoFile.value = null
            _videoInfo.value = null
            return
        }
        viewModelScope.launch {
            val selected = withContext(Dispatchers.IO) {
                StorageHelper.querySelectedFile(ctx, uri)
            }
            _videoFile.value = selected
            val info = MediaProbe.probeUriFast(ctx, selected)
            _videoInfo.value = info
            if (info.durationMs > 0) {
                _videoConfig.value = _videoConfig.value.copy(
                    startMs = 0L,
                    endMs = info.durationMs.coerceAtMost(30_000L)
                )
            }
        }
    }

    fun updateVideoConfig(transform: (VideoTaskConfig) -> VideoTaskConfig) {
        _videoConfig.value = transform(_videoConfig.value)
    }

    fun setAudioFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                uris.map { StorageHelper.querySelectedFile(ctx, it) }
            }
            _audioFiles.value = loaded
            val map = mutableMapOf<Uri, MediaInfo>()
            loaded.forEach { f ->
                map[f.uri] = MediaProbe.probeUriFast(ctx, f)
            }
            _audioInfoMap.value = map
            val firstDur = loaded.firstOrNull()?.let { map[it.uri]?.durationMs } ?: 0L
            if (firstDur > 0) {
                _audioConfig.value = _audioConfig.value.copy(
                    startMs = 0L,
                    endMs = firstDur.coerceAtMost(60_000L)
                )
            }
        }
    }

    fun clearAudioFiles() {
        _audioFiles.value = emptyList()
        _audioInfoMap.value = emptyMap()
    }

    fun updateAudioConfig(transform: (AudioTaskConfig) -> AudioTaskConfig) {
        _audioConfig.value = transform(_audioConfig.value)
    }

    fun startImageTask() {
        val files = _imageFiles.value
        if (files.isEmpty()) {
            toast("请先选择至少一张图片")
            return
        }
        val title = if (files.size == 1) "图片：${files.first().displayName}" else "批量图片 (${files.size} 张)"
        TaskRunnerService.enqueue(ctx, MediaTaskRequest.ImageBatch(title = title, files = files, config = _imageConfig.value))
        toast("已加入任务队列")
        _activeTab.value = MediaTab.TASKS
    }

    fun startRawTask() {
        val files = _rawFiles.value
        if (files.isEmpty()) {
            toast("请先选择至少一个 RAW 文件 (.ARW / .DNG 等)")
            return
        }
        val title = if (files.size == 1) "RAW：${files.first().displayName}" else "批量 RAW (${files.size} 张)"
        TaskRunnerService.enqueue(ctx, MediaTaskRequest.RawBatch(title = title, files = files, config = _rawConfig.value))
        toast("已加入任务队列")
        _activeTab.value = MediaTab.TASKS
    }

    fun startVideoTask() {
        val file = _videoFile.value
        if (file == null) {
            toast("请先选择一个视频文件")
            return
        }
        val title = "视频：${file.displayName}"
        TaskRunnerService.enqueue(ctx, MediaTaskRequest.VideoJob(title = title, files = listOf(file), config = _videoConfig.value))
        toast("已加入任务队列")
        _activeTab.value = MediaTab.TASKS
    }

    fun startAudioTask() {
        val files = _audioFiles.value
        if (files.isEmpty()) {
            toast("请先选择至少一个音频文件")
            return
        }
        val title = if (files.size == 1) "音频：${files.first().displayName}" else "批量音频 (${files.size} 个)"
        TaskRunnerService.enqueue(ctx, MediaTaskRequest.AudioBatch(title = title, files = files, config = _audioConfig.value))
        toast("已加入任务队列")
        _activeTab.value = MediaTab.TASKS
    }

    fun cancelActiveTask() {
        TaskRunnerService.cancelCurrent(ctx)
        toast("正在取消任务…")
    }

    fun clearFinishedTasks() {
        TaskRunnerService.clearFinished()
    }
}
