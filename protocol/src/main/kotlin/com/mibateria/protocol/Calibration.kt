package com.mibateria.protocol

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A calibration the user can ask for. Each one writes a reading measured with a trusted instrument to
 * the BMS, which then corrects its own measurements. All of them have to be sent inside factory mode.
 */
sealed interface CalibrationOp {
    /** Configuration register the value is written to. */
    val register: Int

    /** Value to write (the unit depends on the register). */
    val rawValue: Int

    /** Zero the current reading while nothing is charging or discharging. */
    data object IdleCurrent : CalibrationOp {
        override val register = JbdProtocol.REG_CALIBRATE_IDLE_CURRENT
        override val rawValue = 0
    }

    /** [amps] is the charge current measured with a clamp meter (positive). */
    data class ChargeCurrent(val amps: Double) : CalibrationOp {
        override val register = JbdProtocol.REG_CALIBRATE_CHARGE_CURRENT
        override val rawValue get() = (amps * CURRENT_UNITS_PER_AMP).roundToInt()
    }

    /** [amps] is the discharge current measured with a clamp meter (positive). */
    data class DischargeCurrent(val amps: Double) : CalibrationOp {
        override val register = JbdProtocol.REG_CALIBRATE_DISCHARGE_CURRENT
        override val rawValue get() = (amps * CURRENT_UNITS_PER_AMP).roundToInt()
    }

    /** [cellIndex] is zero based; [millivolts] is the cell voltage measured with a multimeter. */
    data class CellVoltage(val cellIndex: Int, val millivolts: Int) : CalibrationOp {
        override val register get() = JbdProtocol.REG_CALIBRATE_CELL_VOLTAGE_FIRST + cellIndex
        override val rawValue get() = millivolts
    }

    /** The write frame, to be sent between [JbdProtocol.enterFactoryMode] and [JbdProtocol.exitFactoryMode]. */
    fun frame(): ByteArray = JbdProtocol.writeRegister(register, rawValue)

    companion object {
        /** Current calibration registers take 10 mA units. */
        const val CURRENT_UNITS_PER_AMP = 100.0
    }
}

enum class CalibrationFailure {
    NotConnected,
    NoData,
    InvalidValue,
    NeedsIdle,
    NeedsCharging,
    NeedsDischarging,
    ValueTooFarFromReading,
    FactoryModeRejected,
    WriteRejected,
    SaveFailed,
    Timeout,
}

sealed interface CalibrationResult {
    /**
     * The BMS accepted and saved the calibration. [actual] is what it reports afterwards in the same
     * unit as the request (A or mV), and [matches] says whether that agrees with what was asked.
     */
    data class Applied(val op: CalibrationOp, val expected: Double, val actual: Double?, val matches: Boolean) : CalibrationResult

    data class Failed(val reason: CalibrationFailure) : CalibrationResult
}

/** The safety rules around calibration. Pure functions so they can be tested without a battery. */
object CalibrationRules {
    private const val IDLE_CURRENT_A = 0.5
    private const val MAX_CURRENT_A = 600.0
    private const val MIN_CELL_MV = 1_000
    private const val MAX_CELL_MV = 5_000

    /** A typo guard: a reading and the value typed for it must agree within this factor... */
    private const val MAX_CURRENT_RATIO = 2.5

    /** ...or, for a cell, within this many millivolts. */
    private const val MAX_CELL_DELTA_MV = 300

    private const val CURRENT_TOLERANCE_A = 0.3
    private const val CURRENT_TOLERANCE_FRACTION = 0.10
    private const val IDLE_TOLERANCE_A = 0.15
    private const val CELL_TOLERANCE_MV = 5.0

    /** Returns why [op] must not be run right now, or null when it is safe to proceed. */
    fun precheck(op: CalibrationOp, info: BatteryInfo, cells: List<Double>): CalibrationFailure? = when (op) {
        CalibrationOp.IdleCurrent ->
            if (abs(info.currentAmps) > IDLE_CURRENT_A) CalibrationFailure.NeedsIdle else null

        is CalibrationOp.ChargeCurrent -> when {
            op.amps <= 0.0 || op.amps > MAX_CURRENT_A -> CalibrationFailure.InvalidValue
            info.currentAmps < IDLE_CURRENT_A -> CalibrationFailure.NeedsCharging
            !isPlausible(op.amps, info.currentAmps) -> CalibrationFailure.ValueTooFarFromReading
            else -> null
        }

        is CalibrationOp.DischargeCurrent -> when {
            op.amps <= 0.0 || op.amps > MAX_CURRENT_A -> CalibrationFailure.InvalidValue
            info.currentAmps > -IDLE_CURRENT_A -> CalibrationFailure.NeedsDischarging
            !isPlausible(op.amps, -info.currentAmps) -> CalibrationFailure.ValueTooFarFromReading
            else -> null
        }

        is CalibrationOp.CellVoltage -> when {
            op.cellIndex !in 0 until JbdProtocol.MAX_CALIBRATED_CELLS || op.millivolts !in MIN_CELL_MV..MAX_CELL_MV ->
                CalibrationFailure.InvalidValue
            op.cellIndex >= cells.size -> CalibrationFailure.NoData
            abs(op.millivolts - cells[op.cellIndex] * 1000.0) > MAX_CELL_DELTA_MV -> CalibrationFailure.ValueTooFarFromReading
            else -> null
        }
    }

    /** Compares what the BMS reports after the calibration with what was asked for. */
    fun verify(op: CalibrationOp, info: BatteryInfo, cells: List<Double>): CalibrationResult.Applied = when (op) {
        CalibrationOp.IdleCurrent -> {
            val actual = abs(info.currentAmps)
            CalibrationResult.Applied(op, 0.0, actual, actual <= IDLE_TOLERANCE_A)
        }
        is CalibrationOp.ChargeCurrent -> currentResult(op, op.amps, info.currentAmps)
        is CalibrationOp.DischargeCurrent -> currentResult(op, op.amps, -info.currentAmps)
        is CalibrationOp.CellVoltage -> {
            val actual = cells.getOrNull(op.cellIndex)?.times(1000.0)
            CalibrationResult.Applied(op, op.millivolts.toDouble(), actual, actual != null && abs(actual - op.millivolts) <= CELL_TOLERANCE_MV)
        }
    }

    private fun currentResult(op: CalibrationOp, expected: Double, actual: Double) = CalibrationResult.Applied(
        op, expected, actual,
        matches = actual > 0 && abs(actual - expected) <= max(CURRENT_TOLERANCE_A, expected * CURRENT_TOLERANCE_FRACTION),
    )

    private fun isPlausible(typed: Double, reading: Double): Boolean =
        typed <= reading * MAX_CURRENT_RATIO && typed >= reading / MAX_CURRENT_RATIO
}
