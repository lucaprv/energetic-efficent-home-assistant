package com.energeticefficiency.fortis

import android.content.Context
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.TransportKind

/** Connection settings stored on the phone. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("fortis", Context.MODE_PRIVATE)

    val configured: Boolean
        get() = prefs.getBoolean("demo", false) || prefs.getString("host", "").orEmpty().isNotBlank() ||
            prefs.getString("ha_url", "").orEmpty().isNotBlank()

    fun load(): ConnectionConfig {
        val kind = runCatching { TransportKind.valueOf(prefs.getString("kind", null) ?: "") }
            .getOrDefault(TransportKind.SOLARMAN)
        return ConnectionConfig(
            kind = kind,
            host = prefs.getString("host", "").orEmpty(),
            port = prefs.getInt("port", kind.defaultPort),
            loggerSerial = prefs.getLong("serial", 0),
            slave = prefs.getInt("slave", 1),
            demo = prefs.getBoolean("demo", false),
            haUrl = prefs.getString("ha_url", "").orEmpty(),
            haToken = prefs.getString("ha_token", "").orEmpty(),
            source = runCatching { DataSource.valueOf(prefs.getString("source", null) ?: "") }.getOrDefault(DataSource.LOCAL),
        )
    }

    fun save(config: ConnectionConfig) {
        prefs.edit()
            .putString("kind", config.kind.name)
            .putString("host", config.host.trim())
            .putInt("port", config.port)
            .putLong("serial", config.loggerSerial)
            .putInt("slave", config.slave)
            .putBoolean("demo", config.demo)
            .putString("ha_url", config.haUrl)
            .putString("ha_token", config.haToken)
            .putString("source", config.source.name)
            .apply()
    }
}
