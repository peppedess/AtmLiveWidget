package com.peppe.atmlive.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.peppe.atmlive.api.AtmNetworkClient
import com.peppe.atmlive.model.WidgetDepartureItem
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

class TransitRepository(private val context: Context) {
    private val client = AtmNetworkClient()
    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    suspend fun fetchLiveDepartures(radiusMeters: Int = 650): Result<List<WidgetDepartureItem>> {
        return try {
            val location: Location = fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                CancellationTokenSource().token
            ).await() ?: fusedLocationClient.lastLocation.await()
            ?: return Result.failure(Exception("Attiva GPS e permessi posizione"))

            // Prova prima ATM Proxy diretto, poi i mirror Overpass
            var enrichedStops = client.getNearbyStopsAtmProxy(location.latitude, location.longitude, radiusMeters)
            if (enrichedStops.isEmpty()) {
                enrichedStops = client.getNearbyStopsOverpass(location.latitude, location.longitude, radiusMeters)
            }

            if (enrichedStops.isEmpty()) {
                return Result.success(emptyList())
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
            }.sortedBy { it.second }.take(6)

            val items = mutableListOf<WidgetDepartureItem>()
            for ((enriched, dist) in sortedStops) {
                val stop = enriched.stop
                val code = stop.code?.takeIf { it.isNotBlank() } ?: stop.customerCode ?: ""
                val details = client.getStopLiveDetails(code)
                val stopTitle = details?.description?.takeIf { it.isNotBlank() }
                    ?: stop.description
                    ?: "Fermata"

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
                        items.add(
                            WidgetDepartureItem(
                                stopName = stopTitle,
                                distanceMeters = dist,
                                lineCode = lineCode,
                                direction = dest,
                                waitTime = wait
                            )
                        )
                    }
                } else if (enriched.osmLines.isNotEmpty()) {
                    enriched.osmLines.forEach { lineNum ->
                        items.add(
                            WidgetDepartureItem(
                                stopName = stopTitle,
                                distanceMeters = dist,
                                lineCode = lineNum,
                                direction = stopTitle,
                                waitTime = "Orario prog."
                            )
                        )
                    }
                }
            }
            Result.success(items.take(12))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
