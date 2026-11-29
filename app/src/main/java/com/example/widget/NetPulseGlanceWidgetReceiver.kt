package com.example.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class NetPulseGlanceWidgetReceiver : GlanceAppWidgetReceiver() {

  override val glanceAppWidget: GlanceAppWidget = NetPulseGlanceWidget()

  override fun onEnabled(context: Context) {
    super.onEnabled(context)
    WidgetSyncScheduler.schedulePeriodicSync(context)
    WidgetSyncScheduler.enqueueImmediateRefresh(context)
  }

  override fun onDisabled(context: Context) {
    super.onDisabled(context)
    WidgetSyncScheduler.cancelPeriodicSync(context)
  }
}
