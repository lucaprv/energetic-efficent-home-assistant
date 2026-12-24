package com.energeticefficiency.girasole

import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.DemoTransport
import com.energeticefficiency.fortis.core.FortisClient
import com.energeticefficiency.fortis.core.HomeAssistantClient
import com.energeticefficiency.fortis.core.HomeAssistantException
import com.energeticefficiency.fortis.core.Identity
import com.energeticefficiency.fortis.core.InverterSource
import com.energeticefficiency.fortis.core.ModbusExceptionResponse
import com.energeticefficiency.fortis.core.Transport
import com.energeticefficiency.fortis.core.TransportKind
import kotlinx.coroutines.CancellationException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class Via { LOCAL, REMOTE, HOME_ASSISTANT, DEMO }

class Reading(val via: Via, val identity: Identity?, val typeMatches: Boolean?, val data: Map<String, Any?>)

/** Reads the inverter from the configured source. Never writes: controls stay disabled in the client. */
class InverterReader(private val config: ConnectionConfig, private val plant: Plant) {
    private var source: InverterSource? = null
    private var via: Via? = null
    private var lastLocalTry = 0L

    val demo: DemoTransport? get() = (source as? FortisClient)?.transport as? DemoTransport

    /** Every way to reach the inverter, best first: home network, remote address, Home Assistant. */
    private val all: List<Via> = when {
        config.demo -> listOf(Via.DEMO)
        else -> buildList {
            if (config.usesLocal) {
                if (config.host.isNotBlank()) add(Via.LOCAL)
                if (plant.remoteHost.isNotBlank()) add(Via.REMOTE)
            }
            if (config.usesHomeAssistant) add(Via.HOME_ASSISTANT)
        }
    }

    /** Away from home: keep what works for a while before trying the home network again. */
    private fun order(): List<Via> {
        val current = via
        val recent = System.currentTimeMillis() - lastLocalTry < LOCAL_RETRY_MS
        return if (current != null && current != Via.LOCAL && recent) listOf(current) + (all - Via.LOCAL - current) else all
    }

    private fun open(target: Via): InverterSource = when (target) {
        Via.DEMO -> FortisClient(DemoTransport())
        Via.HOME_ASSISTANT -> HomeAssistantClient(config.haUrl, config.haToken)
        // With an alternative available, give up quickly on the home network
        Via.LOCAL -> FortisClient(Transport.create(if (all.size > 1) config.copy(timeoutMs = 3000, retries = 0) else config))
        Via.REMOTE -> FortisClient(Transport.create(config.copy(host = plant.remoteHost, port = plant.remotePort, timeoutMs = 10_000, retries = 1)))
    }

    suspend fun read(force: Boolean, identify: Boolean = true): Reading {
        var error: Exception? = null
        val targets = order()
        for (target in targets) {
            try {
                if (via != target || source == null) {
                    close()
                    source = open(target)
                    via = target
                }
                val s = source!!
                if (target == Via.LOCAL) lastLocalTry = System.currentTimeMillis()
                if (identify && s.identity == null) s.identify()
                val data = s.poll(force)
                return Reading(target, s.identity, s.typeMatches(), data)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e
                if (targets.size > 1) close()
            }
        }
        throw error ?: IllegalStateException("Nessuna sorgente")
    }

    /** Free the logger, which accepts few connections. The next read opens it again. */
    suspend fun disconnect() {
        runCatching { source?.close() }
    }

    suspend fun close() {
        disconnect()
        source = null
        via = null
    }

    companion object {
        private const val LOCAL_RETRY_MS = 5 * 60_000L

        fun describe(e: Exception, config: ConnectionConfig, plant: Plant): String = when (e) {
            is HomeAssistantException -> (if (config.source == DataSource.AUTO) "Inverter non raggiungibile direttamente. " else "") +
                (e.message ?: "Errore di Home Assistant")
            is UnknownHostException -> "Indirizzo non trovato. Controlla la connessione del telefono e l'indirizzo inserito."
            is ConnectException, is NoRouteToHostException ->
                if (plant.remoteHost.isBlank()) "Impossibile collegarsi a ${config.host}:${config.port}. Il telefono è sul Wi-Fi di casa?"
                else "Impossibile collegarsi, né in casa né a ${plant.remoteHost}:${plant.remotePort}. La porta è aperta sul router?"
            is SocketTimeoutException -> "Nessuna risposta da ${plant.remoteHost.ifBlank { config.host }}. " +
                if (config.kind == TransportKind.SOLARMAN) "Controlla il numero di serie e chiudi le altre app che usano la chiavetta."
                else "Controlla l'indirizzo Modbus e il cavo RS485."
            is ModbusExceptionResponse -> "L'inverter ha rifiutato la richiesta: ${e.message}"
            else -> e.message ?: e.javaClass.simpleName
        }
    }
}
