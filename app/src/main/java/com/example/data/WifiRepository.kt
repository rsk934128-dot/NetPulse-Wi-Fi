package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.domain.analyzer.WifiTelemetryAnalyzer
import com.example.domain.model.ActiveConnectionInfo
import com.example.domain.model.AutoConnectSuggestionState
import com.example.domain.model.ConnectionUiState
import com.example.domain.model.RssiSample
import com.example.domain.model.WifiNetworkInfo
import com.example.domain.model.WifiQrCredentials
import com.example.domain.model.WifiSecurityType
import java.net.Inet4Address
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class WifiHardwareStatus(
  val hasScanPermission: Boolean = false,
  val isWifiEnabled: Boolean = true,
  val isLocationEnabled: Boolean = true,
  val scanThrottledNotice: Boolean = false,
  val lastScanTimestampMs: Long? = null,
)

data class PendingAddNetworkRequest(
  val ssid: String,
  val intent: Intent,
)

class AndroidWifiRepository(context: Context) {

  private val appContext = context.applicationContext
  private val wifiManager =
    appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
  private val connectivityManager =
    appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  private val locationManager =
    appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

  private val _networks = MutableStateFlow<List<WifiNetworkInfo>>(emptyList())
  val networks: StateFlow<List<WifiNetworkInfo>> = _networks.asStateFlow()

  private val _activeConnection = MutableStateFlow<ActiveConnectionInfo?>(null)
  val activeConnection: StateFlow<ActiveConnectionInfo?> = _activeConnection.asStateFlow()

  private val _rssiHistory = MutableStateFlow<List<RssiSample>>(emptyList())
  val rssiHistory: StateFlow<List<RssiSample>> = _rssiHistory.asStateFlow()

  private val _hardwareStatus = MutableStateFlow(WifiHardwareStatus())
  val hardwareStatus: StateFlow<WifiHardwareStatus> = _hardwareStatus.asStateFlow()

  private val _isScanning = MutableStateFlow(false)
  val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

  private val _connectionState = MutableStateFlow<ConnectionUiState>(ConnectionUiState.Idle)
  val connectionState: StateFlow<ConnectionUiState> = _connectionState.asStateFlow()

  private val _autoConnectSuggestionState =
    MutableStateFlow<AutoConnectSuggestionState>(AutoConnectSuggestionState.Idle)
  val autoConnectSuggestionState: StateFlow<AutoConnectSuggestionState> =
    _autoConnectSuggestionState.asStateFlow()

  private val _pendingAddNetworkRequests =
    MutableSharedFlow<PendingAddNetworkRequest>(extraBufferCapacity = 1)
  val pendingAddNetworkRequests: SharedFlow<PendingAddNetworkRequest> =
    _pendingAddNetworkRequests.asSharedFlow()

  private var isRegistered = false
  private var activeSpecifierCallback: ConnectivityManager.NetworkCallback? = null
  private var pendingTargetSsid: String? = null

