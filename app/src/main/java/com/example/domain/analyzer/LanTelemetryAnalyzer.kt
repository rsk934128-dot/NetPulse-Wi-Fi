package com.example.domain.analyzer

import com.example.domain.model.LanDeviceType

data class SubnetScanPlan(
  val subnetCidr: String,
  val targetIps: List<String>,
)

data class SsdpDiscoveryMeta(
  val server: String?,
  val serviceType: String?,
  val location: String?,
)

object LanTelemetryAnalyzer {

  private val OUI_VENDORS: Map<String, String> =
    mapOf(
      "00:1A:11" to "Google",
      "3C:5A:B4" to "Google",
      "F4:F5:D8" to "Google",
      "A4:77:33" to "Google",
      "00:17:F2" to "Apple",
      "3C:15:C2" to "Apple",
      "A4:83:E7" to "Apple",
      "F0:18:98" to "Apple",
      "DC:A6:32" to "Raspberry Pi",
      "B8:27:EB" to "Raspberry Pi",
      "E4:5F:01" to "Raspberry Pi",
      "24:0A:C4" to "Espressif (IoT)",
      "30:AE:A4" to "Espressif (IoT)",
      "A4:CF:12" to "Espressif (IoT)",
      "EC:FA:BC" to "Espressif (IoT)",
      "50:C7:BF" to "TP-Link",
      "B0:95:75" to "TP-Link",
      "E4:C3:2A" to "TP-Link",
      "C0:06:C3" to "TP-Link",
      "18:D6:C7" to "TP-Link",
      "04:D4:C4" to "ASUS",
      "2C:FD:A1" to "ASUS",
      "AC:9E:17" to "ASUS",
      "74:DA:38" to "Edimax",
      "00:18:E7" to "Netgear",
      "A0:40:A0" to "Netgear",
      "C4:04:15" to "Netgear",
      "00:26:5A" to "D-Link",
      "B8:A3:86" to "D-Link",
      "4C:5E:0C" to "MikroTik",
      "D4:CA:6D" to "MikroTik",
      "18:E8:29" to "Ubiquiti",
      "F0:9F:C2" to "Ubiquiti",
      "78:8A:20" to "Ubiquiti",
      "00:1B:63" to "Apple",
      "28:6C:07" to "Xiaomi",
      "64:09:80" to "Xiaomi",
      "7C:1D:D9" to "Xiaomi",
      "F8:A4:5F" to "Xiaomi",
      "00:16:32" to "Samsung",
      "5C:3C:27" to "Samsung",
      "CC:07:AB" to "Samsung",
      "BC:14:85" to "Samsung",
      "00:1E:C9" to "Dell",
      "00:21:6A" to "Intel",
      "3C:97:0E" to "Intel",
      "00:E0:4C" to "Realtek",
      "54:04:A6" to "ASUSTek",
      "00:1D:0F" to "TP-Link",
      "28:10:7B" to "D-Link",
      "C0:56:E3" to "Hikvision",
      "44:19:B6" to "Hikvision",
      "BC:AD:28" to "Hikvision",
      "3C:EF:8C" to "Dahua",
      "90:02:A9" to "Dahua",
      "00:0C:29" to "VMware",
      "08:00:27" to "VirtualBox",
      "AC:67:84" to "Amazon",
      "F0:81:73" to "Amazon",
      "00:17:88" to "Philips Hue",
      "00:0E:58" to "Sonos",
      "5C:AA:FD" to "Sonos",
      "00:18:0A" to "Meraki",
      "30:B5:C2" to "TP-Link",
      "B4:2E:99" to "Giga-Byte",
      "00:25:9C" to "Cisco-Linksys",
      "00:24:D7" to "Intel",
      "00:1A:70" to "Cisco-Linksys",
      "A8:5B:78" to "Apple",
      "00:22:6B" to "Cisco-Linksys",
      "C8:3A:35" to "Tenda",
      "04:95:E6" to "Tenda",
      "CC:2D:21" to "Tenda",
    )

  /**
   * Computes a bounded host sweep plan from a local IPv4 address and subnet prefix length.
   * For networks larger than /24 (e.g., /16 or /22), caps to the local /24 block (254 hosts)
   * so discovery completes rapidly without stalling on thousands of addresses.
   */
  fun computeSubnetTargets(localIp: String, prefixLength: Int): SubnetScanPlan? {
    val ipInt = ipv4ToInt(localIp) ?: return null
    val effectivePrefix = prefixLength.coerceIn(24, 30)
    val mask = if (effectivePrefix == 0) 0 else (-1 shl (32 - effectivePrefix))
    val networkInt = ipInt and mask
    val broadcastInt = networkInt or mask.inv()
    val firstHost = networkInt + 1
    val lastHost = broadcastInt - 1
    if (firstHost > lastHost) return null

    val cidr = "${intToIpv4(networkInt)}/$effectivePrefix"
    val targets = ArrayList<String>((lastHost - firstHost + 1).coerceAtMost(254))
    for (hostInt in firstHost..lastHost) {
      targets.add(intToIpv4(hostInt))
    }
    return SubnetScanPlan(subnetCidr = cidr, targetIps = targets)
  }

