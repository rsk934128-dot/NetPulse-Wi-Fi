<div align="center">

![NetPulse Wi-Fi Hero Banner](docs/images/hero-banner.jpg)

# NetPulse Wi-Fi

**Native Android RF Telemetry, Real-Time Latency Monitor & Wireless Security Analyzer**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Min SDK](https://img.shields.io/badge/Min%20SDK-24%20(Android%207.0)-10B981?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Target SDK](https://img.shields.io/badge/Target%20SDK-36-22D3EE?style=for-the-badge&logo=android&logoColor=080D18)](https://developer.android.com/)

**Lead Software Architect:** Sheikh Farid (Sirajganj, Bangladesh)  
**Repository:** [github.com/rsk934128-dot/NetPulse-Wi-Fi](https://github.com/rsk934128-dot/NetPulse-Wi-Fi)

</div>

---

## Overview

**NetPulse Wi-Fi** is a full-featured native Android network diagnostics, RF telemetry, and wireless security auditing application built with **Kotlin**, **Jetpack Compose (Material Design 3)**, **Coroutines/StateFlow**, **CameraX + ML Kit**, and **Vico Charts** following **Clean Architecture**.

Designed by **Sheikh Farid (Sirajganj, Bangladesh)**, NetPulse Wi-Fi brings together live access point discovery, real-time RSSI & round-trip latency/packet-loss monitoring, 2.4 GHz / 5 GHz channel congestion mapping, QR-based Wi-Fi joining, battery-aware adaptive scanning, and offline passphrase security auditing inside a lightweight, offline-first mobile experience.

---

## Visual Showcase

<div align="center">

![NetPulse Telemetry Interface Preview](docs/images/telemetry-preview.jpg)

</div>

| Module | Capabilities |
| :--- | :--- |
| **Live Wi-Fi Scanner** | Discovers nearby access points using `WifiManager` & `ScanResult`, displaying SSID, BSSID, RSSI (`dBm`), signal percentage, frequency (`MHz`), channel number, and Android 13+ `securityTypes` protocol badges (`WPA3`, `WPA2`, `OWE`, `EAP`, `WPA`, `WEP`, `Open`). |
| **Active Link Telemetry** | Monitors the active Wi-Fi link via `ConnectivityManager.NetworkCallback`, showing live link speed (`Mbps`), band, channel, IPv4 address, and default gateway IP. |
| **Real-Time RSSI & Ping Monitor** | Streams live RSSI (`dBm`) changes and real-time round-trip latency (`ms`), jitter (`ms`), and packet loss (`%`) to local gateways or DNS hosts (`1.1.1.1`, `8.8.8.8`) on Vico Compose Material 3 line charts. |
| **CameraX + ML Kit QR Scanner** | Scans standard `WIFI:` QR codes on-device with `LifecycleCameraController`, `MlKitAnalyzer`, flashlight toggle, and Android 11+ `ACTION_WIFI_ADD_NETWORKS` / Android 10 `WifiNetworkSpecifier` joining. |
| **Channel Spectrum & Congestion** | Plots parabolic 2.4 GHz channel overlap lobes (Channels 1–13) and 5 GHz AP density using custom Compose `Canvas` graphics, recommending the cleanest non-overlapping channels (`1`, `6`, `11`). |
| **LAN Device Discovery** | Sweeps the active IPv4 subnet with bounded coroutines, UPnP/SSDP discovery, reverse DNS, best-effort `/proc/net/arp` + OUI vendor lookup, and service-port classification (`Router`, `Smart TV`, `Camera`, `Printer`, `PC`, `Phone/IoT`). |
| **Battery Saver Mode** | Monitors battery level (`BatteryManager`) and OS Power Saver (`PowerManager`), automatically reducing scan (`35s → 120s`) and RSSI polling (`2s → 10s`) intervals when battery is low (`≤ 20%`), with DataStore-persisted `Auto / On / Off` controls. |
| **Security, Generator & Auto-Connect** | Summarizes nearby encryption posture, generates cryptographic 8–63 character WPA2/WPA3 passphrases (`SecureRandom`), audits entropy offline, and supports `ACTION_WIFI_ADD_NETWORKS` / `WifiNetworkSuggestion` provisioning. |
| **Telemetry Export (CSV / JSON)** | Exports active link info, real-time latency/packet-loss history, scanned APs, and discovered LAN hosts as RFC-4180 CSV or structured JSON reports via Storage Access Framework (`CreateDocument`) or `FileProvider` share sheet. |
| **Threshold Alerts** | Evaluates live latency spikes, packet loss, unsecured (`Open`/`WEP`) Wi-Fi connections, and link drops with DataStore-persisted thresholds, cooldown deduplication, and Android `NotificationManager` alerts. |
| **Home Screen Widget (Glance)** | Jetpack Glance Material 3 widget (`SizeMode.Responsive`) backed by `WorkManager` periodic & on-demand gateway ping sync to show live SSID, `dBm`, and gateway latency right from the home screen. |

---

## Security & Architecture

<div align="center">

![NetPulse Wireless Security Architecture](docs/images/security-architecture.jpg)

</div>

### Clean Architecture Layers

- **Domain Layer (`domain/`)**
  - `WifiModels.kt`, `DeviceModel.kt`, `AlertModels.kt`: Immutable domain models for access points, active link & gateway telemetry, RSSI/Ping samples, LAN hosts, QR credentials, Battery Saver state, threshold alerts, and sealed UI states.
  - `WifiTelemetryAnalyzer.kt`, `LanTelemetryAnalyzer.kt`, `WifiPassphraseGenerator.kt`, `ThresholdAlertEvaluator.kt`: IEEE 802.11 frequency-to-channel mapping, RSSI normalization, overlap-aware 2.4 GHz scoring, Android 13+ `securityTypes` parsing, subnet/ARP/OUI analysis, `SecureRandom` passphrase generation, and alert threshold evaluation.
  - `WifiQrParser.kt`, `BatterySaverPolicy.kt`, `PingTelemetryCalculator.kt`, `TelemetryExportFormatter.kt`: Pure, unit-tested parsers, telemetry evaluators, and RFC-4180 CSV / JSON report formatters.
- **Data Layer (`data/`)**
  - `WifiRepository.kt`: Bridges `WifiManager` scan broadcasts, `ConnectivityManager` callbacks (including gateway & subnet prefix extraction), `ACTION_WIFI_ADD_NETWORKS`, `WifiNetworkSuggestion`, and `WifiNetworkSpecifier` into `StateFlow` streams.
  - `LanDiscoveryEngine.kt`: Concurrent `Dispatchers.IO` IPv4 subnet probing, UPnP/SSDP discovery, `/proc/net/arp` reader, and hostname resolution.
  - `PingMonitorEngine.kt`: Non-blocking `Dispatchers.IO` socket/ICMP round-trip latency probing.
  - `TelemetryExporter.kt`: Writes cache-backed `FileProvider` share reports and SAF `Uri` exports on `Dispatchers.IO`.
  - `ThresholdAlertStore.kt` & `TelemetryNotificationHelper.kt`: Persists alert rules in DataStore and dispatches Android 13+ permission-safe threshold notifications.
  - `BatterySaverMonitor.kt`: Tracks device battery/power-save broadcasts and persists user power preferences in Jetpack DataStore.
- **Widget Layer (`widget/`)**
  - `NetPulseGlanceWidget.kt`, `NetPulseGlanceWidgetReceiver.kt`, `WidgetSyncWorker.kt`, `WidgetSyncScheduler.kt`: Responsive Jetpack Glance home screen widget with `WorkManager` periodic & on-demand gateway latency updates.
- **UI Layer (`ui/`)**
  - `WifiAnalyzerViewModel.kt`: Coordinates adaptive polling intervals, live ping sessions, threshold alert evaluation, Glance widget updates, LAN subnet discovery, telemetry export snapshots, search/band/risk filters, and modal states.
  - `ScannerScreen.kt`, `ChannelsScreen.kt`, `DiscoveryScreen.kt`, `SecurityScreen.kt`, `QrScannerSheet.kt`, `ExportTelemetrySheet.kt`, `ThresholdAlertsCard.kt`: Adaptive Material 3 Compose screens and sheets supporting phones (`NavigationBar`) and tablets/foldables (`NavigationRail`).

---

## Required Android Permissions

NetPulse Wi-Fi requests only the permissions strictly required for local diagnostics and optional QR scanning:

| Permission | Purpose |
| :--- | :--- |
| `ACCESS_WIFI_STATE` & `CHANGE_WIFI_STATE` | Read Wi-Fi radio state, scan results, and trigger foreground scans. |
| `ACCESS_NETWORK_STATE` & `INTERNET` | Observe active Wi-Fi link capabilities, gateway IP, and measure live ping latency (`ms`). |
| `ACCESS_FINE_LOCATION` & `ACCESS_COARSE_LOCATION` | Required by Android OS (API 29+) to access `WifiManager.scanResults` and connected SSID/BSSID telemetry. |
| `NEARBY_WIFI_DEVICES` | Declared for Android 13+ (API 33+) Wi-Fi hardware discovery compatibility. |
| `POST_NOTIFICATIONS` | Optional runtime permission on Android 13+ for Threshold Alerts notifications. |
| `CAMERA` | Optional runtime permission used strictly on-device for scanning Wi-Fi QR codes. |

---

## Future Development Roadmap

Completed and upcoming capabilities for **NetPulse Wi-Fi**:

- [x] **Local Network (LAN) Device Discovery:** Discover connected devices on the same Wi-Fi subnet with IP/host diagnostics, UPnP/SSDP & OUI vendor lookup, and service port health checks.
- [x] **Latency & Telemetry Export:** Export session stability logs, RF scan snapshots, and discovered LAN devices as CSV/JSON reports for network troubleshooting.
- [x] **Threshold Alerts:** Configurable notifications for high packet loss, latency spikes, link drops, or unsecured (`Open`/`WEP`) access point transitions.
- [x] **Home Screen Widget:** Glanceable Jetpack Glance Material 3 widget displaying connected SSID, real-time RSSI dBm, and gateway ping with `WorkManager` refresh.

---

## Build & Test

Verify compilation and run the JVM + Robolectric test suite using Gradle (JDK 21):

```bash
# Assemble debug APK
gradle :app:assembleDebug

# Run unit and Robolectric tests
gradle :app:testDebugUnitTest
```

---

## Releasing APKs via GitHub Actions

This repository includes automated GitHub Actions workflows (`.github/workflows/release-apk.yml` and `.github/workflows/android-ci.yml`) running on **JDK 21** to test, build, and publish APKs directly to **GitHub Releases**:

### Option 1: Release by Pushing a Version Tag
```bash
git tag v1.0.0
git push origin v1.0.0
```

### Option 2: Manual Release from GitHub UI
1. Open [rsk934128-dot/NetPulse-Wi-Fi](https://github.com/rsk934128-dot/NetPulse-Wi-Fi) on GitHub and go to the **Actions** tab.
2. Select **Release Android APK** → **Run workflow**.

### Signed Release APKs (Optional Production Setup)
Add these secrets under **Settings → Secrets and variables → Actions** to sign production APKs automatically (otherwise a testable debug-signed APK is published):

| GitHub Secret | Description |
| :--- | :--- |
| `KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore with key alias `upload`. |
| `STORE_PASSWORD` | Password for your keystore file. |
| `KEY_PASSWORD` | Password for the `upload` key alias. |

---

## Author & Responsible Use

Developed and architected by **Sheikh Farid** (*Sirajganj, Bangladesh*).  
NetPulse Wi-Fi is designed strictly for **legitimate network diagnostics, RF channel optimization, latency troubleshooting, and defensive wireless security auditing**.
