package com.energeticefficiency.fortis.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.random.Random

enum class TransportKind(val defaultPort: Int) {
    /** Solarman Wi-Fi/LAN data logger, V5 protocol (needs the logger serial number). */
    SOLARMAN(8899),

    /** RS485-to-Ethernet/Wi-Fi gateway in Modbus TCP mode. */
    MODBUS_TCP(502),

    /** Transparent RS485-to-Ethernet/Wi-Fi adapter (raw Modbus RTU over a TCP socket). */
    RTU_OVER_TCP(8899),
}

/** Where the app reads the data from. */
enum class DataSource {
    /** Directly from the inverter on the local network (logger / RS485 adapter). */
    LOCAL,

    /** Through Home Assistant (REST API), also from outside the home. */
    HOME_ASSISTANT,

    /** Local when reachable, otherwise Home Assistant. */
    AUTO,
}

data class ConnectionConfig(
    val kind: TransportKind = TransportKind.SOLARMAN,
    val host: String = "",
    val port: Int = kind.defaultPort,
    val loggerSerial: Long = 0,
    val slave: Int = 1,
    val timeoutMs: Int = 5000,
    val retries: Int = 2,
    /** Demo mode: no network, a simulated inverter with realistic data. */
    val demo: Boolean = false,
    /** Home Assistant base URL, e.g. https://casa.duckdns.org:8123 or the Nabu Casa address. */
    val haUrl: String = "",
    /** Home Assistant long-lived access token. */
    val haToken: String = "",
    val source: DataSource = DataSource.LOCAL,
) {
    val usesLocal get() = !demo && source != DataSource.HOME_ASSISTANT
    val usesHomeAssistant get() = !demo && source != DataSource.LOCAL
}

/** Exchanges one Modbus PDU at a time with the inverter over a TCP socket. */
abstract class Transport(protected val config: ConnectionConfig) {
    private val mutex = Mutex()
    private var socket: Socket? = null
    protected lateinit var input: InputStream
    protected lateinit var output: OutputStream

    val name: String get() = "${config.host}:${config.port}"
    val slave: Int get() = config.slave

    protected abstract fun exchange(pdu: ByteArray): ByteArray

    private fun connect() {
        if (socket?.isConnected == true && socket?.isClosed == false) return
        val s = Socket()
        s.connect(InetSocketAddress(config.host, config.port), config.timeoutMs)
        s.soTimeout = config.timeoutMs
        s.tcpNoDelay = true
        socket = s
        input = s.getInputStream().buffered()
        output = s.getOutputStream()
    }

    open fun closeNow() {
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        socket = null
    }

    open suspend fun close() = mutex.withLock { withContext(Dispatchers.IO) { closeNow() } }

    /** Send a PDU and return the response PDU, reconnecting and retrying on I/O errors. */
    open suspend fun execute(pdu: ByteArray): ByteArray = mutex.withLock {
        var last: IOException? = null
        for (attempt in 0..config.retries) {
            try {
                return@withLock withContext(Dispatchers.IO) {
                    connect()
                    exchange(pdu)
                }
            } catch (e: ModbusExceptionResponse) {
                throw e
            } catch (e: IOException) {
                last = e
                withContext(Dispatchers.IO) { closeNow() }
                if (attempt < config.retries) delay(500L * (attempt + 1))
            }
        }
        throw last ?: IOException("No response")
    }

    protected fun readExactly(n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) throw EOFException("Connection closed by ${name}")
            off += r
        }
        return buf
    }

    protected fun drainInput() {
        while (input.available() > 0) input.skip(input.available().toLong())
    }

    protected fun write(data: ByteArray) {
        output.write(data)
        output.flush()
    }

    /** Read one Modbus RTU response frame from the stream. */
    protected fun readRtuFrame(): ByteArray {
        val head = readExactly(3)
        val length = Modbus.expectedResponseLength(head[1].toInt() and 0xFF, head[2].toInt() and 0xFF)
            ?: throw ModbusException("Unknown function in response: ${head.hex()}")
        return head + readExactly(1 + length + 2 - 3)
    }

    companion object {
        fun create(config: ConnectionConfig): Transport = if (config.demo) DemoTransport(config) else when (config.kind) {
            TransportKind.SOLARMAN -> SolarmanV5Transport(config)
            TransportKind.MODBUS_TCP -> ModbusTcpTransport(config)
            TransportKind.RTU_OVER_TCP -> RtuOverTcpTransport(config)
        }
    }
}

class SolarmanV5Transport(config: ConnectionConfig) : Transport(config) {
    private var sequence = Random.nextInt(1, 0xFE)

    private fun readFrame(): ByteArray {
        var head = readExactly(3)
        while ((head[0].toInt() and 0xFF) != Solarman.START) head = head.copyOfRange(1, 3) + readExactly(1)
        return head + readExactly(Solarman.frameLength(head) - 3)
    }

    override fun exchange(pdu: ByteArray): ByteArray {
        sequence = ((sequence + 1) and 0xFF).let { if (it == 0) 1 else it }
        val seq = sequence
        write(Solarman.buildRequest(config.loggerSerial, seq, Modbus.buildRtuFrame(config.slave, pdu)))
        while (true) {
            val frame = readFrame()
            val code = Solarman.controlCode(frame)
            if (code in Solarman.UNSOLICITED) {
                write(Solarman.buildAck(frame))
                continue
            }
            if (Solarman.sequence(frame) != seq) continue // stale answer
            val serial = Solarman.frameSerial(frame)
            if (serial != config.loggerSerial) {
                throw ModbusException("Logger answered with serial $serial, configured ${config.loggerSerial}")
            }
            return Modbus.parseRtuFrame(config.slave, Solarman.extractRtu(frame, seq))
        }
    }
}

class ModbusTcpTransport(config: ConnectionConfig) : Transport(config) {
    private var transaction = Random.nextInt(0, 0xFFFF)

    override fun exchange(pdu: ByteArray): ByteArray {
        transaction = (transaction + 1) and 0xFFFF
        write(Modbus.buildTcpFrame(transaction, config.slave, pdu))
        while (true) {
            val header = readExactly(7)
            val tid = Modbus.readU16(header, 0)
            if (Modbus.readU16(header, 2) != 0) throw ModbusException("Unexpected MBAP protocol id")
            val length = Modbus.readU16(header, 4)
            val body = readExactly(length - 1)
            if (tid == transaction) return body
        }
    }
}

class RtuOverTcpTransport(config: ConnectionConfig) : Transport(config) {
    override fun exchange(pdu: ByteArray): ByteArray {
        drainInput() // late bytes of a previous answer
        write(Modbus.buildRtuFrame(config.slave, pdu))
        return Modbus.parseRtuFrame(config.slave, readRtuFrame())
    }
}
