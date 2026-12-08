package com.peppe.atmlive.api

import android.content.Context
import android.location.Location
import com.peppe.atmlive.model.AtmStop
import com.peppe.atmlive.model.StopLocation

/**
 * Elenco fermate ATM incluso nell'APK (assets/stops.tsv, generato in CI dal GTFS
 * del Comune di Milano). Permette di trovare le fermate vicine senza rete.
 */
object OfflineStops {
    data class Row(val code: String, val name: String, val lat: Double, val lng: Double)

    private var byCodeIndex: Map<String, Row>? = null

    fun all(context: Context): List<Row> = load(context)

    fun byCode(context: Context, code: String): Row? {
        byCodeIndex?.let { return it[code] }
        val index = load(context).associateBy { it.code }
        byCodeIndex = index
        return index[code]
    }

    @Volatile private var rows: List<Row>? = null

    private fun load(context: Context): List<Row> {
        rows?.let { return it }
        synchronized(this) {
            rows?.let { return it }
            val loaded = try {
                context.applicationContext.assets.open("stops.tsv").bufferedReader().useLines { lines ->
                    lines.mapNotNull { line ->
                        val p = line.split('\t')
                        if (p.size < 4) return@mapNotNull null
                        val lat = p[2].toDoubleOrNull() ?: return@mapNotNull null
                        val lng = p[3].toDoubleOrNull() ?: return@mapNotNull null
                        Row(p[0], p[1], lat, lng)
                    }.toList()
                }
            } catch (_: Exception) {
                emptyList() // asset assente (download GTFS fallito in build): si usa la rete
            }
            rows = loaded
            return loaded
        }
    }

    fun nearby(context: Context, lat: Double, lng: Double, radiusMeters: Int): List<AtmNetworkClient.EnrichedStop> {
        val all = load(context)
        if (all.isEmpty()) return emptyList()
        // Prefiltro veloce su un riquadro, poi distanza esatta
        val dLat = radiusMeters / 111_000.0
        val dLng = radiusMeters / (111_000.0 * Math.cos(Math.toRadians(lat)))
        val dist = FloatArray(1)
        return all.asSequence()
            .filter { Math.abs(it.lat - lat) <= dLat && Math.abs(it.lng - lng) <= dLng }
            .mapNotNull { r ->
                Location.distanceBetween(lat, lng, r.lat, r.lng, dist)
                if (dist[0] > radiusMeters) return@mapNotNull null
                AtmNetworkClient.EnrichedStop(
                    stop = AtmStop(
                        code = r.code,
                        customerCode = r.code,
                        description = r.name,
                        distance = dist[0].toDouble(),
                        location = StopLocation(lng = r.lng, lat = r.lat)
                    ),
                    osmLines = emptyList()
                )
            }
            .toList()
    }
}
