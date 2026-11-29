package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.example.domain.model.AlertThresholdsConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ThresholdAlertStore(context: Context) {

  private val appContext = context.applicationContext

  private val enabledKey = booleanPreferencesKey("alerts_enabled")
  private val latencyLimitKey = intPreferencesKey("alerts_latency_limit_ms")
  private val packetLossLimitKey = intPreferencesKey("alerts_packet_loss_limit_pct")
  private val unsecuredWifiKey = booleanPreferencesKey("alerts_unsecured_wifi")
  private val disconnectKey = booleanPreferencesKey("alerts_on_disconnect")

  val configFlow: Flow<AlertThresholdsConfig> =
    appContext.netPulseDataStore.data.map { prefs ->
      AlertThresholdsConfig(
        enabled = prefs[enabledKey] ?: false,
        latencyThresholdMs = prefs[latencyLimitKey] ?: 150,
        packetLossThresholdPercent = prefs[packetLossLimitKey] ?: 10,
        alertOnUnsecuredWifi = prefs[unsecuredWifiKey] ?: true,
        alertOnDisconnect = prefs[disconnectKey] ?: true,
      )
    }

  suspend fun updateConfig(transform: (AlertThresholdsConfig) -> AlertThresholdsConfig) {
    appContext.netPulseDataStore.edit { prefs ->
      val current =
        AlertThresholdsConfig(
          enabled = prefs[enabledKey] ?: false,
          latencyThresholdMs = prefs[latencyLimitKey] ?: 150,
          packetLossThresholdPercent = prefs[packetLossLimitKey] ?: 10,
          alertOnUnsecuredWifi = prefs[unsecuredWifiKey] ?: true,
          alertOnDisconnect = prefs[disconnectKey] ?: true,
        )
      val next = transform(current)
      prefs[enabledKey] = next.enabled
      prefs[latencyLimitKey] = next.latencyThresholdMs
      prefs[packetLossLimitKey] = next.packetLossThresholdPercent
      prefs[unsecuredWifiKey] = next.alertOnUnsecuredWifi
      prefs[disconnectKey] = next.alertOnDisconnect
    }
  }
}
