package com.momentiko.core.media

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class DeviceHealthSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val thermalStatus: Int,
    val availableStorageBytes: Long,
) {
    val isLowBattery: Boolean get() = !isCharging && batteryPercent in 0..14
    val isHot: Boolean get() = thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    val isWarm: Boolean get() = thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    val isLowStorage: Boolean get() = availableStorageBytes in 0L until MIN_FREE_STORAGE_BYTES

    fun thermalLabel(): String = when (thermalStatus) {
        PowerManager.THERMAL_STATUS_NONE -> "Cool"
        PowerManager.THERMAL_STATUS_LIGHT -> "Normal"
        PowerManager.THERMAL_STATUS_MODERATE -> "Warm"
        PowerManager.THERMAL_STATUS_SEVERE -> "Hot"
        PowerManager.THERMAL_STATUS_CRITICAL -> "Very hot"
        PowerManager.THERMAL_STATUS_EMERGENCY,
        PowerManager.THERMAL_STATUS_SHUTDOWN,
        -> "Critical"
        else -> "Unknown"
    }

    companion object {
        const val MIN_FREE_STORAGE_BYTES = 250L * 1024L * 1024L // 250 MB safety floor
    }
}

@Singleton
class DeviceHealthMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun snapshot(): DeviceHealthSnapshot {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        } else {
            PowerManager.THERMAL_STATUS_NONE
        }

        val freeBytes = runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(Long.MAX_VALUE)

        return DeviceHealthSnapshot(
            batteryPercent = pct,
            isCharging = charging,
            thermalStatus = thermal,
            availableStorageBytes = freeBytes,
        )
    }
}
