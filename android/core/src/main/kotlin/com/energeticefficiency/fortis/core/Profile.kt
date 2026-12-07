package com.energeticefficiency.fortis.core

import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.schema.CoreSchema
import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalTime
import kotlin.math.max

/**
 * YAML register profiles: the same files the Home Assistant integration uses
 * (custom_components/fortis/profiles). Port of pyfortis/profile.py.
 */
enum class Platform { SENSOR, BINARY_SENSOR, SELECT, NUMBER, SWITCH, TIME, BUTTON;
    val writable get() = this in setOf(SELECT, NUMBER, SWITCH, TIME, BUTTON)
}

private val TYPE_SIZES = mapOf("u16" to 1, "s16" to 1, "u32" to 2, "s32" to 2, "hm" to 1)
private val TYPES = TYPE_SIZES.keys + setOf("ascii", "faults")

data class Item(
    val key: String,
    val name: String,
    val address: Int,
    val type: String = "u16",
    val code: Int = Modbus.READ_INPUT,
    val count: Int = 1,
    val scale: Double = 1.0,
    val precision: Int? = null,
    val unit: String? = null,
    val deviceClass: String? = null,
    val stateClass: String? = null,
    val entityCategory: String? = null,
    val icon: String? = null,
    val platform: Platform = Platform.SENSOR,
    val enabled: Boolean = true,
    val interval: Int = 10,
    val lookup: Map<Int, String> = emptyMap(),
    val bit: Int? = null,
    val on: Int? = null,
    val off: Int? = null,
    val press: Int? = null,
    val min: Double? = null,
    val max: Any? = null, // Double or "rated_power"
    val step: Double? = null,
    val writeCode: Int? = null,
    val description: String? = null,
    val group: String = "",
) {
    val writable get() = platform.writable
    val end get() = address + count
    val signed get() = type == "s16" || type == "s32"

    /**
     * Turn raw registers into a value: Double (scaled), Long, String (lookup/ascii), Boolean (bit/switch),
     * LocalTime (hm), List<String> (faults) or null.
     */
    fun decode(regs: List<Int>): Any? {
        when (type) {
            "ascii" -> {
                val bytes = regs.flatMap { listOf((it ushr 8).toByte(), (it and 0xFF).toByte()) }
                    .filter { it.toInt() != 0 }.toByteArray()
                return String(bytes, Charsets.US_ASCII).trim().ifEmpty { null }
            }
            "faults" -> return Faults.decode(address, regs)
        }
        var raw = combine(regs)
        if (type == "hm") {
            val h = (raw ushr 8).toInt()
            val m = (raw and 0xFF).toInt()
            return if (h < 24 && m < 60) LocalTime.of(h, m) else null
        }
        if (bit != null) return (raw ushr bit) and 1L == 1L
        if (signed) {
            val bits = 16 * regs.size
            if (raw >= 1L shl (bits - 1)) raw -= 1L shl bits
        }
        if (platform == Platform.SWITCH && on != null) return raw == on.toLong()
        if (lookup.isNotEmpty()) return lookup[raw.toInt()] ?: "Unknown ($raw)"
        if (scale != 1.0) {
            val digits = precision ?: digits(scale)
            return BigDecimal(raw).multiply(BigDecimal.valueOf(scale)).setScale(digits, RoundingMode.HALF_EVEN).toDouble()
        }
        return raw
    }

    /** Turn a value into raw registers to write. [current] is needed for bit items. */
    fun encode(value: Any, current: List<Int>? = null): List<Int> {
        var raw: Long = when {
            type == "hm" -> {
                val t = if (value is String) LocalTime.parse(value) else value as LocalTime
                (t.hour.toLong() shl 8) or t.minute.toLong()
            }
            platform == Platform.BUTTON -> (press ?: 1).toLong()
            bit != null -> {
                val cur = combine(current ?: error("$key: current value required to change a single bit"))
                if (value as Boolean) cur or (1L shl bit) else cur and (1L shl bit).inv()
            }
            platform == Platform.SWITCH && on != null -> (if (value as Boolean) on else off!!).toLong()
            lookup.isNotEmpty() -> if (value is String) {
                lookup.entries.firstOrNull { it.value == value }?.key?.toLong()
                    ?: throw IllegalArgumentException("$key: invalid option $value")
            } else (value as Number).toLong()
            else -> Math.round((value as Number).toDouble() / scale)
        }
        val bits = 16 * count
        if (raw < 0) {
            require(signed) { "$key: negative value for unsigned register" }
            raw += 1L shl bits
        }
        require(raw in 0 until (1L shl bits)) { "$key: value $value out of range" }
        return if (count == 2) listOf((raw ushr 16 and 0xFFFF).toInt(), (raw and 0xFFFF).toInt()) else listOf(raw.toInt())
    }

    val options: List<String> get() = lookup.values.distinct()

    companion object {
        /** Afore: high word first. */
        fun combine(regs: List<Int>): Long = regs.fold(0L) { acc, r -> (acc shl 16) or (r.toLong() and 0xFFFF) }

        private fun digits(scale: Double): Int {
            val text = "%.6f".format(java.util.Locale.ROOT, scale).trimEnd('0')
            return if ('.' in text) text.substringAfter('.').length else 0
        }
    }
}

