package com.energeticefficiency.fortis.core

/**
 * Minimal Modbus PDU / RTU / TCP framing (port of pyfortis/modbus.py).
 * Only the function codes used by Afore inverters: 0x03, 0x04, 0x06, 0x10.
 */
object Modbus {
    const val READ_HOLDING = 0x03
    const val READ_INPUT = 0x04
    const val WRITE_SINGLE = 0x06
    const val WRITE_MULTIPLE = 0x10
    const val MAX_READ_COUNT = 125

    private val EXCEPTION_NAMES = mapOf(
        0x01 to "Illegal function",
        0x02 to "Illegal data address",
        0x03 to "Illegal data value",
        0x04 to "Slave device failure",
        0x05 to "Acknowledge",
        0x06 to "Slave device busy",
        0x08 to "Memory parity error",
        0x0A to "Gateway path unavailable",
        0x0B to "Gateway target device failed to respond",
    )

    fun exceptionName(code: Int): String = EXCEPTION_NAMES[code] ?: "Unknown"

    private val CRC_TABLE = IntArray(256) { i ->
        var crc = i
        repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
        crc
    }

    /** Modbus CRC16, returned little endian as transmitted on the wire. */
    fun crc16(data: ByteArray, from: Int = 0, to: Int = data.size): ByteArray {
        var crc = 0xFFFF
        for (i in from until to) crc = (crc ushr 8) xor CRC_TABLE[(crc xor data[i].toInt()) and 0xFF]
        return byteArrayOf((crc and 0xFF).toByte(), (crc ushr 8 and 0xFF).toByte())
    }

    fun buildReadPdu(function: Int, address: Int, count: Int): ByteArray {
        require(function == READ_HOLDING || function == READ_INPUT) { "Unsupported read function $function" }
        require(count in 1..MAX_READ_COUNT) { "Invalid register count $count" }
        return byteArrayOf(function.toByte()) + u16(address) + u16(count)
    }

    fun buildWritePdu(address: Int, values: List<Int>, function: Int? = null): ByteArray {
        require(values.isNotEmpty()) { "Nothing to write" }
        val fn = function ?: if (values.size == 1) WRITE_SINGLE else WRITE_MULTIPLE
        return when (fn) {
            WRITE_SINGLE -> {
                require(values.size == 1)
                byteArrayOf(WRITE_SINGLE.toByte()) + u16(address) + u16(values[0])
            }
            WRITE_MULTIPLE -> {
                var out = byteArrayOf(WRITE_MULTIPLE.toByte()) + u16(address) + u16(values.size) +
                    byteArrayOf((values.size * 2).toByte())
                for (v in values) out += u16(v)
                out
            }
            else -> throw IllegalArgumentException("Unsupported write function $fn")
        }
    }

    /** Validate a response PDU against its request and return the register values. */
    fun parseResponsePdu(request: ByteArray, response: ByteArray): List<Int> {
        if (response.isEmpty()) throw ModbusException("Empty response")
        val function = request[0].toInt() and 0xFF
        val got = response[0].toInt() and 0xFF
        if (got == function or 0x80) {
            throw ModbusExceptionResponse(function, if (response.size > 1) response[1].toInt() and 0xFF else 0)
        }
        if (got != function) throw ModbusException("Unexpected function 0x%02X (expected 0x%02X)".format(got, function))
        return when (function) {
            READ_HOLDING, READ_INPUT -> {
                val count = readU16(request, 3)
                val byteCount = response[1].toInt() and 0xFF
                if (byteCount != count * 2 || response.size < 2 + byteCount) {
                    throw ModbusException("Unexpected byte count $byteCount for $count registers")
                }
                List(count) { readU16(response, 2 + it * 2) }
            }
            WRITE_SINGLE, WRITE_MULTIPLE -> {
                if (!response.copyOfRange(1, 5).contentEquals(request.copyOfRange(1, 5))) {
                    throw ModbusException("Write echo mismatch")
                }
                emptyList()
            }
            else -> throw ModbusException("Unsupported function $function")
        }
    }

    /** Total PDU length from its first two bytes (function, first data byte); null if unknown. */
    fun expectedResponseLength(function: Int, firstByte: Int): Int? = when {
        function and 0x80 != 0 -> 2
        function == READ_HOLDING || function == READ_INPUT -> 2 + firstByte
        function == WRITE_SINGLE || function == WRITE_MULTIPLE -> 5
        else -> null
    }

    fun buildRtuFrame(slave: Int, pdu: ByteArray): ByteArray {
        val adu = byteArrayOf(slave.toByte()) + pdu
        return adu + crc16(adu)
    }

    /** Validate an RTU frame and return its PDU. */
    fun parseRtuFrame(slave: Int, frame: ByteArray): ByteArray {
        if (frame.size < 5) throw ModbusException("RTU frame too short: ${frame.hex()}")
        if (!crc16(frame, 0, frame.size - 2).contentEquals(frame.copyOfRange(frame.size - 2, frame.size))) {
            throw ModbusException("RTU CRC mismatch: ${frame.hex()}")
        }
        if ((frame[0].toInt() and 0xFF) != slave) throw ModbusException("RTU slave mismatch ${frame[0]} != $slave")
        return frame.copyOfRange(1, frame.size - 2)
    }

    fun buildTcpFrame(transaction: Int, unit: Int, pdu: ByteArray): ByteArray =
        u16(transaction) + u16(0) + u16(pdu.size + 1) + byteArrayOf(unit.toByte()) + pdu

    internal fun u16(v: Int) = byteArrayOf((v ushr 8 and 0xFF).toByte(), (v and 0xFF).toByte())
    internal fun readU16(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF shl 8) or (b[at + 1].toInt() and 0xFF)
}

open class ModbusException(message: String) : java.io.IOException(message)

/** The device answered with a Modbus exception: retrying will not help. */
class ModbusExceptionResponse(val function: Int, val code: Int) :
    ModbusException("Modbus exception 0x%02X (%s) for function 0x%02X".format(code, Modbus.exceptionName(code), function))

fun ByteArray.hex(): String = joinToString(" ") { "%02x".format(it) }
