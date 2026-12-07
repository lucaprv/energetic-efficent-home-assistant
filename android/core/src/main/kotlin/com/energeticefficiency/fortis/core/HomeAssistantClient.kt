package com.energeticefficiency.fortis.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalTime
import java.util.Locale

/** A readable Home Assistant problem (message in Italian, shown as is by the app). */
class HomeAssistantException(message: String) : IOException(message)

/** Minimal HTTP access, replaceable in tests. */
fun interface HttpFetcher {
    /** Returns (status code, body). */
    fun fetch(method: String, url: String, token: String, body: String?): Pair<Int, String>
}

object UrlConnectionFetcher : HttpFetcher {
    override fun fetch(method: String, url: String, token: String, body: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            return code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Reads the Fortis integration's entities from Home Assistant through its REST API, so the app works
 * from anywhere Home Assistant is reachable (Nabu Casa, DuckDNS, VPN ...).
 *
 * With an admin token one templated request returns every entity of the integration plus the device
 * info. Without admin rights (the template endpoint is admin only) it falls back to /api/states and
 * recognises the entities by their names.
 */
class HomeAssistantClient(
    baseUrl: String,
    private val token: String,
    private val profile: Profile = Profile.loadResource(),
    private val http: HttpFetcher = UrlConnectionFetcher,
) : InverterSource {
    private val base = normalizeUrl(baseUrl)
    private val json = Json { ignoreUnknownKeys = true }
    private var useStates = false
    private var checked = false
    private val items = profile.items.filter { !it.writable }

    override var identity: Identity? = null
        private set

    private val data = linkedMapOf<String, Any?>()

    override fun typeMatches(): Boolean? {
        val t = identity?.inverterType ?: return null
        return profile.inverterTypes?.contains(t) ?: true
    }

    override suspend fun close() {}

    private suspend fun call(method: String, path: String, body: String? = null): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            try {
                http.fetch(method, base + path, token, body)
            } catch (e: java.net.UnknownHostException) {
                throw HomeAssistantException("Indirizzo di Home Assistant non trovato: ${e.message}")
            } catch (e: javax.net.ssl.SSLException) {
                throw HomeAssistantException("Connessione sicura (HTTPS) a Home Assistant non riuscita: ${e.message}")
            } catch (e: java.net.SocketTimeoutException) {
                throw HomeAssistantException("Home Assistant non risponde (timeout). Controlla l'indirizzo e la porta.")
            } catch (e: java.net.ConnectException) {
                throw HomeAssistantException("Impossibile collegarsi a Home Assistant su $base. Controlla indirizzo e porta.")
            }
        }

    /** Check URL and token once (GET /api/ answers {"message": "API running."}). */
    private suspend fun check() {
        if (checked) return
        val (code, body) = call("GET", "/api/")
        when {
            code == 401 || code == 403 -> throw HomeAssistantException("Token di Home Assistant non valido o scaduto.")
            code == 404 -> throw HomeAssistantException("Su $base non risponde Home Assistant (API non trovata).")
            code !in 200..299 -> throw HomeAssistantException("Home Assistant ha risposto con errore $code.")
            !body.contains("API running", ignoreCase = true) && !body.trimStart().startsWith("{") ->
                throw HomeAssistantException("La risposta di $base non sembra di Home Assistant.")
        }
        checked = true
    }

    override suspend fun identify(): Identity {
        poll(force = true)
        return identity ?: Identity().also { identity = it }
    }

    override suspend fun poll(force: Boolean): Map<String, Any?> {
        check()
        val rows: List<Row> = if (useStates) readStates() else {
            val (code, body) = call("POST", "/api/template", buildJsonObject { put("template", TEMPLATE) }.toString())
            if (code == 401 || code == 403) {
                // token is valid (checked above) but not an admin: use the plain states list
                useStates = true
                readStates()
            } else {
                if (code !in 200..299) throw HomeAssistantException("Home Assistant ha risposto con errore $code al modello.")
                parseTemplate(body)
            }
        }
        if (rows.isEmpty()) {
            throw HomeAssistantException(
                "In Home Assistant non ci sono entità dell'integrazione Fortis. È installata e configurata?",
            )
        }
        val mapped = mapRows(rows)
        if (mapped.isEmpty()) throw HomeAssistantException("Le entità Fortis trovate in Home Assistant non sono riconosciute.")
        data.clear()
        data.putAll(mapped)
        return data.toMap()
    }

    data class Row(val entityId: String, val state: String, val friendlyName: String, val unit: String, val active: List<String>?)

    private fun str(e: JsonElement?): String = (e as? JsonPrimitive)?.contentOrNull ?: ""

    internal fun parseTemplate(body: String): List<Row> {
        val root = try {
            json.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            throw HomeAssistantException("Risposta di Home Assistant non valida.")
        }
        (root["device"] as? JsonObject)?.let { d ->
            val firmware = linkedMapOf<String, String>()
            str(d["sw"]).takeIf { it.isNotEmpty() }?.let { firmware["master"] = it }
            str(d["hw"]).takeIf { it.isNotEmpty() }?.let { firmware["hardware"] = it }
            identity = Identity(
                serial = str(d["serial"]).ifEmpty { null },
                modelName = str(d["model"]).ifEmpty { null },
                inverterType = str(d["model_id"]).toIntOrNull(),
                firmware = firmware,
                raw = mapOf("ha_device_name" to str(d["name"])),
            )
        }
        return (root["entities"] as? JsonArray ?: JsonArray(emptyList())).map { r ->
            val a = r.jsonArray
            Row(str(a[0]), str(a[1]), str(a.getOrNull(2)), str(a.getOrNull(3)), activeList(a.getOrNull(4)))
        }
    }

    private fun activeList(e: JsonElement?): List<String>? =
        (e as? JsonArray)?.map { str(it) }

    private suspend fun readStates(): List<Row> {
        val (code, body) = call("GET", "/api/states")
        if (code !in 200..299) throw HomeAssistantException("Home Assistant ha risposto con errore $code alla lettura degli stati.")
        val all = json.parseToJsonElement(body).jsonArray.map { it.jsonObject }
        // Keep the entities whose id ends with an item name, sharing the most common prefix (= the Fortis device)
        val slugs = items.associateBy { slug(it.name) }
        val prefixes = HashMap<String, Int>()
        val candidates = all.filter { it["entity_id"]?.jsonPrimitive?.content?.startsWith("sensor.") == true }
        for (s in candidates) {
            val obj = s["entity_id"]!!.jsonPrimitive.content.substringAfter('.')
            for (sl in slugs.keys) if (obj.endsWith("_$sl")) prefixes.merge(obj.removeSuffix(sl), 1, Int::plus)
        }
        val prefix = prefixes.maxByOrNull { it.value }?.takeIf { it.value >= 5 }?.key ?: return emptyList()
        if (identity == null) identity = Identity(raw = mapOf("ha_device_name" to prefix.trimEnd('_')))
        return candidates.mapNotNull { s ->
            val id = s["entity_id"]!!.jsonPrimitive.content
            if (!id.substringAfter('.').startsWith(prefix)) return@mapNotNull null
            val attrs = s["attributes"] as? JsonObject
            Row(id, str(s["state"]), str(attrs?.get("friendly_name")), str(attrs?.get("unit_of_measurement")), activeList(attrs?.get("active")))
        }
    }

    /** Match rows to profile items: friendly name ending with the item name, else entity id ending with its slug. */
    internal fun mapRows(rows: List<Row>): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        val byLength = items.sortedByDescending { it.name.length }
        for (row in rows) {
            val fn = row.friendlyName.lowercase(Locale.ROOT)
            val obj = row.entityId.substringAfter('.')
            val item = byLength.firstOrNull { fn.endsWith(it.name.lowercase(Locale.ROOT)) }
                ?: byLength.firstOrNull { obj == slug(it.name) || obj.endsWith("_" + slug(it.name)) }
                ?: continue
            if (item.key in out) continue
            convert(item, row)?.let { out[item.key] = it }
        }
        return out
    }

