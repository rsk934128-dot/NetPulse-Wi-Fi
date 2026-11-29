package com.example.widget

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.PingMonitorEngine
import com.example.data.PingProbeResult
import com.example.domain.analyzer.WifiTelemetryAnalyzer
import java.net.Inet4Address

class WidgetSyncWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  private val pingEngine = PingMonitorEngine()

  @SuppressLint("MissingPermission")
  override suspend fun doWork(): Result {
    val snapshot = readLiveTelemetry()
    WidgetSnapshotStore(applicationContext).save(snapshot)
    WidgetSyncScheduler.pushSnapshotToWidget(applicationContext, snapshot)
    return Result.success()
  }

  @Suppress("DEPRECATION")
  private suspend fun readLiveTelemetry(): WidgetTelemetrySnapshot {
    val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    val activeNetwork = cm.activeNetwork
    val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
    val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val now = System.currentTimeMillis()

    if (!onWifi) {
      return WidgetTelemetrySnapshot(
        isConnected = false,
        ssid = "Not Connected",
        updatedAtMs = now,
      )
    }

    val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }
    val gatewayIp =
      linkProps
        ?.routes
        ?.firstOrNull { route ->
          route.isDefaultRoute && route.gateway is Inet4Address && route.gateway?.isAnyLocalAddress == false
        }
        ?.gateway
        ?.hostAddress

    val wifiInfo =
      (caps?.transportInfo as? WifiInfo)
        ?: if (hasLocationPermission()) wifiManager.connectionInfo else null

    val rawSsid = wifiInfo?.ssid?.trim()?.removeSurrounding("\"")
    val ssid =
      when {
        rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>" -> "Wi-Fi Connected"
        else -> rawSsid
      }

    val rssi = wifiInfo?.rssi?.takeIf { it in -120..-1 }
    val signalPct = rssi?.let { WifiTelemetryAnalyzer.rssiToPercent(it) } ?: 0
    val freq = wifiInfo?.frequency?.takeIf { it > 0 }
    val bandLabel = freq?.let { WifiTelemetryAnalyzer.frequencyToBand(it).label } ?: ""
    val channel = freq?.let { WifiTelemetryAnalyzer.frequencyToChannel(it).takeIf { ch -> ch > 0 } }

    val pingHost = gatewayIp ?: "1.1.1.1"
    val pingTargetLabel = if (gatewayIp != null) "Gateway" else "1.1.1.1"
    val pingLatencyMs =
      when (val res = pingEngine.probeHost(pingHost, timeoutMs = 1_500)) {
        is PingProbeResult.Success -> res.latencyMs
        else -> null
      }

    return WidgetTelemetrySnapshot(
      isConnected = true,
      ssid = ssid,
      rssiDbm = rssi,
      signalPercent = signalPct,
      bandLabel = bandLabel,
      channel = channel,
      gatewayIp = gatewayIp,
      pingLatencyMs = pingLatencyMs,
      pingTarget = pingTargetLabel,
      updatedAtMs = now,
    )
  }

  private fun hasLocationPermission(): Boolean {
    val fine =
      ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse =
      ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) fine else (fine || coarse)
  }
}
