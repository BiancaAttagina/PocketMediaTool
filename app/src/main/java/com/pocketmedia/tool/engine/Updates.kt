package com.pocketmedia.tool.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.pocketmedia.tool.BuildConfig
import com.pocketmedia.tool.R
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

const val REPO = "https://github.com/BiancaAttagina/PocketMediaTool"
const val RELEASES = "$REPO/releases"
private const val CHECK = "release-check"

internal fun versionCode(tag: String): Int? {
    val m =
        Regex("v([1-9][0-9]{0,3})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)").matchEntire(tag)
            ?: return null
    val (major, minor, patch) = m.destructured
    return major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt()
}

internal fun releaseTag(data: JSONObject): String? {
    val tag = data.optString("tag_name")
    if (tag == "latest" || data.optBoolean("draft") || data.optBoolean("prerelease")) return null
    requireNotNull(versionCode(tag))
    val assets = data.getJSONArray("assets")
    return tag.takeIf {
        (0 until assets.length()).any { i ->
            val asset = assets.getJSONObject(i)
            asset.optString("name") == "PocketMediaTool-$tag.apk" && asset.optLong("size") > 0
        }
    }
}

internal fun shouldOffer(tag: String, current: Int, stable: Boolean, skipped: String?): Boolean {
    val code = versionCode(tag) ?: return false
    return tag != skipped && (code > current || (!stable && code == current))
}

internal fun apkUrl(tag: String): String {
    requireNotNull(versionCode(tag))
    return "$RELEASES/download/$tag/PocketMediaTool-$tag.apk"
}

suspend fun checkRelease(): String? =
    withContext(Dispatchers.IO) {
        val connection =
            URL("https://api.github.com/repos/BiancaAttagina/PocketMediaTool/releases/latest")
                .openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "PocketMediaTool")
            if (connection.responseCode == 404) return@withContext null
            check(connection.responseCode == 200)
            releaseTag(JSONObject(connection.inputStream.bufferedReader().use { it.readText() }))
        } finally {
            connection.disconnect()
        }
    }

fun scheduleUpdates(context: Context, enabled: Boolean) {
    context
        .getSharedPreferences("settings", Context.MODE_PRIVATE)
        .edit()
        .putBoolean("updates", enabled)
        .apply()
    val work = WorkManager.getInstance(context)
    if (!enabled) {
        work.cancelUniqueWork(CHECK)
        context.getSystemService(NotificationManager::class.java)?.cancel(2010)
        return
    }
    val request =
        PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
    work.enqueueUniquePeriodicWork(CHECK, ExistingPeriodicWorkPolicy.KEEP, request)
}

class UpdateWorker(val context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("updates", false)) return Result.success()
        val tag =
            try {
                checkRelease()
            } catch (_: Exception) {
                return Result.failure()
            } ?: return Result.success()
        if (
            !shouldOffer(
                tag,
                BuildConfig.VERSION_CODE,
                BuildConfig.BUILD_TYPE == "release",
                prefs.getString("skipRelease", null),
            ) || prefs.getString("notified", null) == tag || !prefs.getBoolean("updates", false)
        )
            return Result.success()
        val manager =
            context.getSystemService(NotificationManager::class.java) ?: return Result.success()
        if (!manager.areNotificationsEnabled()) return Result.success()
        manager.createNotificationChannel(
            NotificationChannel(CHECK, "版本更新", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val link =
            PendingIntent.getActivity(
                context,
                0,
                Intent(Intent.ACTION_VIEW, Uri.parse("$RELEASES/tag/$tag")),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat.Builder(context, CHECK)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle("口袋媒体发布了 $tag")
                .setContentText("查看更新说明和安装包")
                .setContentIntent(link)
                .setAutoCancel(true)
                .build()
        try {
            manager.notify(2010, notification)
        } catch (_: SecurityException) {
            return Result.success()
        }
        prefs.edit().putString("notified", tag).apply()
        return Result.success()
    }
}
