package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.analyzer.WifiQrParser
import com.example.domain.model.ConnectionUiState
import com.example.domain.model.WifiQrCredentials
import com.example.domain.model.WifiSecurityType
import com.example.ui.components.SecurityBadge
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSignal
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrWifiScannerDialog(
  connectionState: ConnectionUiState,
  onJoinNetwork: (WifiQrCredentials) -> Unit,
  onResetConnectionState: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  var parsedQr by remember { mutableStateOf<WifiQrCredentials?>(null) }
  var nonWifiNotice by remember { mutableStateOf(false) }
  var torchEnabled by rememberSaveable { mutableStateOf(false) }
  var showPassphrase by rememberSaveable { mutableStateOf(false) }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
      hasCameraPermission = granted
    }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasCameraPermission =
          ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(Unit) {
    if (!hasCameraPermission) {
      cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    BackHandler(onBack = onDismiss)

    Surface(
      modifier = Modifier.fillMaxSize(),
      color = MaterialTheme.colorScheme.background,
    ) {
      Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
      ) {
        TopAppBar(
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.background,
              titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
          title = {
            Column {
              Text(
                text = stringResource(R.string.qr_scanner_title),
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = stringResource(R.string.qr_scanner_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          },
          navigationIcon = {
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("close_qr_scanner_button"),
            ) {
              Icon(imageVector = Icons.Outlined.Close, contentDescription = "Close QR scanner")
            }
          },
          actions = {
            if (hasCameraPermission) {
              IconButton(
                onClick = { torchEnabled = !torchEnabled },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_torch_button"),
              ) {
                Icon(
                  imageVector =
                    if (torchEnabled) Icons.Outlined.FlashlightOn
                    else Icons.Outlined.FlashlightOff,
                  contentDescription = stringResource(R.string.qr_toggle_torch),
                  tint = if (torchEnabled) CyanPulse else MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          },
        )

        if (!hasCameraPermission) {
          CameraPermissionContent(
            onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenAppSettings = {
              context.startActivity(
                Intent(
                  Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                  Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              )
            },
            modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
          )
        } else {
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            CameraQrPreview(
              torchEnabled = torchEnabled,
              isPaused = parsedQr != null,
              onQrDetected = { credentials ->
                if (credentials != null) {
                  nonWifiNotice = false
                  parsedQr = credentials
                  onResetConnectionState()
                } else {
                  nonWifiNotice = true
                }
              },
              modifier = Modifier.fillMaxSize(),
            )

            ViewfinderOverlay(modifier = Modifier.fillMaxSize())

            if (nonWifiNotice && parsedQr == null) {
              Surface(
                modifier =
                  Modifier.align(Alignment.TopCenter)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                shape = MaterialTheme.shapes.small,
                color = AmberCaution.copy(alpha = 0.92f),
              ) {
                Text(
                  text = stringResource(R.string.qr_invalid_code),
                  style = MaterialTheme.typography.bodyMedium,
                  color = Color.Black,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
              }
            }

            val scanned = parsedQr
            if (scanned != null) {
              ScannedWifiCard(
                credentials = scanned,
                showPassphrase = showPassphrase,
                onTogglePassphrase = { showPassphrase = !showPassphrase },
                connectionState = connectionState,
                onJoin = { onJoinNetwork(scanned) },
                onOpenWifiSettings = onOpenWifiSettings,
                onScanAgain = {
                  parsedQr = null
                  nonWifiNotice = false
                  onResetConnectionState()
                },
                modifier =
                  Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CameraQrPreview(
  torchEnabled: Boolean,
  isPaused: Boolean,
  onQrDetected: (WifiQrCredentials?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val barcodeScanner = remember {
    val options =
      BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .build()
    BarcodeScanning.getClient(options)
  }

  val cameraController = remember {
    LifecycleCameraController(context).apply {
      setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
    }
  }

  LaunchedEffect(torchEnabled) {
    cameraController.enableTorch(torchEnabled)
  }

  DisposableEffect(lifecycleOwner, isPaused) {
    val executor = ContextCompat.getMainExecutor(context)
    cameraController.setImageAnalysisAnalyzer(
      executor,
      MlKitAnalyzer(
        listOf(barcodeScanner),
        CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
        executor,
      ) { result ->
        if (isPaused) return@MlKitAnalyzer
        val barcodes = result?.getValue(barcodeScanner)
        if (!barcodes.isNullOrEmpty()) {
          val barcode = barcodes.first()
          val parsed =
            WifiQrParser.parse(barcode.rawValue)
              ?: barcode.wifi?.let { wifi ->
                val ssid = wifi.ssid?.takeIf { it.isNotBlank() } ?: return@let null
                val sec =
                  when (wifi.encryptionType) {
                    Barcode.WiFi.TYPE_WEP -> WifiSecurityType.WEP
                    Barcode.WiFi.TYPE_WPA -> WifiSecurityType.WPA2
                    Barcode.WiFi.TYPE_OPEN -> WifiSecurityType.OPEN
                    else -> WifiSecurityType.WPA2
                  }
                WifiQrCredentials(
                  ssid = ssid,
                  passphrase = wifi.password?.takeIf { it.isNotEmpty() },
                  securityType = sec,
                  isHidden = false,
                )
              }
          onQrDetected(parsed)
        }
      },
    )
    cameraController.bindToLifecycle(lifecycleOwner)
    onDispose {
      cameraController.clearImageAnalysisAnalyzer()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      cameraController.unbind()
      barcodeScanner.close()
    }
  }

  AndroidView(
    modifier = modifier,
    factory = { ctx ->
      PreviewView(ctx).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        controller = cameraController
      }
    },
  )
}

@Composable
private fun ViewfinderOverlay(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val boxSize = minOf(size.width, size.height) * 0.62f
    val left = (size.width - boxSize) / 2f
    val top = (size.height - boxSize) / 2.2f
    val right = left + boxSize
    val bottom = top + boxSize
    val corner = 30.dp.toPx()
    val stroke = 4.dp.toPx()

    // Top-left
    drawLine(CyanPulse, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
    drawLine(CyanPulse, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)
    // Top-right
    drawLine(CyanPulse, Offset(right - corner, top), Offset(right, top), stroke, StrokeCap.Round)
    drawLine(CyanPulse, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)
    // Bottom-left
    drawLine(CyanPulse, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)
    drawLine(CyanPulse, Offset(left, bottom - corner), Offset(left, bottom), stroke, StrokeCap.Round)
    // Bottom-right
    drawLine(CyanPulse, Offset(right - corner, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
    drawLine(CyanPulse, Offset(right, bottom - corner), Offset(right, bottom), stroke, StrokeCap.Round)
  }
}

@Composable
private fun ScannedWifiCard(
  credentials: WifiQrCredentials,
  showPassphrase: Boolean,
  onTogglePassphrase: () -> Unit,
  connectionState: ConnectionUiState,
  onJoin: () -> Unit,
  onOpenWifiSettings: () -> Unit,
  onScanAgain: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.testTag("scanned_qr_card"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.55f)),
    tonalElevation = 6.dp,
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Outlined.QrCodeScanner,
            contentDescription = null,
            tint = CyanPulse,
          )
          Column {
            Text(
              text = credentials.ssid,
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (credentials.isHidden) {
              Text(
                text = "Hidden SSID",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        SecurityBadge(securityType = credentials.securityType)
      }

      if (!credentials.passphrase.isNullOrEmpty()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.shapes.small,
              )
              .padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text =
              if (showPassphrase) credentials.passphrase
              else "•".repeat(credentials.passphrase.length.coerceAtMost(16)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = onTogglePassphrase,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_qr_passphrase"),
          ) {
            Icon(
              imageVector =
                if (showPassphrase) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
              contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
            )
          }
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
              color = CyanPulse,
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

      if (connectionState is ConnectionUiState.Failed ||
        (connectionState is ConnectionUiState.Saved && connectionState.alreadyExists)
      ) {
        OutlinedButton(
          onClick = onOpenWifiSettings,
          modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("qr_fallback_wifi_settings"),
        ) {
          Text(text = stringResource(R.string.open_wifi_settings))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onScanAgain,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("scan_another_qr_button"),
        ) {
          Text(text = stringResource(R.string.qr_scan_again_button))
        }
        Button(
          onClick = onJoin,
          enabled = connectionState !is ConnectionUiState.Connecting,
          modifier =
            Modifier.weight(1f).minimumInteractiveComponentSize().testTag("join_qr_network_button"),
        ) {
          Text(text = stringResource(R.string.qr_join_network_button))
        }
      }
    }
  }
}

@Composable
private fun CameraPermissionContent(
  onRequestPermission: () -> Unit,
  onOpenAppSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier, contentAlignment = Alignment.Center) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.CameraAlt,
          contentDescription = null,
          tint = CyanPulse,
          modifier = Modifier.size(44.dp),
        )
        Text(
          text = stringResource(R.string.qr_camera_permission_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.qr_camera_permission_desc),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(
            onClick = onOpenAppSettings,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("qr_app_settings_button"),
          ) {
            Text(text = stringResource(R.string.qr_open_app_settings))
          }
          Button(
            onClick = onRequestPermission,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("qr_grant_camera_button"),
          ) {
            Text(text = stringResource(R.string.qr_grant_camera_button))
          }
        }
      }
    }
  }
}
