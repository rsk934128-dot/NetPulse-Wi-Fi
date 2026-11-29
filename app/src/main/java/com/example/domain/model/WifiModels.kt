package com.example.domain.model

enum class WifiBand(val label: String) {
  BAND_2_4_GHZ("2.4 GHz"),
  BAND_5_GHZ("5 GHz"),
  BAND_6_GHZ("6 GHz"),
  UNKNOWN("Unknown"),
}

enum class WifiSecurityType(val label: String, val riskLevel: SecurityRiskLevel) {
  WPA3("WPA3", SecurityRiskLevel.SECURE),
  OWE("OWE (Enhanced Open)", SecurityRiskLevel.SECURE),
  WPA2("WPA2", SecurityRiskLevel.SECURE),
  EAP("Enterprise (802.1X)", SecurityRiskLevel.SECURE),
  WPA("WPA (Legacy)", SecurityRiskLevel.MODERATE),
  WEP("WEP (Obsolete)", SecurityRiskLevel.HIGH_RISK),
  OPEN("Open (Unencrypted)", SecurityRiskLevel.HIGH_RISK),
}

enum class SecurityRiskLevel(val label: String) {
  SECURE("Strong"),
  MODERATE("Legacy"),
  HIGH_RISK("At-Risk"),
}

enum class SignalQuality(val label: String) {
  EXCELLENT("Excellent"),
  GOOD("Good"),
  FAIR("Fair"),
  WEAK("Weak"),
}

enum class ScanFilter {
  ALL,
  BAND_2_4,
  BAND_5_OR_6,
  STRONG_SIGNAL,
  AT_RISK,
}

enum class AppTab {
  SCANNER,
  CHANNELS,
  DISCOVERY,
  SECURITY,
}

data class WifiNetworkInfo(
  val ssid: String,
  val isHidden: Boolean,
  val bssid: String,
  val rssiDbm: Int,
  val signalPercent: Int,
  val signalQuality: SignalQuality,
  val frequencyMhz: Int,
  val channel: Int,
  val band: WifiBand,
  val securityType: WifiSecurityType,
  val capabilitiesRaw: String,
  val securityAdvisory: String,
  val isConnected: Boolean = false,
)

data class ActiveConnectionInfo(
  val ssid: String,
  val bssid: String?,
  val rssiDbm: Int,
  val signalPercent: Int,
  val linkSpeedMbps: Int?,
  val frequencyMhz: Int?,
  val band: WifiBand,
  val channel: Int?,
  val ipv4Address: String?,
  val gatewayAddress: String? = null,
  val subnetPrefixLength: Int? = null,
)

data class RssiSample(
  val timestampMs: Long,
  val rssiDbm: Int,
  val ssid: String,
)

data class WifiQrCredentials(
  val ssid: String,
  val passphrase: String?,
  val securityType: WifiSecurityType,
  val isHidden: Boolean = false,
)

data class ChannelCongestionInfo(
  val channel: Int,
  val band: WifiBand,
  val directNetworkCount: Int,
  val interferenceScore: Int,
)

data class ChannelRecommendation(
  val best24GhzChannel: Int?,
  val best5GhzChannel: Int?,
  val channel24Congestion: List<ChannelCongestionInfo>,
  val channel5Congestion: List<ChannelCongestionInfo>,
)

enum class PassphraseStrength(val label: String) {
  EMPTY("Enter a passphrase"),
  VERY_WEAK("Very Weak"),
  WEAK("Weak"),
  FAIR("Fair"),
  STRONG("Strong"),
  EXCELLENT("Excellent"),
}

data class PassphraseCheckItem(
  val label: String,
  val passed: Boolean,
)

data class PassphraseAuditResult(
  val strength: PassphraseStrength,
  val entropyBits: Int,
  val scoreFraction: Float,
  val checks: List<PassphraseCheckItem>,
  val warnings: List<String>,
)

sealed interface ConnectionUiState {
  data object Idle : ConnectionUiState

  data class Connecting(val ssid: String) : ConnectionUiState

  data class Saved(val ssid: String, val alreadyExists: Boolean = false) : ConnectionUiState

  data class Connected(val ssid: String) : ConnectionUiState

  data class Failed(val ssid: String, val reason: String) : ConnectionUiState
}

enum class BatterySaverMode {
  AUTO,
  ALWAYS_ON,
  OFF,
}

data class DevicePowerStatus(
  val batteryPercent: Int = 100,
  val isCharging: Boolean = false,
  val isSystemPowerSaveMode: Boolean = false,
)

data class BatterySaverState(
  val mode: BatterySaverMode = BatterySaverMode.AUTO,
  val devicePower: DevicePowerStatus = DevicePowerStatus(),
  val isPowerSavingActive: Boolean = false,
  val autoScanIntervalMs: Long? = 35_000L,
  val rssiPollIntervalMs: Long = 2_000L,
  val reason: String = "Normal scanning rate",
)

data class PingSample(
  val sequence: Int,
  val timestampMs: Long,
  val latencyMs: Int?,
  val succeeded: Boolean,
)

data class PingMonitorState(
  val targetHost: String = "1.1.1.1",
  val isRunning: Boolean = false,
  val samples: List<PingSample> = emptyList(),
  val sentCount: Int = 0,
  val lostCount: Int = 0,
  val latestLatencyMs: Int? = null,
  val avgLatencyMs: Int? = null,
  val jitterMs: Int? = null,
  val packetLossPercent: Int = 0,
  val errorMessage: String? = null,
)

data class PassphraseGeneratorConfig(
  val length: Int = 16,
  val includeUppercase: Boolean = true,
  val includeLowercase: Boolean = true,
  val includeNumbers: Boolean = true,
  val includeSymbols: Boolean = true,
)

sealed interface AutoConnectSuggestionState {
  data object Idle : AutoConnectSuggestionState

  data class Active(val ssid: String, val message: String) : AutoConnectSuggestionState

  data class Error(val message: String) : AutoConnectSuggestionState
}

sealed interface ExportStatus {
  data object Idle : ExportStatus

  data object Exporting : ExportStatus

  data class Saved(val message: String) : ExportStatus

  data class Error(val message: String) : ExportStatus
}