data class Block(val code: Int, val address: Int, var count: Int, val interval: Int, val items: MutableList<Item>)

class ProfileException(message: String) : IllegalArgumentException(message)

data class Profile(
    val name: String,
    val manufacturer: String,
    val model: String,
    val inverterTypes: IntRange?,
    val items: List<Item>,
    val identity: Map<String, Item>,
    val maxGap: Int = 16,
    val maxSize: Int = 100,
) {
    val byKey: Map<String, Item> = items.associateBy { it.key }

    /** Group items into as few contiguous reads as possible. */
    fun plan(selected: List<Item> = items): List<Block> {
        val blocks = mutableListOf<Block>()
        val groups = selected.groupBy { it.code to it.interval }.toSortedMap(compareBy({ it.first }, { it.second }))
        for ((key, group) in groups) {
            var current: Block? = null
            for (item in group.sortedBy { it.address }) {
                val c = current
                if (c != null && item.address - (c.address + c.count) <= maxGap &&
                    max(item.end, c.address + c.count) - c.address <= maxSize
                ) {
                    c.count = max(c.count, item.end - c.address)
                    c.items += item
                    continue
                }
                current = Block(key.first, item.address, item.count, key.second, mutableListOf(item)).also { blocks += it }
            }
        }
        return blocks
    }

    companion object {
        const val DEFAULT = "afore_hybrid_1p.yaml"

        /** Load a profile bundled as a resource (copied from the integration at build time). */
        fun loadResource(name: String = DEFAULT): Profile {
            val stream = Profile::class.java.getResourceAsStream("/fortis/profiles/$name")
                ?: throw ProfileException("Profile $name not found")
            return stream.use { parse(it, name) }
        }

        fun parse(stream: InputStream, name: String = "profile"): Profile {
            val settings = LoadSettings.builder().setSchema(CoreSchema()).build()
            @Suppress("UNCHECKED_CAST")
            val data = Load(settings).loadFromInputStream(stream) as Map<String, Any?>
            return parse(data, name)
        }

        @Suppress("UNCHECKED_CAST")
        fun parse(data: Map<String, Any?>, name: String): Profile {
            val info = data["info"] as? Map<String, Any?> ?: emptyMap()
            val defaults = data["defaults"] as? Map<String, Any?> ?: emptyMap()
            val items = mutableListOf<Item>()
            for (group in data["groups"] as? List<Map<String, Any?>> ?: emptyList()) {
                for (raw in group["items"] as? List<Map<String, Any?>> ?: emptyList()) {
                    items += parseItem(raw, group, defaults)
                }
            }
            val dup = items.groupBy { it.key }.filter { it.value.size > 1 }.keys
            if (dup.isNotEmpty()) throw ProfileException("Duplicate keys: $dup")
            val identity = (data["identity"] as? List<Map<String, Any?>> ?: emptyList())
                .associate { it["key"].toString() to parseItem(it, emptyMap(), mapOf("interval" to 0)) }
            for (item in items) {
                if (item.count > Modbus.MAX_READ_COUNT) throw ProfileException("${item.key}: too many registers")
                if (item.platform == Platform.SWITCH && item.bit == null && item.on == null) {
                    throw ProfileException("${item.key}: switch needs 'bit' or 'value_on'/'value_off'")
                }
                if (item.platform == Platform.SELECT && item.lookup.isEmpty()) {
                    throw ProfileException("${item.key}: select needs 'lookup'")
                }
            }
            val types = info["inverter_types"] as? List<*>
            return Profile(
                name = name,
                manufacturer = info["manufacturer"]?.toString() ?: "Unknown",
                model = info["model"]?.toString() ?: name,
                inverterTypes = types?.let { int(it[0]!!)..int(it[1]!!) },
                items = items,
                identity = identity,
                maxGap = info["max_gap"]?.let(::int) ?: 16,
                maxSize = info["max_size"]?.let(::int) ?: 100,
            )
        }

        private fun int(v: Any): Int = when (v) {
            is Number -> v.toInt()
            is String -> if (v.startsWith("0x", true)) v.substring(2).toInt(16) else v.toInt()
            else -> throw ProfileException("Not an integer: $v")
        }

        private fun dbl(v: Any?): Double? = (v as? Number)?.toDouble()

        private fun parseItem(raw: Map<String, Any?>, group: Map<String, Any?>, defaults: Map<String, Any?>): Item {
            val m = defaults + group.filterKeys { it != "items" && it != "name" } + raw
            for (req in listOf("key", "name", "address")) if (req !in raw && req !in m) throw ProfileException("Item $raw is missing $req")
            val key = m["key"].toString()
            val kind = m["type"]?.toString() ?: "u16"
            if (kind !in TYPES) throw ProfileException("$key: unknown type $kind")
            val count = m["count"]?.let(::int) ?: TYPE_SIZES[kind] ?: throw ProfileException("$key: type $kind needs 'count'")
            val platform = try {
                Platform.valueOf((m["platform"]?.toString() ?: "sensor").uppercase())
            } catch (e: IllegalArgumentException) {
                throw ProfileException("$key: unknown platform ${m["platform"]}")
            }
            val code = if (platform.writable) Modbus.READ_HOLDING else m["code"]?.let(::int) ?: Modbus.READ_INPUT
            val writeCode = m["write_code"]?.let(::int)
                ?: if (platform.writable) (if (count == 1) Modbus.WRITE_SINGLE else Modbus.WRITE_MULTIPLE) else null
            val lookup = (m["lookup"] as? Map<Any?, Any?>)?.entries?.associate { int(it.key!!) to it.value.toString() } ?: emptyMap()
            return Item(
                key = key,
                name = raw["name"]?.toString() ?: key,
                address = int(m["address"]!!),
                type = kind,
                code = code,
                count = count,
                scale = dbl(m["scale"]) ?: 1.0,
                precision = (m["precision"] as? Number)?.toInt(),
                unit = m["unit"]?.toString(),
                deviceClass = m["device_class"]?.toString(),
                stateClass = m["state_class"]?.toString(),
                entityCategory = m["entity_category"]?.toString(),
                icon = m["icon"]?.toString(),
                platform = platform,
                enabled = m["enabled"] as? Boolean ?: true,
                interval = m["interval"]?.let(::int) ?: 10,
                lookup = lookup,
                bit = m["bit"]?.let(::int),
                on = m["value_on"]?.let(::int),
                off = m["value_off"]?.let(::int),
                press = m["press"]?.let(::int),
                min = dbl(m["min"]),
                max = m["max"]?.let { dbl(it) ?: it.toString() },
                step = dbl(m["step"]),
                writeCode = writeCode,
                description = m["description"]?.toString(),
                group = group["name"]?.toString() ?: "",
            )
        }
    }
}

/** Afore fault / alarm bit table (input registers 3000-3027, 14 U32 words, high word first). */
object Faults {
    private val table: Map<Int, Map<Int, Pair<String, String>>> by lazy {
        val out = mutableMapOf<Int, MutableMap<Int, Pair<String, String>>>()
        Faults::class.java.getResourceAsStream("/fortis/faults.tsv")!!.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isBlank() || line.startsWith("#")) continue
                val (reg, bit, code, name) = line.split('\t')
                out.getOrPut(reg.toInt()) { mutableMapOf() }[bit.toInt()] = code to name
            }
        }
        out
    }

    fun decode(base: Int, regs: List<Int>): List<String> {
        val active = mutableListOf<String>()
        var i = 0
        while (i < regs.size - 1) {
            val register = base + i
            val word = (regs[i].toLong() shl 16) or regs[i + 1].toLong()
            val names = table[register] ?: emptyMap()
            for (bit in 0 until 32) {
                if ((word ushr bit) and 1L == 1L) {
                    val (code, name) = names[bit] ?: ("R$register.$bit" to "Unknown")
                    active += "$code $name"
                }
            }
            i += 2
        }
        return active
    }
}
