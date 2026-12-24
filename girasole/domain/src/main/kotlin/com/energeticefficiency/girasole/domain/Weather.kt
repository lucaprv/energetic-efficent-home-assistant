package com.energeticefficiency.girasole.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** Where the plant is. Only the coordinates (about 1 km precision) are sent to the weather service. */
data class Place(val name: String, val region: String, val latitude: Double, val longitude: Double) {
    val label: String get() = if (region.isBlank()) name else "$name, $region"
}

data class WeatherNow(val temperature: Double, val code: Int, val isDay: Boolean, val cloudCover: Int?)

/** [radiation] is the mean of the hour that ends at [time], W/m² on the horizontal. */
data class HourForecast(val time: LocalDateTime, val temperature: Double, val code: Int, val isDay: Boolean, val radiation: Double)

data class DayForecast(
    val date: LocalDate,
    val code: Int,
    val max: Double,
    val min: Double,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
    /** Solar energy of the day on the horizontal, kWh/m². */
    val radiation: Double,
) {
    /** Rough production estimate for a plant of [kwp], in kWh. */
    fun production(kwp: Double): Double = radiation * kwp * PERFORMANCE_RATIO
}

data class Forecast(val now: WeatherNow, val hours: List<HourForecast>, val days: List<DayForecast>)

/** Usual share of the theoretical output left after temperature, wiring and conversion losses. */
const val PERFORMANCE_RATIO = 0.8

/** Estimated mean power (W) of a plant of [kwp] with [radiation] W/m². */
fun estimatedPower(radiation: Double, kwp: Double): Double = radiation * kwp * PERFORMANCE_RATIO

class WeatherException(message: String) : IOException(message)

enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM }

/** WMO weather codes used by Open-Meteo. */
object WeatherCode {
    fun sky(code: Int): Sky = when (code) {
        0, 1 -> Sky.CLEAR
        2 -> Sky.PARTLY
        45, 48 -> Sky.FOG
        in 51..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUDY
    }

    fun text(code: Int): String = when (code) {
        0 -> "Sereno"
        1 -> "Quasi sereno"
        2 -> "Poco nuvoloso"
        3 -> "Coperto"
        45, 48 -> "Nebbia"
        51, 53, 55 -> "Pioviggine"
        56, 57, 66, 67 -> "Pioggia gelata"
        61 -> "Pioggia debole"
        63 -> "Pioggia"
        65 -> "Pioggia forte"
        71, 73, 75, 77 -> "Neve"
        80, 81, 82 -> "Rovesci"
        85, 86 -> "Rovesci di neve"
        95, 96, 97, 99 -> "Temporale"
        else -> "Nuvoloso"
    }
}

/** Open-Meteo client (no key needed). https://open-meteo.com/en/docs */
class WeatherClient(
    private val forecastBase: String = "https://api.open-meteo.com",
    private val geocodingBase: String = "https://geocoding-api.open-meteo.com",
    private val fetch: (String) -> Pair<Int, String> = ::httpGet,
) {
    fun search(name: String): List<Place> {
        val q = URLEncoder.encode(name.trim(), "UTF-8")
        return parsePlaces(get("$geocodingBase/v1/search?name=$q&count=8&language=it&format=json"))
    }

    fun forecast(place: Place): Forecast {
        val at = String.format(Locale.ROOT, "latitude=%.2f&longitude=%.2f", place.latitude, place.longitude)
        return parseForecast(
            get(
                "$forecastBase/v1/forecast?$at" +
                    "&current=temperature_2m,weather_code,is_day,cloud_cover" +
                    "&hourly=temperature_2m,weather_code,is_day,shortwave_radiation" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,shortwave_radiation_sum" +
                    "&timezone=auto&forecast_days=7",
            ),
        )
    }

    private fun get(url: String): String {
        val (status, body) = fetch(url)
        if (status == 429) throw WeatherException("Troppe richieste al servizio meteo, riprova più tardi.")
        if (status !in 200..299) throw WeatherException("Il servizio meteo ha risposto con errore $status.")
        return body
    }

    companion object {
        private fun root(body: String): JsonObject =
            runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
                ?: throw WeatherException("Risposta del servizio meteo non leggibile.")

        private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.list(key: String): List<JsonPrimitive?> =
            (this[key] as? JsonArray)?.map { it as? JsonPrimitive }.orEmpty()

        fun parsePlaces(body: String): List<Place> =
            (root(body)["results"] as? JsonArray).orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                Place(
                    name = o.str("name") ?: return@mapNotNull null,
                    region = listOfNotNull(o.str("admin2") ?: o.str("admin1"), o.str("country")).joinToString(", "),
                    latitude = o.num("latitude") ?: return@mapNotNull null,
                    longitude = o.num("longitude") ?: return@mapNotNull null,
                )
            }

        fun parseForecast(body: String): Forecast {
            val root = root(body)
            val c = root["current"] as? JsonObject ?: throw WeatherException("Previsioni non disponibili.")
            val now = WeatherNow(
                temperature = c.num("temperature_2m") ?: throw WeatherException("Previsioni non disponibili."),
                code = c.num("weather_code")?.toInt() ?: 3,
                isDay = c.num("is_day") != 0.0,
                cloudCover = c.num("cloud_cover")?.toInt(),
            )
            val h = root["hourly"] as? JsonObject ?: JsonObject(emptyMap())
            val hours = h.list("time").mapIndexedNotNull { i, t ->
                fun v(key: String) = h.list(key).getOrNull(i)?.doubleOrNull
                HourForecast(
                    time = LocalDateTime.parse(t?.contentOrNull ?: return@mapIndexedNotNull null),
                    temperature = v("temperature_2m") ?: return@mapIndexedNotNull null,
                    code = v("weather_code")?.toInt() ?: 3,
                    isDay = v("is_day") != 0.0,
                    radiation = v("shortwave_radiation") ?: 0.0,
                )
            }
            val d = root["daily"] as? JsonObject ?: JsonObject(emptyMap())
            val days = d.list("time").mapIndexedNotNull { i, t ->
                fun v(key: String) = d.list(key).getOrNull(i)?.doubleOrNull
                fun time(key: String) = d.list(key).getOrNull(i)?.contentOrNull?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
                DayForecast(
                    date = LocalDate.parse(t?.contentOrNull ?: return@mapIndexedNotNull null),
                    code = v("weather_code")?.toInt() ?: 3,
                    max = v("temperature_2m_max") ?: return@mapIndexedNotNull null,
                    min = v("temperature_2m_min") ?: return@mapIndexedNotNull null,
                    sunrise = time("sunrise"),
                    sunset = time("sunset"),
                    radiation = (v("shortwave_radiation_sum") ?: 0.0) / 3.6, // MJ -> kWh
                )
            }
            return Forecast(now, hours, days)
        }
    }
}

private fun httpGet(url: String): Pair<Int, String> {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/json")
        val status = c.responseCode
        val stream = if (status in 200..299) c.inputStream else c.errorStream
        return status to (stream?.bufferedReader()?.use { it.readText() } ?: "")
    } finally {
        c.disconnect()
    }
}
