package com.energeticefficiency.girasole

import android.content.Context
import com.energeticefficiency.girasole.domain.Place

/** What the user registers about the plant, stored on the phone only. */
data class Plant(
    val name: String = "Casa mia",
    val kwp: Double = 6.0,
    val place: Place? = null,
    /** Address that reaches the same logger from outside the home (No-IP, DuckDNS, VPN...). Empty = none. */
    val remoteHost: String = "",
    val remotePort: Int = 8899,
)

class PlantPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("girasole", Context.MODE_PRIVATE)

    fun load(): Plant {
        val default = Plant()
        val place = prefs.getString("place", null)?.let {
            Place(
                it, prefs.getString("region", "").orEmpty(),
                Double.fromBits(prefs.getLong("lat", 0)), Double.fromBits(prefs.getLong("lon", 0)),
            )
        }
        return Plant(
            prefs.getString("name", null) ?: default.name, prefs.getFloat("kwp", default.kwp.toFloat()).toDouble(), place,
            prefs.getString("remote_host", "").orEmpty(), prefs.getInt("remote_port", default.remotePort),
        )
    }

    fun save(plant: Plant) = prefs.edit()
        .putString("name", plant.name)
        .putFloat("kwp", plant.kwp.toFloat())
        .putString("remote_host", plant.remoteHost)
        .putInt("remote_port", plant.remotePort)
        .putString("place", plant.place?.name)
        .putString("region", plant.place?.region)
        .putLong("lat", plant.place?.latitude?.toBits() ?: 0)
        .putLong("lon", plant.place?.longitude?.toBits() ?: 0)
        .apply()
}
