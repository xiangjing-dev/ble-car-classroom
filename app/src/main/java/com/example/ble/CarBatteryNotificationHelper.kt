package com.example.ble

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
import com.example.MainActivity
import com.example.R
import java.util.Locale

data class LowBatteryAlertInfo(
    val deviceName: String,
    val batteryPercent: Int,
    val batteryVolts: Float?,
    val timestampMs: Long = System.currentTimeMillis()
)

object CarBatteryNotificationHelper {
    const val CHANNEL_ID = "car_low_battery_safety_channel"
    const val NOTIFICATION_ID = 2001

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannelCreated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "小车低电量安全提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "当蓝牙小车实时电量低于 20% 时发送安全告警通知"
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun sendLowBatteryNotification(context: Context, alert: LowBatteryAlertInfo): Boolean {
        return runCatching {
            ensureChannelCreated(context)
            if (!hasNotificationPermission(context)) {
                return false
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                pendingFlags
            )

            val voltsStr = alert.batteryVolts?.let {
                String.format(Locale.US, "（%.2fV）", it)
            }.orEmpty()
            val title = "小车低电量警告：仅剩 ${alert.batteryPercent}%"
            val body = "「${alert.deviceName}」实时电量已低于 20%$voltsStr，请及时停车并更换或充电，保障小车运作安全。"

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }
}
