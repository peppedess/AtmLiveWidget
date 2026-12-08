package com.peppe.atmlive.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.peppe.atmlive.api.AtmNetworkClient
import com.peppe.atmlive.api.Schedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Un passaggio mostrato nell'app, in tempo reale o programmato. */
data class UiDeparture(
    val line: String,
    val headsign: String,
    val minutes: Int?,
    val label: String,
    val live: Boolean,
    val clock: String? = null
)

data class StopDepartures(val departures: List<UiDeparture>, val live: Boolean)

object AppData {
    @Volatile private var client: AtmNetworkClient? = null

    private fun client(context: Context): AtmNetworkClient =
        client ?: synchronized(this) {
            client ?: AtmNetworkClient(context.applicationContext).also { client = it }
        }

    fun scheduled(context: Context, code: String, window: Int = 90, perLine: Int = 2): List<UiDeparture> =
        Schedule.next(context, code, window, perLine).map {
            UiDeparture(
                line = it.line,
                headsign = it.headsign,
                minutes = it.minutesAway,
                label = if (it.minutesAway == 0) "ora" else "${it.minutesAway} min",
                live = false,
                clock = it.clock
            )
        }

    /** Prova i tempi reali ATM (se disponibili), altrimenti usa gli orari programmati. */
    suspend fun departures(context: Context, code: String): StopDepartures = withContext(Dispatchers.IO) {
        val details = withTimeoutOrNull(5_000) { client(context).getStopLiveDetails(code) }
        val live = details?.lines.orEmpty().mapNotNull { l ->
            val line = l.lineInfo?.lineCode ?: return@mapNotNull null
            val desc = l.lineInfo?.lineDescription.orEmpty()
            val dest = if (desc.contains("-")) desc.substringAfterLast("-").trim() else desc
            val msg = l.waitMessage?.trim().orEmpty().ifBlank { "in arrivo" }
            UiDeparture(line, dest, Regex("\\d+").find(msg)?.value?.toIntOrNull() ?: 0, msg, live = true)
        }
        if (live.isNotEmpty()) StopDepartures(live.sortedBy { it.minutes ?: 999 }, live = true)
        else StopDepartures(scheduled(context, code, window = 120, perLine = 3), live = false)
    }

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val fused = LocationServices.getFusedLocationProviderClient(context)
        return try {
            withTimeoutOrNull(8_000) {
                fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
            } ?: fused.lastLocation.await()
        } catch (_: Exception) {
            null
        }
    }

    fun formatDistance(meters: Int): String =
        if (meters < 1000) "$meters m" else String.format(java.util.Locale.ITALY, "%.1f km", meters / 1000.0)

    fun formatClock(minuteOfDay: Int): String {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        return String.format(java.util.Locale.ITALY, "%02d:%02d", m / 60, m % 60)
    }

    fun openWalkingDirections(context: Context, lat: Double, lng: Double, name: String) {
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng&mode=w"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(name)})"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(nav)
        } catch (_: Exception) {
            try { context.startActivity(geo) } catch (_: Exception) { }
        }
    }

    fun openAtmApp(context: Context) {
        val app = context.packageManager.getLaunchIntentForPackage("it.atm.appmobile")
        val intent = app ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://giromilano.atm.it/"))
        try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
    }
}

/** Fermate preferite, salvate sul telefono. */
object Favorites {
    private const val PREFS = "favorites"
    private const val KEY = "stops"
    val codes = mutableStateListOf<String>()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
        codes.clear()
        codes.addAll(saved.split(',').filter { it.isNotBlank() })
    }

    fun isFavorite(code: String) = code in codes

    fun toggle(context: Context, code: String) {
        if (code in codes) codes.remove(code) else codes.add(code)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, codes.joinToString(",")).apply()
    }
}
