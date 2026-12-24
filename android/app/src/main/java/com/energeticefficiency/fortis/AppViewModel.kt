package com.energeticefficiency.fortis

import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.DemoTransport
import com.energeticefficiency.fortis.core.HomeAssistantClient
import com.energeticefficiency.fortis.core.HomeAssistantException
import com.energeticefficiency.fortis.core.InverterSource
import com.energeticefficiency.fortis.core.DiscoveredLogger
import com.energeticefficiency.fortis.core.Discovery
import com.energeticefficiency.fortis.core.FortisClient
import com.energeticefficiency.fortis.core.Identity
import com.energeticefficiency.fortis.core.ModbusExceptionResponse
import com.energeticefficiency.fortis.core.Transport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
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
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** How the data currently arrives. */
enum class Via { LOCAL, HOME_ASSISTANT, DEMO }

sealed interface ConnState {
    data object Idle : ConnState
    data object Connecting : ConnState
    data object Connected : ConnState
    data class Error(val message: String) : ConnState
}

data class UiState(
    val config: ConnectionConfig,
    val configured: Boolean,
    val editingSettings: Boolean = !configured,
    val conn: ConnState = ConnState.Idle,
    val via: Via? = null,
    val identity: Identity? = null,
    val typeMismatch: Boolean = false,
    val data: Map<String, Any?> = emptyMap(),
    val lastUpdate: Long? = null,
    val refreshing: Boolean = false,
    val discovering: Boolean = false,
    val discovered: List<DiscoveredLogger> = emptyList(),
    val discoveryMessage: String? = null,
    /** The password screen is shown. */
    val locked: Boolean = false,
    /** Changes whenever the stored history changes (the statistics screen reloads). */
    val historyTick: Long = 0,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val prefs = AppPrefs(application)
    private val _state = MutableStateFlow(UiState(settings.load(), settings.configured, locked = prefs.passwordSet))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var client: InverterSource? = null
    private var clientVia: Via? = null
    private var lastLocalTry = 0L
    private val clientLock = Mutex()
    private var pollJob: Job? = null
    private var started = false
    private var backgroundSince = 0L
    private var demoSeeded = false
    private var lastPrune = 0L

    /** History database for the current mode (the demo has its own). */
    fun history(): HistoryStore = HistoryStore.get(getApplication(), _state.value.config.demo)

    /** Called when the screen becomes visible. */
    fun onStart() {
        started = true
        if (prefs.passwordSet && !_state.value.locked && backgroundSince > 0 &&
            System.currentTimeMillis() - backgroundSince >= prefs.lockAfterMinutes * 60_000L
        ) {
            _state.update { it.copy(locked = true) }
        }
        if (!_state.value.editingSettings && _state.value.configured) startPolling()
    }

    /** Called when the app goes to the background: stop talking to the inverter. */
    fun onStop() {
        started = false
        backgroundSince = System.currentTimeMillis()
        stopPolling()
        AlarmWorker.schedule(getApplication())
    }

    /** Returns false when the password is wrong. */
    fun unlock(password: String): Boolean {
        if (!prefs.checkPassword(password)) return false
        _state.update { it.copy(locked = false) }
        return true
    }

    /** Lock settings changed: make sure we do not lock again right away. */
    fun passwordChanged() {
        backgroundSince = 0
        _state.update { it.copy(locked = false) }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            history().clear()
            _state.update { it.copy(historyTick = it.historyTick + 1) }
        }
    }

    fun editSettings() {
        stopPolling()
        _state.update { it.copy(editingSettings = true, discoveryMessage = null) }
    }

    fun cancelEdit() {
        if (!_state.value.configured) return
        _state.update { it.copy(editingSettings = false) }
        if (started) startPolling()
    }

    fun saveAndConnect(config: ConnectionConfig) {
        settings.save(config)
        demoSeeded = false
        AlarmWorker.schedule(getApplication())
        stopPolling()
        viewModelScope.launch { closeClient() }
        _state.update {
            it.copy(
                config = config, configured = true, editingSettings = false, conn = ConnState.Idle,
                identity = null, data = emptyMap(), lastUpdate = null, typeMismatch = false, via = null,
            )
        }
        startPolling()
    }

    fun refresh() {
        if (_state.value.refreshing) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            pollOnce(force = true)
            _state.update { it.copy(refreshing = false) }
        }
    }

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                val ok = pollOnce(force = false)
                delay(if (ok) POLL_MS else RETRY_MS)
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
        viewModelScope.launch { client?.close() } // free the logger connection while in background
    }

    private suspend fun closeClient() = clientLock.withLock { dropClient() }

    private suspend fun dropClient() {
        try {
            client?.close()
        } catch (_: Exception) {
        }
        client = null
        clientVia = null
    }

    private fun createSource(config: ConnectionConfig, via: Via, quick: Boolean): InverterSource = when (via) {
        Via.DEMO -> FortisClient(DemoTransport())
        Via.HOME_ASSISTANT -> HomeAssistantClient(config.haUrl, config.haToken)
        // In automatic mode fail fast when the inverter is not reachable, then try Home Assistant
        Via.LOCAL -> FortisClient(Transport.create(if (quick) config.copy(timeoutMs = 3000, retries = 0) else config))
    }

    /** Sources to try this round, in order. */
    private fun plan(config: ConnectionConfig): List<Via> = when {
        config.demo -> listOf(Via.DEMO)
        config.source == DataSource.LOCAL -> listOf(Via.LOCAL)
        config.source == DataSource.HOME_ASSISTANT -> listOf(Via.HOME_ASSISTANT)
        // AUTO: stay on Home Assistant for a while, then check again whether the inverter is reachable
        clientVia == Via.HOME_ASSISTANT && System.currentTimeMillis() - lastLocalTry < LOCAL_RETRY_MS -> listOf(Via.HOME_ASSISTANT)
        else -> listOf(Via.LOCAL, Via.HOME_ASSISTANT)
    }

    /** One identify (if needed) + poll round. Returns false on error. */
    private suspend fun pollOnce(force: Boolean): Boolean = clientLock.withLock {
        val config = _state.value.config
        var lastError: Exception? = null
        val order = plan(config)
        for (via in order) {
            try {
                if (clientVia != via || client == null) {
                    dropClient()
                    _state.update { it.copy(conn = if (it.data.isEmpty()) ConnState.Connecting else it.conn) }
                    client = createSource(config, via, quick = order.size > 1)
                    clientVia = via
                }
                val c = client!!
                if (via == Via.LOCAL) lastLocalTry = System.currentTimeMillis()
                if (c.identity == null) {
                    val id = c.identify()
                    _state.update { it.copy(identity = id, typeMismatch = c.typeMatches() == false) }
                }
                val data = c.poll(force)
                store(c, via, data)
                _state.update {
                    it.copy(
                        data = data, conn = ConnState.Connected, via = via, lastUpdate = System.currentTimeMillis(),
                        historyTick = it.historyTick + 1,
                    )
                }
                return@withLock true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (order.size > 1) dropClient() // automatic mode: next round starts again from the preferred source
            }
        }
        _state.update { it.copy(conn = ConnState.Error(describe(lastError ?: Exception("Errore"), config))) }
        false
    }

    /** Keep the reading for the statistics. The demo first gets a simulated year of history. */
    private suspend fun store(source: InverterSource, via: Via, data: Map<String, Any?>) = withContext(Dispatchers.IO) {
        try {
            val demo = via == Via.DEMO
            val db = HistoryStore.get(getApplication(), demo)
            if (demo && !demoSeeded) {
                val today = LocalDate.now()
                val past = DemoTransport.history(365).first.filter { it.date < today }
                val samples = ((source as? FortisClient)?.transport as? DemoTransport)?.todaySamples().orEmpty()
                db.replaceAll(past, samples)
                demoSeeded = true
            }
            db.record(data)
            if (System.currentTimeMillis() - lastPrune > 24 * 3600_000L) {
                db.prune()
                lastPrune = System.currentTimeMillis()
            }
        } catch (e: Exception) {
            android.util.Log.w("Fortis", "history not saved", e)
        }
    }

    fun discover() {
        if (_state.value.discovering) return
        viewModelScope.launch {
            _state.update { it.copy(discovering = true, discoveryMessage = null, discovered = emptyList()) }
            val wifi = getApplication<Application>().applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val lock = wifi.createMulticastLock("fortis-discovery").apply { setReferenceCounted(false) }
            val found = try {
                lock.acquire()
                Discovery.discover(timeoutMs = 2500)
            } catch (e: Exception) {
                _state.update { it.copy(discoveryMessage = "Ricerca non riuscita: ${e.message}") }
                emptyList()
            } finally {
                lock.release()
            }
            _state.update {
                it.copy(
                    discovering = false,
                    discovered = found,
                    discoveryMessage = it.discoveryMessage ?: if (found.isEmpty()) {
                        "Nessuna chiavetta trovata. Controlla di essere sulla stessa rete Wi-Fi, oppure inserisci IP e seriale a mano."
                    } else null,
                )
            }
        }
    }

    override fun onCleared() {
        (client as? FortisClient)?.transport?.closeNow()
    }

    companion object {
        const val POLL_MS = 10_000L
        const val RETRY_MS = 15_000L
        const val LOCAL_RETRY_MS = 5 * 60_000L

        fun describe(e: Exception, config: ConnectionConfig): String = when (e) {
            is HomeAssistantException -> if (config.source == DataSource.AUTO) {
                "Inverter non raggiungibile in casa e Home Assistant non disponibile: ${e.message}"
            } else e.message ?: "Errore di Home Assistant"
            is UnknownHostException -> "Indirizzo ${config.host} non valido."
            is ConnectException, is NoRouteToHostException ->
                "Impossibile collegarsi a ${config.host}:${config.port}. Controlla IP, porta e di essere sulla stessa rete."
            is SocketTimeoutException -> "Nessuna risposta da ${config.host}:${config.port} (timeout)." +
                if (config.kind == com.energeticefficiency.fortis.core.TransportKind.SOLARMAN) {
                    " Controlla il numero di serie della chiavetta."
                } else " Controlla l'indirizzo Modbus e il cablaggio RS485."
            is ModbusExceptionResponse -> "L'inverter ha rifiutato la richiesta: ${e.message}"
            else -> e.message ?: e.javaClass.simpleName
        }
    }
}
