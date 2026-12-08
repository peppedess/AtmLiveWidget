package com.peppe.atmlive.api

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Orari programmati dal GTFS del Comune di Milano, inclusi nell'APK
 * (assets/sched, generati in CI). Funziona offline.
 */
object Schedule {
    data class Departure(val line: String, val headsign: String, val minutesAway: Int) {
        /** Orario di partenza (HH:mm) calcolato da adesso. */
        val clock: String
            get() = LocalDateTime.now(ZONE).plusMinutes(minutesAway.toLong())
                .format(DateTimeFormatter.ofPattern("HH:mm"))
    }

    /** Orario completo di oggi per una linea/destinazione: minuti dalla mezzanotte, ordinati. */
    data class Timetable(val line: String, val headsign: String, val minutes: List<Int>)

    private val ZONE: ZoneId = ZoneId.of("Europe/Rome")
    private val FMT: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE

    @Volatile private var services: Map<LocalDate, Set<Int>>? = null

    private fun services(context: Context): Map<LocalDate, Set<Int>> {
        services?.let { return it }
        synchronized(this) {
            services?.let { return it }
            val loaded = try {
                context.assets.open("sched/services.tsv").bufferedReader().useLines { lines ->
                    lines.mapNotNull { line ->
                        val p = line.split('\t')
                        if (p.size < 2) return@mapNotNull null
                        val day = runCatching { LocalDate.parse(p[0], FMT) }.getOrNull() ?: return@mapNotNull null
                        day to p[1].split(',').mapNotNull { it.toIntOrNull() }.toSet()
                    }.toMap()
                }
            } catch (_: Exception) {
                emptyMap()
            }
            services = loaded
            return loaded
        }
    }

    /** Servizi attivi in un giorno; fuori dal periodo del GTFS usa l'ultimo giorno uguale della settimana. */
    private fun activeOn(all: Map<LocalDate, Set<Int>>, day: LocalDate): Set<Int> {
        all[day]?.let { return it }
        return all.keys.filter { it.dayOfWeek == day.dayOfWeek }.maxOrNull()?.let { all[it] } ?: emptySet()
    }

    /** Validità dei dati inclusi: prima e ultima data del GTFS. */
    fun validity(context: Context): Pair<LocalDate, LocalDate>? {
        val all = services(context)
        if (all.isEmpty()) return null
        return all.keys.min() to all.keys.max()
    }

    fun timetable(context: Context, stopCode: String): List<Timetable> {
        val rows = readStop(context, stopCode) ?: return emptyList()
        val all = services(context)
        if (all.isEmpty()) return emptyList()
        val todayDate = LocalDate.now(ZONE)
        val today = activeOn(all, todayDate)
        val yesterday = activeOn(all, todayDate.minusDays(1))
        val map = mutableMapOf<Pair<String, String>, MutableSet<Int>>()
        for (p in rows) {
            val svc = p[2].toIntOrNull() ?: continue
            val mins = p[3].split(',').mapNotNull { it.toIntOrNull() }
            val set = map.getOrPut(p[0] to p[1]) { sortedSetOf() }
            if (svc in today) mins.filter { it < 1440 }.forEach { set += it }
            if (svc in today) mins.filter { it >= 1440 }.forEach { set += it } // notte dopo le 24
            if (svc in yesterday) mins.filter { it >= 1440 }.forEach { set += it - 1440 }
        }
        return map.filterValues { it.isNotEmpty() }
            .map { (k, v) -> Timetable(k.first, k.second, v.toList().sorted()) }
    }

    private fun readStop(context: Context, stopCode: String): List<List<String>>? {
        val safe = stopCode.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (safe.isEmpty()) return null
        return try {
            context.assets.open("sched/$safe.tsv").bufferedReader().readLines()
                .map { it.split('\t') }.filter { it.size >= 4 }
        } catch (_: Exception) {
            null
        }
    }

    fun next(context: Context, stopCode: String, windowMinutes: Int = 90, maxPerLine: Int = 2): List<Departure> {
        val safe = stopCode.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (safe.isEmpty()) return emptyList()
        val all = services(context)
        if (all.isEmpty()) return emptyList()

        val now = LocalDateTime.now(ZONE)
        val nowMin = now.hour * 60 + now.minute
        val today = activeOn(all, now.toLocalDate())
        val yesterday = activeOn(all, now.toLocalDate().minusDays(1))

        val lines = try {
            context.assets.open("sched/$safe.tsv").bufferedReader().readLines()
        } catch (_: Exception) {
            return emptyList()
        }

        val found = mutableListOf<Departure>()
        for (row in lines) {
            val p = row.split('\t')
            if (p.size < 4) continue
            val svc = p[2].toIntOrNull() ?: continue
            val mins = p[3].split(',').mapNotNull { it.toIntOrNull() }
            // Corse del giorno di servizio di oggi
            if (svc in today) {
                mins.forEach { m -> (m - nowMin).let { if (it in 0..windowMinutes) found += Departure(p[0], p[1], it) } }
            }
            // Corse notturne del giorno di servizio di ieri (orari oltre le 24:00)
            if (svc in yesterday) {
                mins.forEach { m -> (m - 1440 - nowMin).let { if (it in 0..windowMinutes) found += Departure(p[0], p[1], it) } }
            }
        }
        return found
            .sortedBy { it.minutesAway }
            .groupBy { it.line to it.headsign }
            .flatMap { (_, deps) -> deps.take(maxPerLine) }
            .sortedBy { it.minutesAway }
    }
}
