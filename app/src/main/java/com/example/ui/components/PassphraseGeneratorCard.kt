package com.example.ui.components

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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.analyzer.WifiPassphraseGenerator
import com.example.domain.analyzer.WifiTelemetryAnalyzer
import com.example.domain.model.AutoConnectSuggestionState
import com.example.domain.model.ConnectionUiState
import com.example.domain.model.PassphraseGeneratorConfig
import com.example.domain.model.WifiSecurityType
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSignal
import kotlin.math.roundToInt

@Composable
fun PassphraseGeneratorControls(
  config: PassphraseGeneratorConfig,
  currentPassphrase: String,
  onConfigChange: (PassphraseGeneratorConfig) -> Unit,
  onGenerate: () -> Unit,
  modifier: Modifier = Modifier,
) {
  @Suppress("DEPRECATION")
  val clipboardManager = LocalClipboardManager.current
  var copiedNotice by remember(currentPassphrase) { mutableStateOf(false) }

  val activePoolsCount =
    listOf(
      config.includeUppercase,
      config.includeLowercase,
      config.includeNumbers,
      config.includeSymbols,
    ).count { it }

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.security_length_label, config.length),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "WPA2/WPA3 (8–63)",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Slider(
      value = config.length.toFloat(),
      onValueChange = { value ->
        onConfigChange(
          config.copy(
            length = value.roundToInt().coerceIn(
              WifiPassphraseGenerator.MIN_LENGTH,
              WifiPassphraseGenerator.MAX_LENGTH,
            )
          )
        )
      },
      valueRange =
        WifiPassphraseGenerator.MIN_LENGTH.toFloat()..WifiPassphraseGenerator.MAX_LENGTH.toFloat(),
      modifier = Modifier.fillMaxWidth().testTag("generator_length_slider"),
    )

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      RuleChip(
        label = "A–Z",
        selected = config.includeUppercase,
        tag = "rule_uppercase",
        onClick = {
          if (!config.includeUppercase || activePoolsCount > 1) {
            onConfigChange(config.copy(includeUppercase = !config.includeUppercase))
          }
        },
      )
      RuleChip(
        label = "a–z",
        selected = config.includeLowercase,
        tag = "rule_lowercase",
        onClick = {
          if (!config.includeLowercase || activePoolsCount > 1) {
            onConfigChange(config.copy(includeLowercase = !config.includeLowercase))
          }
        },
      )
      RuleChip(
        label = "0–9",
        selected = config.includeNumbers,
        tag = "rule_numbers",
        onClick = {
          if (!config.includeNumbers || activePoolsCount > 1) {
            onConfigChange(config.copy(includeNumbers = !config.includeNumbers))
          }
        },
      )
      RuleChip(
        label = "!@#",
        selected = config.includeSymbols,
        tag = "rule_symbols",
        onClick = {
          if (!config.includeSymbols || activePoolsCount > 1) {
            onConfigChange(config.copy(includeSymbols = !config.includeSymbols))
          }
        },
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilledTonalButton(
        onClick = {
          copiedNotice = false
          onGenerate()
        },
        modifier =
          Modifier.weight(1f).minimumInteractiveComponentSize().testTag("generate_passphrase_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.AutoAwesome,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = stringResource(R.string.security_generate_button))
      }

      if (currentPassphrase.isNotEmpty()) {
        IconButton(
          onClick = {
            clipboardManager.setText(AnnotatedString(currentPassphrase))
            copiedNotice = true
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_passphrase_button"),
        ) {
          Icon(
            imageVector = if (copiedNotice) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
            contentDescription = stringResource(R.string.security_copy_passphrase),
            tint = if (copiedNotice) EmeraldSignal else MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

@Composable
private fun RuleChip(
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
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoConnectProvisionCard(
  candidatePassphrase: String,
  activeSsid: String?,
  connectionState: ConnectionUiState,
  suggestionState: AutoConnectSuggestionState,
  onSaveAndConnect: (String, WifiSecurityType) -> Unit,
  onRegisterSuggestion: (String, WifiSecurityType) -> Unit,
  onClearSuggestions: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var targetSsid by rememberSaveable { mutableStateOf("") }
  var selectedSecurity by rememberSaveable { mutableStateOf(WifiSecurityType.WPA2) }
  val hasValidPassphrase = WifiTelemetryAnalyzer.isValidWpaPassphrase(candidatePassphrase)

  Surface(
    modifier = modifier.fillMaxWidth().testTag("auto_connect_provision_card"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.WifiTethering,
          contentDescription = null,
          tint = CyanPulse,
        )
        Text(
          text = stringResource(R.string.security_autoconnect_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      Text(
        text = stringResource(R.string.security_autoconnect_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      OutlinedTextField(
        value = targetSsid,
        onValueChange = { targetSsid = it },
        modifier = Modifier.fillMaxWidth().testTag("autoconnect_ssid_input"),
        label = { Text(stringResource(R.string.security_autoconnect_ssid_label)) },
        placeholder = { Text(stringResource(R.string.security_autoconnect_ssid_hint)) },
        singleLine = true,
        trailingIcon = {
          if (!activeSsid.isNullOrBlank() && targetSsid != activeSsid && activeSsid != "Connected Wi-Fi") {
            TextButton(
              onClick = { targetSsid = activeSsid },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("use_active_ssid_button"),
            ) {
              Text("Current")
            }
          }
        },
      )

      val securityOptions = listOf(WifiSecurityType.WPA2, WifiSecurityType.WPA3)
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        securityOptions.forEachIndexed { index, sec ->
          SegmentedButton(
            selected = selectedSecurity == sec,
            onClick = { selectedSecurity = sec },
            shape = SegmentedButtonDefaults.itemShape(index = index, count = securityOptions.size),
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("autoconnect_sec_${sec.name.lowercase()}"),
          ) {
            Text(text = sec.label, style = MaterialTheme.typography.labelLarge)
          }
        }
      }

      if (!hasValidPassphrase) {
        Text(
          text = "Generate or enter an 8–63 character passphrase above to enable connection.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = { onSaveAndConnect(targetSsid, selectedSecurity) },
          enabled =
            targetSsid.isNotBlank() &&
              hasValidPassphrase &&
              connectionState !is ConnectionUiState.Connecting,
          modifier =
            Modifier.weight(1f).minimumInteractiveComponentSize().testTag("autoconnect_save_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Wifi,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = stringResource(R.string.security_autoconnect_save_connect))
        }

        OutlinedButton(
          onClick = { onRegisterSuggestion(targetSsid, selectedSecurity) },
          enabled = targetSsid.isNotBlank() && hasValidPassphrase,
          modifier =
            Modifier.weight(1f).minimumInteractiveComponentSize().testTag("autoconnect_suggest_button"),
        ) {
          Text(text = stringResource(R.string.security_autoconnect_suggest_button))
        }
      }

      when (connectionState) {
        is ConnectionUiState.Connecting -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              text = stringResource(R.string.connect_status_connecting),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        is ConnectionUiState.Saved -> {
          Text(
            text =
              if (connectionState.alreadyExists) {
                stringResource(R.string.connect_status_already_exists, connectionState.ssid)
              } else {
                stringResource(R.string.connect_status_saved, connectionState.ssid)
              },
            style = MaterialTheme.typography.bodyMedium,
            color = if (connectionState.alreadyExists) AmberCaution else EmeraldSignal,
          )
        }
        is ConnectionUiState.Connected -> {
          Text(
            text = stringResource(R.string.connect_status_connected, connectionState.ssid),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = EmeraldSignal,
          )
        }
        is ConnectionUiState.Failed -> {
          Text(
            text = connectionState.reason,
            style = MaterialTheme.typography.bodyMedium,
            color = CoralAlert,
          )
        }
        ConnectionUiState.Idle -> Unit
      }

      when (suggestionState) {
        is AutoConnectSuggestionState.Active -> {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = EmeraldSignal.copy(alpha = 0.1f),
            border = BorderStroke(1.dp, EmeraldSignal.copy(alpha = 0.4f)),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = suggestionState.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              TextButton(
                onClick = onClearSuggestions,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_suggestions_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.DeleteOutline,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.security_autoconnect_clear_suggestions))
              }
            }
          }
        }
        is AutoConnectSuggestionState.Error -> {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = CoralAlert.copy(alpha = 0.1f),
            border = BorderStroke(1.dp, CoralAlert.copy(alpha = 0.4f)),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = suggestionState.message,
                style = MaterialTheme.typography.bodyMedium,
                color = CoralAlert,
              )
              OutlinedButton(
                onClick = onOpenWifiSettings,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("suggestion_wifi_settings_button"),
              ) {
                Text(text = stringResource(R.string.open_wifi_settings))
              }
            }
          }
        }
        AutoConnectSuggestionState.Idle -> Unit
      }
    }
  }
}
