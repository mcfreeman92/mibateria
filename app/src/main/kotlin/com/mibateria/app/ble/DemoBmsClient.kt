package com.mibateria.app.ble

import com.mibateria.protocol.BatteryInfo
import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult
import com.mibateria.protocol.CalibrationRules
import com.mibateria.protocol.ProductionDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

/** Simulated 8S 100 Ah LiFePO4 pack so the UI can be explored without a real battery. */
class DemoBmsClient : BmsClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val demoDevice = ScannedDevice("DEMO-8S100A", "00:00:00:00:00:00", -50)

    private val _connection = MutableStateFlow(ConnectionState.Disconnected)
    private val _device = MutableStateFlow<ScannedDevice?>(null)
    private val _battery = MutableStateFlow<BatteryInfo?>(null)
    private val _cells = MutableStateFlow<List<Double>>(emptyList())
    private val _hardware = MutableStateFlow<String?>(null)

    override val connection: StateFlow<ConnectionState> = _connection.asStateFlow()
    override val scanning: StateFlow<Boolean> = MutableStateFlow(false)
    override val scanResults: StateFlow<List<ScannedDevice>> = MutableStateFlow(listOf(demoDevice))
    override val device: StateFlow<ScannedDevice?> = _device.asStateFlow()
    override val battery: StateFlow<BatteryInfo?> = _battery.asStateFlow()
    override val cells: StateFlow<List<Double>> = _cells.asStateFlow()
    override val hardwareVersion: StateFlow<String?> = _hardware.asStateFlow()
    override val errors: SharedFlow<String> = MutableSharedFlow()

    private var job: Job? = null
    private var chargeOn = true
    private var dischargeOn = true
    private var residualAh = 62.0
    private var pollMs = 1_000L
    private var tick = 0

    override fun startScan() = Unit
    override fun stopScan() = Unit

    override fun connect(device: ScannedDevice) {
        _device.value = demoDevice
        _connection.value = ConnectionState.Connected
        _hardware.value = "SP08S025L8S100A"
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                publish()
                delay(pollMs)
            }
        }
    }

    override fun disconnect() {
        job?.cancel()
        _connection.value = ConnectionState.Disconnected
        _device.value = null
        _battery.value = null
        _cells.value = emptyList()
        _hardware.value = null
    }

    override fun setMos(chargeEnabled: Boolean, dischargeEnabled: Boolean) {
        chargeOn = chargeEnabled
        dischargeOn = dischargeEnabled
        publish()
    }

    override suspend fun calibrate(op: CalibrationOp): CalibrationResult {
        val info = _battery.value ?: return CalibrationResult.Failed(com.mibateria.protocol.CalibrationFailure.NoData)
        CalibrationRules.precheck(op, info, _cells.value)?.let { return CalibrationResult.Failed(it) }
        delay(1_500L) // pretend to talk to the BMS
        return when (op) {
            CalibrationOp.IdleCurrent -> CalibrationResult.Applied(op, 0.0, 0.0, true)
            is CalibrationOp.ChargeCurrent -> CalibrationResult.Applied(op, op.amps, op.amps, true)
            is CalibrationOp.DischargeCurrent -> CalibrationResult.Applied(op, op.amps, op.amps, true)
            is CalibrationOp.CellVoltage -> CalibrationResult.Applied(op, op.millivolts.toDouble(), op.millivolts.toDouble(), true)
        }
    }

    override fun setPollIntervalMs(intervalMs: Long) {
        pollMs = intervalMs
    }

    private fun publish() {
        tick++
        // Slow swing between charging (~8 A) and discharging (~-3 A) so every state shows up.
        val wave = sin(tick / 40.0)
        var current = if (wave > 0) 8.0 * wave + Random.nextDouble(-0.1, 0.1) else 3.0 * wave + Random.nextDouble(-0.05, 0.05)
        if (current > 0 && !chargeOn) current = 0.0
        if (current < 0 && !dischargeOn) current = 0.0
        residualAh = (residualAh + current * pollMs / 3_600_000.0 * 60).coerceIn(5.0, 99.0) // sped up 60x
        val soc = residualAh.toInt()
        val cellBase = 3.20 + soc / 100.0 * 0.20
        val cells = List(8) { cellBase + Random.nextDouble(-0.004, 0.004) }
        _cells.value = cells
        _battery.value = BatteryInfo(
            totalVoltage = cells.sum(),
            currentAmps = current,
            residualAh = residualAh,
            nominalAh = 100.0,
            cycles = 52,
            productionDate = ProductionDate(2024, 11, 23),
            balanceMask = 0L,
            protectionBits = 0,
            softwareVersion = 0x14,
            soc = soc,
            chargeFetOn = chargeOn,
            dischargeFetOn = dischargeOn,
            cellCount = 8,
            temperaturesC = listOf(30.2, 30.2, 29.6, 29.7).map { it + sin(tick / 60.0) },
        )
    }
}
