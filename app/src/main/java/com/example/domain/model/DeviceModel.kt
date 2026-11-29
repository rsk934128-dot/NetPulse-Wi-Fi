package com.example.domain.model

enum class LanDeviceType(val label: String) {
  ROUTER("Router / Gateway"),
  THIS_DEVICE("This Device"),
  SMART_TV("Smart TV / Cast"),
  CAMERA("IP Camera"),
  PRINTER("Network Printer"),
  COMPUTER("Computer / Server"),
  PHONE_TABLET("Phone / Tablet"),
  IOT("Smart Home / IoT"),
  UNKNOWN("Network Host"),
}

enum class LanDeviceFilter {
  ALL,
  INFRASTRUCTURE,
  MEDIA_IOT,
  COMPUTERS_PHONES,
}

data class LanDeviceInfo(
  val ipAddress: String,
  val macAddress: String? = null,
  val vendor: String? = null,
  val hostName: String? = null,
  val deviceType: LanDeviceType = LanDeviceType.UNKNOWN,
  val latencyMs: Int? = null,
  val openPorts: List<Int> = emptyList(),
  val isGateway: Boolean = false,
  val isSelf: Boolean = false,
  val discoverySource: String = "Subnet Probe",
)

data class LanDiscoveryState(
  val isScanning: Boolean = false,
  val subnetCidr: String? = null,
  val gatewayIp: String? = null,
  val selfIp: String? = null,
  val scannedHosts: Int = 0,
  val totalHosts: Int = 0,
  val devices: List<LanDeviceInfo> = emptyList(),
  val arpReadable: Boolean = true,
  val lastScanTimestampMs: Long? = null,
  val errorMessage: String? = null,
)
