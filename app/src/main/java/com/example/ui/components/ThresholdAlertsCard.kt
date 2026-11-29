package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.domain.model.AlertSeverity
import com.example.domain.model.AlertThresholdsConfig
import com.example.domain.model.ThresholdAlertEvent
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSignal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LATENCY_PRESETS_MS = listOf(100, 150, 250, 500)
private val LOSS_PRESETS_PERCENT = listOf(5, 10, 20, 35)

@Composable
fun ThresholdAlertsCard(
  config: AlertThresholdsConfig,
  recentAlerts: List<ThresholdAlertEvent>,
  latestLatencyMs: Int?,
  packetLossPercent: Int,
  onSetEnabled: (Boolean) -> Unit,
  onLatencyThresholdChange: (Int) -> Unit,
  onPacketLossThresholdChange: (Int) -> Unit,
  onUnsecuredWifiToggle: (Boolean) -> Unit,
  onDisconnectToggle: (Boolean) -> Unit,
  onClearAlerts: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var hasNotifPermission by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
    )
  }

  val notifPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
      hasNotifPermission = granted
      if (granted) {
        onSetEnabled(true)
      }
    }

  val handleToggleAlerts: (Boolean) -> Unit = { wantEnabled ->
    if (wantEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
      notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      onSetEnabled(wantEnabled)
    }
  }

  Surface(
    modifier = modifier.fillMaxWidth(),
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
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector =
              if (config.enabled) Icons.Outlined.NotificationsActive
              else Icons.Outlined.NotificationsOff,
            contentDescription = null,
            tint = if (config.enabled) EmeraldSignal else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Column {
            Text(
              text = stringResource(R.string.alerts_card_title),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                if (config.enabled) {
                  "Active • Ping > ${config.latencyThresholdMs} ms • Loss ≥ ${config.packetLossThresholdPercent}%"
                } else {
                  "Paused"
                },
              style = MaterialTheme.typography.labelSmall,
              color = if (config.enabled) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Switch(
          checked = config.enabled,
          onCheckedChange = handleToggleAlerts,
          modifier = Modifier.testTag("threshold_alerts_master_switch"),
        )
      }

      Text(
        text = stringResource(R.string.alerts_card_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = BorderStroke(1.dp, AmberCaution.copy(alpha = 0.45f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.WarningAmber,
              contentDescription = null,
              tint = AmberCaution,
              modifier = Modifier.size(18.dp),
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = stringResource(R.string.alerts_permission_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              OutlinedButton(
                onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("grant_notifications_button"),
              ) {
                Text(text = stringResource(R.string.alerts_grant_permission))
              }
            }
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.alerts_latency_limit_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Current: ${latestLatencyMs?.let { "$it ms" } ?: "--"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          LATENCY_PRESETS_MS.forEach { limitMs ->
            FilterChip(
              selected = config.latencyThresholdMs == limitMs,
              onClick = { onLatencyThresholdChange(limitMs) },
              label = { Text("${limitMs} ms") },
              modifier = Modifier.testTag("alert_latency_preset_$limitMs"),
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.alerts_loss_limit_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Current: $packetLossPercent%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          LOSS_PRESETS_PERCENT.forEach { limitPct ->
            FilterChip(
              selected = config.packetLossThresholdPercent == limitPct,
              onClick = { onPacketLossThresholdChange(limitPct) },
              label = { Text("$limitPct%") },
              modifier = Modifier.testTag("alert_loss_preset_$limitPct"),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.alerts_unsecured_toggle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
          checked = config.alertOnUnsecuredWifi,
          onCheckedChange = onUnsecuredWifiToggle,
          modifier = Modifier.testTag("alert_unsecured_wifi_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.alerts_disconnect_toggle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
          checked = config.alertOnDisconnect,
          onCheckedChange = onDisconnectToggle,
          modifier = Modifier.testTag("alert_disconnect_switch"),
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = stringResource(R.string.alerts_recent_title),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (recentAlerts.isNotEmpty()) {
          TextButton(
            onClick = onClearAlerts,
            modifier = Modifier.testTag("alerts_clear_button"),
          ) {
            Text(text = stringResource(R.string.alerts_clear_button))
          }
        }
      }

      if (recentAlerts.isEmpty()) {
        Text(
          text = stringResource(R.string.alerts_empty_recent),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          recentAlerts.take(4).forEach { alert ->
            val accent =
              if (alert.severity == AlertSeverity.CRITICAL) CoralAlert else AmberCaution
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = alert.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                  )
                  Text(
                    text = timeFmt.format(Date(alert.timestampMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = alert.message,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}
