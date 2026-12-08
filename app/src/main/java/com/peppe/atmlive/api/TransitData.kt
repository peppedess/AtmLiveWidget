package com.peppe.atmlive.api

import android.content.Context
import android.location.Location
import java.text.Normalizer

/** Linee e percorsi dal GTFS (assets/lines.tsv, assets/linestops.tsv). */
object TransitData {

    enum class Mode(val label: String, val order: Int) {
        METRO("Metro", 0), TRAM("Tram", 1), BUS("Bus", 2), OTHER("Altro", 3)
    }

    data class Line(
        val name: String,
        val mode: Mode,
        val color: Long?,
        val textColor: Long?,
        val longName: String
    )

    data class Route(val line: String, val headsign: String, val stops: List<String>)

    data class NearbyStop(val stop: OfflineStops.Row, val distanceMeters: Int)

    @Volatile private var lines: Map<String, Line>? = null
    @Volatile private var routes: List<Route>? = null
    @Volatile private var linesByStop: Map<String, List<String>>? = null

    private fun parseColor(hex: String): Long? =
        hex.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000 or it }

    private fun modeOf(type: String): Mode = when (type.toIntOrNull()) {
        0 -> Mode.TRAM
        1 -> Mode.METRO
        3, 700, 704 -> Mode.BUS
        else -> if ((type.toIntOrNull() ?: 0) in 400..499) Mode.METRO else Mode.OTHER
    }

    fun lines(context: Context): Map<String, Line> {
        lines?.let { return it }
        synchronized(this) {
            lines?.let { return it }
            val loaded = readTsv(context, "lines.tsv").mapNotNull { p ->
                if (p.size < 2 || p[0].isBlank()) null
                else Line(
                    name = p[0],
                    mode = modeOf(p[1]),
                    color = parseColor(p.getOrElse(2) { "" }),
                    textColor = parseColor(p.getOrElse(3) { "" }),
                    longName = p.getOrElse(4) { "" }
                )
            }.associateBy { it.name }
            lines = loaded
            return loaded
        }
    }

    fun routes(context: Context): List<Route> {
        routes?.let { return it }
        synchronized(this) {
            routes?.let { return it }
            val loaded = readTsv(context, "linestops.tsv").mapNotNull { p ->
                if (p.size < 3) null
                else Route(p[0], p[1], p[2].split(',').filter { it.isNotBlank() })
            }
            routes = loaded
            return loaded
        }
    }

    fun routesOf(context: Context, line: String): List<Route> =
        routes(context).filter { it.line == line }.sortedByDescending { it.stops.size }

    /** Linee che passano da una fermata, ordinate (metro, tram, bus; poi numero). */
    fun linesAtStop(context: Context, code: String): List<String> {
        val index = linesByStop ?: synchronized(this) {
            linesByStop ?: routes(context)
                .flatMap { r -> r.stops.map { it to r.line } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, v) -> v.distinct() }
                .also { linesByStop = it }
        }
        val meta = lines(context)
        return (index[code] ?: emptyList()).sortedWith(lineComparator(meta))
    }

    fun lineComparator(meta: Map<String, Line>): Comparator<String> =
        compareBy<String>({ meta[it]?.mode?.order ?: 9 }, { it.filter(Char::isDigit).toIntOrNull() ?: 9999 }, { it })

    fun nearby(context: Context, lat: Double, lng: Double, radiusMeters: Int, limit: Int = 20): List<NearbyStop> {
        val dist = FloatArray(1)
        val dLat = radiusMeters / 111_000.0
        val dLng = radiusMeters / (111_000.0 * Math.cos(Math.toRadians(lat)))
        return OfflineStops.all(context).asSequence()
            .filter { Math.abs(it.lat - lat) <= dLat && Math.abs(it.lng - lng) <= dLng }
            .mapNotNull { r ->
                Location.distanceBetween(lat, lng, r.lat, r.lng, dist)
                if (dist[0] <= radiusMeters) NearbyStop(r, dist[0].toInt()) else null
            }
            .sortedBy { it.distanceMeters }
            .take(limit)
            .toList()
    }

    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

    fun searchStops(context: Context, query: String, limit: Int = 60): List<OfflineStops.Row> {
        val q = normalize(query)
        if (q.length < 2) return emptyList()
        val words = q.split(Regex("\\s+"))
        return OfflineStops.all(context)
            .filter { row ->
                row.code == q || words.all { w -> normalize(row.name).contains(w) }
            }
            .sortedWith(compareBy({ !normalize(it.name).startsWith(words.first()) }, { it.name }))
            .take(limit)
    }

    private fun readTsv(context: Context, name: String): List<List<String>> =
        try {
            context.assets.open(name).bufferedReader().useLines { seq -> seq.map { it.split('\t') }.toList() }
        } catch (_: Exception) {
            emptyList()
        }
}
