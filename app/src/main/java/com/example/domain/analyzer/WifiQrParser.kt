package com.example.domain.analyzer

import com.example.domain.model.WifiQrCredentials
import com.example.domain.model.WifiSecurityType

/**
 * Parses standard Wi-Fi QR code payloads of the form:
 * `WIFI:T:<WPA|WPA2|SAE|WEP|nopass>;S:<ssid>;P:<passphrase>;H:<true|false>;;`
 */
object WifiQrParser {

  fun parse(rawPayload: String?): WifiQrCredentials? {
    if (rawPayload.isNullOrBlank()) return null
    val trimmed = rawPayload.trim()
    if (!trimmed.startsWith("WIFI:", ignoreCase = true)) return null

    val body = trimmed.substring(5)
    val fields = splitEscapedFields(body)

    var authRaw: String? = null
    var ssid: String? = null
    var passphrase: String? = null
    var isHidden = false

    for (field in fields) {
      if (field.isEmpty()) continue
      val colonIndex = field.indexOf(':')
      if (colonIndex <= 0) continue
      val key = field.substring(0, colonIndex).uppercase()
      val value = unescapeQrValue(field.substring(colonIndex + 1))
      when (key) {
        "T" -> authRaw = value
        "S" -> ssid = value
        "P" -> passphrase = value
        "H" -> isHidden = value.equals("true", ignoreCase = true)
      }
    }

    val cleanSsid = ssid?.takeIf { it.isNotBlank() } ?: return null
    val securityType =
      when (authRaw?.uppercase()?.trim()) {
        "SAE",
        "WPA3" -> WifiSecurityType.WPA3
        "WPA",
        "WPA2",
        "WPA/WPA2" -> WifiSecurityType.WPA2
        "WEP" -> WifiSecurityType.WEP
        "NOPASS",
        "",
        null -> WifiSecurityType.OPEN
        else -> WifiSecurityType.WPA2
      }

    val cleanPassphrase =
      if (securityType == WifiSecurityType.OPEN) null
      else passphrase?.takeIf { it.isNotEmpty() }

    return WifiQrCredentials(
      ssid = cleanSsid,
      passphrase = cleanPassphrase,
      securityType = securityType,
      isHidden = isHidden,
    )
  }

  private fun splitEscapedFields(input: String): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var escaped = false
    for (ch in input) {
      if (escaped) {
        current.append('\\').append(ch)
        escaped = false
      } else if (ch == '\\') {
        escaped = true
      } else if (ch == ';') {
        result.add(current.toString())
        current.clear()
      } else {
        current.append(ch)
      }
    }
    if (current.isNotEmpty()) {
      result.add(current.toString())
    }
    return result
  }

  private fun unescapeQrValue(value: String): String {
    val out = StringBuilder(value.length)
    var escaped = false
    for (ch in value) {
      if (escaped) {
        out.append(ch)
        escaped = false
      } else if (ch == '\\') {
        escaped = true
      } else {
        out.append(ch)
      }
    }
    if (escaped) out.append('\\')
    return out.toString()
  }
}
