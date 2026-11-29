package com.example.domain.analyzer

import com.example.domain.model.BatterySaverMode
import com.example.domain.model.BatterySaverState
import com.example.domain.model.DevicePowerStatus

object BatterySaverPolicy {

  const val LOW_BATTERY_THRESHOLD_PERCENT = 20
  const val CRITICAL_BATTERY_THRESHOLD_PERCENT = 10

  const val NORMAL_SCAN_INTERVAL_MS = 35_000L
  const val REDUCED_SCAN_INTERVAL_MS = 120_000L

  const val NORMAL_RSSI_POLL_INTERVAL_MS = 2_000L
  const val REDUCED_RSSI_POLL_INTERVAL_MS = 10_000L

  fun evaluate(
    mode: BatterySaverMode,
    power: DevicePowerStatus,
  ): BatterySaverState {
    val isLowBattery =
      power.batteryPercent in 1..LOW_BATTERY_THRESHOLD_PERCENT && !power.isCharging
    val isCriticalBattery =
      power.batteryPercent in 1..CRITICAL_BATTERY_THRESHOLD_PERCENT && !power.isCharging

    return when (mode) {
      BatterySaverMode.OFF ->
        BatterySaverState(
          mode = mode,
          devicePower = power,
          isPowerSavingActive = false,
          autoScanIntervalMs = NORMAL_SCAN_INTERVAL_MS,
          rssiPollIntervalMs = NORMAL_RSSI_POLL_INTERVAL_MS,
          reason = "Normal rate (Battery Saver disabled)",
        )

      BatterySaverMode.ALWAYS_ON ->
        BatterySaverState(
          mode = mode,
          devicePower = power,
          isPowerSavingActive = true,
          autoScanIntervalMs = if (isCriticalBattery) null else REDUCED_SCAN_INTERVAL_MS,
          rssiPollIntervalMs = REDUCED_RSSI_POLL_INTERVAL_MS,
          reason =
            if (isCriticalBattery) {
              "Critical battery (${power.batteryPercent}%): background scans paused"
            } else {
              "Manual Battery Saver: scan rate reduced to 120s"
            },
        )

      BatterySaverMode.AUTO -> {
        val active = power.isSystemPowerSaveMode || isLowBattery
        when {
          !active ->
            BatterySaverState(
              mode = mode,
              devicePower = power,
              isPowerSavingActive = false,
              autoScanIntervalMs = NORMAL_SCAN_INTERVAL_MS,
              rssiPollIntervalMs = NORMAL_RSSI_POLL_INTERVAL_MS,
              reason =
                if (power.isCharging) {
                  "Charging (${power.batteryPercent}%): normal scan rate"
                } else {
                  "Battery healthy (${power.batteryPercent}%): normal scan rate"
                },
            )

          isCriticalBattery ->
            BatterySaverState(
              mode = mode,
              devicePower = power,
              isPowerSavingActive = true,
              autoScanIntervalMs = null,
              rssiPollIntervalMs = REDUCED_RSSI_POLL_INTERVAL_MS,
              reason = "Critical battery (${power.batteryPercent}%): auto-scans paused",
            )

          power.isSystemPowerSaveMode ->
            BatterySaverState(
              mode = mode,
              devicePower = power,
              isPowerSavingActive = true,
              autoScanIntervalMs = REDUCED_SCAN_INTERVAL_MS,
              rssiPollIntervalMs = REDUCED_RSSI_POLL_INTERVAL_MS,
              reason = "OS Battery Saver active: scan rate reduced to 120s",
            )

          else ->
            BatterySaverState(
              mode = mode,
              devicePower = power,
              isPowerSavingActive = true,
              autoScanIntervalMs = REDUCED_SCAN_INTERVAL_MS,
              rssiPollIntervalMs = REDUCED_RSSI_POLL_INTERVAL_MS,
              reason = "Low battery (${power.batteryPercent}%): scan rate reduced to 120s",
            )
        }
      }
    }
  }
}