    internal fun convert(item: Item, row: Row): Any? {
        val state = row.state
        if (item.type == "faults") {
            return row.active ?: if (state.equals("OK", true)) emptyList<String>() else if (state in BAD) null else state.split(", ")
        }
        if (state in BAD) return null
        if (item.lookup.isNotEmpty()) return state
        if (item.type == "hm") return runCatching { LocalTime.parse(state) }.getOrNull()
        var v = state.toDoubleOrNull() ?: return state
        v *= unitFactor(row.unit, item.unit)
        if (row.unit == "°F" && item.unit == "°C") v = (v - 32) * 5 / 9
        return if (item.scale == 1.0 && item.unit != "°C") Math.round(v) else Math.round(v * 1000) / 1000.0
    }

    companion object {
        private val BAD = setOf("unavailable", "unknown", "", "None")

        fun normalizeUrl(url: String): String {
            var u = url.trim().trimEnd('/')
            if (u.isNotEmpty() && !u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
            return u
        }

        /** Home Assistant style slug: lower case, non alphanumerics to "_". */
        fun slug(text: String): String =
            text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')

        internal fun unitFactor(from: String, to: String?): Double = when {
            from == to || to == null -> 1.0
            from == "kW" && to == "W" -> 1000.0
            from == "MW" && to == "W" -> 1_000_000.0
            from == "Wh" && to == "kWh" -> 0.001
            from == "MWh" && to == "kWh" -> 1000.0
            from == "mA" && to == "A" -> 0.001
            else -> 1.0
        }

        /**
         * Rendered by Home Assistant: the Fortis device info and, for each of its entities,
         * [entity_id, state, friendly_name, unit, active faults]. Uses only standard template functions.
         */
        val TEMPLATE = """
            {%- set ents = integration_entities('fortis') -%}
            {%- set d = ents | first | default('') -%}
            {%- set did = device_id(d) if d else none -%}
            {%- set ns = namespace(rows=[]) -%}
            {%- for s in expand(ents) if device_id(s.entity_id) == did -%}
            {%- set ns.rows = ns.rows + [[s.entity_id, s.state, s.attributes.friendly_name | default(''), s.attributes.unit_of_measurement | default(''), s.attributes.active | default(none)]] -%}
            {%- endfor -%}
            {{ {'device': {'name': device_attr(d, 'name_by_user') or device_attr(d, 'name'), 'model': device_attr(d, 'model'), 'serial': device_attr(d, 'serial_number'), 'model_id': device_attr(d, 'model_id'), 'sw': device_attr(d, 'sw_version'), 'hw': device_attr(d, 'hw_version')} if did else none, 'entities': ns.rows} | tojson }}
        """.trimIndent()
    }
}
