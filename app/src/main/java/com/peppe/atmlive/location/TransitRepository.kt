package com.peppe.atmlive.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.peppe.atmlive.api.AtmApiService
import com.peppe.atmlive.model.WidgetDepartureItem
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

class TransitRepository(private val context: Context) {
    private val api = AtmApiService.create()
    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    suspend fun fetchLiveDepartures(radiusMeters: Int = 650): Result<List<WidgetDepartureItem>> {
        return try {
            val location: Location = fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                CancellationTokenSource().token
            ).await() ?: fusedLocationClient.lastLocation.await()
            ?: return Result.failure(Exception("Attiva GPS e permessi posizione"))

            val nearby = api.getNearbyStops(location.latitude, location.longitude, radiusMeters)
            val stops = nearby.stops ?: emptyList()

            if (stops.isEmpty()) {
                return Result.success(emptyList())
            }

            // Calcola distanza reale in metri se non fornita dall'API e ordina per vicinanza
            val sortedStops = stops.mapNotNull { stop ->
                val validCode = stop.code?.takeIf { it.isNotBlank() }
                    ?: stop.customerCode?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null

                val dist = if (stop.distance != null && stop.distance > 0) {
                    stop.distance.roundToInt()
                } else if (stop.location?.lat != null && stop.location.lng != null) {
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
            }.sortedBy { it.third }.take(5)

            val items = mutableListOf<WidgetDepartureItem>()
            for ((stop, stopCode, dist) in sortedStops) {
                try {
                    val details = api.getStopDetails(stopCode)
                    val stopTitle = details.description?.takeIf { it.isNotBlank() }
                        ?: stop.description
                        ?: "Fermata $stopCode"

                    details.lines?.forEach { line ->
                        val code = line.lineInfo?.lineCode ?: "?"
                        val rawDesc = line.lineInfo?.lineDescription ?: ""
                        // Estrae la destinazione se presente nel formato "Origine - Destinazione"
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
                } catch (_: Exception) {
                    // Continua con la prossima fermata se una singola richiesta fallisce
                }
            }
            Result.success(items.take(10))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
