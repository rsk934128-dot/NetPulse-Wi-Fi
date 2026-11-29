package com.example

import com.example.domain.analyzer.BatterySaverPolicy
import com.example.domain.analyzer.ExportFormat
import com.example.domain.analyzer.LanTelemetryAnalyzer
import com.example.domain.analyzer.PingTelemetryCalculator
import com.example.domain.analyzer.TelemetryExportFormatter
import com.example.domain.analyzer.TelemetryExportSnapshot
import com.example.domain.analyzer.ThresholdAlertEvaluator
import com.example.domain.analyzer.WifiPassphraseGenerator
import com.example.domain.analyzer.WifiQrParser
import com.example.domain.analyzer.WifiTelemetryAnalyzer
import com.example.domain.model.ActiveConnectionInfo
import com.example.domain.model.AlertSeverity
import com.example.domain.model.AlertThresholdsConfig
import com.example.domain.model.BatterySaverMode
import com.example.domain.model.DevicePowerStatus
import com.example.domain.model.LanDeviceInfo
import com.example.domain.model.LanDeviceType
import com.example.domain.model.LanDiscoveryState
import com.example.domain.model.PassphraseGeneratorConfig
import com.example.domain.model.PassphraseStrength
import com.example.domain.model.PingMonitorState
import com.example.domain.model.PingSample
import com.example.domain.model.SecurityRiskLevel
import com.example.domain.model.SignalQuality
import com.example.domain.model.ThresholdAlertType
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetworkInfo
import com.example.domain.model.WifiSecurityType
import com.example.widget.WidgetSummaryFormatter
import com.example.widget.WidgetTelemetrySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiTelemetryAnalyzerTest {

  @Test
  fun `frequency maps accurately to band and channel`() {
    assertEquals(WifiBand.BAND_2_4_GHZ, WifiTelemetryAnalyzer.frequencyToBand(2437))
    assertEquals(6, WifiTelemetryAnalyzer.frequencyToChannel(2437))

    assertEquals(WifiBand.BAND_5_GHZ, WifiTelemetryAnalyzer.frequencyToBand(5180))
    assertEquals(36, WifiTelemetryAnalyzer.frequencyToChannel(5180))

    assertEquals(WifiBand.BAND_6_GHZ, WifiTelemetryAnalyzer.frequencyToBand(6115))
    assertEquals(33, WifiTelemetryAnalyzer.frequencyToChannel(6115))
  }

  @Test
  fun `capabilities and securityTypes parse security protocols and risk levels`() {
    assertEquals(WifiSecurityType.WPA3, WifiTelemetryAnalyzer.parseSecurityType("[WPA2-SAE-CCMP][ESS]"))
    assertEquals(WifiSecurityType.WPA2, WifiTelemetryAnalyzer.parseSecurityType("[WPA2-PSK-CCMP][ESS]"))
    assertEquals(WifiSecurityType.WEP, WifiTelemetryAnalyzer.parseSecurityType("[WEP][ESS]"))
    assertEquals(WifiSecurityType.OPEN, WifiTelemetryAnalyzer.parseSecurityType("[ESS]"))

    assertEquals(
      WifiSecurityType.WPA3,
      WifiTelemetryAnalyzer.parseSecurityType(
        intArrayOf(android.net.wifi.WifiInfo.SECURITY_TYPE_SAE),
        "[ESS]",
      ),
    )
    assertEquals(
      WifiSecurityType.WPA2,
      WifiTelemetryAnalyzer.parseSecurityType(
        intArrayOf(android.net.wifi.WifiInfo.SECURITY_TYPE_PSK),
        "[WPA2-PSK-CCMP]",
      ),
    )

    assertEquals(SecurityRiskLevel.SECURE, WifiSecurityType.WPA3.riskLevel)
    assertEquals(SecurityRiskLevel.HIGH_RISK, WifiSecurityType.OPEN.riskLevel)
  }

  @Test
  fun `channel analyzer recommends least congested 2_4 GHz non-overlapping channel`() {
    val crowdedOn1And6 =
      listOf(
        sampleNetwork("Home1", 2412, 1, -50),
        sampleNetwork("Neighbor1", 2417, 2, -55),
        sampleNetwork("Home6", 2437, 6, -52),
      )
    val rec = WifiTelemetryAnalyzer.analyzeChannels(crowdedOn1And6)
    assertEquals(11, rec.best24GhzChannel)
  }

  @Test
  fun `passphrase auditor flags weak patterns and rewards strong random phrases`() {
    val weak = WifiTelemetryAnalyzer.auditPassphrase("12345678")
    assertTrue(
      weak.strength == PassphraseStrength.VERY_WEAK || weak.strength == PassphraseStrength.WEAK
    )
    assertTrue(weak.warnings.isNotEmpty())

    val strong = WifiTelemetryAnalyzer.auditPassphrase("River-Lantern#94!Pine")
    assertTrue(
      strong.strength == PassphraseStrength.STRONG ||
        strong.strength == PassphraseStrength.EXCELLENT
    )
    assertTrue(strong.entropyBits >= 75)
  }

  @Test
  fun `wifi qr parser handles WPA3, WPA2 with escapes, Open, and invalid payloads`() {
    val wpa2 = WifiQrParser.parse("""WIFI:T:WPA;S:Studio\;Net;P:Pass\:Word\\123;H:true;;""")
    assertEquals("Studio;Net", wpa2?.ssid)
    assertEquals("Pass:Word\\123", wpa2?.passphrase)
    assertEquals(WifiSecurityType.WPA2, wpa2?.securityType)
    assertEquals(true, wpa2?.isHidden)

    val wpa3 = WifiQrParser.parse("WIFI:T:SAE;S:HomeFiber6E;P:UltraSecurePhrase99;;")
    assertEquals("HomeFiber6E", wpa3?.ssid)
    assertEquals(WifiSecurityType.WPA3, wpa3?.securityType)
    assertEquals(false, wpa3?.isHidden)

    val open = WifiQrParser.parse("WIFI:T:nopass;S:CafeGuest;;")
    assertEquals("CafeGuest", open?.ssid)
    assertEquals(null, open?.passphrase)
    assertEquals(WifiSecurityType.OPEN, open?.securityType)

    assertEquals(null, WifiQrParser.parse("https://example.com"))
  }

  @Test
  fun `battery saver policy reduces scan and polling frequencies when battery is low`() {
    val healthy =
      BatterySaverPolicy.evaluate(
        BatterySaverMode.AUTO,
        DevicePowerStatus(batteryPercent = 65, isCharging = false, isSystemPowerSaveMode = false),
      )
    assertEquals(false, healthy.isPowerSavingActive)
    assertEquals(BatterySaverPolicy.NORMAL_SCAN_INTERVAL_MS, healthy.autoScanIntervalMs)
    assertEquals(BatterySaverPolicy.NORMAL_RSSI_POLL_INTERVAL_MS, healthy.rssiPollIntervalMs)

    val lowUnplugged =
      BatterySaverPolicy.evaluate(
        BatterySaverMode.AUTO,
        DevicePowerStatus(batteryPercent = 18, isCharging = false, isSystemPowerSaveMode = false),
      )
    assertEquals(true, lowUnplugged.isPowerSavingActive)
    assertEquals(BatterySaverPolicy.REDUCED_SCAN_INTERVAL_MS, lowUnplugged.autoScanIntervalMs)
    assertEquals(BatterySaverPolicy.REDUCED_RSSI_POLL_INTERVAL_MS, lowUnplugged.rssiPollIntervalMs)

    val lowCharging =
      BatterySaverPolicy.evaluate(
        BatterySaverMode.AUTO,
        DevicePowerStatus(batteryPercent = 15, isCharging = true, isSystemPowerSaveMode = false),
      )
    assertEquals(false, lowCharging.isPowerSavingActive)
    assertEquals(BatterySaverPolicy.NORMAL_SCAN_INTERVAL_MS, lowCharging.autoScanIntervalMs)

    val criticalUnplugged =
      BatterySaverPolicy.evaluate(
        BatterySaverMode.AUTO,
        DevicePowerStatus(batteryPercent = 8, isCharging = false, isSystemPowerSaveMode = false),
      )
    assertEquals(true, criticalUnplugged.isPowerSavingActive)
    assertEquals(null, criticalUnplugged.autoScanIntervalMs)

    val forcedOff =
      BatterySaverPolicy.evaluate(
        BatterySaverMode.OFF,
        DevicePowerStatus(batteryPercent = 12, isCharging = false, isSystemPowerSaveMode = true),
      )
    assertEquals(false, forcedOff.isPowerSavingActive)
    assertEquals(BatterySaverPolicy.NORMAL_SCAN_INTERVAL_MS, forcedOff.autoScanIntervalMs)
  }

  @Test
  fun `ping telemetry calculator computes average, jitter, packet loss, and validates hosts`() {
    assertTrue(PingTelemetryCalculator.isValidHost("1.1.1.1"))
    assertTrue(PingTelemetryCalculator.isValidHost("192.168.0.1"))
    assertEquals(false, PingTelemetryCalculator.isValidHost("bad host; rm -rf"))
    assertEquals(false, PingTelemetryCalculator.isValidHost(""))

    val samples =
      listOf(
        PingSample(1, 1000L, 20, true),
        PingSample(2, 2000L, 30, true),
        PingSample(3, 3000L, null, false),
        PingSample(4, 4000L, 40, true),
      )
    val state =
      PingTelemetryCalculator.computeState(
        targetHost = "1.1.1.1",
        isRunning = true,
        samples = samples,
        sentCount = 4,
        lostCount = 1,
      )
    assertEquals(40, state.latestLatencyMs)
    assertEquals(30, state.avgLatencyMs)
    assertEquals(10, state.jitterMs)
    assertEquals(25, state.packetLossPercent)
  }

  @Test
  fun `passphrase length and WPA2 WPA3 transition detection behave accurately`() {
    assertEquals(false, WifiTelemetryAnalyzer.isValidWpaPassphrase(""))
    assertEquals(false, WifiTelemetryAnalyzer.isValidWpaPassphrase("1234567"))
    assertEquals(true, WifiTelemetryAnalyzer.isValidWpaPassphrase("12345678"))
    assertEquals(true, WifiTelemetryAnalyzer.isValidWpaPassphrase("a".repeat(63)))
    assertEquals(false, WifiTelemetryAnalyzer.isValidWpaPassphrase("g".repeat(64)))
    assertEquals(true, WifiTelemetryAnalyzer.isValidWpaPassphrase("a1b2c3d4".repeat(8)))
    assertEquals(false, WifiTelemetryAnalyzer.isValidWpaPassphrase("a".repeat(65)))

    assertEquals(
      true,
      WifiTelemetryAnalyzer.shouldUseWpa3Passphrase(WifiSecurityType.WPA3, "[RSN-SAE-CCMP][ESS]"),
    )
    assertEquals(
      false,
      WifiTelemetryAnalyzer.shouldUseWpa3Passphrase(WifiSecurityType.WPA3, "[WPA2-PSK+SAE-CCMP][ESS]"),
    )
    assertEquals(
      true,
      WifiTelemetryAnalyzer.shouldUseWpa3Passphrase(WifiSecurityType.WPA3, ""),
    )
    assertEquals(
      false,
      WifiTelemetryAnalyzer.shouldUseWpa3Passphrase(WifiSecurityType.WPA2, "[WPA2-PSK-CCMP]"),
    )
  }

  @Test
  fun `cryptographic passphrase generator honors length bounds and character rules`() {
    val defaultPass = WifiPassphraseGenerator.generate(PassphraseGeneratorConfig(length = 16))
    assertEquals(16, defaultPass.length)
    assertTrue(WifiTelemetryAnalyzer.isValidWpaPassphrase(defaultPass))
    assertTrue(defaultPass.any { it.isUpperCase() })
    assertTrue(defaultPass.any { it.isLowerCase() })
    assertTrue(defaultPass.any { it.isDigit() })
    assertTrue(defaultPass.any { !it.isLetterOrDigit() })

    val minClamped = WifiPassphraseGenerator.generate(PassphraseGeneratorConfig(length = 3))
    assertEquals(WifiPassphraseGenerator.MIN_LENGTH, minClamped.length)

    val maxClamped = WifiPassphraseGenerator.generate(PassphraseGeneratorConfig(length = 99))
    assertEquals(WifiPassphraseGenerator.MAX_LENGTH, maxClamped.length)

    val digitsOnly =
      WifiPassphraseGenerator.generate(
        PassphraseGeneratorConfig(
          length = 12,
          includeUppercase = false,
          includeLowercase = false,
          includeNumbers = true,
          includeSymbols = false,
        )
      )
    assertEquals(12, digitsOnly.length)
    assertTrue(digitsOnly.all { it.isDigit() })
  }

  @Test
  fun `lan analyzer computes bounded subnets, parses ARP, looks up OUI, and classifies devices`() {
    val plan24 = LanTelemetryAnalyzer.computeSubnetTargets("192.168.1.42", 24)
    assertEquals("192.168.1.0/24", plan24?.subnetCidr)
    assertEquals(254, plan24?.targetIps?.size)
    assertEquals("192.168.1.1", plan24?.targetIps?.first())
    assertEquals("192.168.1.254", plan24?.targetIps?.last())

    // /16 should be safely capped to the local /24 (254 hosts)
    val plan16 = LanTelemetryAnalyzer.computeSubnetTargets("10.20.30.5", 16)
    assertEquals("10.20.30.0/24", plan16?.subnetCidr)
    assertEquals(254, plan16?.targetIps?.size)

    val arpSample =
      """
      IP address       HW type     Flags       HW address            Mask     Device
      192.168.1.1      0x1         0x2         50:c7:bf:11:22:33     *        wlan0
      192.168.1.18     0x1         0x0         00:00:00:00:00:00     *        wlan0
      192.168.1.25     0x1         0x2         3c:5a:b4:aa:bb:cc     *        wlan0
      """.trimIndent()
    val arpMap = LanTelemetryAnalyzer.parseArpTable(arpSample)
    assertEquals(2, arpMap.size)
    assertEquals("50:C7:BF:11:22:33", arpMap["192.168.1.1"])
    assertEquals("TP-Link", LanTelemetryAnalyzer.lookupOuiVendor(arpMap["192.168.1.1"]))
    assertEquals("Google", LanTelemetryAnalyzer.lookupOuiVendor(arpMap["192.168.1.25"]))
    assertEquals(
      "Randomized / Private MAC",
      LanTelemetryAnalyzer.lookupOuiVendor("DA:A1:19:00:11:22"),
    )

    val ssdp =
      LanTelemetryAnalyzer.parseSsdpHeaders(
        "HTTP/1.1 200 OK\r\nSERVER: Linux/3.14 UPnP/1.0 Chromecast/1.0\r\nST: urn:dial-multiscreen-org:service:dial:1\r\n"
      )
    assertEquals(
      LanDeviceType.SMART_TV,
      LanTelemetryAnalyzer.classifyDevice(
        isGateway = false,
        isSelf = false,
        openPorts = listOf(8008),
        hostName = null,
        vendor = "Google",
        ssdpMeta = ssdp,
      ),
    )
    assertEquals(
      LanDeviceType.CAMERA,
      LanTelemetryAnalyzer.classifyDevice(
        isGateway = false,
        isSelf = false,
        openPorts = listOf(80, 554),
        hostName = "front-door-cam",
        vendor = "Hikvision",
        ssdpMeta = null,
      ),
    )
  }

  @Test
  fun `telemetry export formatter serializes escaped CSV and valid JSON snapshots`() {
    val timestampMs = 1_700_000_000_000L // 2023-11-14T22:13:20Z
    assertEquals("2023-11-14T22:13:20Z", TelemetryExportFormatter.formatIsoUtc(timestampMs))
    assertTrue(
      TelemetryExportFormatter.buildFileName(ExportFormat.CSV, timestampMs)
        .matches(Regex("""netpulse_telemetry_\d{8}_\d{6}\.csv"""))
    )
    assertTrue(
      TelemetryExportFormatter.buildFileName(ExportFormat.JSON, timestampMs)
        .matches(Regex("""netpulse_telemetry_\d{8}_\d{6}\.json"""))
    )

    val snapshot =
      TelemetryExportSnapshot(
        exportedAtMs = timestampMs,
        activeConnection =
          ActiveConnectionInfo(
            ssid = """Studio, "Main" Lab""",
            bssid = "aa:bb:cc:dd:ee:ff",
            rssiDbm = -54,
            signalPercent = 92,
            linkSpeedMbps = 866,
            frequencyMhz = 5180,
            band = WifiBand.BAND_5_GHZ,
            channel = 36,
            ipv4Address = "192.168.1.42",
            gatewayAddress = "192.168.1.1",
            subnetPrefixLength = 24,
          ),
        networks =
          listOf(
            sampleNetwork("Farid-Fiber, 5G", 5180, 36, -54)
              .copy(band = WifiBand.BAND_5_GHZ, isConnected = true)
          ),
        pingState =
          PingMonitorState(
            targetHost = "1.1.1.1",
            isRunning = false,
            samples = listOf(PingSample(1, timestampMs, 14, true), PingSample(2, timestampMs + 1000L, null, false)),
            sentCount = 2,
            lostCount = 1,
            latestLatencyMs = 14,
            avgLatencyMs = 14,
            jitterMs = 0,
            packetLossPercent = 50,
          ),
        lanState =
          LanDiscoveryState(
            subnetCidr = "192.168.1.0/24",
            gatewayIp = "192.168.1.1",
            arpReadable = false,
            devices =
              listOf(
                LanDeviceInfo(
                  ipAddress = "192.168.1.1",
                  macAddress = "50:C7:BF:11:22:33",
                  vendor = "TP-Link",
                  hostName = "router\\core",
                  deviceType = LanDeviceType.ROUTER,
                  latencyMs = 2,
                  openPorts = listOf(53, 80),
                  isGateway = true,
                  discoverySource = "Gateway + TCP",
                )
              ),
          ),
      )

    val csv = TelemetryExportFormatter.format(snapshot, ExportFormat.CSV)
    assertTrue(csv.contains("""ACTIVE_LINK,"Studio, ""Main"" Lab",aa:bb:cc:dd:ee:ff,-54,92,5 GHz,36,5180,866,192.168.1.42,192.168.1.1,192.168.1.0/24"""))
    assertTrue(csv.contains("PING_SUMMARY,1.1.1.1,2,1,14,14,0,50"))
    assertTrue(csv.contains("PING_SAMPLE,1,2023-11-14T22:13:20Z,14,true"))
    assertTrue(csv.contains("""WIFI_SCAN,"Farid-Fiber, 5G",00:11:22:33:44:36,-54,84,5 GHz,36,5180,WPA2,true"""))
    assertTrue(csv.contains("LAN_DEVICE,192.168.1.1,50:C7:BF:11:22:33,TP-Link,router\\core,Router / Gateway,2,53;80,Gateway + TCP"))

    val json = TelemetryExportFormatter.format(snapshot, ExportFormat.JSON)
    assertTrue(json.contains(""""exportedAtUtc": "2023-11-14T22:13:20Z""""))
    assertTrue(json.contains(""""ssid": "Studio, \"Main\" Lab""""))
    assertTrue(json.contains(""""hostName": "router\\core""""))
    assertTrue(json.contains(""""openPorts": [53, 80]"""))
    assertTrue(json.contains(""""arpReadable": false"""))

    val emptySnapshot =
      TelemetryExportSnapshot(
        exportedAtMs = timestampMs,
        activeConnection = null,
        networks = emptyList(),
        pingState = PingMonitorState(),
        lanState = LanDiscoveryState(),
      )
    val emptyCsv = TelemetryExportFormatter.formatCsv(emptySnapshot)
    assertTrue(emptyCsv.contains("ACTIVE_LINK,Not connected"))
    val emptyJson = TelemetryExportFormatter.formatJson(emptySnapshot)
    assertTrue(emptyJson.contains(""""activeConnection": null"""))
    assertTrue(emptyJson.contains(""""wifiNetworks": []"""))
    assertTrue(emptyJson.contains(""""devices": []"""))
  }

  @Test
  fun `threshold alert evaluator triggers alerts on breaches, enforces cooldown, and respects disabled state`() {
    val config =
      AlertThresholdsConfig(
        enabled = true,
        latencyThresholdMs = 150,
        packetLossThresholdPercent = 10,
        alertOnUnsecuredWifi = true,
        alertOnDisconnect = true,
      )
    val openAp =
      sampleNetwork("FreeCafe", 2437, 6, -58).copy(
        bssid = "11:22:33:44:55:66",
        securityType = WifiSecurityType.OPEN,
      )
    val activeOpen =
      ActiveConnectionInfo(
        ssid = "FreeCafe",
        bssid = "11:22:33:44:55:66",
        rssiDbm = -58,
        signalPercent = 76,
        linkSpeedMbps = 72,
        frequencyMhz = 2437,
        band = WifiBand.BAND_2_4_GHZ,
        channel = 6,
        ipv4Address = "192.168.10.20",
      )
    val spikedPing =
      PingMonitorState(
        targetHost = "1.1.1.1",
        isRunning = true,
        sentCount = 4,
        lostCount = 1,
        latestLatencyMs = 320,
        packetLossPercent = 25,
      )

    val events =
      ThresholdAlertEvaluator.evaluate(
        config = config,
        pingState = spikedPing,
        activeConnection = activeOpen,
        previousActiveSsid = "FreeCafe",
        nearbyNetworks = listOf(openAp),
        lastTriggeredByType = emptyMap(),
        nowMs = 100_000L,
      )
    assertEquals(3, events.size)
    assertTrue(events.any { it.type == ThresholdAlertType.HIGH_LATENCY && it.severity == AlertSeverity.CRITICAL })
    assertTrue(events.any { it.type == ThresholdAlertType.PACKET_LOSS && it.severity == AlertSeverity.CRITICAL })
    assertTrue(events.any { it.type == ThresholdAlertType.UNSECURED_WIFI })

    // Within 60s cooldown, no duplicate alerts should emit
    val suppressed =
      ThresholdAlertEvaluator.evaluate(
        config = config,
        pingState = spikedPing,
        activeConnection = activeOpen,
        previousActiveSsid = "FreeCafe",
        nearbyNetworks = listOf(openAp),
        lastTriggeredByType = events.associate { it.type to it.timestampMs },
        nowMs = 120_000L,
      )
    assertTrue(suppressed.isEmpty())

    // Disconnect transition emits WIFI_DISCONNECTED
    val disconnectEvents =
      ThresholdAlertEvaluator.evaluate(
        config = config,
        pingState = PingMonitorState(),
        activeConnection = null,
        previousActiveSsid = "FreeCafe",
        nearbyNetworks = emptyList(),
        lastTriggeredByType = emptyMap(),
        nowMs = 200_000L,
      )
    assertEquals(1, disconnectEvents.size)
    assertEquals(ThresholdAlertType.WIFI_DISCONNECTED, disconnectEvents.first().type)

    // Disabled config emits nothing
    val disabledEvents =
      ThresholdAlertEvaluator.evaluate(
        config = config.copy(enabled = false),
        pingState = spikedPing,
        activeConnection = activeOpen,
        previousActiveSsid = "FreeCafe",
        nearbyNetworks = listOf(openAp),
        lastTriggeredByType = emptyMap(),
        nowMs = 300_000L,
      )
    assertTrue(disabledEvents.isEmpty())
  }

  @Test
  fun `widget summary formatter formats connected and offline snapshots`() {
    val connected =
      WidgetTelemetrySnapshot(
        isConnected = true,
        ssid = "Farid-Home-5G",
        rssiDbm = -52,
        signalPercent = 87,
        bandLabel = "5 GHz",
        channel = 36,
        gatewayIp = "192.168.1.1",
        pingLatencyMs = 8,
        pingTarget = "Gateway",
        updatedAtMs = 1_700_000_000_000L,
      )
    assertEquals("-52 dBm (87%) • Ch 36", WidgetSummaryFormatter.formatSignalLine(connected))
    assertEquals("8 ms", WidgetSummaryFormatter.formatPingBadge(connected))

    val offline = WidgetTelemetrySnapshot(isConnected = false)
    assertEquals("Tap to open NetPulse", WidgetSummaryFormatter.formatSignalLine(offline))
    assertEquals("Offline", WidgetSummaryFormatter.formatPingBadge(offline))
    assertEquals("--:--", WidgetSummaryFormatter.formatUpdatedTime(0L))
  }

  private fun sampleNetwork(ssid: String, freq: Int, channel: Int, rssi: Int) =
    WifiNetworkInfo(
      ssid = ssid,
      isHidden = false,
      bssid = "00:11:22:33:44:${channel.toString().padStart(2, '0')}",
      rssiDbm = rssi,
      signalPercent = WifiTelemetryAnalyzer.rssiToPercent(rssi),
      signalQuality = SignalQuality.GOOD,
      frequencyMhz = freq,
      channel = channel,
      band = WifiBand.BAND_2_4_GHZ,
      securityType = WifiSecurityType.WPA2,
      capabilitiesRaw = "[WPA2-PSK-CCMP]",
      securityAdvisory = "",
    )
}
