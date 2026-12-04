package com.mibateria.protocol

/** A validated response frame. [status] 0x00 means the BMS accepted the command. */
class JbdFrame(val command: Int, val status: Int, val data: ByteArray) {
    val isOk: Boolean get() = status == 0x00
}

/**
 * Re-assembles response frames from BLE notifications. A frame is usually larger than one
 * notification (20 bytes with the default MTU), so chunks are accumulated until a complete,
 * checksum-valid frame is found. Garbage between frames is skipped.
 */
class JbdFrameAssembler {
    private var buffer = ByteArray(0)

    fun reset() {
        buffer = ByteArray(0)
    }

    fun feed(chunk: ByteArray): List<JbdFrame> {
        buffer += chunk
        val frames = mutableListOf<JbdFrame>()
        while (true) {
            val start = buffer.indexOfFirst { (it.toInt() and 0xFF) == JbdProtocol.START }
            if (start < 0) {
                buffer = ByteArray(0)
                break
            }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < HEADER_SIZE) break

            val length = buffer[3].toInt() and 0xFF
            val total = HEADER_SIZE + length + TRAILER_SIZE
            if (buffer.size < total) {
                if (buffer.size > MAX_BUFFER) dropFirstByte() else break
                continue
            }
            val frame = parseAt(length, total)
            if (frame == null) {
                dropFirstByte()
            } else {
                frames += frame
                buffer = buffer.copyOfRange(total, buffer.size)
            }
        }
        return frames
    }

    private fun parseAt(length: Int, total: Int): JbdFrame? {
        if ((buffer[total - 1].toInt() and 0xFF) != JbdProtocol.END) return null
        val summed = IntArray(length + 2)
        summed[0] = buffer[2].toInt() and 0xFF // status
        summed[1] = length
        for (i in 0 until length) summed[i + 2] = buffer[HEADER_SIZE + i].toInt() and 0xFF
        val expected = JbdProtocol.checksum(summed)
        val received = ((buffer[total - 3].toInt() and 0xFF) shl 8) or (buffer[total - 2].toInt() and 0xFF)
        if (expected != received) return null
        return JbdFrame(
            command = buffer[1].toInt() and 0xFF,
            status = buffer[2].toInt() and 0xFF,
            data = buffer.copyOfRange(HEADER_SIZE, HEADER_SIZE + length),
        )
    }

    private fun dropFirstByte() {
        buffer = buffer.copyOfRange(1, buffer.size)
    }

    private companion object {
        const val HEADER_SIZE = 4 // start, command, status, length
        const val TRAILER_SIZE = 3 // checksum hi, checksum lo, end
        const val MAX_BUFFER = 512
    }
}
