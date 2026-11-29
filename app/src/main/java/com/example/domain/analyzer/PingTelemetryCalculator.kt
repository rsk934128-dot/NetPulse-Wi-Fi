package com.example.domain.analyzer

import com.example.domain.model.PingMonitorState
import com.example.domain.model.PingSample
import kotlin.math.abs
import kotlin.math.roundToInt

object PingTelemetryCalculator {

  private val validHostRegex = Regex("^[a-zA-Z0-9.-]{1,253}$")

  fun isValidHost(host: String): Boolean {
    val trimmed = host.trim()
    return trimmed.isNotEmpty() && validHostRegex.matches(trimmed) && !trimmed.startsWith("-")
  }

  fun computeState(
    targetHost: String,
    isRunning: Boolean,
    samples: List<PingSample>,
    sentCount: Int,
    lostCount: Int,
    errorMessage: String? = null,
  ): PingMonitorState {
    val successfulLatencies = samples.mapNotNull { it.latencyMs }
    val latest = samples.lastOrNull()?.latencyMs
    val avg =
      if (successfulLatencies.isNotEmpty()) {
        successfulLatencies.average().roundToInt()
      } else {
        null
      }

    val jitter =
      if (successfulLatencies.size >= 2) {
        val diffs =
          successfulLatencies.zipWithNext { a, b -> abs(b - a) }
        diffs.average().roundToInt()
      } else {
        null
      }

    val lossPct =
      if (sentCount > 0) {
        ((lostCount.toFloat() / sentCount.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
      } else {
        0
      }

    return PingMonitorState(
      targetHost = targetHost,
      isRunning = isRunning,
      samples = samples,
      sentCount = sentCount,
      lostCount = lostCount,
      latestLatencyMs = latest,
      avgLatencyMs = avg,
      jitterMs = jitter,
      packetLossPercent = lossPct,
      errorMessage = errorMessage,
    )
  }
}
