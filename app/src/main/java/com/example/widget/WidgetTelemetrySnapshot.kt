package com.example.widget

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.data.netPulseDataStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.first

data class WidgetTelemetrySnapshot(
  val isConnected: Boolean = false,
  val ssid: String = "Not Connected",
  val rssiDbm: Int? = null,
  val signalPercent: Int = 0,
  val bandLabel: String = "",
  val channel: Int? = null,
  val gatewayIp: String? = null,
  val pingLatencyMs: Int? = null,
  val pingTarget: String = "Gateway",
  val updatedAtMs: Long = 0L,
)

object WidgetSummaryFormatter {

  fun formatSignalLine(snapshot: WidgetTelemetrySnapshot): String {
    if (!snapshot.isConnected || snapshot.rssiDbm == null) {
      return "Tap to open NetPulse"
    }
    val channelPart = snapshot.channel?.let { "Ch $it" } ?: snapshot.bandLabel
    return "${snapshot.rssiDbm} dBm (${snapshot.signalPercent}%) • $channelPart"
  }

  fun formatPingBadge(snapshot: WidgetTelemetrySnapshot): String {
    if (!snapshot.isConnected) return "Offline"
    val ms = snapshot.pingLatencyMs
    return if (ms != null) "${ms} ms" else "-- ms"
  }

  fun formatUpdatedTime(updatedAtMs: Long): String {
    if (updatedAtMs <= 0L) return "--:--"
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updatedAtMs))
  }
}

class WidgetSnapshotStore(context: Context) {

  private val appContext = context.applicationContext

  private val connectedKey = booleanPreferencesKey("widget_connected")
  private val ssidKey = stringPreferencesKey("widget_ssid")
  private val rssiKey = intPreferencesKey("widget_rssi_dbm")
  private val signalPctKey = intPreferencesKey("widget_signal_pct")
  private val bandKey = stringPreferencesKey("widget_band_label")
  private val channelKey = intPreferencesKey("widget_channel")
  private val gatewayKey = stringPreferencesKey("widget_gateway_ip")
  private val pingMsKey = intPreferencesKey("widget_ping_ms")
  private val pingTargetKey = stringPreferencesKey("widget_ping_target")
  private val updatedAtKey = longPreferencesKey("widget_updated_at")

  suspend fun save(snapshot: WidgetTelemetrySnapshot) {
    appContext.netPulseDataStore.edit { prefs ->
      prefs[connectedKey] = snapshot.isConnected
      prefs[ssidKey] = snapshot.ssid
      if (snapshot.rssiDbm != null) prefs[rssiKey] = snapshot.rssiDbm else prefs.remove(rssiKey)
      prefs[signalPctKey] = snapshot.signalPercent
      prefs[bandKey] = snapshot.bandLabel
      if (snapshot.channel != null) prefs[channelKey] = snapshot.channel else prefs.remove(channelKey)
      if (!snapshot.gatewayIp.isNullOrBlank()) prefs[gatewayKey] = snapshot.gatewayIp else prefs.remove(gatewayKey)
      if (snapshot.pingLatencyMs != null) prefs[pingMsKey] = snapshot.pingLatencyMs else prefs.remove(pingMsKey)
      prefs[pingTargetKey] = snapshot.pingTarget
      prefs[updatedAtKey] = snapshot.updatedAtMs
    }
  }

  suspend fun readLatest(): WidgetTelemetrySnapshot {
    val prefs = appContext.netPulseDataStore.data.first()
    return WidgetTelemetrySnapshot(
      isConnected = prefs[connectedKey] ?: false,
      ssid = prefs[ssidKey] ?: "Not Connected",
      rssiDbm = prefs[rssiKey],
      signalPercent = prefs[signalPctKey] ?: 0,
      bandLabel = prefs[bandKey] ?: "",
      channel = prefs[channelKey],
      gatewayIp = prefs[gatewayKey],
      pingLatencyMs = prefs[pingMsKey],
      pingTarget = prefs[pingTargetKey] ?: "Gateway",
      updatedAtMs = prefs[updatedAtKey] ?: 0L,
    )
  }
}
