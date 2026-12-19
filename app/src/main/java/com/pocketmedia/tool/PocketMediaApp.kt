package com.pocketmedia.tool

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class PocketMediaApp : Application() {
    companion object {
        const val CHANNEL_ID = "pocket_media_processing"
    }

    override fun onCreate() {
        super.onCreate()
        com.pocketmedia.tool.engine.TaskRunnerService.restore(this)
        cacheDir
            .listFiles()
            ?.filter { it.isDirectory && it.name.matches(Regex("work_[a-f0-9-]{36}")) }
            ?.let { stale -> kotlin.concurrent.thread { stale.forEach { it.deleteRecursively() } } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.notif_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    )
                    .apply { description = getString(R.string.notif_channel_desc) }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }
}
