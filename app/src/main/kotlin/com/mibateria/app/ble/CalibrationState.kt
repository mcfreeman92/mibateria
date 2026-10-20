package com.mibateria.app.ble

import com.mibateria.protocol.CalibrationOp
import com.mibateria.protocol.CalibrationResult

/** Progress of the calibration the user started; lives in the hub so it survives a screen rotation. */
sealed interface CalibrationState {
    data object Idle : CalibrationState
    data class Running(val op: CalibrationOp) : CalibrationState
    data class Finished(val result: CalibrationResult) : CalibrationState
}
