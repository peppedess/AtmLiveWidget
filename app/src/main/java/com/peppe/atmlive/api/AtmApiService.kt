package com.peppe.atmlive.api

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.peppe.atmlive.model.AtmStop
import com.peppe.atmlive.model.StopDetailsResponse
import com.peppe.atmlive.model.StopLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class AtmNetworkClient {
    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    data class EnrichedStop(
        val stop: AtmStop,
        val osmLines: List<String>
    )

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

                httpClient.newCall(request).execute().use { resp ->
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

    // 1B. Failover su più server Overpass (evita 502 Bad Gateway)
    suspend fun getNearbyStopsOverpass(lat: Double, lng: Double, radiusMeters: Int): List<EnrichedStop> =
        withContext(Dispatchers.IO) {
            val mirrors = listOf(
                "https://overpass.kumi.systems/api/interpreter",
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
                "https://overpass-api.de/api/interpreter"
            )

            val query = "[out:json][timeout:8];(" +
                "node[\"public_transport\"=\"platform\"](around:$radiusMeters,$lat,$lng);" +
                "node[\"highway\"=\"bus_stop\"](around:$radiusMeters,$lat,$lng);" +
                "node[\"railway\"=\"tram_stop\"](around:$radiusMeters,$lat,$lng);" +
                ");out body;"
            val encodedBody = "data=" + URLEncoder.encode(query, "UTF-8")

            var lastError: Exception? = null
            for (mirror in mirrors) {
                try {
                    val request = Request.Builder()
                        .url(mirror)
                        .post(encodedBody.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                        .header("User-Agent", "AtmLiveWidget/1.0")
                        .build()

                    val responseBody = httpClient.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                        resp.body?.string() ?: throw Exception("Empty")
                    }

                    if (!responseBody.trim().startsWith("{")) continue

                    val root = JsonParser.parseString(responseBody).asJsonObject
                    val elements = root.getAsJsonArray("elements") ?: continue
                    val results = mutableListOf<EnrichedStop>()

                    for (el in elements) {
                        val obj = el.asJsonObject
                        val tags = obj.getAsJsonObject("tags") ?: continue
                        val name = tags.get("name")?.asString ?: continue
                        val ref = tags.get("ref")?.asString
                            ?: tags.get("gtfs:stop_id")?.asString
                            ?: tags.get("local_ref")?.asString
                            ?: ""
                        val routeRef = tags.get("route_ref")?.asString
                            ?: tags.get("lines")?.asString
                            ?: ""
                        val linesList = routeRef.split(";", ",", "/")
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
                    if (results.isNotEmpty()) {
                        return@withContext results.distinctBy { "${it.stop.description}_${it.stop.code}" }
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }
            throw Exception("Server fermate occupati (${lastError?.message ?: "riprova"})")
        }

    // 2. Tempi reali per singola fermata via proxy.ashx
    suspend fun getStopLiveDetails(stopCode: String): StopDetailsResponse? =
        withContext(Dispatchers.IO) {
            if (stopCode.isBlank()) return@withContext null
            try {
                val formBody = FormBody.Builder()
                    .add("url", "tpportal/geodata/pois/stops/$stopCode")
                    .build()

                val request = Request.Builder()
                    .url("https://giromilano.atm.it/proxy.ashx")
                    .post(formBody)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                    .header("Origin", "https://giromilano.atm.it")
                    .header("Referer", "https://giromilano.atm.it/")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    if (!body.trim().startsWith("{")) return@withContext null
                    gson.fromJson(body, StopDetailsResponse::class.java)
                }
            } catch (_: Exception) {
                null
            }
        }
}
