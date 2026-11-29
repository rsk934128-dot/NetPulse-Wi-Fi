package com.example.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WidgetSyncScheduler {

  private const val UNIQUE_PERIODIC_WORK = "netpulse_widget_periodic_sync"
  private const val UNIQUE_REFRESH_WORK = "netpulse_widget_immediate_refresh"

  fun schedulePeriodicSync(context: Context) {
    val request =
      PeriodicWorkRequestBuilder<WidgetSyncWorker>(15, TimeUnit.MINUTES).build()
    WorkManager.getInstance(context.applicationContext)
      .enqueueUniquePeriodicWork(
        UNIQUE_PERIODIC_WORK,
        ExistingPeriodicWorkPolicy.KEEP,
        request,
      )
  }

  fun cancelPeriodicSync(context: Context) {
    WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
  }

  fun enqueueImmediateRefresh(context: Context) {
    val request = OneTimeWorkRequestBuilder<WidgetSyncWorker>().build()
    WorkManager.getInstance(context.applicationContext)
      .enqueueUniqueWork(
        UNIQUE_REFRESH_WORK,
        ExistingWorkPolicy.KEEP,
        request,
      )
  }

  suspend fun pushSnapshotToWidget(context: Context, snapshot: WidgetTelemetrySnapshot) {
    val appContext = context.applicationContext
    WidgetSnapshotStore(appContext).save(snapshot)

    val manager = GlanceAppWidgetManager(appContext)
    val glanceIds = manager.getGlanceIds(NetPulseGlanceWidget::class.java)
    if (glanceIds.isEmpty()) return

    val widget = NetPulseGlanceWidget()
    for (glanceId in glanceIds) {
      updateAppWidgetState(appContext, glanceId) { prefs ->
        prefs[NetPulseGlanceWidget.KEY_REVISION] = (prefs[NetPulseGlanceWidget.KEY_REVISION] ?: 0) + 1
        prefs[NetPulseGlanceWidget.KEY_CONNECTED] = snapshot.isConnected
        prefs[NetPulseGlanceWidget.KEY_SSID] = snapshot.ssid
        if (snapshot.rssiDbm != null) {
          prefs[NetPulseGlanceWidget.KEY_RSSI_DBM] = snapshot.rssiDbm
        } else {
          prefs.remove(NetPulseGlanceWidget.KEY_RSSI_DBM)
        }
        prefs[NetPulseGlanceWidget.KEY_SIGNAL_PCT] = snapshot.signalPercent
        prefs[NetPulseGlanceWidget.KEY_BAND_LABEL] = snapshot.bandLabel
        if (snapshot.channel != null) {
          prefs[NetPulseGlanceWidget.KEY_CHANNEL] = snapshot.channel
        } else {
          prefs.remove(NetPulseGlanceWidget.KEY_CHANNEL)
        }
        if (!snapshot.gatewayIp.isNullOrBlank()) {
          prefs[NetPulseGlanceWidget.KEY_GATEWAY_IP] = snapshot.gatewayIp
        } else {
          prefs.remove(NetPulseGlanceWidget.KEY_GATEWAY_IP)
        }
        if (snapshot.pingLatencyMs != null) {
          prefs[NetPulseGlanceWidget.KEY_PING_MS] = snapshot.pingLatencyMs
        } else {
          prefs.remove(NetPulseGlanceWidget.KEY_PING_MS)
        }
        prefs[NetPulseGlanceWidget.KEY_PING_TARGET] = snapshot.pingTarget
        prefs[NetPulseGlanceWidget.KEY_UPDATED_AT] = snapshot.updatedAtMs
      }
      widget.update(appContext, glanceId)
    }
  }
}
