package com.example.ui.screens

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.analyzer.ExportFormat
import com.example.domain.analyzer.TelemetryExportFormatter
import com.example.domain.analyzer.TelemetryExportSnapshot
import com.example.domain.model.ExportStatus
import com.example.ui.components.TelemetryTag
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSignal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportTelemetrySheet(
  snapshot: TelemetryExportSnapshot,
  exportStatus: ExportStatus,
  onShareReport: (ExportFormat, (Uri, ExportFormat, String) -> Unit) -> Unit,
  onSaveToUri: (Uri, ExportFormat) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedFormat by rememberSaveable { mutableStateOf(ExportFormat.CSV) }

  val createDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument(selectedFormat.mimeType)
    ) { uri ->
      if (uri != null) {
        onSaveToUri(uri, selectedFormat)
      }
    }

  val previewText =
    remember(snapshot, selectedFormat) {
      TelemetryExportFormatter.format(snapshot, selectedFormat)
        .lineSequence()
        .take(18)
        .joinToString("\n")
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Description,
          contentDescription = null,
          tint = CyanPulse,
        )
        Column {
          Text(
            text = stringResource(R.string.export_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = stringResource(R.string.export_sheet_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TelemetryTag(text = snapshot.activeConnection?.ssid ?: "No Active Wi-Fi")
        TelemetryTag(text = "${snapshot.networks.size} APs")
        TelemetryTag(text = "${snapshot.pingState.samples.size} Ping samples")
        TelemetryTag(text = "${snapshot.lanState.devices.size} LAN hosts")
      }

      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        ExportFormat.entries.forEachIndexed { index, format ->
          SegmentedButton(
            selected = selectedFormat == format,
            onClick = { selectedFormat = format },
            shape = SegmentedButtonDefaults.itemShape(index = index, count = ExportFormat.entries.size),
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("export_format_${format.name.lowercase()}"),
          ) {
            Text(text = format.label, style = MaterialTheme.typography.labelLarge)
          }
        }
      }

      Text(
        text = stringResource(R.string.export_preview_label),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Surface(
        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceContainerHigh)
              .verticalScroll(rememberScrollState())
              .horizontalScroll(rememberScrollState())
              .padding(12.dp)
        ) {
          Text(
            text = previewText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      when (exportStatus) {
        is ExportStatus.Exporting -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
              text = "Generating ${selectedFormat.label} report…",
              style = MaterialTheme.typography.bodyMedium,
              color = CyanPulse,
            )
          }
        }
        is ExportStatus.Saved -> {
          Text(
            text = exportStatus.message,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = EmeraldSignal,
          )
        }
        is ExportStatus.Error -> {
          Text(
            text = exportStatus.message,
            style = MaterialTheme.typography.bodyMedium,
            color = CoralAlert,
          )
        }
        ExportStatus.Idle -> Unit
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            val fileName =
              TelemetryExportFormatter.buildFileName(selectedFormat, System.currentTimeMillis())
            createDocumentLauncher.launch(fileName)
          },
          enabled = exportStatus !is ExportStatus.Exporting,
          modifier =
            Modifier.weight(1f).minimumInteractiveComponentSize().testTag("export_save_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.SaveAlt,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = stringResource(R.string.export_save_button))
        }

        Button(
          onClick = {
            onShareReport(selectedFormat) { uri, format, fileName ->
              val shareIntent =
                Intent(Intent.ACTION_SEND).apply {
                  type = format.mimeType
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_SUBJECT, "NetPulse Wi-Fi Telemetry ($fileName)")
                  clipData = ClipData.newRawUri(fileName, uri)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
              val chooser =
                Intent.createChooser(shareIntent, "Share NetPulse Telemetry ($fileName)")
              context.startActivity(chooser)
            }
          },
          enabled = exportStatus !is ExportStatus.Exporting,
          modifier =
            Modifier.weight(1f).minimumInteractiveComponentSize().testTag("export_share_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Share,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = stringResource(R.string.export_share_button))
        }
      }
    }
  }
}
