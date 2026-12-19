package com.pocketmedia.tool.ui

import com.pocketmedia.tool.engine.active
import com.pocketmedia.tool.model.TaskRecord
import com.pocketmedia.tool.model.TaskStatus

// The service prepends each submission to history and processes the oldest request first.
internal fun List<TaskRecord>.executionOrder(): List<TaskRecord> =
    asReversed().filter { it.active }.sortedBy { it.status != TaskStatus.RUNNING }

internal fun List<TaskRecord>.waitingLabel(id: String): String {
    val ahead = executionOrder().indexOfFirst { it.id == id }
    return if (ahead > 0) "前面还有 $ahead 个任务" else "即将开始"
}

internal val TaskRecord.percent: String
    get() = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%"

// An adjustment (for example automatic downscaling) is also recorded as PARTIAL.
// Report the actual saved count without implying that an output is missing.
internal val TaskRecord.savedLabel: String
    get() =
        if (status == TaskStatus.SUCCESS && outputs.size == 1) "已保存"
        else "已保存 ${outputs.size} 个文件"
