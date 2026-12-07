package com.peppe.atmlive.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.peppe.atmlive.api.AtmBrowserClient
import com.peppe.atmlive.model.WidgetDepartureItem
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

class TransitRepository(private val context: Context) {
    private val client = AtmBrowserClient(context)
    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    suspend fun fetchLiveDepartures(radiusMeters: Int = 650): Result<List<WidgetDepartureItem>> {
        return try {
            val location: Location = fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                CancellationTokenSource().token
            ).await() ?: fusedLocationClient.lastLocation.await()
            ?: return Result.failure(Exception("Attiva GPS e permessi posizione"))

            val stops = client.getNearbyStopsOverpass(location.latitude, location.longitude, radiusMeters)
            if (stops.isEmpty()) {
                return Result.success(emptyList())
            }

            val sortedStops = stops.mapNotNull { stop ->
                val validCode = stop.code?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val dist = if (stop.location?.lat != null && stop.location.lng != null) {
                    val results = FloatArray(1)
                    Location.distanceBetween(
                        location.latitude, location.longitude,
                        stop.location.lat, stop.location.lng,
                        results
                    )
                    results[0].roundToInt()
                } else {
                    0
                }
                Triple(stop, validCode, dist)
            }.sortedBy { it.third }.take(6)

            val codes = sortedStops.map { it.second }
            val detailsMap = client.fetchStopDetailsViaBrowser(codes)

            val items = mutableListOf<WidgetDepartureItem>()
            for ((stop, stopCode, dist) in sortedStops) {
                val details = detailsMap[stopCode] ?: continue
                val stopTitle = details.description?.takeIf { it.isNotBlank() }
                    ?: stop.description
                    ?: "Fermata $stopCode"

                details.lines?.forEach { line ->
                    val code = line.lineInfo?.lineCode ?: "?"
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
                            lineCode = code,
                            direction = dest,
                            waitTime = wait
                        )
                    )
                }
            }
            Result.success(items.take(12))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
