package com.peppe.atmlive.api

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.peppe.atmlive.model.AtmStop
import com.peppe.atmlive.model.StopDetailsResponse
import com.peppe.atmlive.model.StopLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

class AtmBrowserClient(private val context: Context) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    // 1. Trova le fermate ATM reali nel raggio tramite Overpass API (zero blocchi 403)
    suspend fun getNearbyStopsOverpass(lat: Double, lng: Double, radiusMeters: Int): List<AtmStop> =
        withContext(Dispatchers.IO) {
            val query = """
                [out:json][timeout:10];
                (
                  node["public_transport"="platform"](around:$radiusMeters,$lat,$lng);
                  node["highway"="bus_stop"](around:$radiusMeters,$lat,$lng);
                  node["railway"="tram_stop"](around:$radiusMeters,$lat,$lng);
                );
                out body;
            """.trimIndent()

            val request = Request.Builder()
                .url("https://overpass-api.de/api/interpreter")
                .post("data=$query".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .header("User-Agent", "AtmLiveWidget/1.0")
                .build()

            val responseBody = httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("Errore rete fermate (${resp.code})")
                resp.body?.string() ?: throw Exception("Risposta fermate vuota")
            }

            val root = JsonParser.parseString(responseBody).asJsonObject
            val elements = root.getAsJsonArray("elements") ?: return@withContext emptyList()
            val stops = mutableListOf<AtmStop>()

            for (el in elements) {
                val obj = el.asJsonObject
                val tags = obj.getAsJsonObject("tags") ?: continue
                val name = tags.get("name")?.asString ?: continue
                val ref = tags.get("ref")?.asString
                    ?: tags.get("gtfs:stop_id")?.asString
                    ?: tags.get("local_ref")?.asString
                val stopLat = obj.get("lat")?.asDouble
                val stopLng = obj.get("lon")?.asDouble

                if (!ref.isNullOrBlank()) {
                    stops.add(
                        AtmStop(
                            code = ref.trim(),
                            customerCode = ref.trim(),
                            description = name,
                            location = StopLocation(lng = stopLng, lat = stopLat)
                        )
                    )
                }
            }
            stops.distinctBy { it.code }
        }

    // 2. Interroga GiroMilano passando dal contesto WebView (supera Cloudflare/403)
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchStopDetailsViaBrowser(stopCodes: List<String>): Map<String, StopDetailsResponse> {
        if (stopCodes.isEmpty()) return emptyMap()

        return withTimeoutOrNull(18000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val webView = WebView(context.applicationContext)
                    webView.settings.javaScriptEnabled = true
                    webView.settings.domStorageEnabled = true

                    var finished = false
                    fun finish(map: Map<String, StopDetailsResponse>) {
                        if (!finished) {
                            finished = true
                            Handler(Looper.getMainLooper()).post { webView.destroy() }
                            if (cont.isActive) cont.resume(map)
                        }
                    }

                    webView.addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onResult(jsonMap: String) {
                            try {
                                val parsed = mutableMapOf<String, StopDetailsResponse>()
                                val root = JsonParser.parseString(jsonMap).asJsonObject
                                val gson = Gson()
                                for (code in stopCodes) {
                                    val elem = root.get(code)
                                    if (elem != null && elem.isJsonObject) {
                                        parsed[code] = gson.fromJson(elem, StopDetailsResponse::class.java)
                                    }
                                }
                                finish(parsed)
                            } catch (_: Exception) {
                                finish(emptyMap())
                            }
                        }
                    }, "AndroidBridge")

                    val codesJsArray = stopCodes.joinToString(",") { "'$it'" }
                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url?.contains("giromilano.atm.it") == true) {
                                val js = """
                                    (async function() {
                                        const codes = [$codesJsArray];
                                        const out = {};
                                        for (const c of codes) {
                                            try {
                                                const r = await fetch('/tpportal/geodata/pois/stops/' + c, {
                                                    headers: { 'Accept': 'application/json', 'X-Requested-With': 'XMLHttpRequest' }
                                                });
                                                if (r.ok) out[c] = await r.json();
                                            } catch (e) {}
                                        }
                                        AndroidBridge.onResult(JSON.stringify(out));
                                    })();
                                """.trimIndent()
                                view?.evaluateJavascript(js, null)
                            }
                        }
                    }

                    cont.invokeOnCancellation {
                        Handler(Looper.getMainLooper()).post { webView.destroy() }
                    }
                    webView.loadUrl("https://giromilano.atm.it/")
                }
            }
        } ?: emptyMap()
    }
}
