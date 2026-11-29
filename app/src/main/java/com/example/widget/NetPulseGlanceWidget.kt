package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.MainActivity
import com.example.R

class RefreshWidgetAction : ActionCallback {
  override suspend fun onAction(
    context: Context,
    glanceId: GlanceId,
    parameters: ActionParameters,
  ) {
    WidgetSyncScheduler.enqueueImmediateRefresh(context)
  }
}

class NetPulseGlanceWidget : GlanceAppWidget() {

  override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

  override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_BUCKETS)

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val initialSnapshot = WidgetSnapshotStore(context).readLatest()
    provideContent {
      val prefs = currentState<Preferences>()
      val hasGlancePrefs = prefs[KEY_UPDATED_AT] != null
      val snapshot =
        if (hasGlancePrefs) {
          WidgetTelemetrySnapshot(
            isConnected = prefs[KEY_CONNECTED] ?: false,
            ssid = prefs[KEY_SSID] ?: "Not Connected",
            rssiDbm = prefs[KEY_RSSI_DBM],
            signalPercent = prefs[KEY_SIGNAL_PCT] ?: 0,
            bandLabel = prefs[KEY_BAND_LABEL] ?: "",
            channel = prefs[KEY_CHANNEL],
            gatewayIp = prefs[KEY_GATEWAY_IP],
            pingLatencyMs = prefs[KEY_PING_MS],
            pingTarget = prefs[KEY_PING_TARGET] ?: "Gateway",
            updatedAtMs = prefs[KEY_UPDATED_AT] ?: 0L,
          )
        } else {
          initialSnapshot
        }

      GlanceTheme {
        NetPulseWidgetContent(snapshot = snapshot)
      }
    }
  }

  override fun onCompositionError(
    context: Context,
    glanceId: GlanceId,
    appWidgetId: Int,
    throwable: Throwable,
  ) {
    val fallback =
      RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
        setTextViewText(android.R.id.text1, "NetPulse Wi-Fi • Tap to open")
      }
    AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
  }

  @Composable
  private fun NetPulseWidgetContent(snapshot: WidgetTelemetrySnapshot) {
    val size = LocalSize.current
    val isCompact = size.width < 190.dp
    val showExpandedRows = size.height >= 160.dp

    val surfaceBg = ColorProvider(day = Color(0xFFF8FAFC), night = Color(0xFF0B1220))
    val pillBg = ColorProvider(day = Color(0xFFE2E8F0), night = Color(0xFF162238))
    val titleColor = ColorProvider(day = Color(0xFF0F172A), night = Color(0xFFF1F5F9))
    val mutedColor = ColorProvider(day = Color(0xFF475569), night = Color(0xFF94A3B8))
    val accentCyan = ColorProvider(day = Color(0xFF0284C7), night = Color(0xFF22D3EE))
    val statusColor =
      when {
        !snapshot.isConnected -> ColorProvider(day = Color(0xFFDC2626), night = Color(0xFFFB7185))
        (snapshot.pingLatencyMs ?: 0) > 150 ->
          ColorProvider(day = Color(0xFFD97706), night = Color(0xFFFBBF24))
        else -> ColorProvider(day = Color(0xFF059669), night = Color(0xFF34D399))
      }

    Column(
      modifier =
        GlanceModifier.fillMaxSize()
          .background(surfaceBg)
          .cornerRadius(R.dimen.widget_background_radius)
          .clickable(actionStartActivity<MainActivity>())
          .padding(14.dp),
      verticalAlignment = Alignment.Vertical.Top,
    ) {
      Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
      ) {
        Image(
          provider = ImageProvider(R.drawable.ic_widget_wifi),
          contentDescription = "NetPulse Wi-Fi",
          colorFilter = ColorFilter.tint(accentCyan),
          modifier = GlanceModifier.size(18.dp),
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Text(
          text = if (isCompact) "NetPulse" else "NetPulse Wi-Fi",
          style =
            TextStyle(
              color = accentCyan,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
            ),
          maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        Box(
          modifier =
            GlanceModifier.background(pillBg)
              .cornerRadius(12.dp)
              .clickable(actionRunCallback<RefreshWidgetAction>())
              .padding(6.dp),
          contentAlignment = Alignment.Center,
        ) {
          Image(
            provider = ImageProvider(R.drawable.ic_widget_refresh),
            contentDescription = "Refresh telemetry",
            colorFilter = ColorFilter.tint(titleColor),
            modifier = GlanceModifier.size(16.dp),
          )
        }
      }

      Spacer(modifier = GlanceModifier.height(8.dp))

      Text(
        text = snapshot.ssid,
        style =
          TextStyle(
            color = titleColor,
            fontSize = if (isCompact) 15.sp else 17.sp,
            fontWeight = FontWeight.Bold,
          ),
        maxLines = 1,
      )

      Spacer(modifier = GlanceModifier.height(4.dp))

      Text(
        text = WidgetSummaryFormatter.formatSignalLine(snapshot),
        style =
          TextStyle(
            color = mutedColor,
            fontSize = 12.sp,
          ),
        maxLines = 1,
      )

      Spacer(modifier = GlanceModifier.defaultWeight())

      Row(
        modifier =
          GlanceModifier.fillMaxWidth()
            .background(pillBg)
            .cornerRadius(12.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
      ) {
        Text(
          text = if (isCompact) "Ping" else "${snapshot.pingTarget} Ping",
          style = TextStyle(color = mutedColor, fontSize = 11.sp),
          maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        Text(
          text = WidgetSummaryFormatter.formatPingBadge(snapshot),
          style =
            TextStyle(
              color = statusColor,
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold,
            ),
          maxLines = 1,
        )
      }

      if (showExpandedRows) {
        Spacer(modifier = GlanceModifier.height(6.dp))
        Row(
          modifier = GlanceModifier.fillMaxWidth(),
          verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
          Text(
            text = snapshot.gatewayIp?.let { "GW $it" } ?: "Gateway --",
            style = TextStyle(color = mutedColor, fontSize = 11.sp),
            maxLines = 1,
          )
          Spacer(modifier = GlanceModifier.defaultWeight())
          Text(
            text = "Updated ${WidgetSummaryFormatter.formatUpdatedTime(snapshot.updatedAtMs)}",
            style = TextStyle(color = mutedColor, fontSize = 11.sp),
            maxLines = 1,
          )
        }
      }
    }
  }

  companion object {
    val KEY_REVISION = intPreferencesKey("glance_revision")
    val KEY_CONNECTED = booleanPreferencesKey("glance_connected")
    val KEY_SSID = stringPreferencesKey("glance_ssid")
    val KEY_RSSI_DBM = intPreferencesKey("glance_rssi_dbm")
    val KEY_SIGNAL_PCT = intPreferencesKey("glance_signal_pct")
    val KEY_BAND_LABEL = stringPreferencesKey("glance_band_label")
    val KEY_CHANNEL = intPreferencesKey("glance_channel")
    val KEY_GATEWAY_IP = stringPreferencesKey("glance_gateway_ip")
    val KEY_PING_MS = intPreferencesKey("glance_ping_ms")
    val KEY_PING_TARGET = stringPreferencesKey("glance_ping_target")
    val KEY_UPDATED_AT = longPreferencesKey("glance_updated_at")

    private val RESPONSIVE_BUCKETS =
      setOf(
        DpSize(120.dp, 120.dp),
        DpSize(240.dp, 120.dp),
        DpSize(240.dp, 240.dp),
      )
  }
}
