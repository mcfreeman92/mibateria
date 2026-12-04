package com.mibateria.app.ble

import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class ConnectionState { Disconnected, Connecting, Connected }

data class ScannedDevice(val name: String, val address: String, val rssi: Int)

/**
 * Everything the UI needs from a battery, independent of how the data arrives
 * (real Bluetooth LE link or the built-in demo simulator).
 */
interface BmsClient {
    val connection: StateFlow<ConnectionState>
    val scanning: StateFlow<Boolean>
    val scanResults: StateFlow<List<ScannedDevice>>
    val device: StateFlow<ScannedDevice?>

    /** Latest decoded basic info, or null until the first reply arrives. */
    val battery: StateFlow<BatteryInfo?>

    /** Per-cell voltages in volts. */
    val cells: StateFlow<List<Double>>
    val hardwareVersion: StateFlow<String?>

    /** One-shot, user-facing problems (connection lost, command refused, ...). */
    val errors: SharedFlow<String>

    fun startScan()
    fun stopScan()
    fun connect(device: ScannedDevice)
    fun disconnect()
    fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean)

    /**
     * Runs a calibration: checks it is safe against a fresh reading, writes it inside factory mode, saves
     * and reads the result back. It always tries to leave the BMS out of factory mode, even on failure.
     */
    suspend fun calibrate(op: CalibrationOp): CalibrationResult
    fun setPollIntervalMs(intervalMs: Long)
}
