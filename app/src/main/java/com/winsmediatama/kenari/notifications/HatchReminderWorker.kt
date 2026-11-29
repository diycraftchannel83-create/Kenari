package com.winsmediatama.kenari.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Worker
import androidx.work.WorkerParameters

class HatchReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val event = inputData.getString("event") ?: "hatch"
        val title = inputData.getString("title") ?: "Pengingat menetas kenari"
        val detail = inputData.getString("detail") ?: "Periksa telur dan persiapan penetasan."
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
}