  private val wifiScanReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        val updated =
          intent?.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) ?: false
        _isScanning.value = false
        readLatestScanResults(wasThrottled = !updated)
      }
    }

  private val activeNetworkCallback =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(
          network: Network,
          networkCapabilities: NetworkCapabilities,
        ) {
          val linkProps = connectivityManager.getLinkProperties(network)
          val wifiInfo = networkCapabilities.transportInfo as? WifiInfo
          updateActiveConnectionFromWifiInfo(wifiInfo, linkProps)
        }

        override fun onLost(network: Network) {
          _activeConnection.value = null
          _rssiHistory.value = emptyList()
          refreshConnectedFlagInList(null)
        }
      }
    } else {
      object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(
          network: Network,
          networkCapabilities: NetworkCapabilities,
        ) {
          val linkProps = connectivityManager.getLinkProperties(network)
          @Suppress("DEPRECATION")
          val wifiInfo = wifiManager.connectionInfo
          updateActiveConnectionFromWifiInfo(wifiInfo, linkProps)
        }

        override fun onLost(network: Network) {
          _activeConnection.value = null
          _rssiHistory.value = emptyList()
          refreshConnectedFlagInList(null)
        }
      }
    }

  fun startObserving() {
    refreshHardwareStatus()
    if (isRegistered) return
    val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
    ContextCompat.registerReceiver(
      appContext,
      wifiScanReceiver,
      filter,
      ContextCompat.RECEIVER_EXPORTED,
    )
    val wifiRequest =
      NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .build()
    try {
      connectivityManager.registerNetworkCallback(wifiRequest, activeNetworkCallback)
    } catch (_: SecurityException) {
      // Fallback safely if state permission unavailable
    }
    isRegistered = true
    readLatestScanResults(wasThrottled = false)
    refreshCurrentActiveConnection()
  }

  fun stopObserving() {
    if (!isRegistered) return
    try {
      appContext.unregisterReceiver(wifiScanReceiver)
    } catch (_: IllegalArgumentException) {
    }
    try {
      connectivityManager.unregisterNetworkCallback(activeNetworkCallback)
    } catch (_: IllegalArgumentException) {
    }
    isRegistered = false
  }

  fun refreshHardwareStatus() {
    val hasFine =
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val isWifiOn =
      try {
        wifiManager.isWifiEnabled
      } catch (_: SecurityException) {
        false
      }
    val isLocationOn = LocationManagerCompat.isLocationEnabled(locationManager)
    _hardwareStatus.value =
      _hardwareStatus.value.copy(
        hasScanPermission = hasFine,
        isWifiEnabled = isWifiOn,
        isLocationEnabled = isLocationOn,
      )
  }

  fun triggerScan() {
    refreshHardwareStatus()
    val status = _hardwareStatus.value
    if (!status.hasScanPermission || !status.isWifiEnabled || !status.isLocationEnabled) {
      _isScanning.value = false
      return
    }
    _isScanning.value = true
    @Suppress("DEPRECATION")
    val initiated =
      try {
        wifiManager.startScan()
      } catch (_: SecurityException) {
        false
      }
    if (!initiated) {
      _isScanning.value = false
      readLatestScanResults(wasThrottled = true)
    }
  }

  @SuppressLint("MissingPermission")
  fun readLatestScanResults(wasThrottled: Boolean) {
    refreshHardwareStatus()
    if (!_hardwareStatus.value.hasScanPermission) {
      _networks.value = emptyList()
      return
    }
    val rawResults: List<ScanResult> =
      try {
        wifiManager.scanResults ?: emptyList()
      } catch (_: SecurityException) {
        emptyList()
      }

    val activeBssid = _activeConnection.value?.bssid
    val activeSsid = _activeConnection.value?.ssid

    val mapped =
      rawResults
        .map { result ->
          val rawSsid =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              result.wifiSsid?.toString()?.removeSurrounding("\"") ?: ""
            } else {
              @Suppress("DEPRECATION")
              result.SSID.orEmpty()
            }
          val isHidden = rawSsid.isBlank()
          val displaySsid = if (isHidden) "Hidden Network" else rawSsid
          val securityTypes =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              result.securityTypes
            } else {
              null
            }
          val security =
            WifiTelemetryAnalyzer.parseSecurityType(securityTypes, result.capabilities.orEmpty())
          val band = WifiTelemetryAnalyzer.frequencyToBand(result.frequency)
          val channel = WifiTelemetryAnalyzer.frequencyToChannel(result.frequency)
          val isCurrent =
            (!activeBssid.isNullOrBlank() && activeBssid.equals(result.BSSID, ignoreCase = true)) ||
              (!isHidden && !activeSsid.isNullOrBlank() && activeSsid == rawSsid)

          WifiNetworkInfo(
            ssid = displaySsid,
            isHidden = isHidden,
            bssid = result.BSSID.orEmpty(),
            rssiDbm = result.level,
            signalPercent = WifiTelemetryAnalyzer.rssiToPercent(result.level),
            signalQuality = WifiTelemetryAnalyzer.rssiToQuality(result.level),
            frequencyMhz = result.frequency,
            channel = channel,
            band = band,
            securityType = security,
            capabilitiesRaw = result.capabilities.orEmpty(),
            securityAdvisory = WifiTelemetryAnalyzer.securityAdvisory(security),
            isConnected = isCurrent,
          )
        }
        .sortedByDescending { it.rssiDbm }

    _networks.value = mapped
    _hardwareStatus.value =
      _hardwareStatus.value.copy(
        scanThrottledNotice = wasThrottled,
        lastScanTimestampMs = System.currentTimeMillis(),
      )
  }

  fun refreshCurrentActiveConnection() {
    val activeNetwork = connectivityManager.activeNetwork ?: return
    val caps = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
      _activeConnection.value = null
      return
    }
    val linkProps = connectivityManager.getLinkProperties(activeNetwork)
    val wifiInfo =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        caps.transportInfo as? WifiInfo
      } else {
        @Suppress("DEPRECATION")
        wifiManager.connectionInfo
      }
    updateActiveConnectionFromWifiInfo(wifiInfo, linkProps)
  }

  private fun updateActiveConnectionFromWifiInfo(
    wifiInfo: WifiInfo?,
    linkProperties: LinkProperties?,
  ) {
    if (wifiInfo == null) {
      return
    }
    val rawSsid = wifiInfo.ssid?.removeSurrounding("\"").orEmpty()
    val cleanSsid =
      if (rawSsid.isBlank() || rawSsid == "<unknown ssid>") "Connected Wi-Fi" else rawSsid
    val rssi = wifiInfo.rssi.takeIf { it > -127 } ?: -70
    val freq = wifiInfo.frequency.takeIf { it > 0 }
    val band = freq?.let { WifiTelemetryAnalyzer.frequencyToBand(it) } ?: com.example.domain.model.WifiBand.UNKNOWN
    val channel = freq?.let { WifiTelemetryAnalyzer.frequencyToChannel(it) }
    val ipv4LinkAddress =
      linkProperties?.linkAddresses?.firstOrNull { it.address is Inet4Address }
    val ipv4 = ipv4LinkAddress?.address?.hostAddress
    val prefixLength = ipv4LinkAddress?.prefixLength
    val gateway =
      linkProperties?.routes
        ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
        ?.gateway
        ?.hostAddress

    val info =
      ActiveConnectionInfo(
        ssid = cleanSsid,
        bssid = wifiInfo.bssid?.takeUnless { it == "02:00:00:00:00:00" },
        rssiDbm = rssi,
        signalPercent = WifiTelemetryAnalyzer.rssiToPercent(rssi),
        linkSpeedMbps = wifiInfo.linkSpeed.takeIf { it > 0 },
        frequencyMhz = freq,
        band = band,
        channel = channel,
        ipv4Address = ipv4,
        gatewayAddress = gateway,
        subnetPrefixLength = prefixLength,
      )
    _activeConnection.value = info
    appendRssiSample(RssiSample(timestampMs = System.currentTimeMillis(), rssiDbm = rssi, ssid = cleanSsid))
    refreshConnectedFlagInList(info)

    val targetSsid = pendingTargetSsid
    if (
      targetSsid != null &&
        cleanSsid == targetSsid &&
        (_connectionState.value is ConnectionUiState.Connecting ||
          _connectionState.value is ConnectionUiState.Saved)
    ) {
      _connectionState.value = ConnectionUiState.Connected(cleanSsid)
    }
  }

  private fun appendRssiSample(sample: RssiSample) {
    val current = _rssiHistory.value
    val base = if (current.isNotEmpty() && current.last().ssid != sample.ssid) emptyList() else current
    _rssiHistory.value = (base + sample).takeLast(30)
  }

  private fun refreshConnectedFlagInList(active: ActiveConnectionInfo?) {
    if (_networks.value.isEmpty()) return
    _networks.value =
      _networks.value.map { item ->
        val matched =
          active != null &&
            ((!active.bssid.isNullOrBlank() && active.bssid.equals(item.bssid, ignoreCase = true)) ||
              (!item.isHidden && active.ssid == item.ssid))
        item.copy(isConnected = matched)
      }
  }

  /**
   * Requests a single, explicit user-authorized connection to [network].
   * On Android 11+ (API 30+), uses [Settings.ACTION_WIFI_ADD_NETWORKS] so the OS saves the
   * credentials and connects with full internet access. On Android 10 (API 29) or devices
   * without the system intent, falls back to [WifiNetworkSpecifier] with
   * [NetworkCapabilities.NET_CAPABILITY_INTERNET] removed as required by Android 10+.
   */
  fun connectSingleNetwork(network: WifiNetworkInfo, passphrase: String?) {
    if (network.isHidden) {
      _connectionState.value =
        ConnectionUiState.Failed(
          network.ssid,
          "Hidden SSIDs must be entered manually in system Wi-Fi settings.",
        )
      return
    }
    requestSingleConnection(
      ssid = network.ssid,
      securityType = network.securityType,
      passphrase = passphrase,
      isHidden = false,
      capabilitiesRaw = network.capabilitiesRaw,
    )
  }

  fun connectFromQr(credentials: WifiQrCredentials) {
    requestSingleConnection(
      ssid = credentials.ssid,
      securityType = credentials.securityType,
      passphrase = credentials.passphrase,
      isHidden = credentials.isHidden,
      capabilitiesRaw = "",
    )
  }

  private fun requestSingleConnection(
    ssid: String,
    securityType: WifiSecurityType,
    passphrase: String?,
    isHidden: Boolean,
    capabilitiesRaw: String,
  ) {
    if (ssid.isBlank()) {
      _connectionState.value =
        ConnectionUiState.Failed("Wi-Fi", "Network name (SSID) cannot be empty.")
      return
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      _connectionState.value =
        ConnectionUiState.Failed(ssid, "Use system Wi-Fi settings on Android 9 and below.")
      return
    }
    if (securityType == WifiSecurityType.WEP || securityType == WifiSecurityType.EAP) {
      _connectionState.value =
        ConnectionUiState.Failed(
          ssid,
          "${securityType.label} networks must be configured via system Wi-Fi settings.",
        )
      return
    }

    val needsPassphrase =
      securityType != WifiSecurityType.OPEN && securityType != WifiSecurityType.OWE
    val trimmedOrRaw = passphrase.orEmpty()
    if (needsPassphrase) {
      if (trimmedOrRaw.isEmpty()) {
        _connectionState.value =
          ConnectionUiState.Failed(ssid, "Enter the network passphrase to connect.")
        return
      }
      if (!WifiTelemetryAnalyzer.isValidWpaPassphrase(trimmedOrRaw)) {
        _connectionState.value =
          ConnectionUiState.Failed(
            ssid,
            "WPA2/WPA3 password must be 8–63 characters (or 64 hex digits).",
          )
        return
      }
    }

    val useWpa3 = WifiTelemetryAnalyzer.shouldUseWpa3Passphrase(securityType, capabilitiesRaw)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val suggestionBuilder =
        WifiNetworkSuggestion.Builder().setSsid(ssid).setIsHiddenSsid(isHidden)
      when (securityType) {
        WifiSecurityType.WPA3 ->
          if (useWpa3) suggestionBuilder.setWpa3Passphrase(trimmedOrRaw)
          else suggestionBuilder.setWpa2Passphrase(trimmedOrRaw)
        WifiSecurityType.WPA2,
        WifiSecurityType.WPA -> suggestionBuilder.setWpa2Passphrase(trimmedOrRaw)
        WifiSecurityType.OWE -> suggestionBuilder.setIsEnhancedOpen(true)
        WifiSecurityType.OPEN -> Unit
        WifiSecurityType.WEP,
        WifiSecurityType.EAP -> Unit
      }

      val suggestions = arrayListOf(suggestionBuilder.build())
      val intent =
        Intent(Settings.ACTION_WIFI_ADD_NETWORKS).apply {
          putExtras(
            Bundle().apply {
              putParcelableArrayList(Settings.EXTRA_WIFI_NETWORK_LIST, suggestions)
            }
          )
        }
      if (intent.resolveActivity(appContext.packageManager) != null) {
        releaseRequestedNetwork()
        pendingTargetSsid = ssid
        _connectionState.value = ConnectionUiState.Connecting(ssid)
        _pendingAddNetworkRequests.tryEmit(PendingAddNetworkRequest(ssid = ssid, intent = intent))
        return
      }
    }

    // Fallback for Android 10 (API 29) or devices lacking ACTION_WIFI_ADD_NETWORKS:
    // WifiNetworkSpecifier does NOT support NET_CAPABILITY_INTERNET, so it must be removed.
    releaseRequestedNetwork()
    pendingTargetSsid = ssid
    _connectionState.value = ConnectionUiState.Connecting(ssid)

    val specifierBuilder = WifiNetworkSpecifier.Builder().setSsid(ssid)
    if (isHidden) {
      specifierBuilder.setIsHiddenSsid(true)
    }

    when (securityType) {
      WifiSecurityType.WPA3 ->
        if (useWpa3) specifierBuilder.setWpa3Passphrase(trimmedOrRaw)
        else specifierBuilder.setWpa2Passphrase(trimmedOrRaw)
      WifiSecurityType.WPA2,
      WifiSecurityType.WPA -> specifierBuilder.setWpa2Passphrase(trimmedOrRaw)
      WifiSecurityType.OPEN,
      WifiSecurityType.OWE -> Unit
      WifiSecurityType.WEP,
      WifiSecurityType.EAP -> Unit
    }

    val request =
      NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .setNetworkSpecifier(specifierBuilder.build())
        .build()

    val callback =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(net: Network) {
          _connectionState.value = ConnectionUiState.Connected(ssid)
          refreshCurrentActiveConnection()
        }

        override fun onUnavailable() {
          _connectionState.value =
            ConnectionUiState.Failed(
              ssid,
              "Connection rejected or timed out. Verify the password and proximity to the router.",
            )
        }

        override fun onLost(net: Network) {
          if (_connectionState.value is ConnectionUiState.Connected) {
            _connectionState.value = ConnectionUiState.Idle
          }
        }
      }

    activeSpecifierCallback = callback
    try {
      connectivityManager.requestNetwork(request, callback, 25_000)
    } catch (e: Exception) {
      _connectionState.value =
        ConnectionUiState.Failed(ssid, e.localizedMessage ?: "Unable to request network.")
    }
  }

  fun handleAddNetworkResult(resultCode: Int, data: Intent?) {
    val ssid = pendingTargetSsid ?: "Wi-Fi"
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

    if (resultCode != Activity.RESULT_OK) {
      _connectionState.value =
        ConnectionUiState.Failed(ssid, "Cancelled in system Wi-Fi confirmation dialog.")
      return
    }

    val results = data?.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST)
    val firstCode = results?.firstOrNull()
    when (firstCode) {
      Settings.ADD_WIFI_RESULT_ADD_OR_UPDATE_FAILED -> {
        _connectionState.value =
          ConnectionUiState.Failed(
            ssid,
            "Android could not save this network. Check the SSID, security type, and password.",
          )
      }
      Settings.ADD_WIFI_RESULT_ALREADY_EXISTS -> {
        refreshCurrentActiveConnection()
        if (_activeConnection.value?.ssid == ssid) {
          _connectionState.value = ConnectionUiState.Connected(ssid)
        } else {
          _connectionState.value = ConnectionUiState.Saved(ssid = ssid, alreadyExists = true)
        }
      }
      else -> {
        refreshCurrentActiveConnection()
        if (_activeConnection.value?.ssid == ssid) {
          _connectionState.value = ConnectionUiState.Connected(ssid)
        } else {
          _connectionState.value = ConnectionUiState.Saved(ssid = ssid, alreadyExists = false)
        }
      }
    }
  }

  fun connectConfiguredNetwork(
    ssid: String,
    passphrase: String,
    securityType: WifiSecurityType,
  ) {
    val cleanSsid = ssid.trim()
    val matchingCapabilities =
      _networks.value.firstOrNull { !it.isHidden && it.ssid == cleanSsid }?.capabilitiesRaw.orEmpty()
    requestSingleConnection(
      ssid = cleanSsid,
      securityType = securityType,
      passphrase = passphrase,
      isHidden = false,
      capabilitiesRaw = matchingCapabilities,
    )
  }

  /**
   * Registers a single user-configured network via Android 10+ [WifiManager.addNetworkSuggestions]
   * so the system can automatically connect when the network is in range after initial consent.
   */
  fun addAutoConnectSuggestion(
    ssid: String,
    passphrase: String,
    securityType: WifiSecurityType,
  ) {
    val cleanSsid = ssid.trim()
    if (cleanSsid.isBlank()) {
      _autoConnectSuggestionState.value =
        AutoConnectSuggestionState.Error("Enter the SSID of your Wi-Fi router or hotspot.")
      return
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      _autoConnectSuggestionState.value =
        AutoConnectSuggestionState.Error(
          "Auto-connect suggestions require Android 10 (API 29) or higher."
        )
      return
    }
    if (securityType != WifiSecurityType.OPEN && securityType != WifiSecurityType.OWE) {
      if (!WifiTelemetryAnalyzer.isValidWpaPassphrase(passphrase)) {
        _autoConnectSuggestionState.value =
          AutoConnectSuggestionState.Error(
            "WPA2/WPA3 passphrase must be 8–63 characters (or 64 hex digits)."
          )
        return
      }
    }

    val matchingCapabilities =
      _networks.value.firstOrNull { !it.isHidden && it.ssid == cleanSsid }?.capabilitiesRaw.orEmpty()
    val useWpa3 = WifiTelemetryAnalyzer.shouldUseWpa3Passphrase(securityType, matchingCapabilities)

    val builder = WifiNetworkSuggestion.Builder().setSsid(cleanSsid)
    when (securityType) {
      WifiSecurityType.WPA3 ->
        if (useWpa3) builder.setWpa3Passphrase(passphrase)
        else builder.setWpa2Passphrase(passphrase)
      WifiSecurityType.WPA2,
      WifiSecurityType.WPA -> builder.setWpa2Passphrase(passphrase)
      WifiSecurityType.OWE ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          builder.setIsEnhancedOpen(true)
        }
      WifiSecurityType.OPEN -> Unit
      WifiSecurityType.WEP,
      WifiSecurityType.EAP -> {
        _autoConnectSuggestionState.value =
          AutoConnectSuggestionState.Error(
            "${securityType.label} cannot be added via quick suggestion."
          )
        return
      }
    }

    val status =
      try {
        wifiManager.addNetworkSuggestions(listOf(builder.build()))
      } catch (e: SecurityException) {
        _autoConnectSuggestionState.value =
          AutoConnectSuggestionState.Error(
            e.localizedMessage ?: "Missing CHANGE_WIFI_STATE or Wi-Fi control approval."
          )
        return
      }

    _autoConnectSuggestionState.value =
      when (status) {
        WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS ->
          AutoConnectSuggestionState.Active(
            ssid = cleanSsid,
            message =
              "Auto-connect suggestion registered for \"$cleanSsid\". Android will auto-join when in range once Wi-Fi control is approved.",
          )
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE ->
          AutoConnectSuggestionState.Active(
            ssid = cleanSsid,
            message = "Suggestion for \"$cleanSsid\" is already active on this device.",
          )
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_APP_DISALLOWED ->
          AutoConnectSuggestionState.Error(
            "App Wi-Fi Control is disabled. Allow NetPulse in Settings > Special app access > Wi-Fi control."
          )
        else ->
          AutoConnectSuggestionState.Error(
            "Could not register auto-connect suggestion (status $status)."
          )
      }
  }

  fun clearAutoConnectSuggestions() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    try {
      wifiManager.removeNetworkSuggestions(emptyList())
    } catch (_: SecurityException) {
    }
    _autoConnectSuggestionState.value = AutoConnectSuggestionState.Idle
  }

  fun releaseRequestedNetwork() {
    activeSpecifierCallback?.let { cb ->
      try {
        connectivityManager.unregisterNetworkCallback(cb)
      } catch (_: IllegalArgumentException) {
      }
    }
    activeSpecifierCallback = null
    if (_connectionState.value !is ConnectionUiState.Idle) {
      _connectionState.value = ConnectionUiState.Idle
    }
  }

  fun resetConnectionState() {
    pendingTargetSsid = null
    _connectionState.value = ConnectionUiState.Idle
  }
}
