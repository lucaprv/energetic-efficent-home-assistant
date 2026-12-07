package com.energeticefficiency.fortis.core

import java.io.IOException

data class Identity(
    val serial: String? = null,
    val modelName: String? = null,
    val inverterType: Int? = null,
    val ratedPower: Long? = null,
    val protocolVersion: String? = null,
    val firmware: Map<String, String> = emptyMap(),
    val raw: Map<String, Any?> = emptyMap(),
) {
    val kind: String
        get() = when (val t = inverterType) {
            null -> "sconosciuto"
            in 0..99 -> "monofase on-grid"
            in 100..199 -> "trifase on-grid"
            in 200..299 -> "ibrido monofase"
            in 300..399 -> "ibrido trifase"
            else -> "sconosciuto ($t)"
        }

    companion object {
        /** Afore stores versions as XXX.XX in a U16 (e.g. 10203 -> 102.03). */
        fun version(value: Any?): String? {
            val v = (value as? Number)?.toInt() ?: return null
            if (v == 0 || v == 0xFFFF) return null
            return "%d.%02d".format(v / 100, v % 100)
        }
    }
}

/** Anything the app can read inverter values from: the inverter itself, Home Assistant, the demo. */
interface InverterSource {
    val identity: Identity?
    suspend fun identify(): Identity
    suspend fun poll(force: Boolean = false): Map<String, Any?>
    fun typeMatches(): Boolean?
    suspend fun close()
}

/** Reads and writes registers described by a [Profile]. Port of pyfortis/client.py. */
class FortisClient(
    val transport: Transport,
    val profile: Profile = Profile.loadResource(),
    /** false = skip every writable item (read-only monitoring). */
    val controls: Boolean = false,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : InverterSource {
    override var identity: Identity? = null
        private set
    val data: MutableMap<String, Any?> = linkedMapOf()
    val items: List<Item> = profile.items.filter { controls || !it.writable }
    private val blocks = profile.plan(items.filter { it.platform != Platform.BUTTON })
    private val lastRead = mutableMapOf<Int, Long>()
    private val unsupported = mutableSetOf<String>()

    override suspend fun close() = transport.close()

    suspend fun readRegisters(code: Int, address: Int, count: Int): List<Int> {
        val req = Modbus.buildReadPdu(code, address, count)
        return Modbus.parseResponsePdu(req, transport.execute(req))
    }

    suspend fun writeRegisters(address: Int, values: List<Int>, code: Int? = null) {
        val req = Modbus.buildWritePdu(address, values, code)
        Modbus.parseResponsePdu(req, transport.execute(req))
    }

    private suspend fun readItems(code: Int, items: List<Item>): Map<String, Any?> {
        val start = items.minOf { it.address }
        val end = items.maxOf { it.end }
        val regs = readRegisters(code, start, end - start)
        return items.associate { it.key to it.decode(regs.subList(it.address - start, it.end - start)) }
    }

    private suspend fun readBlock(block: Block): Map<String, Any?> = try {
        readItems(block.code, block.items)
    } catch (e: ModbusExceptionResponse) {
        if (block.items.size == 1) throw e
        // Some firmwares reject reads touching unimplemented registers: fall back to one read per item
        val values = mutableMapOf<String, Any?>()
        for (item in block.items) {
            if (item.key in unsupported) continue
            try {
                values += readItems(block.code, listOf(item))
            } catch (_: ModbusExceptionResponse) {
                unsupported += item.key
            }
        }
        values
    }

    /** Read model, type, rated power, serial and firmware versions. */
    override suspend fun identify(): Identity {
        val idItems = profile.identity.values.toList()
        val values = mutableMapOf<String, Any?>()
        for (code in idItems.map { it.code }.toSortedSet()) values += readItems(code, idItems.filter { it.code == code })
        val firmware = linkedMapOf<String, String>()
        for (k in listOf("master", "slave", "hmi", "hardware")) Identity.version(values["${k}_version"])?.let { firmware[k] = it }
        return Identity(
            serial = values["serial_number"] as? String,
            modelName = values["inverter_name"] as? String,
            inverterType = (values["inverter_type"] as? Number)?.toInt(),
            ratedPower = (values["rated_power"] as? Number)?.toLong(),
            protocolVersion = Identity.version(values["protocol_version"]),
            firmware = firmware,
            raw = values,
        ).also { identity = it }
    }

    /** True if the inverter type matches the profile (e.g. 200-299 for single phase hybrids). */
    override fun typeMatches(): Boolean? {
        val t = identity?.inverterType ?: return null
        return profile.inverterTypes?.contains(t) ?: true
    }

    /** Read every block whose interval has elapsed and return all known values. */
    override suspend fun poll(force: Boolean): Map<String, Any?> {
        val now = clock()
        val errors = mutableListOf<IOException>()
        var ok = 0
        for ((index, block) in blocks.withIndex()) {
            val last = lastRead[index]
            if (!force && last != null && now - last < (block.interval - 1) * 1000L) continue
            try {
                data += readBlock(block)
                lastRead[index] = now
                ok++
            } catch (e: IOException) {
                errors += e
            }
        }
        if (errors.isNotEmpty() && ok == 0) throw errors.first()
        return data.toMap()
    }

    /** Write a writable item and return the value read back. */
    suspend fun write(key: String, value: Any): Any? {
        val item = profile.byKey[key] ?: throw IllegalArgumentException("Unknown item $key")
        require(item.writable && controls) { "$key is read-only" }
        if (item.platform == Platform.NUMBER) {
            val limit = when (val m = item.max) {
                "rated_power" -> identity?.ratedPower?.toDouble()
                is Double -> m
                else -> null
            }
            val v = (value as Number).toDouble()
            require((item.min == null || v >= item.min) && (limit == null || v <= limit)) {
                "$key: $value outside [${item.min}, $limit]"
            }
        }
        val current = if (item.bit != null) readRegisters(item.code, item.address, item.count) else null
        writeRegisters(item.address, item.encode(value, current), item.writeCode)
        if (item.platform == Platform.BUTTON) return null
        val back = readItems(item.code, listOf(item))
        data += back
        return back[key]
    }
}
