package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.PingMonitorState
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSignal
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer

@Composable
fun LatencyMonitorCard(
  pingState: PingMonitorState,
  gatewayAddress: String?,
  onTargetHostChange: (String) -> Unit,
  onToggleMonitor: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val modelProducer = remember { CartesianChartModelProducer() }
  val latencyPoints = pingState.samples.mapNotNull { it.latencyMs }

  LaunchedEffect(pingState.samples) {
    if (latencyPoints.isNotEmpty()) {
      val seriesValues =
        if (latencyPoints.size == 1) {
          val v = latencyPoints.first()
          listOf(v, v)
        } else {
          latencyPoints
        }
      modelProducer.runTransaction {
        lineSeries {
          series(seriesValues)
        }
      }
    }
  }

  Surface(
    modifier = modifier.fillMaxWidth().testTag("latency_monitor_card"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Speed,
            contentDescription = null,
            tint = EmeraldSignal,
          )
          Text(
            text = stringResource(R.string.ping_monitor_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        pingState.latestLatencyMs?.let { ms ->
          val badgeColor =
            when {
              ms <= 45 -> EmeraldSignal
              ms <= 110 -> CyanPulse
              else -> AmberCaution
            }
          Text(
            text = "$ms ms",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = badgeColor,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = pingState.targetHost,
          onValueChange = onTargetHostChange,
          enabled = !pingState.isRunning,
          singleLine = true,
          label = { Text(stringResource(R.string.ping_host_label)) },
          modifier = Modifier.weight(1f).testTag("ping_target_host_input"),
        )

        Button(
          onClick = onToggleMonitor,
          colors =
            if (pingState.isRunning) {
              ButtonDefaults.buttonColors(containerColor = CoralAlert, contentColor = Color.White)
            } else {
              ButtonDefaults.buttonColors()
            },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_ping_monitor_button"),
        ) {
          Icon(
            imageVector = if (pingState.isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text =
              if (pingState.isRunning) stringResource(R.string.ping_stop)
              else stringResource(R.string.ping_start)
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val quickTargets = buildList {
          if (!gatewayAddress.isNullOrBlank()) {
            add("Gateway ($gatewayAddress)" to gatewayAddress)
          }
          add("Cloudflare (1.1.1.1)" to "1.1.1.1")
          add("Google DNS (8.8.8.8)" to "8.8.8.8")
        }
        quickTargets.forEach { (label, host) ->
          FilterChip(
            selected = pingState.targetHost == host,
            enabled = !pingState.isRunning,
            onClick = { onTargetHostChange(host) },
            modifier = Modifier.minimumInteractiveComponentSize(),
            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
          )
        }
      }

      pingState.errorMessage?.let { err ->
        Text(
          text = err,
          style = MaterialTheme.typography.bodyMedium,
          color = CoralAlert,
        )
      }

      if (latencyPoints.isEmpty()) {
        Text(
          text = stringResource(R.string.ping_empty_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        ProvideVicoTheme(rememberM3VicoTheme()) {
          CartesianChartHost(
            chart =
              rememberCartesianChart(
                rememberLineCartesianLayer(
                  lineProvider =
                    LineCartesianLayer.LineProvider.series(
                      LineCartesianLayer.rememberLine(
                        fill = LineCartesianLayer.LineFill.single(fill(EmeraldSignal)),
                        areaFill =
                          LineCartesianLayer.AreaFill.single(
                            fill(EmeraldSignal.copy(alpha = 0.16f))
                          ),
                      )
                    ),
                ),
                startAxis = VerticalAxis.rememberStart(),
                bottomAxis = HorizontalAxis.rememberBottom(),
              ),
            modelProducer = modelProducer,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            modifier = Modifier.fillMaxWidth().height(170.dp).testTag("ping_vico_line_chart"),
          )
        }
      }

      if (pingState.sentCount > 0) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          PingMetricPill(
            label = "Avg",
            value = pingState.avgLatencyMs?.let { "${it}ms" } ?: "--",
            color = CyanPulse,
            modifier = Modifier.weight(1f),
          )
          PingMetricPill(
            label = "Jitter",
            value = pingState.jitterMs?.let { "${it}ms" } ?: "--",
            color = EmeraldSignal,
            modifier = Modifier.weight(1f),
          )
          PingMetricPill(
            label = "Loss",
            value = "${pingState.packetLossPercent}%",
            color = if (pingState.packetLossPercent > 0) CoralAlert else EmeraldSignal,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun PingMetricPill(
  label: String,
  value: String,
  color: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.small,
    color = color.copy(alpha = 0.1f),
    border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = color,
      )
    }
  }
}
