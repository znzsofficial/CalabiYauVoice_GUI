package com.nekolaska.calabiyau

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nekolaska.calabiyau.feature.download.PARTIAL_DOWNLOAD_STATUS
import com.nekolaska.calabiyau.feature.download.localizedTitle
import data.DownloadRecord

/**
 * 通知工具类 —— 下载完成/失败通知。
 */
object NotificationHelper {

    private const val CHANNEL_ID = "download_complete"
    private const val NOTIFICATION_ID_BASE = 10000

    private var notificationCounter = 0

    private fun notificationStrings(context: Context) = ContextCompat.getContextForLanguage(context).resources

    /** 初始化通知渠道（Android 8.0+） */
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val strings = notificationStrings(context)

        val channel = NotificationChannel(
            CHANNEL_ID,
            strings.getString(R.string.notify_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = strings.getString(R.string.notify_channel_desc)
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    fun notifyDownload(context: Context, record: DownloadRecord) {
        val heading = when (record.status) {
            "success" -> R.string.ui_download_complete
            "error" -> R.string.ui_download_failed
            PARTIAL_DOWNLOAD_STATUS -> R.string.ui_partially_completed
            else -> return
        }
        if (!hasNotificationPermission(context)) return
        val strings = notificationStrings(context)
        val title = record.localizedTitle(strings)
        val success = record.status == "success"
        val builder = NotificationCompat.Builder(context, CHANNEL_ID).setAutoCancel(true)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(strings.getString(heading))
            .setContentText(if (record.status == "error") title else strings.getString(R.string.notify_summary, title, record.fileCount))
            .setContentIntent(openApp(context))
        if (success) builder.setSubText(record.savePath)

        try {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_ID_BASE + notificationCounter++, builder.build())
        } catch (_: SecurityException) {
            // 权限可能在检查后被撤销。
        }
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED // Android 12 及以下不需要运行时权限
    }
}
