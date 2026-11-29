package com.example.data

import com.example.domain.analyzer.LanTelemetryAnalyzer
import com.example.domain.analyzer.SsdpDiscoveryMeta
import com.example.domain.model.LanDeviceInfo
import com.example.domain.model.LanDeviceType
import com.example.domain.model.LanDiscoveryState
import java.io.File
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class LanDiscoveryEngine {

  fun scanSubnet(
    selfIp: String?,
    prefixLength: Int?,
    gatewayIp: String?,
  ): Flow<LanDiscoveryState> =
    flow {
      if (selfIp.isNullOrBlank()) {
        emit(
          LanDiscoveryState(
            isScanning = false,
            errorMessage = "Connect to a Wi-Fi network with an IPv4 address to scan the LAN.",
          )
        )
        return@flow
      }

      val plan = LanTelemetryAnalyzer.computeSubnetTargets(selfIp, prefixLength ?: 24)
      if (plan == null) {
        emit(
          LanDiscoveryState(
            isScanning = false,
            selfIp = selfIp,
            gatewayIp = gatewayIp,
            errorMessage = "Unable to determine local IPv4 subnet range.",
          )
        )
        return@flow
      }

      val discovered = ConcurrentHashMap<String, LanDeviceInfo>()
      val ssdpMap = ConcurrentHashMap<String, SsdpDiscoveryMeta>()

      // Seed local device immediately
      discovered[selfIp] =
        LanDeviceInfo(
          ipAddress = selfIp,
          deviceType = LanDeviceType.THIS_DEVICE,
          hostName = "This Device",
          latencyMs = 1,
          isSelf = true,
          discoverySource = "Local Interface",
        )

      if (!gatewayIp.isNullOrBlank() && gatewayIp != selfIp) {
        discovered[gatewayIp] =
          LanDeviceInfo(
            ipAddress = gatewayIp,
            deviceType = LanDeviceType.ROUTER,
            hostName = "Default Gateway",
            isGateway = true,
            discoverySource = "Route Table",
          )
      }

      val total = plan.targetIps.size
      emit(
        LanDiscoveryState(
          isScanning = true,
          subnetCidr = plan.subnetCidr,
          gatewayIp = gatewayIp,
          selfIp = selfIp,
          scannedHosts = 0,
          totalHosts = total,
          devices = sortDevices(discovered.values.toList()),
          arpReadable = true,
        )
      )

      val (initialArpMap, arpReadable) = readArpTableBestEffort()
      val ssdpResults = discoverViaSsdp()
      ssdpMap.putAll(ssdpResults)

      val scannedCounter = AtomicInteger(0)
      val semaphore = Semaphore(32)

      // Sweep in batches so the UI receives smooth progressive updates
      val batches = plan.targetIps.chunked(32)
      for (batch in batches) {
        coroutineScope {
          batch
            .map { ip ->
              async {
                semaphore.withPermit {
                  val isSelf = ip == selfIp
                  val isGateway = ip == gatewayIp
                  val ssdpMeta = ssdpMap[ip]
                  val arpMac = initialArpMap[ip]

                  val probe =
                    if (isSelf) {
                      HostProbeOutcome(alive = true, latencyMs = 1, openPorts = emptyList())
                    } else {
                      probeHostFast(ip)
                    }

                  if (probe.alive || ssdpMeta != null || arpMac != null || isGateway) {
                    val livePorts =
                      if (!isSelf && (probe.alive || ssdpMeta != null || isGateway)) {
                        (probe.openPorts + scanSecondaryPorts(ip)).distinct().sorted()
                      } else {
                        probe.openPorts
                      }
                    val hostName =
                      when {
                        isSelf -> "This Device"
                        else -> resolveHostName(ip)
                      }
                    val vendor =
                      LanTelemetryAnalyzer.lookupOuiVendor(arpMac)
                        ?: extractVendorHint(ssdpMeta?.server)
                    val deviceType =
                      LanTelemetryAnalyzer.classifyDevice(
                        isGateway = isGateway,
                        isSelf = isSelf,
                        openPorts = livePorts,
                        hostName = hostName,
                        vendor = vendor,
                        ssdpMeta = ssdpMeta,
                      )
                    val source =
                      buildDiscoverySource(
                        isGateway = isGateway,
                        isSelf = isSelf,
                        hasArp = arpMac != null,
                        hasSsdp = ssdpMeta != null,
                        hasProbe = probe.alive,
                      )
                    discovered[ip] =
                      LanDeviceInfo(
                        ipAddress = ip,
                        macAddress = arpMac,
                        vendor = vendor,
                        hostName = hostName ?: if (isGateway) "Default Gateway" else null,
                        deviceType = deviceType,
                        latencyMs = probe.latencyMs,
                        openPorts = livePorts,
                        isGateway = isGateway,
                        isSelf = isSelf,
                        discoverySource = source,
                      )
                  }
                  scannedCounter.incrementAndGet()
                }
              }
            }
            .awaitAll()
        }

        emit(
          LanDiscoveryState(
            isScanning = true,
            subnetCidr = plan.subnetCidr,
            gatewayIp = gatewayIp,
            selfIp = selfIp,
            scannedHosts = scannedCounter.get(),
            totalHosts = total,
            devices = sortDevices(discovered.values.toList()),
            arpReadable = arpReadable,
          )
        )
      }

      // Final ARP pass to pick up any entries populated by our subnet sweep
      val (finalArpMap, finalArpReadable) = readArpTableBestEffort()
      finalArpMap.forEach { (ip, mac) ->
        val existing = discovered[ip]
        if (existing != null) {
          val vendor = existing.vendor ?: LanTelemetryAnalyzer.lookupOuiVendor(mac)
          val updatedType =
            LanTelemetryAnalyzer.classifyDevice(
              isGateway = existing.isGateway,
              isSelf = existing.isSelf,
              openPorts = existing.openPorts,
              hostName = existing.hostName,
              vendor = vendor,
              ssdpMeta = ssdpMap[ip],
            )
          discovered[ip] =
            existing.copy(
              macAddress = mac,
              vendor = vendor,
              deviceType = updatedType,
              discoverySource =
                if (existing.discoverySource.contains("ARP")) existing.discoverySource
                else "ARP + ${existing.discoverySource}",
            )
        } else {
          val vendor = LanTelemetryAnalyzer.lookupOuiVendor(mac)
          discovered[ip] =
            LanDeviceInfo(
              ipAddress = ip,
              macAddress = mac,
              vendor = vendor,
              hostName = resolveHostName(ip),
              deviceType =
                LanTelemetryAnalyzer.classifyDevice(
                  isGateway = ip == gatewayIp,
                  isSelf = ip == selfIp,
                  openPorts = emptyList(),
                  hostName = null,
                  vendor = vendor,
                  ssdpMeta = ssdpMap[ip],
                ),
              isGateway = ip == gatewayIp,
              isSelf = ip == selfIp,
              discoverySource = "ARP Table",
            )
        }
      }

      emit(
        LanDiscoveryState(
          isScanning = false,
          subnetCidr = plan.subnetCidr,
          gatewayIp = gatewayIp,
          selfIp = selfIp,
          scannedHosts = total,
          totalHosts = total,
          devices = sortDevices(discovered.values.toList()),
          arpReadable = arpReadable || finalArpReadable,
          lastScanTimestampMs = System.currentTimeMillis(),
        )
      )
    }.flowOn(Dispatchers.IO)

  private data class HostProbeOutcome(
    val alive: Boolean,
    val latencyMs: Int?,
    val openPorts: List<Int>,
  )

  private fun probeHostFast(ip: String): HostProbeOutcome {
    val address =
      try {
        InetAddress.getByName(ip)
      } catch (_: Exception) {
        return HostProbeOutcome(false, null, emptyList())
      }

    try {
      val startNs = System.nanoTime()
      if (address.isReachable(200)) {
        val elapsed = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        return HostProbeOutcome(alive = true, latencyMs = elapsed, openPorts = emptyList())
      }
    } catch (_: Exception) {
    }

    // Fast TCP handshake check on port 80 & 443: both connect-success and active RST prove host is online
    val quickPorts = listOf(80, 443)
    for (port in quickPorts) {
      val status = tryTcpConnect(address, port, timeoutMs = 150)
      if (status.hostResponded) {
        return HostProbeOutcome(
          alive = true,
          latencyMs = status.latencyMs,
          openPorts = if (status.portOpen) listOf(port) else emptyList(),
        )
      }
    }
    return HostProbeOutcome(false, null, emptyList())
  }

  private fun scanSecondaryPorts(ip: String): List<Int> {
    val address =
      try {
        InetAddress.getByName(ip)
      } catch (_: Exception) {
        return emptyList()
      }
    val secondaryPorts = listOf(80, 443, 22, 53, 445, 554, 631, 8008, 8080, 9100, 62078)
    val open = ArrayList<Int>()
    for (port in secondaryPorts) {
      val res = tryTcpConnect(address, port, timeoutMs = 130)
      if (res.portOpen) open.add(port)
    }
    return open
  }

  private data class TcpConnectResult(
    val hostResponded: Boolean,
    val portOpen: Boolean,
    val latencyMs: Int?,
  )

  private fun tryTcpConnect(address: InetAddress, port: Int, timeoutMs: Int): TcpConnectResult {
    val socket = Socket()
    return try {
      val startNs = System.nanoTime()
      socket.connect(InetSocketAddress(address, port), timeoutMs)
      val elapsed = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
      TcpConnectResult(hostResponded = true, portOpen = true, latencyMs = elapsed)
    } catch (e: ConnectException) {
      // Connection refused (TCP RST) proves an active host stack exists at this IP
      val msg = e.message?.lowercase().orEmpty()
      val isRst = msg.contains("econnrefused") || msg.contains("refused")
      TcpConnectResult(hostResponded = isRst, portOpen = false, latencyMs = if (isRst) 1 else null)
    } catch (_: SocketTimeoutException) {
      TcpConnectResult(hostResponded = false, portOpen = false, latencyMs = null)
    } catch (_: Exception) {
      TcpConnectResult(hostResponded = false, portOpen = false, latencyMs = null)
    } finally {
      try {
        socket.close()
      } catch (_: Exception) {
      }
    }
  }

  private fun discoverViaSsdp(): Map<String, SsdpDiscoveryMeta> {
    val found = HashMap<String, SsdpDiscoveryMeta>()
    var socket: DatagramSocket? = null
    try {
      socket = DatagramSocket()
      socket.soTimeout = 350
      val query =
        "M-SEARCH * HTTP/1.1\r\n" +
          "HOST: 239.255.255.250:1900\r\n" +
          "MAN: \"ssdp:discover\"\r\n" +
          "MX: 1\r\n" +
          "ST: ssdp:all\r\n\r\n"
      val bytes = query.toByteArray(Charsets.UTF_8)
      val group = InetAddress.getByName("239.255.255.250")
      socket.send(DatagramPacket(bytes, bytes.size, group, 1900))

      val deadlineMs = System.currentTimeMillis() + 1_100L
      val buf = ByteArray(2048)
      while (System.currentTimeMillis() < deadlineMs) {
        try {
          val packet = DatagramPacket(buf, buf.size)
          socket.receive(packet)
          val senderIp = packet.address?.hostAddress ?: continue
          val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
          val meta = LanTelemetryAnalyzer.parseSsdpHeaders(text)
          if (!found.containsKey(senderIp)) {
            found[senderIp] = meta
          }
        } catch (_: SocketTimeoutException) {
          break
        }
      }
    } catch (_: Exception) {
    } finally {
      try {
        socket?.close()
      } catch (_: Exception) {
      }
    }
    return found
  }

  private fun readArpTableBestEffort(): Pair<Map<String, String>, Boolean> {
    return try {
      val arpFile = File("/proc/net/arp")
      if (!arpFile.exists() || !arpFile.canRead()) {
        emptyMap<String, String>() to false
      } else {
        val text = arpFile.readText()
        LanTelemetryAnalyzer.parseArpTable(text) to true
      }
    } catch (_: Exception) {
      emptyMap<String, String>() to false
    }
  }

  private fun resolveHostName(ip: String): String? =
    try {
      val host = InetAddress.getByName(ip).canonicalHostName
      if (host.isNullOrBlank() || host == ip) null else host.removeSuffix(".local")
    } catch (_: Exception) {
      null
    }

  private fun extractVendorHint(serverHeader: String?): String? {
    if (serverHeader.isNullOrBlank()) return null
    val lower = serverHeader.lowercase()
    return when {
      lower.contains("tp-link") -> "TP-Link"
      lower.contains("asus") -> "ASUS"
      lower.contains("netgear") -> "Netgear"
      lower.contains("mikrotik") -> "MikroTik"
      lower.contains("google") || lower.contains("chromecast") -> "Google"
      lower.contains("samsung") -> "Samsung"
      lower.contains("lg") || lower.contains("webos") -> "LG"
      lower.contains("sony") || lower.contains("bravia") -> "Sony"
      lower.contains("synology") -> "Synology"
      lower.contains("sonos") -> "Sonos"
      lower.contains("roku") -> "Roku"
      lower.contains("philips") -> "Philips"
      else -> null
    }
  }

  private fun buildDiscoverySource(
    isGateway: Boolean,
    isSelf: Boolean,
    hasArp: Boolean,
    hasSsdp: Boolean,
    hasProbe: Boolean,
  ): String =
    when {
      isSelf -> "This Device"
      isGateway && hasSsdp -> "Gateway + UPnP"
      isGateway -> "Gateway"
      hasArp && hasSsdp -> "ARP + UPnP"
      hasArp -> "ARP + Probe"
      hasSsdp -> "UPnP / SSDP"
      hasProbe -> "TCP / ICMP"
      else -> "Subnet Probe"
    }

  private fun sortDevices(devices: List<LanDeviceInfo>): List<LanDeviceInfo> =
    devices.sortedWith(
      compareBy<LanDeviceInfo>(
        { !it.isGateway },
        { !it.isSelf },
        { LanTelemetryAnalyzer.ipv4ToInt(it.ipAddress)?.toLong() ?: Long.MAX_VALUE },
      )
    )
}
