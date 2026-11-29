package com.example.domain.model

enum class ThresholdAlertType(val notificationId: Int, val label: String) {
  HIGH_LATENCY(4101, "Latency Spike"),
  PACKET_LOSS(4102, "Packet Loss"),
  UNSECURED_WIFI(4103, "Unsecured Wi-Fi"),
  WIFI_DISCONNECTED(4104, "Wi-Fi Disconnected"),
}

enum class AlertSeverity {
  WARNING,
  CRITICAL,
}

data class AlertThresholdsConfig(
  val enabled: Boolean = false,
  val latencyThresholdMs: Int = 150,
  val packetLossThresholdPercent: Int = 10,
  val alertOnUnsecuredWifi: Boolean = true,
  val alertOnDisconnect: Boolean = true,
)

data class ThresholdAlertEvent(
  val id: String,
  val type: ThresholdAlertType,
  val title: String,
  val message: String,
  val severity: AlertSeverity,
  val timestampMs: Long,
)
