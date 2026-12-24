package com.energeticefficiency.fortis

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.energeticefficiency.fortis.core.DaySummary
import com.energeticefficiency.fortis.core.PowerSample
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/**
 * Data history kept on the phone for the statistics: one row per day (energy counters of the inverter)
 * and power samples (at most one a minute, kept 90 days). The demo uses its own database.
 */
class HistoryStore private constructor(context: Context, name: String) :
    SQLiteOpenHelper(context.applicationContext, name, null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE samples(ts INTEGER PRIMARY KEY, pv REAL, load REAL, battery REAL, grid REAL, soc REAL)")
        db.execSQL(
            "CREATE TABLE days(date TEXT PRIMARY KEY, pv REAL, load REAL, imp REAL, exp REAL, chg REAL, dis REAL, " +
                "max_pv REAL, min_soc REAL, max_soc REAL)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private val zone: ZoneId = ZoneId.systemDefault()
    private fun epoch(t: LocalDateTime) = t.atZone(zone).toEpochSecond()
    private fun time(epoch: Long) = LocalDateTime.ofInstant(java.time.Instant.ofEpochSecond(epoch), zone)

    /** Store what was just read from the inverter. */
    @Synchronized
    fun record(data: Map<String, Any?>, now: LocalDateTime = LocalDateTime.now()) {
        fun n(k: String) = (data[k] as? Number)?.toDouble()
        val pv = n("pv_power") ?: return
        val soc = n("battery_soc")
        val db = writableDatabase
        val ts = epoch(now)
        val last = db.rawQuery("SELECT MAX(ts) FROM samples", null).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }
        if (ts - last >= 55) {
            db.insertWithOnConflict("samples", null, ContentValues().apply {
                put("ts", ts); put("pv", pv); put("load", n("load_power") ?: 0.0)
                put("battery", n("battery_power") ?: 0.0); put("grid", n("grid_power") ?: 0.0)
                if (soc != null) put("soc", soc)
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
        val todayPv = n("today_production") ?: return
        val date = now.toLocalDate().toString()
        var maxPv = pv
        var minSoc = soc
        var maxSoc = soc
        db.rawQuery("SELECT max_pv, min_soc, max_soc FROM days WHERE date = ?", arrayOf(date)).use {
            if (it.moveToFirst()) {
                maxPv = max(maxPv, it.getDouble(0))
                if (!it.isNull(1)) minSoc = minSoc?.let { s -> min(s, it.getDouble(1)) } ?: it.getDouble(1)
                if (!it.isNull(2)) maxSoc = maxSoc?.let { s -> max(s, it.getDouble(2)) } ?: it.getDouble(2)
            }
        }
        db.insertWithOnConflict("days", null, ContentValues().apply {
            put("date", date); put("pv", todayPv); put("load", n("today_load") ?: 0.0)
            put("imp", n("today_import") ?: 0.0); put("exp", n("today_export") ?: 0.0)
            put("chg", n("today_battery_charge") ?: 0.0); put("dis", n("today_battery_discharge") ?: 0.0)
            put("max_pv", maxPv)
            if (minSoc != null) put("min_soc", minSoc)
            if (maxSoc != null) put("max_soc", maxSoc)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun days(from: LocalDate, to: LocalDate): List<DaySummary> =
        readableDatabase.rawQuery(
            "SELECT date, pv, load, imp, exp, chg, dis, max_pv, min_soc, max_soc FROM days WHERE date >= ? AND date <= ? ORDER BY date",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            val out = mutableListOf<DaySummary>()
            while (c.moveToNext()) {
                out += DaySummary(
                    LocalDate.parse(c.getString(0)), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4),
                    c.getDouble(5), c.getDouble(6), c.getDouble(7),
                    if (c.isNull(8)) null else c.getDouble(8), if (c.isNull(9)) null else c.getDouble(9),
                )
            }
            out
        }

    @Synchronized
    fun samples(date: LocalDate): List<PowerSample> {
        val from = epoch(date.atStartOfDay())
        val to = epoch(date.plusDays(1).atStartOfDay())
        return readableDatabase.rawQuery(
            "SELECT ts, pv, load, battery, grid, soc FROM samples WHERE ts >= ? AND ts < ? ORDER BY ts",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            val out = mutableListOf<PowerSample>()
            while (c.moveToNext()) {
                out += PowerSample(time(c.getLong(0)), c.getDouble(1), c.getDouble(2), c.getDouble(3), c.getDouble(4),
                    if (c.isNull(5)) null else c.getDouble(5))
            }
            out
        }
    }

    @Synchronized
    fun firstDay(): LocalDate? = readableDatabase.rawQuery("SELECT MIN(date) FROM days", null).use {
        if (it.moveToFirst() && !it.isNull(0)) LocalDate.parse(it.getString(0)) else null
    }

    @Synchronized
    fun lastDay(): LocalDate? = readableDatabase.rawQuery("SELECT MAX(date) FROM days", null).use {
        if (it.moveToFirst() && !it.isNull(0)) LocalDate.parse(it.getString(0)) else null
    }

    /** Replace everything (demo history). */
    @Synchronized
    fun replaceAll(days: List<DaySummary>, samples: List<PowerSample>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("days", null, null)
            db.delete("samples", null, null)
            for (d in days) {
                db.insert("days", null, ContentValues().apply {
                    put("date", d.date.toString()); put("pv", d.pv); put("load", d.load); put("imp", d.gridImport)
                    put("exp", d.gridExport); put("chg", d.charge); put("dis", d.discharge); put("max_pv", d.maxPv)
                    d.minSoc?.let { put("min_soc", it) }; d.maxSoc?.let { put("max_soc", it) }
                })
            }
            for (s in samples) {
                db.insertWithOnConflict("samples", null, ContentValues().apply {
                    put("ts", epoch(s.time)); put("pv", s.pv); put("load", s.load); put("battery", s.battery)
                    put("grid", s.grid); s.soc?.let { put("soc", it) }
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun prune(keepSampleDays: Long = 90) {
        writableDatabase.delete("samples", "ts < ?", arrayOf(epoch(LocalDate.now().minusDays(keepSampleDays).atStartOfDay()).toString()))
    }

    @Synchronized
    fun clear() {
        writableDatabase.delete("days", null, null)
        writableDatabase.delete("samples", null, null)
    }

    companion object {
        @Volatile private var real: HistoryStore? = null
        @Volatile private var demo: HistoryStore? = null

        fun get(context: Context, demoMode: Boolean): HistoryStore = synchronized(this) {
            if (demoMode) demo ?: HistoryStore(context, "history-demo.db").also { demo = it }
            else real ?: HistoryStore(context, "history.db").also { real = it }
        }
    }
}
