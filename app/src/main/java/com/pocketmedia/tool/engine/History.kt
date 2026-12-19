package com.pocketmedia.tool.engine

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.pocketmedia.tool.model.*
import org.json.JSONArray
import org.json.JSONObject

val TaskRecord.active
    get() = status == TaskStatus.QUEUED || status == TaskStatus.RUNNING

/** Private local history. Input URIs and granted access to originals are never persisted. */
internal object History {
    private const val KEY = "exports"

    private fun prefs(c: Context) = c.getSharedPreferences("local_history", Context.MODE_PRIVATE)

    fun read(c: Context): List<TaskRecord> {
        val array =
            runCatching { JSONArray(prefs(c).getString(KEY, "[]")) }.getOrNull()
                ?: return emptyList()
        return List(array.length()) { i ->
                runCatching {
                        val j = array.getJSONObject(i)
                        val files = j.getJSONArray("files")
                        val warnings = j.getJSONArray("warnings")
                        val task =
                            TaskRecord(
                                id = j.getString("id"),
                                title = j.getString("title"),
                                status = TaskStatus.valueOf(j.getString("status")),
                                stageMessage = j.getString("stage"),
                                createdAtMs = j.getLong("created"),
                                inputSizeBytes = j.getLong("size"),
                                outputSizeBytes = j.getLong("out"),
                                errorMessage = j.optString("error").ifBlank { null },
                                warnings = List(warnings.length()) { warnings.getString(it) },
                                outputs =
                                    List(files.length()) { n ->
                                        val f = files.getJSONObject(n)
                                        OutputFileRecord(
                                            f.getString("name"),
                                            Uri.parse(f.getString("uri")),
                                            f.getString("mime"),
                                            f.getLong("size"),
                                            OutputKind.valueOf(f.getString("kind")),
                                            f.getString("note"),
                                        )
                                    },
                            )
                        if (task.active)
                            task.copy(
                                status = TaskStatus.FAILED,
                                stageMessage = "处理已中断",
                                errorMessage = "应用上次退出时任务未完成，请重新选择原文件。",
                            )
                        else task
                    }
                    .getOrNull()
            }
            .filterNotNull()
    }

    fun write(c: Context, tasks: List<TaskRecord>) {
        val data = JSONArray()
        for (t in tasks) {
            val files = JSONArray()
            for (f in t.outputs) files.put(
                JSONObject()
                    .put("name", f.name)
                    .put("uri", f.uri.toString())
                    .put("kind", f.kind.name)
                    .put("size", f.sizeBytes)
                    .put("mime", f.mimeType)
                    .put("note", f.note)
            )
            data.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("status", t.status.name)
                    .put("created", t.createdAtMs)
                    .put("stage", t.stageMessage)
                    .put("size", t.inputSizeBytes)
                    .put("out", t.outputSizeBytes)
                    .put("error", t.errorMessage.orEmpty())
                    .put("warnings", JSONArray(t.warnings))
                    .put("files", files)
            )
        }
        prefs(c).edit { putString(KEY, data.toString()) }
    }
}
