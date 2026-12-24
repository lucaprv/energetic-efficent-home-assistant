package com.energeticefficiency.fortis

import android.content.Context
import com.energeticefficiency.fortis.core.AlarmSettings
import com.energeticefficiency.fortis.core.AlarmType
import com.energeticefficiency.fortis.core.StatsSettings
import java.security.MessageDigest
import java.security.SecureRandom

/** App preferences: notifications, password lock, statistics factors. */
class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("fortis_app", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- notifications
    var notificationsOn: Boolean
        get() = prefs.getBoolean("notif_on", false)
        set(v) = prefs.edit().putBoolean("notif_on", v).apply()

    var backgroundRecording: Boolean
        get() = prefs.getBoolean("bg_record", true)
        set(v) = prefs.edit().putBoolean("bg_record", v).apply()

    var alarms: AlarmSettings
        get() {
            val default = AlarmSettings()
            val enabled = prefs.getStringSet("alarm_types", null)
                ?.mapNotNull { runCatching { AlarmType.valueOf(it) }.getOrNull() }?.toSet() ?: default.enabled
            return AlarmSettings(
                enabled = enabled,
                batteryLowSoc = prefs.getInt("alarm_soc", default.batteryLowSoc),
                temperatureMax = prefs.getInt("alarm_temp", default.temperatureMax),
                gridImportMaxW = prefs.getInt("alarm_import", default.gridImportMaxW),
            )
        }
        set(v) = prefs.edit()
            .putStringSet("alarm_types", v.enabled.map { it.name }.toSet())
            .putInt("alarm_soc", v.batteryLowSoc)
            .putInt("alarm_temp", v.temperatureMax)
            .putInt("alarm_import", v.gridImportMaxW)
            .apply()

    /** Keys of the alarms active at the last background check. */
    var activeAlarmKeys: Set<String>
        get() = prefs.getStringSet("alarm_active", emptySet()) ?: emptySet()
        set(v) = prefs.edit().putStringSet("alarm_active", v).apply()

    var failures: Int
        get() = prefs.getInt("bg_failures", 0)
        set(v) = prefs.edit().putInt("bg_failures", v).apply()

    // ---------------------------------------------------------------- password lock
    val passwordSet: Boolean get() = prefs.getString("pw_hash", null) != null

    /** Minutes in background before the password is asked again (0 = every time). */
    var lockAfterMinutes: Int
        get() = prefs.getInt("pw_after", 1)
        set(v) = prefs.edit().putInt("pw_after", v).apply()

    fun setPassword(password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("pw_salt", salt.toHex()).putString("pw_hash", hash(salt, password)).apply()
    }

    fun clearPassword() {
        prefs.edit().remove("pw_salt").remove("pw_hash").apply()
    }

    fun checkPassword(password: String): Boolean {
        val salt = prefs.getString("pw_salt", null)?.fromHex() ?: return true
        return hash(salt, password) == prefs.getString("pw_hash", null)
    }

    private fun hash(salt: ByteArray, password: String): String {
        var digest = salt + password.toByteArray()
        repeat(10_000) { digest = MessageDigest.getInstance("SHA-256").digest(digest + salt) }
        return digest.toHex()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    // ---------------------------------------------------------------- statistics
    var stats: StatsSettings
        get() = StatsSettings(
            buyPrice = prefs.getFloat("price_buy", 0.25f).toDouble(),
            sellPrice = prefs.getFloat("price_sell", 0.10f).toDouble(),
            co2PerKwh = prefs.getFloat("co2", 0.25f).toDouble(),
        )
        set(v) = prefs.edit()
            .putFloat("price_buy", v.buyPrice.toFloat())
            .putFloat("price_sell", v.sellPrice.toFloat())
            .putFloat("co2", v.co2PerKwh.toFloat())
            .apply()
}
