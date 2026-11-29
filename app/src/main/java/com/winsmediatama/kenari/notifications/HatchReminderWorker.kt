package com.winsmediatama.kenari.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.MediaPlayer
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.winsmediatama.kenari.R
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HatchReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val title = inputData.getString("title") ?: "Pengingat menetas kenari"
        val detail = inputData.getString("detail") ?: "Periksa telur dan persiapan penetasan."
        playHatchAudioOffline()
        val channelId = "hatch_reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Alarm Menetas", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Pengingat sehari sebelum dan pada hari penetasan telur kenari"
            }
            applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(applicationContext).notify(inputData.getInt("notificationId", 1001), notification) }
        return Result.success()
    }

    private fun playHatchAudioOffline() {
        runCatching {
            val latch = CountDownLatch(1)
            var player: MediaPlayer? = null
            try {
                player = MediaPlayer.create(applicationContext, R.raw.anakan)
                if (player != null) {
                    player.setOnCompletionListener { latch.countDown() }
                    player.setOnErrorListener { _, _, _ -> latch.countDown(); true }
                    player.start()
                    // Alarm audio is bounded to 30 seconds.
                    latch.await(30, TimeUnit.SECONDS)
                }
            } finally {
                runCatching { player?.stop() }
                runCatching { player?.release() }
            }
        }
    }
}
