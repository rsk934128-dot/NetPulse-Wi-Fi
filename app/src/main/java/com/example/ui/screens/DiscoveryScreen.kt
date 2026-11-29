package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.analyzer.LanTelemetryAnalyzer
import com.example.domain.model.LanDeviceFilter
import com.example.domain.model.LanDeviceInfo
import com.example.domain.model.LanDeviceType
import com.example.ui.WifiAnalyzerUiState
import com.example.ui.components.TelemetryTag
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSignal

@Composable
fun DiscoveryScreen(
  state: WifiAnalyzerUiState,
  onStartScan: () -> Unit,
  onStopScan: () -> Unit,
  onSelectFilter: (LanDeviceFilter) -> Unit,
  onOpenWifiSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val lan = state.lanDiscoveryState
  val active = state.activeConnection

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item(key = "lan_header_card") {
      Surface(
        modifier = Modifier.fillMaxWidth().testTag("lan_overview_card"),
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
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Outlined.Lan,
                contentDescription = null,
                tint = CyanPulse,
              )
              Column {
                Text(
                  text = stringResource(R.string.discovery_title),
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = active?.ssid ?: stringResource(R.string.active_not_connected),
                  style = MaterialTheme.typography.labelMedium,
                  color =
                    if (active != null) EmeraldSignal
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            if (lan.isScanning) {
              OutlinedButton(
                onClick = onStopScan,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lan_stop_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Stop,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.discovery_stop_button))
              }
            } else {
              Button(
                onClick = onStartScan,
                enabled = active?.ipv4Address != null,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lan_scan_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Radar,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.discovery_scan_button))
              }
            }
          }

          Text(
            text = stringResource(R.string.discovery_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            val subnetText =
              lan.subnetCidr
                ?: active?.ipv4Address?.let { ip ->
                  LanTelemetryAnalyzer.computeSubnetTargets(
                      ip,
                      active.subnetPrefixLength ?: 24,
                    )
                    ?.subnetCidr
                }
                ?: "No Subnet"
            TelemetryTag(text = "Subnet: $subnetText")
            (lan.gatewayIp ?: active?.gatewayAddress)?.let { gw ->
              TelemetryTag(text = "GW: $gw")
            }
            (lan.selfIp ?: active?.ipv4Address)?.let { self ->
              TelemetryTag(text = "Self: $self")
            }
            TelemetryTag(text = "${lan.devices.size} online")
          }

          AnimatedVisibility(visible = lan.isScanning && lan.totalHosts > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              val progress =
                (lan.scannedHosts.toFloat() / lan.totalHosts.coerceAtLeast(1).toFloat())
                  .coerceIn(0f, 1f)
              LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = CyanPulse,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
              )
              Text(
                text = "Probing ${lan.scannedHosts} / ${lan.totalHosts} hosts…",
                style = MaterialTheme.typography.labelSmall,
                color = CyanPulse,
              )
            }
          }

          lan.errorMessage?.let { err ->
            Text(
              text = err,
              style = MaterialTheme.typography.bodyMedium,
              color = CoralAlert,
            )
          }
        }
      }
    }

    if (active?.ipv4Address == null) {
      item(key = "lan_not_connected") {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.4f)),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.WifiOff,
              contentDescription = null,
              tint = CoralAlert,
              modifier = Modifier.size(40.dp),
            )
            Text(
              text = stringResource(R.string.discovery_not_connected_title),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              textAlign = TextAlign.Center,
            )
            Text(
              text = stringResource(R.string.discovery_not_connected_desc),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            OutlinedButton(
              onClick = onOpenWifiSettings,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("lan_wifi_settings_button"),
            ) {
              Text(text = stringResource(R.string.open_wifi_settings))
            }
          }
        }
      }
    } else {
      item(key = "lan_arp_notice") {
        AnimatedVisibility(visible = !lan.arpReadable && lan.devices.isNotEmpty()) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = AmberCaution.copy(alpha = 0.1f),
            border = BorderStroke(1.dp, AmberCaution.copy(alpha = 0.35f)),
          ) {
            Text(
              text = stringResource(R.string.discovery_arp_restricted_notice),
              style = MaterialTheme.typography.bodyMedium,
              color = AmberCaution,
              modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
          }
        }
      }

      if (lan.devices.isNotEmpty()) {
        item(key = "lan_filters") {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            LanFilterChip(
              label = "${stringResource(R.string.discovery_filter_all)} (${lan.devices.size})",
              selected = state.lanFilter == LanDeviceFilter.ALL,
              tag = "lan_filter_all",
              onClick = { onSelectFilter(LanDeviceFilter.ALL) },
            )
            LanFilterChip(
              label = stringResource(R.string.discovery_filter_infra),
              selected = state.lanFilter == LanDeviceFilter.INFRASTRUCTURE,
              tag = "lan_filter_infra",
              onClick = { onSelectFilter(LanDeviceFilter.INFRASTRUCTURE) },
            )
            LanFilterChip(
              label = stringResource(R.string.discovery_filter_iot),
              selected = state.lanFilter == LanDeviceFilter.MEDIA_IOT,
              tag = "lan_filter_iot",
              onClick = { onSelectFilter(LanDeviceFilter.MEDIA_IOT) },
            )
            LanFilterChip(
              label = stringResource(R.string.discovery_filter_hosts),
              selected = state.lanFilter == LanDeviceFilter.COMPUTERS_PHONES,
              tag = "lan_filter_hosts",
              onClick = { onSelectFilter(LanDeviceFilter.COMPUTERS_PHONES) },
            )
          }
        }
      }

      if (state.filteredLanDevices.isEmpty() && !lan.isScanning) {
        item(key = "lan_empty_state") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(28.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Devices,
                contentDescription = null,
                tint = CyanPulse,
                modifier = Modifier.size(44.dp),
              )
              Text(
                text = stringResource(R.string.discovery_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
              )
              Text(
                text = stringResource(R.string.discovery_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              Button(
                onClick = onStartScan,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lan_empty_scan_button"),
              ) {
                Text(text = stringResource(R.string.discovery_scan_button))
              }
            }
          }
        }
      } else {
        items(items = state.filteredLanDevices, key = { it.ipAddress }) { device ->
          LanDeviceCard(device = device)
        }
      }
    }
  }
}

