package com.energeticefficiency.fortis

import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DiscoveredLogger
import com.energeticefficiency.fortis.core.Discovery
import com.energeticefficiency.fortis.core.FortisClient
import com.energeticefficiency.fortis.core.Identity
import com.energeticefficiency.fortis.core.ModbusExceptionResponse
import com.energeticefficiency.fortis.core.Transport
import kotlinx.coroutines.CancellationException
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
    val identity: Identity? = null,
    val typeMismatch: Boolean = false,
    val data: Map<String, Any?> = emptyMap(),
    val lastUpdate: Long? = null,
    val refreshing: Boolean = false,
    val discovering: Boolean = false,
    val discovered: List<DiscoveredLogger> = emptyList(),
    val discoveryMessage: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val _state = MutableStateFlow(UiState(settings.load(), settings.configured))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var client: FortisClient? = null
    private val clientLock = Mutex()
    private var pollJob: Job? = null
    private var started = false

    /** Called when the screen becomes visible. */
    fun onStart() {
        started = true
        if (!_state.value.editingSettings && _state.value.configured) startPolling()
    }

    /** Called when the app goes to the background: stop talking to the inverter. */
    fun onStop() {
        started = false
        stopPolling()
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
        stopPolling()
        viewModelScope.launch { closeClient() }
        _state.update {
            it.copy(
                config = config, configured = true, editingSettings = false, conn = ConnState.Idle,
                identity = null, data = emptyMap(), lastUpdate = null, typeMismatch = false,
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
        viewModelScope.launch { client?.transport?.close() } // free the logger connection while in background
    }

    private suspend fun closeClient() = clientLock.withLock {
        client?.close()
        client = null
    }

    /** One identify (if needed) + poll round. Returns false on error. */
    private suspend fun pollOnce(force: Boolean): Boolean = clientLock.withLock {
        val config = _state.value.config
        try {
            var c = client
            if (c == null || c.identity == null) {
                _state.update { it.copy(conn = if (it.data.isEmpty()) ConnState.Connecting else it.conn) }
                c = client ?: FortisClient(Transport.create(config)).also { client = it }
                val id = c.identify()
                _state.update { it.copy(identity = id, typeMismatch = c.typeMatches() == false) }
            }
            val data = c.poll(force)
            _state.update { it.copy(data = data, conn = ConnState.Connected, lastUpdate = System.currentTimeMillis()) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(conn = ConnState.Error(describe(e, config))) }
            false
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
        client?.transport?.closeNow()
    }

    companion object {
        const val POLL_MS = 10_000L
        const val RETRY_MS = 15_000L

        fun describe(e: Exception, config: ConnectionConfig): String = when (e) {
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
