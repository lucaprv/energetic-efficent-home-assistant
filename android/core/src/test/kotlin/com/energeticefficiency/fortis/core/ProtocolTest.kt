package com.energeticefficiency.fortis.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ProtocolTest {
    private fun bytes(hex: String) = hex.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun crcMatchesReferenceFrame() {
        // 01 03 00 00 00 0A -> CRC C5 CD (classic Modbus example)
        assertContentEquals(bytes("c5 cd"), Modbus.crc16(bytes("01 03 00 00 00 0a")))
        assertContentEquals(bytes("01 04 07 d0 00 08 f1 41"), Modbus.buildRtuFrame(1, Modbus.buildReadPdu(4, 2000, 8)))
    }

    @Test
    fun readResponseParsing() {
        val req = Modbus.buildReadPdu(4, 2002, 2)
        assertEquals(listOf(67, 0xFFFF), Modbus.parseResponsePdu(req, bytes("04 04 00 43 ff ff")))
        val ex = assertFailsWith<ModbusExceptionResponse> { Modbus.parseResponsePdu(req, bytes("84 02")) }
        assertEquals(2, ex.code)
    }

    @Test
    fun writePdus() {
        assertContentEquals(bytes("06 09 c4 00 01"), Modbus.buildWritePdu(2500, listOf(1)))
        assertContentEquals(bytes("10 07 d0 00 02 04 00 01 00 02"), Modbus.buildWritePdu(2000, listOf(1, 2)))
    }

    @Test
    fun solarmanRequestFrame() {
        val rtu = Modbus.buildRtuFrame(1, Modbus.buildReadPdu(4, 0, 1))
        val frame = Solarman.buildRequest(2712345678L, 0x12, rtu)
        assertEquals(0xA5, frame[0].toInt() and 0xFF)
        assertEquals(frame.size, Solarman.frameLength(frame.copyOfRange(0, 3)))
        assertEquals(0x45, Solarman.controlCode(frame))
        assertEquals(2712345678L, Solarman.frameSerial(frame))
        Solarman.validate(frame)
        assertContentEquals(rtu, frame.copyOfRange(26, frame.size - 2))
    }

    @Test
    fun solarmanDoubleCrcIsStripped() {
        val rtu = Modbus.buildRtuFrame(1, bytes("04 02 00 2a"))
        val payload = byteArrayOf(2, 1) + ByteArray(12) + rtu + byteArrayOf(0, 0)
        val head = byteArrayOf(0xA5.toByte(), payload.size.toByte(), 0, 0x10, 0x15, 0x07, 0, 1, 2, 3, 4)
        val body = head + payload
        val frame = body + byteArrayOf(Solarman.checksum(body, 1, body.size).toByte(), 0x15)
        assertContentEquals(rtu, Solarman.extractRtu(frame, 7))
    }

    @Test
    fun discoveryReply() {
        assertEquals(DiscoveredLogger("192.168.1.50", "ACCF23AABBCC", 2712345678L), Discovery.parse("192.168.1.50,ACCF23AABBCC,2712345678"))
        assertEquals(null, Discovery.parse("garbage"))
    }
}
