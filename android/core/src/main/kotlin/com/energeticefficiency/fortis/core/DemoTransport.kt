package com.energeticefficiency.fortis.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Demo mode: a simulated 6 kW single phase hybrid with a 10 kWh battery, answering Modbus requests
 * from an in-memory register image. Values follow the time of day (sun curve with passing clouds,
 * household consumption peaks, self-use battery logic) and energy counters accumulate.
 * The whole app pipeline (client, profile decoding) runs exactly as with a real inverter.
 */
class DemoTransport(
    config: ConnectionConfig = ConnectionConfig(host = "demo", demo = true),
    private val profile: Profile = Profile.loadResource(),
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    seed: Int = (System.currentTimeMillis() / 86_400_000L).toInt(),
) : Transport(config) {
    private val lock = Mutex()
    private val random = Random(seed)
    private val inputRegs = HashMap<Int, Int>()
    private val holding = HashMap<Int, Int>()

    // --- simulation state
    private var time: LocalDateTime = now().toLocalDate().atStartOfDay()
    private var soc = 0.0 // %
    private var cloud = 1.0
    private var cloudTarget = 1.0
    private var appliance = 0.0 // W, washing machine / oven / kettle ...
    private var applianceLeft = 0.0 // minutes
    private val todayWh = DoubleArray(6) // production, load, import, export, charge, discharge
    private var last = Sample(0.0, 0.0, 0.0, 0.0)

    private data class Sample(val pv: Double, val load: Double, val battery: Double, val grid: Double)


    override suspend fun execute(pdu: ByteArray): ByteArray = lock.withLock {
        catchUp()
        handle(pdu)
    }

    override fun exchange(pdu: ByteArray): ByteArray = handle(pdu)
    override suspend fun close() {}
    override fun closeNow() {}

    private fun handle(pdu: ByteArray): ByteArray {
        val function = pdu[0].toInt() and 0xFF
        val address = Modbus.readU16(pdu, 1)
        return when (function) {
            Modbus.READ_HOLDING, Modbus.READ_INPUT -> {
                val count = Modbus.readU16(pdu, 3)
                val table = if (function == Modbus.READ_INPUT) inputRegs else holding
                var out = byteArrayOf(function.toByte(), (count * 2).toByte())
                for (a in address until address + count) out += Modbus.u16(table[a] ?: 0)
                out
            }
            Modbus.WRITE_SINGLE -> {
                holding[address] = Modbus.readU16(pdu, 3)
                pdu.copyOfRange(0, 5)
            }
            Modbus.WRITE_MULTIPLE -> {
                val count = Modbus.readU16(pdu, 3)
                for (i in 0 until count) holding[address + i] = Modbus.readU16(pdu, 6 + 2 * i)
                pdu.copyOfRange(0, 5)
            }
            else -> byteArrayOf((function or 0x80).toByte(), 0x01)
        }
    }

    // ------------------------------------------------------------------ simulation

    /** Simulation hooks (used to generate the demo history). */
    internal var onStep: ((LocalDateTime, Double, Double, Double, Double, Double) -> Unit)? = null
    internal var onDayEnd: ((DaySummary) -> Unit)? = null
    private var dayMaxPv = 0.0
    private val todayCurve = mutableListOf<PowerSample>()

    /** 5-minute samples of the simulated day so far (for the statistics screen). */
    fun todaySamples(): List<PowerSample> = todayCurve.toList()

    init {
        // Start the day with a plausible battery level and integrate from midnight to now,
        // so "today" counters and the state of charge are realistic from the first read.
        soc = 35.0 + random.nextDouble() * 15
        writeStatic()
        catchUp()
        writeLive()
    }
    private var dayMinSoc = 100.0
    private var dayMaxSoc = 0.0

    private fun catchUp() {
        val target = now()
        if (!time.isBefore(target)) return // nothing new: keep the register image stable between reads
        // simulate up to the target, closing each day at midnight
        while (time.isBefore(target)) {
            val midnight = time.toLocalDate().plusDays(1).atStartOfDay()
            val until = if (target.isBefore(midnight)) target else midnight
            var seconds = Duration.between(time, until).seconds.toDouble()
            if (seconds <= 0) break
            // coarse steps for long catch-ups, fine steps while running
            while (seconds > 0) {
                val dt = min(seconds, if (seconds > 600) 300.0 else 10.0)
                step(dt)
                seconds -= dt
                time = time.plusNanos((dt * 1e9).toLong())
                dayMaxPv = max(dayMaxPv, last.pv)
                dayMinSoc = min(dayMinSoc, soc)
                dayMaxSoc = max(dayMaxSoc, soc)
                onStep?.invoke(time, last.pv, last.load, last.battery, last.grid, soc)
                if (time.minute % 5 == 0 && time.second == 0) {
                    todayCurve += PowerSample(time, last.pv, last.load, last.battery, last.grid, soc)
                }
            }
            if (!time.isBefore(midnight)) {
                time = midnight
                onDayEnd?.invoke(summary(midnight.toLocalDate().minusDays(1)))
                todayWh.fill(0.0)
                todayCurve.clear()
                dayMaxPv = 0.0
                dayMinSoc = soc
                dayMaxSoc = soc
            }
        }
        val jitter = (random.nextDouble() - 0.5) * 30 // live jitter, balanced on the grid
        last = if (abs(last.grid) < 1 && abs(last.battery) > 1) {
            last.copy(load = last.load + jitter, battery = last.battery + jitter) // the battery follows the house
        } else {
            last.copy(load = last.load + jitter, grid = last.grid - jitter)
        }
        writeLive()
    }

    private fun summary(date: java.time.LocalDate) = DaySummary(
        date = date,
        pv = todayWh[0] / 1000, load = todayWh[1] / 1000, gridImport = todayWh[2] / 1000, gridExport = todayWh[3] / 1000,
        charge = todayWh[4] / 1000, discharge = todayWh[5] / 1000,
        maxPv = dayMaxPv, minSoc = dayMinSoc, maxSoc = dayMaxSoc,
    )

    companion object {
        /**
         * Simulated history for the demo: one summary per day for the last [days] days (today included,
         * up to [end]) and the 5-minute power samples of today.
         */
        fun history(days: Int, end: LocalDateTime = LocalDateTime.now(), seed: Int = 7): Pair<List<DaySummary>, List<PowerSample>> {
            var t = end.toLocalDate().minusDays(days.toLong() - 1).atStartOfDay()
            val sim = DemoTransport(now = { t }, seed = seed)
            val summaries = mutableListOf<DaySummary>()
            val samples = mutableListOf<PowerSample>()
            val today = end.toLocalDate()
            sim.onDayEnd = { summaries += it }
            sim.onStep = { time, pv, load, battery, grid, soc ->
                if (time.toLocalDate() == today && time.minute % 5 == 0 && time.second == 0) {
                    samples += PowerSample(time, pv, load, battery, grid, soc)
                }
            }
            t = end
            sim.catchUp()
            summaries += sim.summary(today)
            return summaries to samples
        }
    }

    private fun hourOfDay(): Double = time.hour + time.minute / 60.0 + time.second / 3600.0

    private fun step(dt: Double) {
        val h = hourOfDay()
        val minutes = dt / 60

        // Clouds: slow random walk towards a target that changes now and then
        if (random.nextDouble() < minutes / 25) cloudTarget = 0.35 + random.nextDouble() * 0.65
        if (random.nextDouble() < minutes / 60) cloudTarget = 1.0
        cloud += (cloudTarget - cloud) * min(1.0, minutes / 6)

        // Sun: 6 kWp plant in Italy. season = 0 at the winter solstice, 1 at the summer one.
        val season = 0.5 + 0.5 * kotlin.math.cos(2 * PI * (time.dayOfYear - 172) / 365.0)
        val sunrise = 7.6 - 2.0 * season
        val sunset = 16.9 + 3.9 * season
        val peak = 3300 + 2200 * season
        val day = (h - sunrise) / (sunset - sunrise)
        val sun = if (day in 0.0..1.0) sin(PI * day).pow(1.4) else 0.0
        val pv = max(0.0, peak * sun * cloud * (0.97 + random.nextDouble() * 0.06))

        // Household load: base + morning and evening peaks + appliance cycles
        val morning = 650 * gauss(h, 7.6, 0.8)
        val lunch = 500 * gauss(h, 13.0, 0.7)
        val evening = 1300 * gauss(h, 19.8, 1.4)
        if (applianceLeft <= 0 && h in 7.0..22.5 && random.nextDouble() < minutes / 90) {
            appliance = listOf(2000.0, 1200.0, 2200.0, 800.0)[random.nextInt(4)]
            applianceLeft = 15 + random.nextDouble() * 60
        }
        if (applianceLeft > 0) applianceLeft -= minutes else appliance = 0.0
        val load = 260 + morning + lunch + evening + appliance + random.nextDouble() * 80

        // Self-use: surplus charges the battery (max 3 kW), deficit is covered by it down to 10 %
        val capacityWh = 10240.0
        val pvAc = pv * 0.965 // DC/AC conversion losses
        val surplus = pvAc - load
        val battery: Double = if (surplus > 0) {
            val room = (98 - soc) / 100 * capacityWh * 3600 / dt
            -min(surplus, min(3000.0, max(0.0, room)))
        } else {
            val available = (soc - 10) / 100 * capacityWh * 3600 / dt
            min(-surplus, min(3000.0, max(0.0, available)))
        }
        val efficiency = if (battery < 0) 0.95 else 1 / 0.95
        soc = (soc - battery * efficiency * dt / 3600 / capacityWh * 100).coerceIn(0.0, 100.0)
        val grid = pvAc - load + battery // > 0 export

        val wh = dt / 3600
        todayWh[0] += pv * wh
        todayWh[1] += load * wh
        if (grid < 0) todayWh[2] += -grid * wh else todayWh[3] += grid * wh
        if (battery < 0) todayWh[4] += -battery * wh else todayWh[5] += battery * wh
        last = Sample(pv, load, battery, grid)
    }

    private fun gauss(x: Double, mu: Double, sigma: Double) = exp(-((x - mu) / sigma).pow(2) / 2)

    // ------------------------------------------------------------------ register image

    private fun set(table: HashMap<Int, Int>, key: String, value: Any) {
        val item = profile.byKey[key] ?: profile.identity[key] ?: return
        val regs = if (item.writable) item.encode(value) else encodeSensor(item, value)
        regs.forEachIndexed { i, r -> table[item.address + i] = r }
    }

    private fun encodeSensor(item: Item, value: Any): List<Int> {
        val raw: Long = when (value) {
            is String -> item.lookup.entries.first { it.value == value }.key.toLong()
            is Number -> Math.round(value.toDouble() / item.scale)
            else -> 0
        }
        val bits = 16 * item.count
        val r = if (raw < 0) raw + (1L shl bits) else raw
        return if (item.count == 2) listOf((r ushr 16 and 0xFFFF).toInt(), (r and 0xFFFF).toInt()) else listOf(r.toInt())
    }

    private fun setAscii(address: Int, text: String, count: Int) {
        val bytes = text.toByteArray().copyOf(count * 2)
        for (i in 0 until count) inputRegs[address + i] = (bytes[2 * i].toInt() and 0xFF shl 8) or (bytes[2 * i + 1].toInt() and 0xFF)
    }

    private fun writeStatic() {
        setAscii(0, "FRT-6M-SLP", 6)
        inputRegs[6] = 201
        inputRegs[7] = 0
        inputRegs[8] = 6000
        inputRegs[15] = 100
        inputRegs[20] = 104
        inputRegs[25] = 10203
        inputRegs[30] = 10105
        inputRegs[35] = 10302
        setAscii(41, "DEMO0000000006K1", 8)
        set(inputRegs, "grid_code", "Italy")
        set(holding, "battery_type", "Lithium")
        set(holding, "battery_brand_reported", "Afore")
        set(holding, "battery_capacity", 200.0)
        set(holding, "meter_type", "CT")
        set(inputRegs, "running_state", "On grid")
        // settings (visible only if controls are enabled)
        set(holding, "ems_mode", "Self use")
        set(holding, "battery_min_soc", 10)
        set(holding, "battery_max_soc", 100)
    }

    private fun writeLive() {
        val s = last
        val pv1 = s.pv * 0.58
        val pv2 = s.pv - pv1
        val pv1v = if (s.pv > 5) 365 + random.nextDouble() * 20 else 0.0
        val pv2v = if (s.pv > 5) 340 + random.nextDouble() * 20 else 0.0
        val gridV = 229 + random.nextDouble() * 4
        set(inputRegs, "pv_power", s.pv)
        set(inputRegs, "pv1_voltage", pv1v)
        set(inputRegs, "pv1_current", if (pv1v > 0) pv1 / pv1v else 0.0)
        set(inputRegs, "pv1_power", pv1)
        set(inputRegs, "pv2_voltage", pv2v)
        set(inputRegs, "pv2_current", if (pv2v > 0) pv2 / pv2v else 0.0)
        set(inputRegs, "pv2_power", pv2)
        set(inputRegs, "bus_voltage", 390 + random.nextDouble() * 5)
        set(inputRegs, "insulation_resistance", 2000)
        set(inputRegs, "grid_voltage", gridV)
        set(inputRegs, "grid_frequency", 49.98 + random.nextDouble() * 0.04)
        val inverterPower = s.pv + s.battery
        set(inputRegs, "inverter_power", inverterPower)
        set(inputRegs, "inverter_current", inverterPower / gridV)
        set(inputRegs, "inverter_power_factor", 0.999)
        set(inputRegs, "inverter_apparent_power", abs(inverterPower))
        set(inputRegs, "grid_power", s.grid)
        set(inputRegs, "load_power", s.load)
        set(inputRegs, "eps_voltage", gridV)
        set(inputRegs, "eps_frequency", 50.0)
        set(inputRegs, "eps_power", 0)

        val vBat = 49.6 + soc * 0.04 + (if (s.battery < 0) 0.6 else if (s.battery > 0) -0.4 else 0.0)
        set(inputRegs, "battery_state", when {
            s.battery < -20 -> "Charging"
            s.battery > 20 -> "Discharging"
            else -> "Sleep"
        })
        set(inputRegs, "battery_temperature", 22 + abs(s.battery) / 1000 + random.nextDouble() * 0.3)
        set(inputRegs, "battery_soc", Math.round(soc))
        set(inputRegs, "battery_soh", 99)
        set(inputRegs, "battery_voltage", vBat)
        set(inputRegs, "battery_current", s.battery / vBat)
        set(inputRegs, "battery_power", s.battery)
        set(inputRegs, "inverter_temperature", 31 + s.pv / 450 + abs(s.battery) / 900 + random.nextDouble() * 0.4)

        val totals = doubleArrayOf(8421.3, 6230.8, 2104.5, 3377.1, 2540.2, 2410.7)
        set(inputRegs, "today_production", todayWh[0] / 1000)
        set(inputRegs, "today_pv1_production", todayWh[0] * 0.58 / 1000)
        set(inputRegs, "today_pv2_production", todayWh[0] * 0.42 / 1000)
        set(inputRegs, "today_load", todayWh[1] / 1000)
        set(inputRegs, "today_import", todayWh[2] / 1000)
        set(inputRegs, "today_export", todayWh[3] / 1000)
        set(inputRegs, "today_battery_charge", todayWh[4] / 1000)
        set(inputRegs, "today_battery_discharge", todayWh[5] / 1000)
        set(inputRegs, "total_production", totals[0] + todayWh[0] / 1000)
        set(inputRegs, "total_load", totals[1] + todayWh[1] / 1000)
        set(inputRegs, "total_import", totals[2] + todayWh[2] / 1000)
        set(inputRegs, "total_export", totals[3] + todayWh[3] / 1000)
        set(inputRegs, "total_battery_charge", totals[4] + todayWh[4] / 1000)
        set(inputRegs, "total_battery_discharge", totals[5] + todayWh[5] / 1000)
    }
}
