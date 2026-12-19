package com.pocketmedia.tool.engine

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.pocketmedia.tool.MainActivity
import com.pocketmedia.tool.PocketMediaApp
import com.pocketmedia.tool.model.MediaTaskRequest
import com.pocketmedia.tool.model.TaskRecord
import com.pocketmedia.tool.model.TaskStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class TaskRunnerService : Service() {

    companion object {
        private const val NOTIF_ID = 2001
        private const val ACTION_CANCEL_ALL = "com.pocketmedia.tool.CANCEL_ALL"

        private val pendingQueue = ConcurrentLinkedQueue<MediaTaskRequest>()
        private val _tasks = MutableStateFlow<List<TaskRecord>>(emptyList())
        val tasks: StateFlow<List<TaskRecord>> = _tasks.asStateFlow()

        private val _isBusy = MutableStateFlow(false)
        val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

        fun enqueue(context: Context, request: MediaTaskRequest) {
            pendingQueue.add(request)
            val current = _tasks.value.toMutableList()
            current.add(
                0,
                TaskRecord(
                    id = request.id,
                    title = request.title,
                    status = TaskStatus.RUNNING,
                    progress = 0f,
                    stageMessage = "排队等待处理…",
                    inputSizeBytes = request.files.sumOf { it.sizeBytes }
                )
            )
            _tasks.value = current

            val intent = Intent(context, TaskRunnerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelCurrent(context: Context) {
            val intent = Intent(context, TaskRunnerService::class.java).apply {
                action = ACTION_CANCEL_ALL
            }
            context.startService(intent)
        }

        fun clearFinished() {
            _tasks.value = _tasks.value.filter { it.status == TaskStatus.RUNNING }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workerJob: Job? = null
    private val cancelFlag = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeMediaProcessor: VideoAudioProcessor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_ALL) {
            cancelFlag.set(true)
            activeMediaProcessor?.cancelActive()
            return START_NOT_STICKY
        }

        startAsForeground("正在准备媒体处理任务…", 0)
        acquireWakeLock()

        if (workerJob?.isActive != true) {
            workerJob = scope.launch { drainQueue() }
        }
        return START_NOT_STICKY
    }

    private suspend fun drainQueue() {
        _isBusy.value = true
        try {
            while (true) {
                val request = pendingQueue.poll() ?: break
                cancelFlag.set(false)
                executeRequest(request)
            }
        } finally {
            _isBusy.value = false
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun executeRequest(request: MediaTaskRequest) {
        val workDir = StorageHelper.createWorkDir(this, request.id)
        try {
            val estimatedNeed = (request.files.sumOf { it.sizeBytes } * 1.6).toLong().coerceAtLeast(50L * 1024L * 1024L)
            if (!StorageHelper.hasEnoughSpace(this, estimatedNeed)) {
                updateTask(request.id) {
                    it.copy(
                        status = TaskStatus.FAILED,
                        stageMessage = "手机剩余空间不足",
                        errorMessage = "请至少预留原文件约 1.6 倍的可用存储空间后再试"
                    )
                }
                return
            }

            val progressReporter: (Float, String) -> Unit = { p, msg ->
                val clamped = p.coerceIn(0f, 1f)
                updateTask(request.id) { it.copy(progress = clamped, stageMessage = msg) }
                updateNotification(request.title, msg, (clamped * 100).roundToInt())
            }

            val result = when (request) {
                is MediaTaskRequest.ImageBatch -> {
                    ImageProcessor(this, { cancelFlag.get() }, progressReporter)
                        .processImageBatch(request.files, request.config, workDir)
                }
                is MediaTaskRequest.RawBatch -> {
                    ImageProcessor(this, { cancelFlag.get() }, progressReporter)
                        .processRawBatch(request.files, request.config, workDir)
                }
                is MediaTaskRequest.VideoJob -> {
                    val processor = VideoAudioProcessor(this, { cancelFlag.get() }, progressReporter)
                    activeMediaProcessor = processor
                    try {
                        processor.processVideoJob(request.files.first(), request.config, workDir)
                    } finally {
                        activeMediaProcessor = null
                    }
                }
                is MediaTaskRequest.AudioBatch -> {
                    val processor = VideoAudioProcessor(this, { cancelFlag.get() }, progressReporter)
                    activeMediaProcessor = processor
                    try {
                        processor.processAudioBatch(request.files, request.config, workDir)
                    } finally {
                        activeMediaProcessor = null
                    }
                }
            }

            val finalStatus = when {
                result.outputs.isEmpty() -> TaskStatus.FAILED
                result.warnings.isNotEmpty() -> TaskStatus.PARTIAL
                else -> TaskStatus.SUCCESS
            }

            val doneMsg = when (finalStatus) {
                TaskStatus.SUCCESS -> "已完成 · 生成 ${result.outputs.size} 个文件"
                TaskStatus.PARTIAL -> "已生成 ${result.outputs.size} 个文件（有提示）"
                else -> "未生成输出文件"
            }

            updateTask(request.id) {
                it.copy(
                    status = finalStatus,
                    progress = 1f,
                    stageMessage = doneMsg,
                    inputSizeBytes = if (result.inputBytes > 0) result.inputBytes else it.inputSizeBytes,
                    outputSizeBytes = result.outputBytes,
                    outputs = result.outputs,
                    warnings = result.warnings,
                    errorMessage = if (finalStatus == TaskStatus.FAILED) result.warnings.joinToString("\n").ifEmpty { "处理失败" } else null
                )
            }
        } catch (_: CancellationException) {
            updateTask(request.id) {
                it.copy(status = TaskStatus.CANCELLED, stageMessage = "已取消")
            }
        } catch (e: Exception) {
            updateTask(request.id) {
                it.copy(
                    status = TaskStatus.FAILED,
                    stageMessage = "处理失败",
                    errorMessage = e.message ?: "未知错误"
                )
            }
        } finally {
            StorageHelper.cleanDir(workDir)
        }
    }

    private fun updateTask(id: String, transform: (TaskRecord) -> TaskRecord) {
        _tasks.value = _tasks.value.map { if (it.id == id) transform(it) else it }
    }

    private fun startAsForeground(text: String, progressPercent: Int) {
        val notif = buildNotification("口袋媒体工具正在处理", text, progressPercent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(NOTIF_ID, notif, type)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(title: String, text: String, progressPercent: Int) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIF_ID, buildNotification(title, text, progressPercent))
    }

    private fun buildNotification(title: String, text: String, progressPercent: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TaskRunnerService::class.java).apply { action = ACTION_CANCEL_ALL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, PocketMediaApp.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, progressPercent.coerceIn(0, 100), progressPercent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "取消", cancelIntent)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketMedia::Processing").apply {
            setReferenceCounted(false)
            acquire(60 * 60 * 1000L) // 最长 1 小时保护
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
        wakeLock = null
    }

    override fun onDestroy() {
        cancelFlag.set(true)
        activeMediaProcessor?.cancelActive()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }
}
