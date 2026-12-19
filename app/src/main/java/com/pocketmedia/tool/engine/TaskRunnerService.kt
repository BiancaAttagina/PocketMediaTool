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
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TaskRunnerService : Service() {

    companion object {
        private const val NOTIF_ID = 2001
        const val OPEN_TASKS = "com.pocketmedia.tool.TASKS"
        private const val CANCEL = "com.pocketmedia.tool.CANCEL"
        private val queue = ArrayDeque<MediaTaskRequest>()
        val queueFull: Boolean
            get() = queue.size >= 10
        private val originals = mutableMapOf<String, MediaTaskRequest>()
        private val _tasks = MutableStateFlow<List<TaskRecord>>(emptyList())
        val tasks: StateFlow<List<TaskRecord>> = _tasks.asStateFlow()
        private var current: TaskRunnerService? = null

        fun restore(context: Context) {
            _tasks.value = History.read(context)
        }

        // Queue ownership, starts and stops all run on the main thread.
        private fun snapshot(context: Context) {
            _tasks.update { list ->
                list.filter { it.active } + list.filterNot { it.active }.take(30)
            }
            originals.keys.retainAll(tasks.value.map { it.id }.toSet())
            History.write(context, tasks.value)
        }

        fun enqueue(context: Context, request: MediaTaskRequest): Boolean {
            if (queueFull) return false
            try {
                context.startForegroundService(Intent(context, TaskRunnerService::class.java))
            } catch (_: RuntimeException) {
                return false
            }
            queue.addLast(request)
            originals[request.id] = request
            val record =
                TaskRecord(
                    id = request.id,
                    title = request.title,
                    status = TaskStatus.QUEUED,
                    stageMessage = "等待处理",
                    inputSizeBytes = request.files.sumOf { it.sizeBytes },
                )
            _tasks.update { listOf(record) + it }
            snapshot(context)
            return true
        }

        fun retry(context: Context, id: String): Boolean {
            val next = UUID.randomUUID().toString()
            return enqueue(
                context,
                when (val old = originals[id]) {
                    is MediaTaskRequest.ImageBatch -> old.copy(id = next)
                    is MediaTaskRequest.VideoJob -> old.copy(id = next)
                    is MediaTaskRequest.AudioBatch -> old.copy(id = next)
                    is MediaTaskRequest.RawBatch -> old.copy(id = next)
                    null -> return false
                },
            )
        }

        fun canRetry(id: String) = originals.containsKey(id)

        fun cancelTask(context: Context, id: String) {
            if (queue.removeAll { it.id == id }) {
                _tasks.update { list ->
                    list.map {
                        if (it.id == id)
                            it.copy(status = TaskStatus.CANCELLED, stageMessage = "已取消")
                        else it
                    }
                }
                snapshot(context)
            } else current?.takeIf { it.runningId == id }?.cancelProcessing()
        }

        fun clearFinished(context: Context) {
            _tasks.update { list -> list.filter { it.active } }
            snapshot(context)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var workerJob: Job? = null
    private val cancelFlag = AtomicBoolean(false)
    @Volatile private var runningId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastProgressAt = 0L
    @Volatile private var activeMediaProcessor: VideoAudioProcessor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun cancelProcessing() {
        cancelFlag.set(true)
        activeMediaProcessor?.cancelActive()
        runningId?.let { id -> updateTask(id) { it.copy(stageMessage = "正在停止…") } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) {
            intent.getStringExtra("id")?.let { cancelTask(this, it) }
            if (runningId == null && queue.isEmpty()) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        current = this
        if (workerJob?.isActive == true) return START_NOT_STICKY
        try {
            startAsForeground("准备处理…", 0)
            acquireWakeLock()
        } catch (_: RuntimeException) {
            interruptTasks("系统限制后台处理，请回到应用再试")
            stopSelf()
            return START_NOT_STICKY
        }
        workerJob =
            scope.launch {
                while (queue.isNotEmpty()) {
                    val request = queue.removeFirst()
                    runningId = request.id
                    cancelFlag.set(false)
                    updateTask(request.id) {
                        it.copy(status = TaskStatus.RUNNING, stageMessage = "正在读取文件…")
                    }
                    lastProgressAt = 0L
                    updateNotification(request.title, "正在读取文件…", 0)
                    withContext(Dispatchers.IO) { executeRequest(request) }
                    runningId = null
                    val finished = tasks.value.firstOrNull { it.id == request.id }
                    if (finished != null && finished.status != TaskStatus.CANCELLED)
                        notifyResult(finished)
                    snapshot(this@TaskRunnerService)
                }
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        return START_NOT_STICKY
    }

    private fun interruptTasks(message: String) {
        queue.clear()
        _tasks.update { list ->
            list.map {
                if (it.active)
                    it.copy(
                        status = TaskStatus.FAILED,
                        stageMessage = "处理已中断",
                        errorMessage = message,
                    )
                else it
            }
        }
        snapshot(this)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelProcessing()
        interruptTasks("系统后台处理时限已到，请回到应用分批处理")
        stopSelf()
    }

    private suspend fun executeRequest(request: MediaTaskRequest) {
        val workDir = StorageHelper.createWorkDir(this, request.id)
        try {
            val estimatedNeed =
                (request.files.sumOf { it.sizeBytes } * 1.6)
                    .toLong()
                    .coerceAtLeast(50L * 1024L * 1024L)
            if (!StorageHelper.hasEnoughSpace(this, estimatedNeed)) {
                updateTask(request.id) {
                    it.copy(
                        status = TaskStatus.FAILED,
                        stageMessage = "手机剩余空间不足",
                        errorMessage = "请至少预留原文件约 1.6 倍的可用存储空间后再试",
                    )
                }
                return
            }

            val progressReporter: (Float, String) -> Unit = progress@{ p, msg ->
                val clamped = if (p.isFinite()) p.coerceIn(0f, 1f) else 0f
                if (cancelFlag.get() || runningId != request.id) return@progress
                updateTask(request.id) { it.copy(progress = clamped, stageMessage = msg) }
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastProgressAt >= 500) {
                    lastProgressAt = now
                    updateNotification(request.title, msg, (clamped * 100).roundToInt())
                }
            }

            val saved: (com.pocketmedia.tool.model.OutputFileRecord) -> Unit = { file ->
                updateTask(request.id) {
                    it.copy(
                        outputs = it.outputs + file,
                        outputSizeBytes = it.outputSizeBytes + file.sizeBytes,
                    )
                }
            }
            val result =
                when (request) {
                    is MediaTaskRequest.ImageBatch -> {
                        ImageProcessor(this, { cancelFlag.get() }, progressReporter, saved)
                            .processImageBatch(request.files, request.config, workDir)
                    }
                    is MediaTaskRequest.RawBatch -> {
                        ImageProcessor(this, { cancelFlag.get() }, progressReporter, saved)
                            .processRawBatch(request.files, request.config, workDir)
                    }
                    is MediaTaskRequest.VideoJob -> {
                        val processor =
                            VideoAudioProcessor(this, { cancelFlag.get() }, progressReporter, saved)
                        activeMediaProcessor = processor
                        try {
                            processor.processVideoJob(
                                request.files.first(),
                                request.config,
                                workDir,
                            )
                        } finally {
                            activeMediaProcessor = null
                        }
                    }
                    is MediaTaskRequest.AudioBatch -> {
                        val processor =
                            VideoAudioProcessor(this, { cancelFlag.get() }, progressReporter, saved)
                        activeMediaProcessor = processor
                        try {
                            processor.processAudioBatch(request.files, request.config, workDir)
                        } finally {
                            activeMediaProcessor = null
                        }
                    }
                }

            val finalStatus =
                when {
                    cancelFlag.get() -> TaskStatus.CANCELLED
                    result.outputs.isEmpty() -> TaskStatus.FAILED
                    result.warnings.isNotEmpty() -> TaskStatus.PARTIAL
                    else -> TaskStatus.SUCCESS
                }

            val doneMsg =
                when (finalStatus) {
                    TaskStatus.CANCELLED -> "已停止，已保存的文件仍可使用"
                    TaskStatus.SUCCESS -> "已完成 · 生成 ${result.outputs.size} 个文件"
                    TaskStatus.PARTIAL -> "已生成 ${result.outputs.size} 个文件（有提示）"
                    else -> "未生成输出文件"
                }

            updateTask(request.id) {
                it.copy(
                    status = finalStatus,
                    progress = 1f,
                    stageMessage = doneMsg,
                    inputSizeBytes =
                        if (result.inputBytes > 0) result.inputBytes else it.inputSizeBytes,
                    outputSizeBytes = result.outputBytes,
                    outputs = result.outputs,
                    warnings = result.warnings,
                    errorMessage =
                        if (finalStatus == TaskStatus.FAILED)
                            result.warnings.joinToString("\n").ifEmpty { "处理失败" }
                        else null,
                )
            }
        } catch (_: CancellationException) {
            updateTask(request.id) { it.copy(status = TaskStatus.CANCELLED, stageMessage = "已取消") }
        } catch (_: OutOfMemoryError) {
            updateTask(request.id) {
                it.copy(
                    status = TaskStatus.FAILED,
                    stageMessage = "内存不足",
                    errorMessage = "请减少批量文件，或使用较低分辨率和半尺寸转换",
                )
            }
        } catch (_: LinkageError) {
            updateTask(request.id) {
                it.copy(
                    status = TaskStatus.FAILED,
                    stageMessage = "解码组件无法加载",
                    errorMessage = "请检查设备兼容性，并重新安装完整安装包",
                )
            }
        } catch (e: Exception) {
            updateTask(request.id) {
                it.copy(
                    status = TaskStatus.FAILED,
                    stageMessage = "处理失败",
                    errorMessage = e.message ?: "未知错误",
                )
            }
        } finally {
            StorageHelper.cleanDir(workDir)
        }
    }

    private fun updateTask(id: String, transform: (TaskRecord) -> TaskRecord) {
        _tasks.update { list -> list.map { if (it.id == id && it.active) transform(it) else it } }
    }

    private fun notifyResult(task: TaskRecord) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val view =
            Intent(this, MainActivity::class.java).apply {
                action = OPEN_TASKS
                putExtra("id", task.id)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        val pending =
            PendingIntent.getActivity(
                this,
                2,
                view,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat.Builder(this, PocketMediaApp.CHANNEL_ID)
                .setSmallIcon(com.pocketmedia.tool.R.drawable.ic_status)
                .setContentTitle(if (task.status == TaskStatus.FAILED) "处理失败" else "导出完成")
                .setContentText(task.stageMessage)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
        try {
            manager.notify(2002, notification)
        } catch (_: SecurityException) {}
    }

    private fun startAsForeground(text: String, progressPercent: Int) {
        val notif = buildNotification("正在处理文件", text, progressPercent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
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
        runCatching { manager.notify(NOTIF_ID, buildNotification(title, text, progressPercent)) }
    }

    private fun buildNotification(title: String, text: String, progressPercent: Int): Notification {
        val openIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    action = OPEN_TASKS
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val cancelIntent =
            PendingIntent.getService(
                this,
                runningId.hashCode(),
                Intent(this, TaskRunnerService::class.java).apply {
                    action = CANCEL
                    putExtra("id", runningId)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        return NotificationCompat.Builder(this, PocketMediaApp.CHANNEL_ID)
            .setSmallIcon(com.pocketmedia.tool.R.drawable.ic_status)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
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
        wakeLock =
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketMedia::Processing").apply {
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
        if (current === this) {
            current = null
            if (runningId != null) interruptTasks("服务已停止，请重新处理")
        }
        super.onDestroy()
    }
}
