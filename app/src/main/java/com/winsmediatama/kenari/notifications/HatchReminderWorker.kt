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
import java.io.File
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HatchReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val event = inputData.getString("event") ?: "hatch"
        val title = inputData.getString("title") ?: "Pengingat menetas kenari"
        val detail = inputData.getString("detail") ?: "Periksa telur dan persiapan penetasan."
        // Download/cache the user's MP3 from the repository, then play up to 30 seconds as the alarm sound.
        playHatchAudio()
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

    private fun playHatchAudio() {
        val audioFile = File(applicationContext.filesDir, "anakan_alarm.mp3")
        runCatching {
            if (!audioFile.exists() || audioFile.length() == 0L) {
                val url = URL("https://raw.githubusercontent.com/diycraftchannel83-create/Kenari/main/anakan.mp3")
                url.openStream().use { input -> audioFile.outputStream().use { output -> input.copyTo(output) } }
            }
            if (audioFile.exists() && audioFile.length() > 0L) {
                val latch = CountDownLatch(1)
                var player: MediaPlayer? = null
                try {
                    player = MediaPlayer().apply {
                        setDataSource(audioFile.absolutePath)
                        setOnCompletionListener { latch.countDown() }
                        setOnErrorListener { _, _, _ -> latch.countDown(); true }
                        prepare()
                        start()
                    }
                    // Keep alarm audio bounded to 30 seconds so it won't play indefinitely.
                    latch.await(30, TimeUnit.SECONDS)
                } finally {
                    runCatching { player?.stop() }
                    runCatching { player?.release() }
                }
            }
        }
    }
}
