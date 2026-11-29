package com.example.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.domain.model.BatterySaverMode
import com.example.domain.model.DevicePowerStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

class BatterySaverMonitor(context: Context) {

  private val appContext = context.applicationContext
  private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
  private val modePrefKey = stringPreferencesKey("battery_saver_mode")

  private val _powerStatus = MutableStateFlow(readCurrentPowerStatus(null))
  val powerStatus: StateFlow<DevicePowerStatus> = _powerStatus.asStateFlow()

  val modePreference: Flow<BatterySaverMode> =
    appContext.netPulseDataStore.data.map { prefs ->
      val saved = prefs[modePrefKey]
      BatterySaverMode.entries.find { it.name == saved } ?: BatterySaverMode.AUTO
    }

  private var isRegistered = false

  private val powerReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        val batteryIntent =
          if (intent?.action == Intent.ACTION_BATTERY_CHANGED) intent
          else readStickyBatteryIntent()
        _powerStatus.value = readCurrentPowerStatus(batteryIntent)
      }
    }

  fun startObserving() {
    _powerStatus.value = readCurrentPowerStatus(readStickyBatteryIntent())
    if (isRegistered) return
    val filter =
      IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(Intent.ACTION_POWER_CONNECTED)
        addAction(Intent.ACTION_POWER_DISCONNECTED)
        addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
      }
    ContextCompat.registerReceiver(
      appContext,
      powerReceiver,
      filter,
      ContextCompat.RECEIVER_EXPORTED,
    )
    isRegistered = true
  }

  fun stopObserving() {
    if (!isRegistered) return
    try {
      appContext.unregisterReceiver(powerReceiver)
    } catch (_: IllegalArgumentException) {
    }
    isRegistered = false
  }

  suspend fun setBatterySaverMode(mode: BatterySaverMode) {
    appContext.netPulseDataStore.edit { prefs ->
      prefs[modePrefKey] = mode.name
    }
  }

  private fun readStickyBatteryIntent(): Intent? =
    try {
      appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    } catch (_: Exception) {
      null
    }

  private fun readCurrentPowerStatus(batteryIntent: Intent?): DevicePowerStatus {
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val percent =
      if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100)
      else 100

    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val isCharging =
      status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL

    val isSystemPowerSave =
      try {
        powerManager.isPowerSaveMode
      } catch (_: Exception) {
        false
      }

    return DevicePowerStatus(
      batteryPercent = percent,
      isCharging = isCharging,
      isSystemPowerSaveMode = isSystemPowerSave,
    )
  }
}
