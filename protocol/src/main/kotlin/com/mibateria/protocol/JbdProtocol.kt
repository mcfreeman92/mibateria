package com.mibateria.protocol

/**
 * Frame builders for the JBD / Xiaoxiang "smart BMS" serial protocol, as carried over BLE
 * (service 0xFF00: notify 0xFF01, write 0xFF02).
 *
 * Request : DD A5 <cmd> 00 <chk hi> <chk lo> 77            (read)
 *           DD 5A <cmd> <len> <data...> <chk hi> <chk lo> 77  (write)
 * Response: DD <cmd> <status> <len> <data...> <chk hi> <chk lo> 77
 *
 * The checksum is 0x10000 minus the sum of every byte between the start byte + read/write
 * marker (requests) or the command byte (responses) and the checksum itself.
 */
object JbdProtocol {
    const val START = 0xDD
    const val END = 0x77
    const val READ = 0xA5
    const val WRITE = 0x5A

    const val CMD_BASIC_INFO = 0x03
    const val CMD_CELL_VOLTAGES = 0x04
    const val CMD_HARDWARE_VERSION = 0x05
    const val CMD_MOS_CONTROL = 0xE1

    // Factory mode and calibration registers (community register map of the JBD protocol).
    const val REG_ENTER_FACTORY_MODE = 0x00
    const val REG_EXIT_FACTORY_MODE = 0x01
    const val REG_CALIBRATE_IDLE_CURRENT = 0xAD
    const val REG_CALIBRATE_CHARGE_CURRENT = 0xAE
    const val REG_CALIBRATE_DISCHARGE_CURRENT = 0xAF
    const val REG_CALIBRATE_CELL_VOLTAGE_FIRST = 0xB0
    const val MAX_CALIBRATED_CELLS = 32

    fun readRequest(command: Int): ByteArray {
        val chk = checksum(intArrayOf(command, 0))
        return bytesOf(START, READ, command, 0, chk shr 8, chk, END)
    }

    fun writeRequest(command: Int, data: ByteArray): ByteArray {
        val summed = IntArray(data.size + 2)
        summed[0] = command
        summed[1] = data.size
        for (i in data.indices) summed[i + 2] = data[i].toInt() and 0xFF
        val chk = checksum(summed)
        return bytesOf(START, WRITE, command, data.size) + data + bytesOf(chk shr 8, chk, END)
    }

    /** Switches the charge / discharge MOSFETs. `true` means the FET is allowed to conduct. */
    fun mosControl(chargeEnabled: Boolean, dischargeEnabled: Boolean): ByteArray {
        var mask = 0
        if (!chargeEnabled) mask = mask or 0x01
        if (!dischargeEnabled) mask = mask or 0x02
        return writeRequest(CMD_MOS_CONTROL, bytesOf(0x00, mask))
    }

    /** Unlocks the configuration registers. Must be followed by [exitFactoryMode]. */
    fun enterFactoryMode(): ByteArray = writeRequest(REG_ENTER_FACTORY_MODE, bytesOf(0x56, 0x78))

    /** Leaves factory mode; [save] persists the changes to EEPROM (and resets the error counters). */
    fun exitFactoryMode(save: Boolean): ByteArray =
        writeRequest(REG_EXIT_FACTORY_MODE, if (save) bytesOf(0x28, 0x28) else bytesOf(0x00, 0x00))

    /** Writes a 16-bit big-endian value to a configuration register. */
    fun writeRegister(register: Int, value: Int): ByteArray {
        require(value in 0..0xFFFF) { "value out of range: $value" }
        return writeRequest(register, bytesOf(value shr 8, value))
    }

    internal fun checksum(values: IntArray): Int = (0x10000 - values.sum()) and 0xFFFF

    internal fun bytesOf(vararg values: Int): ByteArray =
        ByteArray(values.size) { values[it].toByte() }
}