@Composable
private fun LanFilterChip(
  label: String,
  selected: Boolean,
  tag: String,
  onClick: () -> Unit,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    modifier = Modifier.minimumInteractiveComponentSize().testTag(tag),
    label = { Text(text = label, style = MaterialTheme.typography.labelLarge) },
    colors =
      FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.primary,
      ),
  )
}

@Composable
private fun LanDeviceCard(
  device: LanDeviceInfo,
  modifier: Modifier = Modifier,
) {
  val (icon, accentColor) = iconAndColorForDevice(device.deviceType)
  val title = device.hostName?.takeIf { it.isNotBlank() } ?: device.deviceType.label

  Surface(
    modifier = modifier.fillMaxWidth().testTag("lan_device_card_${device.ipAddress}"),
    shape = MaterialTheme.shapes.medium,
    color =
      if (device.isGateway || device.isSelf) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
      } else {
        MaterialTheme.colorScheme.surfaceContainer
      },
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (device.isGateway || device.isSelf) accentColor.copy(alpha = 0.5f)
          else MaterialTheme.colorScheme.outlineVariant,
      ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier =
              Modifier.size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accentColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = icon,
              contentDescription = device.deviceType.label,
              tint = accentColor,
              modifier = Modifier.size(20.dp),
            )
          }

          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              if (device.isGateway || device.isSelf) {
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = accentColor.copy(alpha = 0.18f),
                ) {
                  Text(
                    text = if (device.isGateway) "GATEWAY" else "THIS DEVICE",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
            }
            Text(
              text = device.ipAddress,
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = CyanPulse,
            )
          }
        }

        Column(horizontalAlignment = Alignment.End) {
          device.latencyMs?.let { ms ->
            Text(
              text = "$ms ms",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = EmeraldSignal,
            )
          }
          Text(
            text = device.discoverySource,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (!device.macAddress.isNullOrBlank() || !device.vendor.isNullOrBlank() || device.openPorts.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          device.vendor?.let { TelemetryTag(text = it) }
          device.macAddress?.let { TelemetryTag(text = it) }
          device.openPorts.take(5).forEach { port ->
            TelemetryTag(text = LanTelemetryAnalyzer.portLabel(port))
          }
        }
      }
    }
  }
}

@Composable
private fun iconAndColorForDevice(type: LanDeviceType): Pair<ImageVector, Color> =
  when (type) {
    LanDeviceType.ROUTER -> Icons.Outlined.Router to EmeraldSignal
    LanDeviceType.THIS_DEVICE -> Icons.Outlined.Smartphone to CyanPulse
    LanDeviceType.SMART_TV -> Icons.Outlined.Tv to CyanPulse
    LanDeviceType.CAMERA -> Icons.Outlined.Videocam to AmberCaution
    LanDeviceType.PRINTER -> Icons.Outlined.Print to MaterialTheme.colorScheme.primary
    LanDeviceType.COMPUTER -> Icons.Outlined.Computer to MaterialTheme.colorScheme.primary
    LanDeviceType.PHONE_TABLET -> Icons.Outlined.Smartphone to EmeraldSignal
    LanDeviceType.IOT -> Icons.Outlined.Memory to AmberCaution
    LanDeviceType.UNKNOWN -> Icons.Outlined.DevicesOther to MaterialTheme.colorScheme.onSurfaceVariant
  }
