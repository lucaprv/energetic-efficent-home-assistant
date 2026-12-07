package com.energeticefficiency.fortis.core

/**
 * Solarman V5 framing (Wi-Fi / LAN data loggers, TCP port 8899). Port of pyfortis/solarman.py,
 * which follows pysolarman from ha-solarman (MIT, (c) 2024 David Rapan and Contributors).
 */
object Solarman {
    const val START = 0xA5
    const val END = 0x15
    private const val CONTROL_SUFFIX = 0x10
    const val CONTROL_REQUEST = 0x45
    private const val RESPONSE_OFFSET = 0x30
    val UNSOLICITED = setOf(0x41, 0x42, 0x43, 0x47, 0x48) // handshake, data, info, heartbeat, report
    const val HEADER_LEN = 11
    const val TRAILER_LEN = 2
    private const val RESPONSE_PAYLOAD_PREFIX = 14

    fun checksum(data: ByteArray, from: Int, to: Int): Int {
        var sum = 0
        for (i in from until to) sum += data[i].toInt() and 0xFF
        return sum and 0xFF
    }

    private fun le16(v: Int) = byteArrayOf((v and 0xFF).toByte(), (v ushr 8 and 0xFF).toByte())
    private fun le32(v: Long) = ByteArray(4) { ((v ushr (8 * it)) and 0xFF).toByte() }

    private fun header(length: Int, control: Int, sequence: Int, serial: Long) =
        byteArrayOf(START.toByte()) + le16(length) + byteArrayOf(CONTROL_SUFFIX.toByte(), control.toByte()) +
            le16(sequence and 0xFFFF) + le32(serial and 0xFFFFFFFFL)

    private fun finish(frame: ByteArray) =
        frame + byteArrayOf(checksum(frame, 1, frame.size).toByte(), END.toByte())

    /** Wrap a Modbus RTU frame (slave + PDU + CRC) in a V5 request frame. */
    fun buildRequest(serial: Long, sequence: Int, rtuFrame: ByteArray): ByteArray {
        val payload = byteArrayOf(0x02, 0, 0) + ByteArray(12) + rtuFrame
        return finish(header(payload.size, CONTROL_REQUEST, sequence, serial) + payload)
    }

    /** Total frame length from the first three bytes. */
    fun frameLength(head: ByteArray): Int {
        if ((head[0].toInt() and 0xFF) != START) throw ModbusException("Bad Solarman start byte: ${head.hex()}")
        return HEADER_LEN + ((head[1].toInt() and 0xFF) or (head[2].toInt() and 0xFF shl 8)) + TRAILER_LEN
    }

    fun controlCode(frame: ByteArray) = frame[4].toInt() and 0xFF
    fun sequence(frame: ByteArray) = frame[5].toInt() and 0xFF
    fun frameSerial(frame: ByteArray): Long =
        (0 until 4).fold(0L) { acc, i -> acc or ((frame[7 + i].toLong() and 0xFF) shl (8 * i)) }

    fun validate(frame: ByteArray) {
        if (frame.size < HEADER_LEN + TRAILER_LEN || (frame[0].toInt() and 0xFF) != START ||
            (frame.last().toInt() and 0xFF) != END
        ) throw ModbusException("Malformed Solarman frame: ${frame.hex()}")
        if ((frame[frame.size - 2].toInt() and 0xFF) != checksum(frame, 1, frame.size - 2)) {
            throw ModbusException("Invalid Solarman checksum")
        }
    }

    /** Acknowledge an unsolicited logger frame (heartbeat, data, info ...). */
    fun buildAck(frame: ByteArray, nowSeconds: Long = System.currentTimeMillis() / 1000): ByteArray {
        val seq = (frame[5].toInt() and 0xFF) or (frame[6].toInt() and 0xFF shl 8)
        val newSeq = (((seq and 0xFF) + 1) and 0xFF) or (seq and 0xFF00)
        val payload = byteArrayOf(0, 1) + le32(nowSeconds) + ByteArray(4)
        return finish(header(payload.size, controlCode(frame) - RESPONSE_OFFSET, newSeq, frameSerial(frame)) + payload)
    }

    /** Validate a V5 response and return the embedded Modbus RTU frame. */
    fun extractRtu(frame: ByteArray, sequence: Int): ByteArray {
        validate(frame)
        if (controlCode(frame) != CONTROL_REQUEST - RESPONSE_OFFSET) {
            throw ModbusException("Unexpected Solarman control code 0x%02X".format(controlCode(frame)))
        }
        if (sequence(frame) != sequence and 0xFF) throw ModbusException("Solarman sequence mismatch")
        var rtu = frame.copyOfRange(HEADER_LEN + RESPONSE_PAYLOAD_PREFIX, frame.size - TRAILER_LEN)
        if (rtu.size < 5) {
            if (rtu.isNotEmpty() && (rtu[0].toInt() and 0xFF) in 1..6) throw ModbusExceptionResponse(0, rtu[0].toInt())
            throw ModbusException("No Modbus frame in the logger response (can the logger reach the inverter?)")
        }
        // Some loggers append a second, zero CRC ("XX XX 00 00")
        val n = rtu.size
        if (n >= 6 && rtu[n - 1].toInt() == 0 && rtu[n - 2].toInt() == 0 &&
            Modbus.crc16(rtu, 0, n - 4).contentEquals(rtu.copyOfRange(n - 4, n - 2))
        ) rtu = rtu.copyOfRange(0, n - 2)
        return rtu
    }
}
