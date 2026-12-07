package com.peppe.atmlive.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.peppe.atmlive.api.AtmNetworkClient
import com.peppe.atmlive.api.Schedule
import com.peppe.atmlive.model.WidgetDepartureItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

class TransitRepository(private val context: Context) {
    private val client = AtmNetworkClient(context)
    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    suspend fun fetchLiveDepartures(radiusMeters: Int = 650): Result<List<WidgetDepartureItem>> {
        return try {
            val result = withTimeoutOrNull(8500L) {
                val location: Location = fusedLocationClient.lastLocation.await()
                    ?: withTimeoutOrNull(3000L) {
                        fusedLocationClient.getCurrentLocation(
                            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                            CancellationTokenSource().token
                        ).await()
                    }
                    ?: return@withTimeoutOrNull Result.failure(Exception("Attiva GPS e permessi posizione"))

                // 1. Fermate intorno al GPS (cache -> ATM Proxy -> Overpass -> cache scaduta)
                val enrichedStops = client.getNearbyStops(location.latitude, location.longitude, radiusMeters)

                if (enrichedStops.isEmpty()) {
                    return@withTimeoutOrNull Result.success(emptyList())
                }

                val sortedStops = enrichedStops.map { item ->
                    val dist = if (item.stop.distance != null && item.stop.distance > 0) {
                        item.stop.distance.roundToInt()
                    } else if (item.stop.location?.lat != null && item.stop.location.lng != null) {
                        val results = FloatArray(1)
                        Location.distanceBetween(
                            location.latitude, location.longitude,
                            item.stop.location.lat, item.stop.location.lng,
                            results
                        )
                        results[0].roundToInt()
                    } else {
                        0
                    }
                    Pair(item, dist)
                }.sortedBy { it.second }.take(5)

                // 2. Interroga tutte le fermate IN PARALLELO (veloce, sotto 1.5s)
                val items = coroutineScope {
                    sortedStops.map { (enriched, dist) ->
                        async {
                            val stop = enriched.stop
                            val code = stop.code?.takeIf { it.isNotBlank() } ?: stop.customerCode ?: ""
                            val details = client.getStopLiveDetails(code)
                            val stopTitle = details?.description?.takeIf { it.isNotBlank() }
                                ?: stop.description
                                ?: "Fermata"

                            val stopItems = mutableListOf<WidgetDepartureItem>()
                            val liveLines = details?.lines
                            if (!liveLines.isNullOrEmpty()) {
                                liveLines.forEach { line ->
                                    val lineCode = line.lineInfo?.lineCode ?: "?"
                                    val rawDesc = line.lineInfo?.lineDescription ?: ""
                                    val dest = if (rawDesc.contains("-")) {
                                        rawDesc.substringAfterLast("-").trim()
                                    } else {
                                        rawDesc.ifBlank { stopTitle }
                                    }
                                    val wait = line.waitMessage?.ifBlank { "In arrivo" } ?: "N/D"
                                    stopItems.add(
                                        WidgetDepartureItem(
                                            stopName = stopTitle,
                                            distanceMeters = dist,
                                            lineCode = lineCode,
                                            direction = dest,
                                            waitTime = wait,
                                            stopCode = code
                                        )
                                    )
                                }
                            }
                            if (stopItems.isEmpty()) {
                                // Niente tempi reali: orari programmati dal GTFS incluso nell'app
                                Schedule.next(context, code).take(4).forEach { dep ->
                                    stopItems.add(
                                        WidgetDepartureItem(
                                            stopName = stopTitle,
                                            distanceMeters = dist,
                                            lineCode = dep.line,
                                            direction = dep.headsign.ifBlank { stopTitle },
                                            waitTime = if (dep.minutesAway == 0) "ora*" else "${dep.minutesAway} min*",
                                            stopCode = code
                                        )
                                    )
                                }
                            }
                            if (stopItems.isEmpty()) {
                                // Nessun dato: mostra comunque la fermata, il tocco apre ATM
                                stopItems.add(
                                    WidgetDepartureItem(
                                        stopName = if (code.isNotBlank()) "Fermata $code" else stopTitle,
                                        distanceMeters = dist,
                                        lineCode = "ATM",
                                        direction = stopTitle,
                                        waitTime = "Apri ›",
                                        stopCode = code
                                    )
                                )
                            }
                            stopItems
                        }
                    }.awaitAll().flatten()
                }
                Result.success(items.take(20))
            }
            result ?: Result.failure(Exception("Rete lenta: tocca ↻ per riprovare"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