  /**
   * Parses `/proc/net/arp` table contents into an IPv4 -> normalized MAC map.
   * Filters incomplete entries (`00:00:00:00:00:00` or flags `0x0`).
   */
  fun parseArpTable(arpContent: String): Map<String, String> {
    if (arpContent.isBlank()) return emptyMap()
    val result = LinkedHashMap<String, String>()
    arpContent
      .lineSequence()
      .drop(1) // Header line
      .forEach { rawLine ->
        val parts = rawLine.trim().split(Regex("\\s+"))
        if (parts.size >= 4) {
          val ip = parts[0]
          val flags = parts[2]
          val mac = parts[3].uppercase()
          if (
            ipv4ToInt(ip) != null &&
              flags != "0x0" &&
              mac.matches(Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$")) &&
              mac != "00:00:00:00:00:00"
          ) {
            result[ip] = mac
          }
        }
      }
    return result
  }

  fun lookupOuiVendor(macAddress: String?): String? {
    if (macAddress.isNullOrBlank()) return null
    val clean = macAddress.trim().uppercase().replace('-', ':')
    if (clean.length < 8) return null
    val prefix = clean.substring(0, 8)
    OUI_VENDORS[prefix]?.let { return it }

    // Check locally administered bit (bit 1 of first octet) -> randomized MAC
    val firstOctet = clean.substring(0, 2).toIntOrNull(16)
    if (firstOctet != null && (firstOctet and 0x02) != 0) {
      return "Randomized / Private MAC"
    }
    return null
  }

  fun parseSsdpHeaders(rawPacket: String): SsdpDiscoveryMeta {
    var server: String? = null
    var st: String? = null
    var location: String? = null
    rawPacket.lineSequence().forEach { line ->
      val idx = line.indexOf(':')
      if (idx > 0) {
        val key = line.substring(0, idx).trim().uppercase()
        val value = line.substring(idx + 1).trim()
        when (key) {
          "SERVER" -> if (server == null && value.isNotEmpty()) server = value
          "ST" -> if (st == null && value.isNotEmpty()) st = value
          "LOCATION" -> if (location == null && value.isNotEmpty()) location = value
        }
      }
    }
    return SsdpDiscoveryMeta(server = server, serviceType = st, location = location)
  }

  fun classifyDevice(
    isGateway: Boolean,
    isSelf: Boolean,
    openPorts: List<Int>,
    hostName: String?,
    vendor: String?,
    ssdpMeta: SsdpDiscoveryMeta?,
  ): LanDeviceType {
    if (isGateway) return LanDeviceType.ROUTER
    if (isSelf) return LanDeviceType.THIS_DEVICE

    val textHints =
      listOfNotNull(hostName, vendor, ssdpMeta?.server, ssdpMeta?.serviceType)
        .joinToString(" ")
        .lowercase()

    if (
      textHints.contains("chromecast") ||
        textHints.contains("bravia") ||
        textHints.contains("webos") ||
        textHints.contains("tizen") ||
        textHints.contains("mediarenderer") ||
        textHints.contains("roku") ||
        textHints.contains("appletv") ||
        openPorts.any { it in listOf(8008, 8009, 7000) }
    ) {
      return LanDeviceType.SMART_TV
    }

    if (
      textHints.contains("hikvision") ||
        textHints.contains("dahua") ||
        textHints.contains("camera") ||
        textHints.contains("ipcam") ||
        openPorts.any { it in listOf(554, 8554) }
    ) {
      return LanDeviceType.CAMERA
    }

    if (
      textHints.contains("printer") ||
        textHints.contains("laserjet") ||
        textHints.contains("epson") ||
        textHints.contains("canon") ||
        openPorts.any { it in listOf(9100, 631, 515) }
    ) {
      return LanDeviceType.PRINTER
    }

    if (
      textHints.contains("espressif") ||
        textHints.contains("hue") ||
        textHints.contains("sonos") ||
        textHints.contains("tuya") ||
        textHints.contains("raspberry")
    ) {
      return LanDeviceType.IOT
    }

    if (
      textHints.contains("iphone") ||
        textHints.contains("ipad") ||
        textHints.contains("android") ||
        textHints.contains("galaxy") ||
        textHints.contains("xiaomi") ||
        62078 in openPorts
    ) {
      return LanDeviceType.PHONE_TABLET
    }

    if (
      textHints.contains("macbook") ||
        textHints.contains("desktop") ||
        textHints.contains("laptop") ||
        textHints.contains("windows") ||
        textHints.contains("ubuntu") ||
        textHints.contains("vmware") ||
        textHints.contains("virtualbox") ||
        openPorts.any { it in listOf(22, 445, 3389, 5900) }
    ) {
      return LanDeviceType.COMPUTER
    }

    if (
      textHints.contains("router") ||
        textHints.contains("gateway") ||
        textHints.contains("tp-link") ||
        textHints.contains("mikrotik") ||
        textHints.contains("ubiquiti") ||
        textHints.contains("asus") ||
        textHints.contains("netgear") ||
        textHints.contains("tenda") ||
        textHints.contains("internetgatewaydevice")
    ) {
      return LanDeviceType.ROUTER
    }

    return LanDeviceType.UNKNOWN
  }

  fun portLabel(port: Int): String =
    when (port) {
      22 -> "SSH"
      53 -> "DNS"
      80 -> "HTTP"
      443 -> "HTTPS"
      445 -> "SMB"
      554, 8554 -> "RTSP"
      631 -> "IPP"
      3389 -> "RDP"
      8008, 8009 -> "Cast"
      8080 -> "HTTP-Alt"
      9100 -> "Print"
      62078 -> "iOS-Sync"
      else -> port.toString()
    }

  fun ipv4ToInt(ip: String): Int? {
    val parts = ip.trim().split('.')
    if (parts.size != 4) return null
    var acc = 0
    for (part in parts) {
      val octet = part.toIntOrNull() ?: return null
      if (octet !in 0..255) return null
      acc = (acc shl 8) or octet
    }
    return acc
  }

  fun intToIpv4(value: Int): String =
    "${(value ushr 24) and 0xFF}.${(value ushr 16) and 0xFF}.${(value ushr 8) and 0xFF}.${value and 0xFF}"
}
