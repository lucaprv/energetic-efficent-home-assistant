package com.energeticefficiency.girasole.domain

import com.energeticefficiency.fortis.core.PowerSample
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainTest {
    private val body = """{"latitude":41.9,"longitude":12.5,"timezone":"Europe/Rome",
        "current":{"time":"2026-06-21T12:00","interval":900,"temperature_2m":27.4,"weather_code":2,"is_day":1,"cloud_cover":35},
        "hourly":{"time":["2026-06-21T12:00","2026-06-21T13:00"],"temperature_2m":[27.4,null],"weather_code":[2,3],"is_day":[1,1],"shortwave_radiation":[800.0,820.0]},
        "daily":{"time":["2026-06-21"],"weather_code":[61],"temperature_2m_max":[30.1],"temperature_2m_min":[18.2],
        "sunrise":["2026-06-21T05:35"],"sunset":["2026-06-21T20:48"],"shortwave_radiation_sum":[27.0]}}"""

    @Test
    fun `reads the forecast and estimates the production`() {
        var url = ""
        val f = WeatherClient(fetch = { url = it; 200 to body }).forecast(Place("Roma", "Lazio", 41.89193, 12.51133))
        assertTrue("latitude=41.89&longitude=12.51&" in url, url)
        assertEquals(WeatherNow(27.4, 2, true, 35), f.now)
        assertEquals(1, f.hours.size) // the hour without temperature is skipped
        val day = f.days.single()
        assertEquals(LocalDate.of(2026, 6, 21), day.date)
        assertEquals(LocalDateTime.of(2026, 6, 21, 20, 48), day.sunset)
        assertEquals(7.5, day.radiation, 1e-9)
        assertEquals(36.0, day.production(6.0), 1e-9)
        assertEquals(3840.0, estimatedPower(800.0, 6.0), 1e-9)
    }

    @Test
    fun `search encodes the name and accepts no results`() {
        var url = ""
        val places = WeatherClient(fetch = {
            url = it
            200 to """{"results":[{"name":"L'Aquila","latitude":42.35,"longitude":13.4,"country":"Italia","admin1":"Abruzzo","admin2":"L'Aquila"}]}"""
        }).search(" L'Aquila & c ")
        assertTrue("name=L%27Aquila+%26+c&" in url, url)
        assertEquals("L'Aquila, L'Aquila, Italia", places.single().label)
        assertEquals(emptyList(), WeatherClient.parsePlaces("""{"generationtime_ms":0.5}"""))
    }

    @Test
    fun `service errors become readable messages`() {
        assertFailsWith<WeatherException> { WeatherClient(fetch = { 500 to "" }).search("Roma") }
        assertFailsWith<WeatherException> { WeatherClient.parseForecast("<html>") }
        assertFailsWith<WeatherException> { WeatherClient.parseForecast("{}") }
    }

    @Test
    fun `groups the readings in 5 minute slots`() {
        val t = LocalDateTime.of(2026, 6, 21, 10, 0)
        val out = fiveMinutes(
            listOf(
                PowerSample(t.plusMinutes(6), 500.0, 1.0, 1.0, 1.0, null),
                PowerSample(t.plusMinutes(1), 100.0, 10.0, -50.0, 20.0, 40.0),
                PowerSample(t.plusMinutes(4), 300.0, 30.0, -150.0, 40.0, null),
            ),
        )
        assertEquals(listOf(t, t.plusMinutes(5)), out.map { it.time })
        assertEquals(PowerSample(t, 200.0, 20.0, -100.0, 30.0, 40.0), out[0])
        assertNull(out[1].soc)
    }

    @Test
    fun `advice follows the direction of the flows`() {
        assertEquals("È il momento di consumare", advise(4000.0, 800.0, 3200.0, 0.0, 98.0)?.title)
        assertEquals("C'è sole in più", advise(3000.0, 800.0, 0.0, -2200.0, 50.0)?.title)
        assertEquals("Stai comprando energia", advise(0.0, 900.0, -900.0, 0.0, 10.0)?.title)
        assertEquals("I consumi superano il sole", advise(1000.0, 3000.0, -2000.0, 0.0, 10.0)?.title)
        assertEquals("Batteria quasi scarica", advise(0.0, 400.0, 0.0, 400.0, 20.0)?.title)
        assertNull(advise(2450.0, 1530.0, -350.0, -1230.0, 67.0)) // charging, but also buying from the grid
        assertNull(advise(500.0, 500.0, 0.0, 0.0, 60.0))
    }
}
