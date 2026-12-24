package com.energeticefficiency.girasole

import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.energeticefficiency.fortis.HistoryStore
import com.energeticefficiency.fortis.Settings
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DemoTransport
import com.energeticefficiency.fortis.core.DiscoveredLogger
import com.energeticefficiency.fortis.core.Discovery
import com.energeticefficiency.fortis.core.Identity
import com.energeticefficiency.girasole.domain.Forecast
import com.energeticefficiency.girasole.domain.Place
import com.energeticefficiency.girasole.domain.WeatherClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class PlantState(
    val config: ConnectionConfig,
    val plant: Plant,
    val registered: Boolean,
    val via: Via? = null,
    val identity: Identity? = null,
    val typeMismatch: Boolean = false,
    val data: Map<String, Any?> = emptyMap(),
    val lastUpdate: Long? = null,
    val error: String? = null,
    val refreshing: Boolean = false,
    /** Changes when the stored history changes. */
    val historyTick: Long = 0,
    val forecast: Forecast? = null,
    val weatherError: String? = null,
    val searching: Boolean = false,
    val loggers: List<DiscoveredLogger>? = null,
    val places: List<Place>? = null,
    val placeError: String? = null,
) {
    fun number(key: String): Double? = (data[key] as? Number)?.toDouble()
}

class PlantViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val plants = PlantPrefs(application)
    private val _state = MutableStateFlow(PlantState(settings.load(), plants.load(), settings.configured))
    val state: StateFlow<PlantState> = _state.asStateFlow()

    /** Replaced by the emulator test of debug builds. */
    var weather = WeatherClient()

    private var reader = InverterReader(_state.value.config, _state.value.plant)
    private val lock = Mutex()
    private var pollJob: Job? = null
    private var weatherJob: Job? = null
    private var searchJob: Job? = null
    private var visible = false
    private var demoSeeded = false
    private var pruned = false

    fun history(): HistoryStore = HistoryStore.get(getApplication(), _state.value.config.demo)

    fun onStart() {
        visible = true
        if (_state.value.registered) start()
    }

    fun onStop() {
        visible = false
        pollJob?.cancel()
        weatherJob?.cancel()
        viewModelScope.launch { lock.withLock { reader.disconnect() } }
    }

    fun register(config: ConnectionConfig, plant: Plant) {
        settings.save(config)
        plants.save(plant)
        RecordWorker.schedule(getApplication())
        pollJob?.cancel()
        weatherJob?.cancel()
        _state.update {
            PlantState(config, plant, registered = true, historyTick = it.historyTick + 1, forecast = it.forecast.takeIf { _ -> plant.place == it.plant.place })
        }
        viewModelScope.launch {
            lock.withLock {
                reader.close()
                reader = InverterReader(config, plant)
                demoSeeded = false
            }
            if (visible) start()
        }
    }

    private fun start() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                poll(force = false)
                delay(POLL_MS)
            }
        }
        weatherJob?.cancel()
        weatherJob = viewModelScope.launch {
            while (isActive) {
                val ok = loadWeather()
                delay(if (ok) WEATHER_MS else WEATHER_RETRY_MS)
            }
        }
    }

    fun refresh() {
        if (_state.value.refreshing) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            poll(force = true)
            loadWeather()
            _state.update { it.copy(refreshing = false) }
        }
    }

    private suspend fun poll(force: Boolean) = lock.withLock {
        val config = _state.value.config
        try {
            val r = reader.read(force)
            withContext(Dispatchers.IO) { store(r) }
            _state.update {
                it.copy(
                    via = r.via, identity = r.identity, typeMismatch = r.typeMatches == false, data = r.data,
                    lastUpdate = System.currentTimeMillis(), error = null, historyTick = it.historyTick + 1,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(error = InverterReader.describe(e, config, _state.value.plant)) }
        }
    }

    /** Keep the reading for the charts. The demo first gets a simulated year. */
    private fun store(r: Reading) {
        try {
            val demo = r.via == Via.DEMO
            val db = HistoryStore.get(getApplication(), demo)
            if (demo && !demoSeeded) {
                val today = LocalDate.now()
                db.replaceAll(DemoTransport.history(365).first.filter { it.date < today }, reader.demo?.todaySamples().orEmpty())
                demoSeeded = true
            }
            db.record(r.data)
            if (!pruned) {
                db.prune()
                pruned = true
            }
        } catch (e: android.database.SQLException) {
            android.util.Log.w("Girasole", "history not saved", e)
        }
    }

    private suspend fun loadWeather(): Boolean {
        val place = _state.value.plant.place ?: return true
        return try {
            val f = withContext(Dispatchers.IO) { weather.forecast(place) }
            _state.update { it.copy(forecast = f, weatherError = null) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(weatherError = weatherMessage(e)) }
            false
        }
    }

    private fun weatherMessage(e: Exception) =
        if (e is com.energeticefficiency.girasole.domain.WeatherException) e.message else "Servizio meteo non raggiungibile."

    fun searchPlace(name: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(places = null, placeError = null) }
            try {
                val found = withContext(Dispatchers.IO) { weather.search(name) }
                _state.update { it.copy(places = found, placeError = if (found.isEmpty()) "Nessuna località trovata." else null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(placeError = weatherMessage(e)) }
            }
        }
    }

    fun clearPlaces() = _state.update { it.copy(places = null, placeError = null) }

    /** Look for Solarman loggers on the Wi-Fi network. */
    fun discover() {
        if (_state.value.searching) return
        viewModelScope.launch {
            _state.update { it.copy(searching = true, loggers = null) }
            val wifi = getApplication<Application>().applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val multicast = wifi.createMulticastLock("girasole-discovery").apply { setReferenceCounted(false) }
            val found = try {
                multicast.acquire()
                Discovery.discover(timeoutMs = 2500)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            } finally {
                multicast.release()
            }
            _state.update { it.copy(searching = false, loggers = found) }
        }
    }

    companion object {
        const val POLL_MS = 10_000L
        const val WEATHER_MS = 30 * 60_000L
        const val WEATHER_RETRY_MS = 2 * 60_000L
    }
}
