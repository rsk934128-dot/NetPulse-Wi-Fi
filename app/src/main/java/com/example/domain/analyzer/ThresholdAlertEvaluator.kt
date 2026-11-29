package com.example.domain.analyzer

import com.example.domain.model.ActiveConnectionInfo
import com.example.domain.model.AlertSeverity
import com.example.domain.model.AlertThresholdsConfig
import com.example.domain.model.PingMonitorState
import com.example.domain.model.ThresholdAlertEvent
import com.example.domain.model.ThresholdAlertType
import com.example.domain.model.WifiNetworkInfo
import com.example.domain.model.WifiSecurityType

object ThresholdAlertEvaluator {

  const val DEFAULT_COOLDOWN_MS = 60_000L
  const val MIN_PING_SAMPLES_FOR_LOSS = 3

  fun evaluate(
    config: AlertThresholdsConfig,
    pingState: PingMonitorState,
    activeConnection: ActiveConnectionInfo?,
    previousActiveSsid: String?,
    nearbyNetworks: List<WifiNetworkInfo>,
    lastTriggeredByType: Map<ThresholdAlertType, Long>,
    nowMs: Long,
    cooldownMs: Long = DEFAULT_COOLDOWN_MS,
  ): List<ThresholdAlertEvent> {
    if (!config.enabled) return emptyList()

    val events = mutableListOf<ThresholdAlertEvent>()

    fun canEmit(type: ThresholdAlertType): Boolean {
      val prev = lastTriggeredByType[type] ?: return true
      return (nowMs - prev) >= cooldownMs
    }

    // 1. High latency check on active ping monitoring
    val latestMs = pingState.latestLatencyMs
    if (
      pingState.isRunning &&
        latestMs != null &&
        latestMs > config.latencyThresholdMs &&
        canEmit(ThresholdAlertType.HIGH_LATENCY)
    ) {
      val severity =
        if (latestMs >= config.latencyThresholdMs * 2) AlertSeverity.CRITICAL
        else AlertSeverity.WARNING
      events +=
        ThresholdAlertEvent(
          id = "${ThresholdAlertType.HIGH_LATENCY.name}_$nowMs",
          type = ThresholdAlertType.HIGH_LATENCY,
          title = "Latency Spike: ${latestMs} ms",
          message =
            "Ping to ${pingState.targetHost} exceeded ${config.latencyThresholdMs} ms limit (latest ${latestMs} ms).",
          severity = severity,
          timestampMs = nowMs,
        )
    }

    // 2. Packet loss check once enough samples are collected
    if (
      pingState.isRunning &&
        pingState.sentCount >= MIN_PING_SAMPLES_FOR_LOSS &&
        pingState.packetLossPercent >= config.packetLossThresholdPercent &&
        canEmit(ThresholdAlertType.PACKET_LOSS)
    ) {
      val severity =
        if (pingState.packetLossPercent >= 25) AlertSeverity.CRITICAL
        else AlertSeverity.WARNING
      events +=
        ThresholdAlertEvent(
          id = "${ThresholdAlertType.PACKET_LOSS.name}_$nowMs",
          type = ThresholdAlertType.PACKET_LOSS,
          title = "Packet Loss: ${pingState.packetLossPercent}%",
          message =
            "${pingState.lostCount}/${pingState.sentCount} probes lost on ${pingState.targetHost} (limit ${config.packetLossThresholdPercent}%).",
          severity = severity,
          timestampMs = nowMs,
        )
    }

    // 3. Unsecured Wi-Fi link check (Open / WEP)
    if (config.alertOnUnsecuredWifi && activeConnection != null && canEmit(ThresholdAlertType.UNSECURED_WIFI)) {
      val matchedAp =
        nearbyNetworks.firstOrNull { net ->
          (activeConnection.bssid != null &&
            net.bssid.equals(activeConnection.bssid, ignoreCase = true)) ||
            (!net.isHidden && net.ssid == activeConnection.ssid)
        }
      if (
        matchedAp != null &&
          (matchedAp.securityType == WifiSecurityType.OPEN ||
            matchedAp.securityType == WifiSecurityType.WEP)
      ) {
        events +=
          ThresholdAlertEvent(
            id = "${ThresholdAlertType.UNSECURED_WIFI.name}_$nowMs",
            type = ThresholdAlertType.UNSECURED_WIFI,
            title = "Unsecured Wi-Fi Connected",
            message =
              "Connected to \"${activeConnection.ssid}\" using ${matchedAp.securityType.label}. Avoid sensitive traffic.",
            severity = AlertSeverity.CRITICAL,
            timestampMs = nowMs,
          )
      }
    }

    // 4. Wi-Fi disconnect transition check
    if (
      config.alertOnDisconnect &&
        previousActiveSsid != null &&
        activeConnection == null &&
        canEmit(ThresholdAlertType.WIFI_DISCONNECTED)
    ) {
      events +=
        ThresholdAlertEvent(
          id = "${ThresholdAlertType.WIFI_DISCONNECTED.name}_$nowMs",
          type = ThresholdAlertType.WIFI_DISCONNECTED,
          title = "Wi-Fi Link Dropped",
          message = "Disconnected from \"$previousActiveSsid\".",
          severity = AlertSeverity.WARNING,
          timestampMs = nowMs,
        )
    }

    return events
  }
}
