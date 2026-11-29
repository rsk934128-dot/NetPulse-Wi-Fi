package com.example.domain.analyzer

import com.example.domain.model.ActiveConnectionInfo
import com.example.domain.model.LanDeviceInfo
import com.example.domain.model.LanDiscoveryState
import com.example.domain.model.PingMonitorState
import com.example.domain.model.WifiNetworkInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ExportFormat(
  val label: String,
  val extension: String,
  val mimeType: String,
) {
  CSV("CSV", "csv", "text/csv"),
  JSON("JSON", "json", "application/json"),
}

data class TelemetryExportSnapshot(
  val exportedAtMs: Long,
  val activeConnection: ActiveConnectionInfo?,
  val networks: List<WifiNetworkInfo>,
  val pingState: PingMonitorState,
  val lanState: LanDiscoveryState,
)

object TelemetryExportFormatter {

  fun buildFileName(format: ExportFormat, timestampMs: Long): String {
    val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    val stamp = sdf.format(Date(timestampMs))
    return "netpulse_telemetry_${stamp}.${format.extension}"
  }

  fun formatIsoUtc(timestampMs: Long): String {
    val sdf =
      SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
      }
    return sdf.format(Date(timestampMs))
  }

  fun format(snapshot: TelemetryExportSnapshot, format: ExportFormat): String =
    when (format) {
      ExportFormat.CSV -> formatCsv(snapshot)
      ExportFormat.JSON -> formatJson(snapshot)
    }

  fun formatCsv(snapshot: TelemetryExportSnapshot): String {
    val sb = StringBuilder()
    sb.appendLine("# NetPulse Wi-Fi Telemetry Report")
    sb.appendLine("# Exported At (UTC),${csvCell(formatIsoUtc(snapshot.exportedAtMs))}")
    sb.appendLine()

    // Active Wi-Fi Link Section
    sb.appendLine(
      "section,ssid,bssid,rssi_dbm,signal_percent,band,channel,frequency_mhz,link_speed_mbps,ipv4_address,gateway_ip,subnet_cidr"
    )
    val active = snapshot.activeConnection
    if (active != null) {
      sb.appendLine(
        listOf(
            "ACTIVE_LINK",
            active.ssid,
            active.bssid.orEmpty(),
            active.rssiDbm.toString(),
            active.signalPercent.toString(),
            active.band.label,
            active.channel?.toString().orEmpty(),
            active.frequencyMhz?.toString().orEmpty(),
            active.linkSpeedMbps?.toString().orEmpty(),
            active.ipv4Address.orEmpty(),
            active.gatewayAddress.orEmpty(),
            snapshot.lanState.subnetCidr.orEmpty(),
          )
          .joinToString(",") { csvCell(it) }
      )
    } else {
      sb.appendLine(
        listOf("ACTIVE_LINK", "Not connected", "", "", "", "", "", "", "", "", "", "")
          .joinToString(",") { csvCell(it) }
      )
    }

    sb.appendLine()
    // Ping & Latency Section
    sb.appendLine(
      "section,target_host,sent_count,lost_count,latest_latency_ms,avg_latency_ms,jitter_ms,packet_loss_percent"
    )
    val ping = snapshot.pingState
    sb.appendLine(
      listOf(
          "PING_SUMMARY",
          ping.targetHost,
          ping.sentCount.toString(),
          ping.lostCount.toString(),
          ping.latestLatencyMs?.toString().orEmpty(),
          ping.avgLatencyMs?.toString().orEmpty(),
          ping.jitterMs?.toString().orEmpty(),
          ping.packetLossPercent.toString(),
        )
        .joinToString(",") { csvCell(it) }
    )

    if (ping.samples.isNotEmpty()) {
      sb.appendLine()
      sb.appendLine("section,sequence,timestamp_utc,latency_ms,succeeded")
      ping.samples.forEach { sample ->
        sb.appendLine(
          listOf(
              "PING_SAMPLE",
              sample.sequence.toString(),
              formatIsoUtc(sample.timestampMs),
              sample.latencyMs?.toString().orEmpty(),
              sample.succeeded.toString(),
            )
            .joinToString(",") { csvCell(it) }
        )
      }
    }

    sb.appendLine()
    // Nearby Wi-Fi Networks Section
    sb.appendLine(
      "section,ssid,bssid,rssi_dbm,signal_percent,band,channel,frequency_mhz,security_protocol,is_connected"
    )
    snapshot.networks.forEach { net ->
      sb.appendLine(
        listOf(
            "WIFI_SCAN",
            if (net.isHidden) "Hidden Network" else net.ssid,
            net.bssid,
            net.rssiDbm.toString(),
            net.signalPercent.toString(),
            net.band.label,
            net.channel.toString(),
            net.frequencyMhz.toString(),
            net.securityType.label,
            net.isConnected.toString(),
          )
          .joinToString(",") { csvCell(it) }
      )
    }

    sb.appendLine()
    // LAN Discovered Devices Section
    sb.appendLine(
      "section,ip_address,mac_address,vendor,hostname,device_type,latency_ms,open_ports,discovery_source"
    )
    snapshot.lanState.devices.forEach { dev: LanDeviceInfo ->
      sb.appendLine(
        listOf(
            "LAN_DEVICE",
            dev.ipAddress,
            dev.macAddress.orEmpty(),
            dev.vendor.orEmpty(),
            dev.hostName.orEmpty(),
            dev.deviceType.label,
            dev.latencyMs?.toString().orEmpty(),
            dev.openPorts.joinToString(";"),
            dev.discoverySource,
          )
          .joinToString(",") { csvCell(it) }
      )
    }

    return sb.toString()
  }

  fun formatJson(snapshot: TelemetryExportSnapshot): String {
    val active = snapshot.activeConnection
    val ping = snapshot.pingState
    val lan = snapshot.lanState

    val sb = StringBuilder()
    sb.appendLine("{")
    sb.appendLine("  \"generator\": \"NetPulse Wi-Fi\",")
    sb.appendLine("  \"exportedAtUtc\": ${jsonString(formatIsoUtc(snapshot.exportedAtMs))},")
    sb.appendLine("  \"exportedAtMs\": ${snapshot.exportedAtMs},")

    // activeConnection
    if (active == null) {
      sb.appendLine("  \"activeConnection\": null,")
    } else {
      sb.appendLine("  \"activeConnection\": {")
      sb.appendLine("    \"ssid\": ${jsonString(active.ssid)},")
      sb.appendLine("    \"bssid\": ${jsonNullableString(active.bssid)},")
      sb.appendLine("    \"rssiDbm\": ${active.rssiDbm},")
      sb.appendLine("    \"signalPercent\": ${active.signalPercent},")
      sb.appendLine("    \"band\": ${jsonString(active.band.label)},")
      sb.appendLine("    \"channel\": ${active.channel ?: "null"},")
      sb.appendLine("    \"frequencyMhz\": ${active.frequencyMhz ?: "null"},")
      sb.appendLine("    \"linkSpeedMbps\": ${active.linkSpeedMbps ?: "null"},")
      sb.appendLine("    \"ipv4Address\": ${jsonNullableString(active.ipv4Address)},")
      sb.appendLine("    \"gatewayAddress\": ${jsonNullableString(active.gatewayAddress)},")
      sb.appendLine("    \"subnetPrefixLength\": ${active.subnetPrefixLength ?: "null"}")
      sb.appendLine("  },")
    }

    // pingMonitor
    sb.appendLine("  \"pingTelemetry\": {")
    sb.appendLine("    \"targetHost\": ${jsonString(ping.targetHost)},")
    sb.appendLine("    \"sentCount\": ${ping.sentCount},")
    sb.appendLine("    \"lostCount\": ${ping.lostCount},")
    sb.appendLine("    \"latestLatencyMs\": ${ping.latestLatencyMs ?: "null"},")
    sb.appendLine("    \"avgLatencyMs\": ${ping.avgLatencyMs ?: "null"},")
    sb.appendLine("    \"jitterMs\": ${ping.jitterMs ?: "null"},")
    sb.appendLine("    \"packetLossPercent\": ${ping.packetLossPercent},")
    sb.append("    \"samples\": [")
    if (ping.samples.isEmpty()) {
      sb.appendLine("]")
    } else {
      sb.appendLine()
      ping.samples.forEachIndexed { idx, sample ->
        val comma = if (idx < ping.samples.lastIndex) "," else ""
        sb.appendLine(
          "      {\"sequence\": ${sample.sequence}, \"timestampUtc\": ${jsonString(formatIsoUtc(sample.timestampMs))}, \"latencyMs\": ${sample.latencyMs ?: "null"}, \"succeeded\": ${sample.succeeded}}$comma"
        )
      }
      sb.appendLine("    ]")
    }
    sb.appendLine("  },")

    // wifiNetworks
    sb.append("  \"wifiNetworks\": [")
    if (snapshot.networks.isEmpty()) {
      sb.appendLine("],")
    } else {
      sb.appendLine()
      snapshot.networks.forEachIndexed { idx, net ->
        val comma = if (idx < snapshot.networks.lastIndex) "," else ""
        sb.appendLine("    {")
        sb.appendLine(
          "      \"ssid\": ${jsonString(if (net.isHidden) "Hidden Network" else net.ssid)},"
        )
        sb.appendLine("      \"isHidden\": ${net.isHidden},")
        sb.appendLine("      \"bssid\": ${jsonString(net.bssid)},")
        sb.appendLine("      \"rssiDbm\": ${net.rssiDbm},")
        sb.appendLine("      \"signalPercent\": ${net.signalPercent},")
        sb.appendLine("      \"band\": ${jsonString(net.band.label)},")
        sb.appendLine("      \"channel\": ${net.channel},")
        sb.appendLine("      \"frequencyMhz\": ${net.frequencyMhz},")
        sb.appendLine("      \"security\": ${jsonString(net.securityType.label)},")
        sb.appendLine("      \"isConnected\": ${net.isConnected}")
        sb.appendLine("    }$comma")
      }
      sb.appendLine("  ],")
    }

    // lanDiscovery
    sb.appendLine("  \"lanDiscovery\": {")
    sb.appendLine("    \"subnetCidr\": ${jsonNullableString(lan.subnetCidr)},")
    sb.appendLine("    \"gatewayIp\": ${jsonNullableString(lan.gatewayIp)},")
    sb.appendLine("    \"arpReadable\": ${lan.arpReadable},")
    sb.append("    \"devices\": [")
    if (lan.devices.isEmpty()) {
      sb.appendLine("]")
    } else {
      sb.appendLine()
      lan.devices.forEachIndexed { idx, dev ->
        val comma = if (idx < lan.devices.lastIndex) "," else ""
        val portsJson = dev.openPorts.joinToString(", ")
        sb.appendLine("      {")
        sb.appendLine("        \"ipAddress\": ${jsonString(dev.ipAddress)},")
        sb.appendLine("        \"macAddress\": ${jsonNullableString(dev.macAddress)},")
        sb.appendLine("        \"vendor\": ${jsonNullableString(dev.vendor)},")
        sb.appendLine("        \"hostName\": ${jsonNullableString(dev.hostName)},")
        sb.appendLine("        \"deviceType\": ${jsonString(dev.deviceType.label)},")
        sb.appendLine("        \"latencyMs\": ${dev.latencyMs ?: "null"},")
        sb.appendLine("        \"openPorts\": [$portsJson],")
        sb.appendLine("        \"isGateway\": ${dev.isGateway},")
        sb.appendLine("        \"isSelf\": ${dev.isSelf},")
        sb.appendLine("        \"discoverySource\": ${jsonString(dev.discoverySource)}")
        sb.appendLine("      }$comma")
      }
      sb.appendLine("    ]")
    }
    sb.appendLine("  }")
    sb.append("}")
    return sb.toString()
  }

  private fun csvCell(value: String): String {
    val needsQuotes =
      value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
    if (!needsQuotes) return value
    return "\"${value.replace("\"", "\"\"")}\""
  }

  private fun jsonNullableString(value: String?): String =
    if (value == null) "null" else jsonString(value)

  private fun jsonString(value: String): String {
    val out = StringBuilder("\"")
    for (ch in value) {
      when (ch) {
        '\\' -> out.append("\\\\")
        '"' -> out.append("\\\"")
        '\b' -> out.append("\\b")
        '\u000C' -> out.append("\\f")
        '\n' -> out.append("\\n")
        '\r' -> out.append("\\r")
        '\t' -> out.append("\\t")
        else -> {
          if (ch.code < 0x20) {
            out.append(String.format(Locale.US, "\\u%04x", ch.code))
          } else {
            out.append(ch)
          }
        }
      }
    }
    out.append('"')
    return out.toString()
  }
}
