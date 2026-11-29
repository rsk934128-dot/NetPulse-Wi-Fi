package com.example.data

import com.example.domain.analyzer.PingTelemetryCalculator
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface PingProbeResult {
  data class Success(val latencyMs: Int) : PingProbeResult

  data class Timeout(val reason: String? = null) : PingProbeResult

  data class InvalidTarget(val message: String) : PingProbeResult
}

class PingMonitorEngine {

  suspend fun probeHost(rawHost: String, timeoutMs: Int = 2_000): PingProbeResult =
    withContext(Dispatchers.IO) {
      val host = rawHost.trim()
      if (!PingTelemetryCalculator.isValidHost(host)) {
        return@withContext PingProbeResult.InvalidTarget("Enter a valid hostname or IPv4 address.")
      }

      val address =
        try {
          InetAddress.getByName(host)
        } catch (e: Exception) {
          return@withContext PingProbeResult.Timeout("Host unreachable: ${e.message ?: "DNS error"}")
        }

      if (address.isSiteLocalAddress) {
        measureReachable(address, timeoutMs)?.let { return@withContext PingProbeResult.Success(it) }
        val localPorts = listOf(80, 53, 443)
        for (port in localPorts) {
          measureTcpConnect(address, port, timeoutMs)?.let {
            return@withContext PingProbeResult.Success(it)
          }
        }
      } else {
        val publicPorts = listOf(443, 53, 80)
        for (port in publicPorts) {
          measureTcpConnect(address, port, timeoutMs)?.let {
            return@withContext PingProbeResult.Success(it)
          }
        }
        measureReachable(address, timeoutMs)?.let { return@withContext PingProbeResult.Success(it) }
      }

      PingProbeResult.Timeout()
    }

  private fun measureTcpConnect(address: InetAddress, port: Int, timeoutMs: Int): Int? {
    val socket = Socket()
    return try {
      val startNs = System.nanoTime()
      socket.connect(InetSocketAddress(address, port), timeoutMs)
      val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
      elapsedMs
    } catch (_: Exception) {
      null
    } finally {
      try {
        socket.close()
      } catch (_: Exception) {
      }
    }
  }

  private fun measureReachable(address: InetAddress, timeoutMs: Int): Int? =
    try {
      val startNs = System.nanoTime()
      val reachable = address.isReachable(timeoutMs)
      if (reachable) {
        ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
      } else {
        null
      }
    } catch (_: Exception) {
      null
    }
}
