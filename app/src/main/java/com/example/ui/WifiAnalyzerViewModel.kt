package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AndroidWifiRepository
import com.example.data.BatterySaverMonitor
import com.example.data.LanDiscoveryEngine
import com.example.data.PendingAddNetworkRequest
import com.example.data.PingMonitorEngine
import com.example.data.PingProbeResult
import com.example.data.TelemetryExporter
import com.example.data.TelemetryNotificationHelper
import com.example.data.ThresholdAlertStore
import com.example.data.WifiHardwareStatus
import com.example.domain.analyzer.BatterySaverPolicy
import com.example.domain.analyzer.ExportFormat
import com.example.domain.analyzer.PingTelemetryCalculator
import com.example.domain.analyzer.TelemetryExportFormatter
import com.example.domain.analyzer.TelemetryExportSnapshot
import com.example.domain.analyzer.ThresholdAlertEvaluator
import com.example.domain.analyzer.WifiPassphraseGenerator
import com.example.domain.analyzer.WifiTelemetryAnalyzer
import com.example.domain.model.ActiveConnectionInfo
import com.example.domain.model.AlertThresholdsConfig
import com.example.domain.model.AppTab
import com.example.domain.model.AutoConnectSuggestionState
import com.example.domain.model.BatterySaverMode
import com.example.domain.model.BatterySaverState
import com.example.domain.model.ChannelRecommendation
import com.example.domain.model.ConnectionUiState
import com.example.domain.model.ExportStatus
import com.example.domain.model.LanDeviceFilter
import com.example.domain.model.LanDeviceInfo
import com.example.domain.model.LanDeviceType
import com.example.domain.model.LanDiscoveryState
import com.example.domain.model.PassphraseAuditResult
import com.example.domain.model.PassphraseGeneratorConfig
import com.example.domain.model.PingMonitorState
import com.example.domain.model.PingSample
import com.example.domain.model.RssiSample
import com.example.domain.model.ScanFilter
import com.example.domain.model.SecurityRiskLevel
import com.example.domain.model.ThresholdAlertEvent
import com.example.domain.model.ThresholdAlertType
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetworkInfo
import com.example.domain.model.WifiQrCredentials
import com.example.domain.model.WifiSecurityType
import com.example.widget.WidgetSyncScheduler
import com.example.widget.WidgetTelemetrySnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SecurityPostureSummary(
  val totalNetworks: Int = 0,
  val secureCount: Int = 0,
  val moderateCount: Int = 0,
  val atRiskCount: Int = 0,
)

data class WifiAnalyzerUiState(
  val currentTab: AppTab = AppTab.SCANNER,
  val selectedFilter: ScanFilter = ScanFilter.ALL,
  val searchQuery: String = "",
  val hardwareStatus: WifiHardwareStatus = WifiHardwareStatus(),
  val isScanning: Boolean = false,
  val activeConnection: ActiveConnectionInfo? = null,
  val rssiHistory: List<RssiSample> = emptyList(),
  val allNetworks: List<WifiNetworkInfo> = emptyList(),
  val filteredNetworks: List<WifiNetworkInfo> = emptyList(),
  val channelRecommendation: ChannelRecommendation =
    WifiTelemetryAnalyzer.analyzeChannels(emptyList()),
  val securitySummary: SecurityPostureSummary = SecurityPostureSummary(),
  val selectedNetwork: WifiNetworkInfo? = null,
  val connectionState: ConnectionUiState = ConnectionUiState.Idle,
  val candidatePassphrase: String = "",
  val passphraseAudit: PassphraseAuditResult = WifiTelemetryAnalyzer.auditPassphrase(""),
  val generatorConfig: PassphraseGeneratorConfig = PassphraseGeneratorConfig(),
  val autoConnectSuggestionState: AutoConnectSuggestionState = AutoConnectSuggestionState.Idle,
  val batterySaverState: BatterySaverState = BatterySaverState(),
  val pingState: PingMonitorState = PingMonitorState(),
  val lanDiscoveryState: LanDiscoveryState = LanDiscoveryState(),
  val lanFilter: LanDeviceFilter = LanDeviceFilter.ALL,
  val filteredLanDevices: List<LanDeviceInfo> = emptyList(),
  val alertConfig: AlertThresholdsConfig = AlertThresholdsConfig(),
  val recentAlerts: List<ThresholdAlertEvent> = emptyList(),
)

class WifiAnalyzerViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = AndroidWifiRepository(application)
  private val batterySaverMonitor = BatterySaverMonitor(application)
  private val pingMonitorEngine = PingMonitorEngine()
  private val lanDiscoveryEngine = LanDiscoveryEngine()
  private val telemetryExporter = TelemetryExporter(application)
  private val thresholdAlertStore = ThresholdAlertStore(application)
  private val notificationHelper = TelemetryNotificationHelper(application)

  private val currentTab = MutableStateFlow(AppTab.SCANNER)
  private val selectedFilter = MutableStateFlow(ScanFilter.ALL)
  private val searchQuery = MutableStateFlow("")
  private val selectedNetworkBssid = MutableStateFlow<String?>(null)
  private val candidatePassphrase = MutableStateFlow("")
  private val generatorConfigFlow = MutableStateFlow(PassphraseGeneratorConfig())
  private val pingStateFlow = MutableStateFlow(PingMonitorState())
  private val lanDiscoveryFlow = MutableStateFlow(LanDiscoveryState())
  private val lanFilterFlow = MutableStateFlow(LanDeviceFilter.ALL)
  private val exportStatusFlow = MutableStateFlow<ExportStatus>(ExportStatus.Idle)
  private val recentAlertsFlow = MutableStateFlow<List<ThresholdAlertEvent>>(emptyList())

  private val alertConfigFlow: StateFlow<AlertThresholdsConfig> =
    thresholdAlertStore.configFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = AlertThresholdsConfig(),
    )

  val exportStatus: StateFlow<ExportStatus> = exportStatusFlow.asStateFlow()

  private var rssiPollingJob: Job? = null
  private var autoScanJob: Job? = null
  private var pingJob: Job? = null
  private var lanScanJob: Job? = null
  private var previousActiveSsid: String? = null
  private val lastAlertTimestampByType = mutableMapOf<ThresholdAlertType, Long>()
  private var lastWidgetPushAtMs: Long = 0L
  private var lastWidgetConnectedState: Boolean? = null
  private var lastWidgetSsid: String? = null

  init {
    viewModelScope.launch {
      combine(
        alertConfigFlow,
        pingStateFlow,
        repository.activeConnection,
        repository.networks,
      ) { alertConfig, ping, active, networks ->
        AlertEvalInput(alertConfig, ping, active, networks)
      }.collect { input ->
        val now = System.currentTimeMillis()
        val triggered =
          ThresholdAlertEvaluator.evaluate(
            config = input.config,
            pingState = input.ping,
            activeConnection = input.active,
            previousActiveSsid = previousActiveSsid,
            nearbyNetworks = input.networks,
            lastTriggeredByType = lastAlertTimestampByType,
            nowMs = now,
          )
        previousActiveSsid = input.active?.ssid

        if (triggered.isNotEmpty()) {
          triggered.forEach { event ->
            lastAlertTimestampByType[event.type] = event.timestampMs
            notificationHelper.postAlert(event)
          }
          recentAlertsFlow.value = (triggered + recentAlertsFlow.value).take(20)
        }

        val activeChanged =
          lastWidgetConnectedState != (input.active != null) ||
            lastWidgetSsid != input.active?.ssid
        if (activeChanged || now - lastWidgetPushAtMs >= 10_000L) {
          lastWidgetPushAtMs = now
          lastWidgetConnectedState = input.active != null
          lastWidgetSsid = input.active?.ssid
          val active = input.active
          val snapshot =
            if (active == null) {
              WidgetTelemetrySnapshot(
                isConnected = false,
                ssid = "Not Connected",
                updatedAtMs = now,
              )
            } else {
              WidgetTelemetrySnapshot(
                isConnected = true,
                ssid = active.ssid,
                rssiDbm = active.rssiDbm,
                signalPercent = active.signalPercent,
                bandLabel = active.band.label,
                channel = active.channel,
                gatewayIp = active.gatewayAddress,
                pingLatencyMs = input.ping.latestLatencyMs,
                pingTarget =
                  if (input.ping.targetHost == active.gatewayAddress) "Gateway"
                  else input.ping.targetHost,
                updatedAtMs = now,
              )
            }
          WidgetSyncScheduler.pushSnapshotToWidget(getApplication(), snapshot)
        }
      }
    }
  }

  val pendingAddNetworkRequests: SharedFlow<PendingAddNetworkRequest> =
    repository.pendingAddNetworkRequests

  private val batterySaverFlow: StateFlow<BatterySaverState> =
    combine(batterySaverMonitor.modePreference, batterySaverMonitor.powerStatus) { mode, power ->
      BatterySaverPolicy.evaluate(mode, power)
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = BatterySaverState(),
    )

  private val controlsFlow =
    combine(currentTab, selectedFilter, searchQuery, selectedNetworkBssid, candidatePassphrase) {
      tab,
      filter,
      query,
      selectedBssid,
      passphrase ->
      ControlInputs(tab, filter, query, selectedBssid, passphrase)
    }

  private val uiControlsFlow =
    combine(
      controlsFlow,
      generatorConfigFlow,
      pingStateFlow,
      lanDiscoveryFlow,
      lanFilterFlow,
    ) { controls, genConfig, ping, lanState, lanFilter ->
      UiControlExtras(controls, genConfig, ping, lanState, lanFilter)
    }

  private val repoTelemetryFlow =
    combine(
      repository.hardwareStatus,
      repository.isScanning,
      repository.activeConnection,
      repository.rssiHistory,
      repository.networks,
    ) { hw, scanning, active, history, networks ->
      RepoTelemetry(hw, scanning, active, history, networks)
    }

  private val alertsCombinedFlow =
    combine(alertConfigFlow, recentAlertsFlow) { cfg, recent -> cfg to recent }

  private val repoFlow =
    combine(
      repoTelemetryFlow,
      repository.connectionState,
      repository.autoConnectSuggestionState,
      batterySaverFlow,
    ) { telemetry, connState, suggestionState, batteryState ->
      RepoSnapshot(
        hardwareStatus = telemetry.hardwareStatus,
        isScanning = telemetry.isScanning,
        activeConnection = telemetry.activeConnection,
        rssiHistory = telemetry.rssiHistory,
        networks = telemetry.networks,
        connectionState = connState,
        autoConnectSuggestionState = suggestionState,
        batterySaverState = batteryState,
      )
    }

  val uiState: StateFlow<WifiAnalyzerUiState> =
    combine(uiControlsFlow, repoFlow, alertsCombinedFlow) { extras, repo, alertsPair ->
      val controls = extras.controls
      val ping = extras.ping
      val filtered =
        repo.networks.filter { net ->
          val matchesQuery =
            controls.query.isBlank() ||
              net.ssid.contains(controls.query, ignoreCase = true) ||
              net.bssid.contains(controls.query, ignoreCase = true)
          val matchesFilter =
            when (controls.filter) {
              ScanFilter.ALL -> true
              ScanFilter.BAND_2_4 -> net.band == WifiBand.BAND_2_4_GHZ
              ScanFilter.BAND_5_OR_6 ->
                net.band == WifiBand.BAND_5_GHZ || net.band == WifiBand.BAND_6_GHZ
              ScanFilter.STRONG_SIGNAL -> net.rssiDbm >= -67
              ScanFilter.AT_RISK -> net.securityType.riskLevel != SecurityRiskLevel.SECURE
            }
          matchesQuery && matchesFilter
        }

      val summary =
        SecurityPostureSummary(
          totalNetworks = repo.networks.size,
          secureCount =
            repo.networks.count { it.securityType.riskLevel == SecurityRiskLevel.SECURE },
          moderateCount =
            repo.networks.count { it.securityType.riskLevel == SecurityRiskLevel.MODERATE },
          atRiskCount =
            repo.networks.count { it.securityType.riskLevel == SecurityRiskLevel.HIGH_RISK },
        )

      val filteredLan =
        extras.lanState.devices.filter { device ->
          when (extras.lanFilter) {
            LanDeviceFilter.ALL -> true
            LanDeviceFilter.INFRASTRUCTURE ->
              device.deviceType == LanDeviceType.ROUTER ||
                device.deviceType == LanDeviceType.THIS_DEVICE
            LanDeviceFilter.MEDIA_IOT ->
              device.deviceType == LanDeviceType.SMART_TV ||
                device.deviceType == LanDeviceType.CAMERA ||
                device.deviceType == LanDeviceType.PRINTER ||
                device.deviceType == LanDeviceType.IOT
            LanDeviceFilter.COMPUTERS_PHONES ->
              device.deviceType == LanDeviceType.COMPUTER ||
                device.deviceType == LanDeviceType.PHONE_TABLET ||
                device.deviceType == LanDeviceType.UNKNOWN
          }
        }

      WifiAnalyzerUiState(
        currentTab = controls.tab,
        selectedFilter = controls.filter,
        searchQuery = controls.query,
        hardwareStatus = repo.hardwareStatus,
        isScanning = repo.isScanning,
        activeConnection = repo.activeConnection,
        rssiHistory = repo.rssiHistory,
        allNetworks = repo.networks,
        filteredNetworks = filtered,
        channelRecommendation = WifiTelemetryAnalyzer.analyzeChannels(repo.networks),
        securitySummary = summary,
        selectedNetwork = repo.networks.find { it.bssid == controls.selectedBssid },
        connectionState = repo.connectionState,
        candidatePassphrase = controls.passphrase,
        passphraseAudit = WifiTelemetryAnalyzer.auditPassphrase(controls.passphrase),
        generatorConfig = extras.generatorConfig,
        autoConnectSuggestionState = repo.autoConnectSuggestionState,
        batterySaverState = repo.batterySaverState,
        pingState = ping,
        lanDiscoveryState = extras.lanState,
        lanFilter = extras.lanFilter,
        filteredLanDevices = filteredLan,
        alertConfig = alertsPair.first,
        recentAlerts = alertsPair.second,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WifiAnalyzerUiState(),
      )

  fun startObserving() {
    repository.startObserving()
    batterySaverMonitor.startObserving()

    if (rssiPollingJob?.isActive != true) {
      rssiPollingJob =
        viewModelScope.launch {
          batterySaverFlow
            .map { it.rssiPollIntervalMs }
            .distinctUntilChanged()
            .collectLatest { intervalMs ->
              while (isActive) {
                delay(intervalMs)
                repository.refreshCurrentActiveConnection()
              }
            }
        }
    }

    if (autoScanJob?.isActive != true) {
      autoScanJob =
        viewModelScope.launch {
          batterySaverFlow
            .map { it.autoScanIntervalMs }
            .distinctUntilChanged()
            .collectLatest { intervalMs ->
              if (intervalMs == null) return@collectLatest
              while (isActive) {
                delay(intervalMs)
                repository.triggerScan()
              }
            }
        }
    }
  }

  fun stopObserving() {
    rssiPollingJob?.cancel()
    rssiPollingJob = null
    autoScanJob?.cancel()
    autoScanJob = null
    stopPingMonitor()
    stopLanScan()
    repository.stopObserving()
    batterySaverMonitor.stopObserving()
  }

  fun refreshPermissionsAndScan() {
    repository.refreshHardwareStatus()
    repository.triggerScan()
  }

  fun setBatterySaverMode(mode: BatterySaverMode) {
    viewModelScope.launch {
      batterySaverMonitor.setBatterySaverMode(mode)
    }
  }

  fun updatePingTargetHost(host: String) {
    if (pingStateFlow.value.isRunning) return
    pingStateFlow.value = pingStateFlow.value.copy(targetHost = host, errorMessage = null)
  }

  fun togglePingMonitor() {
    if (pingStateFlow.value.isRunning) {
      stopPingMonitor()
      return
    }
    val host = pingStateFlow.value.targetHost.trim()
    if (!PingTelemetryCalculator.isValidHost(host)) {
      pingStateFlow.value =
        pingStateFlow.value.copy(errorMessage = "Enter a valid hostname or IPv4 address.")
      return
    }

    pingJob?.cancel()
    pingStateFlow.value = PingMonitorState(targetHost = host, isRunning = true)

    pingJob =
      viewModelScope.launch {
        var seq = 0
        var sent = 0
        var lost = 0
        var samples = emptyList<PingSample>()

        while (isActive) {
          seq += 1
          when (val result = pingMonitorEngine.probeHost(host)) {
            is PingProbeResult.Success -> {
              sent += 1
              samples =
                (samples +
                  PingSample(
                    sequence = seq,
                    timestampMs = System.currentTimeMillis(),
                    latencyMs = result.latencyMs,
                    succeeded = true,
                  )).takeLast(30)
              pingStateFlow.value =
                PingTelemetryCalculator.computeState(
                  targetHost = host,
                  isRunning = true,
                  samples = samples,
                  sentCount = sent,
                  lostCount = lost,
                )
            }
            is PingProbeResult.Timeout -> {
              sent += 1
              lost += 1
              samples =
                (samples +
                  PingSample(
                    sequence = seq,
                    timestampMs = System.currentTimeMillis(),
                    latencyMs = null,
                    succeeded = false,
                  )).takeLast(30)
              pingStateFlow.value =
                PingTelemetryCalculator.computeState(
                  targetHost = host,
                  isRunning = true,
                  samples = samples,
                  sentCount = sent,
                  lostCount = lost,
                  errorMessage = result.reason,
                )
            }
            is PingProbeResult.InvalidTarget -> {
              pingStateFlow.value =
                pingStateFlow.value.copy(isRunning = false, errorMessage = result.message)
              break
            }
          }
          delay(1_000L)
        }
      }
  }

  fun stopPingMonitor() {
    pingJob?.cancel()
    pingJob = null
    pingStateFlow.value = pingStateFlow.value.copy(isRunning = false)
  }

  fun selectTab(tab: AppTab) {
    currentTab.value = tab
  }

  fun selectFilter(filter: ScanFilter) {
    selectedFilter.value = filter
  }

  fun updateSearchQuery(query: String) {
    searchQuery.value = query
  }

  fun openNetworkDetail(network: WifiNetworkInfo) {
    repository.resetConnectionState()
    selectedNetworkBssid.value = network.bssid
  }

  fun closeNetworkDetail() {
    selectedNetworkBssid.value = null
    repository.resetConnectionState()
  }

  fun connectToSelectedNetwork(passphrase: String?) {
    val selected = uiState.value.selectedNetwork ?: return
    repository.connectSingleNetwork(selected, passphrase)
  }

  fun connectFromQr(credentials: WifiQrCredentials) {
    repository.connectFromQr(credentials)
  }

  fun handleAddNetworkResult(resultCode: Int, data: Intent?) {
    repository.handleAddNetworkResult(resultCode, data)
  }

  fun resetConnectionState() {
    repository.resetConnectionState()
  }

  fun releaseRequestedNetwork() {
    repository.releaseRequestedNetwork()
  }

  fun updateCandidatePassphrase(value: String) {
    candidatePassphrase.value = value
  }

  fun updateGeneratorConfig(config: PassphraseGeneratorConfig) {
    generatorConfigFlow.value = config
  }

  fun generateStrongPassphrase() {
    candidatePassphrase.value = WifiPassphraseGenerator.generate(generatorConfigFlow.value)
  }

  fun connectConfiguredNetwork(ssid: String, securityType: WifiSecurityType) {
    repository.connectConfiguredNetwork(ssid, candidatePassphrase.value, securityType)
  }

  fun registerAutoConnectSuggestion(ssid: String, securityType: WifiSecurityType) {
    repository.addAutoConnectSuggestion(ssid, candidatePassphrase.value, securityType)
  }

  fun clearAutoConnectSuggestions() {
    repository.clearAutoConnectSuggestions()
  }

  fun selectLanFilter(filter: LanDeviceFilter) {
    lanFilterFlow.value = filter
  }

  fun startLanScan() {
    repository.refreshCurrentActiveConnection()
    val active = repository.activeConnection.value
    if (active?.ipv4Address.isNullOrBlank()) {
      lanDiscoveryFlow.value =
        LanDiscoveryState(
          isScanning = false,
          errorMessage = "Connect to a Wi-Fi network first to discover devices on your LAN.",
        )
      return
    }
    lanScanJob?.cancel()
    lanScanJob =
      viewModelScope.launch {
        lanDiscoveryEngine
          .scanSubnet(
            selfIp = active.ipv4Address,
            prefixLength = active.subnetPrefixLength,
            gatewayIp = active.gatewayAddress,
          )
          .collect { state -> lanDiscoveryFlow.value = state }
      }
  }

  fun stopLanScan() {
    lanScanJob?.cancel()
    lanScanJob = null
    if (lanDiscoveryFlow.value.isScanning) {
      lanDiscoveryFlow.value = lanDiscoveryFlow.value.copy(isScanning = false)
    }
  }

  fun buildExportSnapshot(): TelemetryExportSnapshot {
    val current = uiState.value
    return TelemetryExportSnapshot(
      exportedAtMs = System.currentTimeMillis(),
      activeConnection = current.activeConnection,
      networks = current.allNetworks,
      pingState = current.pingState,
      lanState = current.lanDiscoveryState,
    )
  }

  fun shareTelemetryReport(
    format: ExportFormat,
    onShareReady: (Uri, ExportFormat, String) -> Unit,
  ) {
    viewModelScope.launch {
      exportStatusFlow.value = ExportStatus.Exporting
      try {
        val snapshot = buildExportSnapshot()
        val content = TelemetryExportFormatter.format(snapshot, format)
        val uri = telemetryExporter.writeShareFile(format, content, snapshot.exportedAtMs)
        val fileName = TelemetryExportFormatter.buildFileName(format, snapshot.exportedAtMs)
        exportStatusFlow.value = ExportStatus.Saved("Prepared $fileName for sharing.")
        onShareReady(uri, format, fileName)
      } catch (e: Exception) {
        exportStatusFlow.value =
          ExportStatus.Error(e.localizedMessage ?: "Failed to prepare export file.")
      }
    }
  }

  fun saveTelemetryToUri(uri: Uri, format: ExportFormat) {
    viewModelScope.launch {
      exportStatusFlow.value = ExportStatus.Exporting
      try {
        val snapshot = buildExportSnapshot()
        val content = TelemetryExportFormatter.format(snapshot, format)
        telemetryExporter.writeToUri(uri, content)
        exportStatusFlow.value =
          ExportStatus.Saved("${format.label} telemetry report saved to device.")
      } catch (e: Exception) {
        exportStatusFlow.value =
          ExportStatus.Error(e.localizedMessage ?: "Failed to save telemetry file.")
      }
    }
  }

  fun clearExportStatus() {
    exportStatusFlow.value = ExportStatus.Idle
  }

  fun setAlertsEnabled(enabled: Boolean) {
    viewModelScope.launch {
      thresholdAlertStore.updateConfig { it.copy(enabled = enabled) }
    }
  }

  fun setLatencyAlertThreshold(ms: Int) {
    viewModelScope.launch {
      thresholdAlertStore.updateConfig { it.copy(latencyThresholdMs = ms) }
    }
  }

  fun setPacketLossAlertThreshold(percent: Int) {
    viewModelScope.launch {
      thresholdAlertStore.updateConfig { it.copy(packetLossThresholdPercent = percent) }
    }
  }

  fun setAlertOnUnsecuredWifi(enabled: Boolean) {
    viewModelScope.launch {
      thresholdAlertStore.updateConfig { it.copy(alertOnUnsecuredWifi = enabled) }
    }
  }

  fun setAlertOnDisconnect(enabled: Boolean) {
    viewModelScope.launch {
      thresholdAlertStore.updateConfig { it.copy(alertOnDisconnect = enabled) }
    }
  }

  fun clearRecentAlerts() {
    recentAlertsFlow.value = emptyList()
  }

  override fun onCleared() {
    super.onCleared()
    stopObserving()
    repository.releaseRequestedNetwork()
  }

  private data class ControlInputs(
    val tab: AppTab,
    val filter: ScanFilter,
    val query: String,
    val selectedBssid: String?,
    val passphrase: String,
  )

  private data class UiControlExtras(
    val controls: ControlInputs,
    val generatorConfig: PassphraseGeneratorConfig,
    val ping: PingMonitorState,
    val lanState: LanDiscoveryState,
    val lanFilter: LanDeviceFilter,
  )

  private data class RepoTelemetry(
    val hardwareStatus: WifiHardwareStatus,
    val isScanning: Boolean,
    val activeConnection: ActiveConnectionInfo?,
    val rssiHistory: List<RssiSample>,
    val networks: List<WifiNetworkInfo>,
  )

  private data class RepoSnapshot(
    val hardwareStatus: WifiHardwareStatus,
    val isScanning: Boolean,
    val activeConnection: ActiveConnectionInfo?,
    val rssiHistory: List<RssiSample>,
    val networks: List<WifiNetworkInfo>,
    val connectionState: ConnectionUiState,
    val autoConnectSuggestionState: AutoConnectSuggestionState,
    val batterySaverState: BatterySaverState,
  )

  private data class AlertEvalInput(
    val config: AlertThresholdsConfig,
    val ping: PingMonitorState,
    val active: ActiveConnectionInfo?,
    val networks: List<WifiNetworkInfo>,
  )
}
