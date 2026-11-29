package com.example.data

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
import com.example.domain.model.AlertSeverity
import com.example.domain.model.ThresholdAlertEvent

class TelemetryNotificationHelper(context: Context) {

  private val appContext = context.applicationContext

  init {
    ensureChannel()
  }

  fun hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

  fun postAlert(event: ThresholdAlertEvent): Boolean {
    if (!hasNotificationPermission()) return false
    ensureChannel()

    val launchIntent =
      Intent(appContext, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pendingIntent =
      PendingIntent.getActivity(
        appContext,
        event.type.notificationId,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val priority =
      if (event.severity == AlertSeverity.CRITICAL) NotificationCompat.PRIORITY_HIGH
      else NotificationCompat.PRIORITY_DEFAULT

    val notification =
      NotificationCompat.Builder(appContext, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(event.title)
        .setContentText(event.message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(event.message))
        .setPriority(priority)
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    return try {
      NotificationManagerCompat.from(appContext).notify(event.type.notificationId, notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            "Network Threshold Alerts",
            NotificationManager.IMPORTANCE_HIGH,
          ).apply {
            description =
              "Real-time alerts for latency spikes, packet loss, unsecured Wi-Fi, and link drops."
          }
        manager.createNotificationChannel(channel)
      }
    }
  }

  companion object {
    const val CHANNEL_ID = "netpulse_threshold_alerts"
  }
}
