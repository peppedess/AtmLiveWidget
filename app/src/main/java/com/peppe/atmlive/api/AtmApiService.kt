package com.peppe.atmlive.api

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.peppe.atmlive.model.AtmStop
import com.peppe.atmlive.model.StopDetailsResponse
import com.peppe.atmlive.model.StopLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit

class AtmNetworkClient(private val context: Context) {
    private val gson = Gson()
    private val prefs = context.applicationContext
        .getSharedPreferences("atm_stops_cache", Context.MODE_PRIVATE)

    // DNS di sistema, con fallback DNS-over-HTTPS di Google se il DNS della rete non risponde.
    // Nota: non aggira le restrizioni di rete in background di Android (Doze/App Standby).
    private val resilientDns = object : Dns {
        private val dohClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()

        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (e: UnknownHostException) {
                try {
                    val req = Request.Builder()
                        .url("https://8.8.8.8/resolve?name=$hostname&type=A")
                        .header("Accept", "application/dns-json")
                        .build()
                    val body = dohClient.newCall(req).execute().use { it.body?.string() } ?: throw e
                    val answers = JsonParser.parseString(body).asJsonObject.getAsJsonArray("Answer") ?: throw e
                    val ips = mutableListOf<InetAddress>()
                    for (ans in answers) {
                        val obj = ans.asJsonObject
                        if (obj.get("type")?.asInt == 1) {
                            val ip = obj.get("data")?.asString ?: continue
                            ips.add(InetAddress.getByName(ip))
                        }
                    }
                    if (ips.isEmpty()) throw e
                    ips
                } catch (_: Exception) {
                    throw e
                }
            }
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .dns(resilientDns)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // Tempi massimi per singola chiamata: il widget ha ~8.5s in tutto
    private val atmProxyClient = httpClient.newBuilder().callTimeout(3, TimeUnit.SECONDS).build()
    private val overpassClient = httpClient.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()

    data class EnrichedStop(
        val stop: AtmStop,
        val osmLines: List<String>
    )

    // ---- Cache locale delle fermate (le fermate cambiano raramente) ----

    private fun cacheKey(lat: Double, lng: Double, radiusMeters: Int): String =
        String.format(Locale.US, "stops_%.3f_%.3f_r%d", lat, lng, radiusMeters)

    private fun saveCache(key: String, lat: Double, lng: Double, list: List<EnrichedStop>) {
        if (list.isEmpty()) return
        val json = gson.toJson(list)
        prefs.edit()
            .putString(key, json)
            .putLong("${key}_ts", System.currentTimeMillis())
            .putString(LAST_KEY, json)
            .putString("${LAST_KEY}_pos", String.format(Locale.US, "%f,%f", lat, lng))
            .apply()
    }

    // Ultimo risultato buono, usato se siamo entro LAST_MAX_DIST_M da dove è stato preso
    private fun loadLastNearby(lat: Double, lng: Double): List<EnrichedStop> {
        val pos = prefs.getString("${LAST_KEY}_pos", null)?.split(",") ?: return emptyList()
        val lastLat = pos.getOrNull(0)?.toDoubleOrNull() ?: return emptyList()
        val lastLng = pos.getOrNull(1)?.toDoubleOrNull() ?: return emptyList()
        val dist = FloatArray(1)
        android.location.Location.distanceBetween(lat, lng, lastLat, lastLng, dist)
        return if (dist[0] <= LAST_MAX_DIST_M) loadCache(LAST_KEY) else emptyList()
    }

    private fun loadCache(key: String): List<EnrichedStop> {
        val json = prefs.getString(key, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<EnrichedStop>>() {}.type
            gson.fromJson<List<EnrichedStop>>(json, type)
                ?.filter { it.stop?.description != null }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun isCacheFresh(key: String): Boolean =
        System.currentTimeMillis() - prefs.getLong("${key}_ts", 0L) < CACHE_TTL_MS

    // Punto d'ingresso: cache valida -> proxy ATM -> Overpass -> cache scaduta
    suspend fun getNearbyStops(lat: Double, lng: Double, radiusMeters: Int): List<EnrichedStop> =
        withContext(Dispatchers.IO) {
            // 0. Elenco fermate incluso nell'app: nessuna rete, nessun server da attendere
            val offline = OfflineStops.nearby(context, lat, lng, radiusMeters)
            if (offline.isNotEmpty()) return@withContext offline

            val key = cacheKey(lat, lng, radiusMeters)
            val cached = loadCache(key)
            if (cached.isNotEmpty() && isCacheFresh(key)) return@withContext cached

            var fresh = getNearbyStopsAtmProxy(lat, lng, radiusMeters)
            var overpassError: Exception? = null
            if (fresh.isEmpty()) {
                fresh = try {
                    getNearbyStopsOverpass(lat, lng, radiusMeters)
                } catch (e: Exception) {
                    overpassError = e
                    emptyList()
                }
            }

            if (fresh.isNotEmpty()) {
                saveCache(key, lat, lng, fresh)
                return@withContext fresh
            }
            if (cached.isNotEmpty()) return@withContext cached // meglio dati vecchi che niente
            val lastNearby = loadLastNearby(lat, lng)
            if (lastNearby.isNotEmpty()) return@withContext lastNearby
            overpassError?.let { throw it }
            emptyList()
        }

    // 1A. Prova prima il proxy ufficiale ATM per le fermate intorno al GPS
    suspend fun getNearbyStopsAtmProxy(lat: Double, lng: Double, radiusMeters: Int): List<EnrichedStop> =
        withContext(Dispatchers.IO) {
            try {
                val targetUrl = "tpportal/geodata/pois/stops?lat=$lat&lng=$lng&radius=$radiusMeters"
                val formBody = FormBody.Builder()
                    .add("url", targetUrl)
                    .build()

                val request = Request.Builder()
                    .url("https://giromilano.atm.it/proxy.ashx")
                    .post(formBody)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                    .header("Origin", "https://giromilano.atm.it")
                    .header("Referer", "https://giromilano.atm.it/")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()

                atmProxyClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    val body = resp.body?.string() ?: return@withContext emptyList()
                    if (!body.trim().startsWith("{")) return@withContext emptyList()

                    val root = JsonParser.parseString(body).asJsonObject
                    val stopsArr = root.getAsJsonArray("Stops") ?: return@withContext emptyList()
                    val list = mutableListOf<EnrichedStop>()
                    for (el in stopsArr) {
                        val stop = gson.fromJson(el, AtmStop::class.java)
                        if (!stop.description.isNullOrBlank()) {
                            list.add(EnrichedStop(stop = stop, osmLines = emptyList()))
                        }
                    }
                    list
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    // 1B. Overpass: interroga tutti i mirror IN PARALLELO, vince la prima risposta valida
    private suspend fun raceOverpass(query: String): String = coroutineScope {
        val encodedBody = "data=" + URLEncoder.encode(query, "UTF-8")
        val calls = OVERPASS_MIRRORS.map { mirror ->
            overpassClient.newCall(
                Request.Builder()
                    .url(mirror)
                    .post(encodedBody.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .header("User-Agent", "AtmLiveWidget/1.0")
                    .build()
            )
        }
        val results = Channel<Result<String>>(calls.size)
        calls.forEach { call ->
            launch(Dispatchers.IO) {
                results.send(runCatching {
                    call.execute().use { resp ->
                        if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                        val body = resp.body?.string() ?: throw Exception("Risposta vuota")
                        if (!body.trimStart().startsWith("{")) throw Exception("Risposta non valida")
                        if (body.contains("runtime error")) throw Exception("Server sovraccarico")
                        body
                    }
                })
            }
        }
        try {
            var lastError: Throwable? = null
            repeat(calls.size) {
                val r = results.receive()
                val body = r.getOrNull()
                if (body != null) return@coroutineScope body
                lastError = r.exceptionOrNull()
            }
            throw Exception("Server fermate occupati (${lastError?.message ?: "riprova"})")
        } finally {
            calls.forEach { it.cancel() } // chiude le richieste ancora in corso
        }
    }

    suspend fun getNearbyStopsOverpass(lat: Double, lng: Double, radiusMeters: Int): List<EnrichedStop> =
        withContext(Dispatchers.IO) {
            // Query leggera (solo nodi fermata): la versione con le relation delle linee era
            // troppo pesante e i server rispondevano 502/504. Le linee arrivano comunque dai
            // tempi reali ATM; route_ref di OSM resta come ripiego.
            val query = "[out:json][timeout:6];(" +
                "node[\"public_transport\"=\"platform\"](around:$radiusMeters,$lat,$lng);" +
                "node[\"highway\"=\"bus_stop\"](around:$radiusMeters,$lat,$lng);" +
                "node[\"railway\"=\"tram_stop\"](around:$radiusMeters,$lat,$lng);" +
                ");out body;"

            val responseBody = raceOverpass(query)
            val root = JsonParser.parseString(responseBody).asJsonObject
            val elements = root.getAsJsonArray("elements")
                ?: return@withContext emptyList()
            // Linee per fermata, ricavate dalle relation di tipo route (members)
            val nodeRoutes = mutableMapOf<Long, MutableSet<String>>()
            for (el in elements) {
                val obj = el.asJsonObject
                if (obj.get("type")?.asString != "relation") continue
                val lineRef = obj.getAsJsonObject("tags")?.get("ref")?.asString?.trim()
                if (lineRef.isNullOrEmpty()) continue
                val members = obj.getAsJsonArray("members") ?: continue
                for (m in members) {
                    val mObj = m.asJsonObject
                    if (mObj.get("type")?.asString != "node") continue
                    val nodeId = mObj.get("ref")?.asLong ?: continue
                    nodeRoutes.getOrPut(nodeId) { linkedSetOf() }.add(lineRef)
                }
            }

            val results = mutableListOf<EnrichedStop>()

            for (el in elements) {
                val obj = el.asJsonObject
                if (obj.get("type")?.asString != "node") continue
                val nodeId = obj.get("id")?.asLong
                val tags = obj.getAsJsonObject("tags") ?: continue
                val name = tags.get("name")?.asString ?: continue
                val ref = tags.get("ref")?.asString
                    ?: tags.get("gtfs:stop_id")?.asString
                    ?: tags.get("local_ref")?.asString
                    ?: ""
                val routeRef = tags.get("route_ref")?.asString
                    ?: tags.get("lines")?.asString
                    ?: ""
                val linesList = nodeId?.let { nodeRoutes[it] }?.toList()?.takeIf { it.isNotEmpty() }
                    ?: routeRef.split(";", ",", "/")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }

                val stopLat = obj.get("lat")?.asDouble
                val stopLng = obj.get("lon")?.asDouble

                results.add(
                    EnrichedStop(
                        stop = AtmStop(
                            code = ref.trim(),
                            customerCode = ref.trim(),
                            description = name,
                            location = StopLocation(lng = stopLng, lat = stopLat)
                        ),
                        osmLines = linesList
                    )
                )
            }
            return@withContext results.distinctBy { "${it.stop.description}_${it.stop.code}" }
        }

    // Ultimo errore dei tempi reali, per mostrare un messaggio utile nel widget
    @Volatile var lastLiveError: String? = null
        private set

    private fun liveRequest(builder: Request.Builder): Request = builder
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
        .header("Accept", "application/json, text/plain, */*")
        .header("Accept-Language", "it-IT,it;q=0.9,en;q=0.8")
        .header("Origin", "https://giromilano.atm.it")
        .header("Referer", "https://giromilano.atm.it/")
        .build()

    private fun tryLive(request: Request): StopDetailsResponse? =
        try {
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                when {
                    !resp.isSuccessful -> { lastLiveError = "HTTP ${resp.code}"; null }
                    !body.trimStart().startsWith("{") -> {
                        lastLiveError = if (body.contains("denied", ignoreCase = true)) "accesso negato" else "risposta non JSON"
                        null
                    }
                    else -> gson.fromJson(body, StopDetailsResponse::class.java)
                }
            }
        } catch (e: Exception) {
            lastLiveError = e.message ?: e.javaClass.simpleName
            null
        }

    // 2. Tempi reali per singola fermata: endpoint attuale di GiroMilano, poi quello vecchio
    suspend fun getStopLiveDetails(stopCode: String): StopDetailsResponse? =
        withContext(Dispatchers.IO) {
            if (stopCode.isBlank()) return@withContext null
            // Se ATM ha appena rifiutato l'accesso (403), non insistere per un po'
            if (System.currentTimeMillis() < liveBlockedUntil) return@withContext null
            val code = URLEncoder.encode(stopCode.trim(), "UTF-8")

            val current = tryLive(liveRequest(Request.Builder()
                .url("https://giromilano.atm.it/proxy.tpportal/api/tpPortal/geodata/pois/stops/$code")
                .get()))
            if (current != null) { lastLiveError = null; return@withContext current }

            val legacy = tryLive(liveRequest(Request.Builder()
                .url("https://giromilano.atm.it/proxy.ashx")
                .post(FormBody.Builder().add("url", "tpportal/geodata/pois/stops/$code").build())
                .header("X-Requested-With", "XMLHttpRequest")))
            if (legacy != null) lastLiveError = null
            else if (lastLiveError == "HTTP 403" || lastLiveError == "accesso negato") {
                liveBlockedUntil = System.currentTimeMillis() + LIVE_BACKOFF_MS
            }
            legacy
        }

    companion object {
        private const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000 // 7 giorni
        private const val LAST_KEY = "stops_last"
        private const val LIVE_BACKOFF_MS = 15L * 60 * 1000
        @Volatile private var liveBlockedUntil = 0L
        private const val LAST_MAX_DIST_M = 1500f
        private val OVERPASS_MIRRORS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
        )
    }
}
