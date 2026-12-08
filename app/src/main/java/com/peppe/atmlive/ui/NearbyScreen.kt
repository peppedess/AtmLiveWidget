package com.peppe.atmlive.ui

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.WrongLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppe.atmlive.api.TransitData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.ZoneId

data class NearbyItem(
    val stop: TransitData.NearbyStop,
    val lines: List<String>,
    val departures: List<UiDeparture>
)

sealed interface NearbyState {
    data object NoPermission : NearbyState
    data object Loading : NearbyState
    data object NoLocation : NearbyState
    data object Empty : NearbyState
    data class Ready(val items: List<NearbyItem>) : NearbyState
}

/**
 * Stato della schermata "Vicino a te", tenuto in memoria per tutta la vita dell'app:
 * tornando alla Home i dati sono già pronti, senza ricaricare.
 */
object NearbyStore {
    var state by mutableStateOf<NearbyState>(NearbyState.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    private var lastLoad = 0L
    private val mutex = Mutex()

    private const val MAX_AGE_MS = 3 * 60 * 1000L

    fun isStale() = System.currentTimeMillis() - lastLoad > MAX_AGE_MS

    suspend fun load(context: Context, force: Boolean = false) = mutex.withLock {
        if (!AppData.hasLocationPermission(context)) {
            state = NearbyState.NoPermission
            return@withLock
        }
        if (!force && !isStale() && state is NearbyState.Ready) return@withLock
        if (state !is NearbyState.Ready) state = NearbyState.Loading else refreshing = true
        try {
            val loc = AppData.currentLocation(context)
            if (loc == null) {
                if (state !is NearbyState.Ready) state = NearbyState.NoLocation
                return@withLock
            }
            val items = withContext(Dispatchers.Default) {
                TransitData.nearby(context, loc.latitude, loc.longitude, 800, 20).map { ns ->
                    NearbyItem(ns, TransitData.linesAtStop(context, ns.stop.code), departuresFor(context, ns.stop.code))
                }
            }
            state = if (items.isEmpty()) NearbyState.Empty else NearbyState.Ready(items)
            lastLoad = System.currentTimeMillis()
        } finally {
            refreshing = false
        }
    }

    /** Ricalcola solo i minuti di attesa (veloce, senza GPS). */
    suspend fun tick(context: Context) {
        val s = state as? NearbyState.Ready ?: return
        val updated = withContext(Dispatchers.Default) {
            s.items.map { it.copy(departures = departuresFor(context, it.stop.stop.code)) }
        }
        if (state === s) state = NearbyState.Ready(updated)
    }

    fun departuresFor(context: Context, code: String) =
        AppData.scheduled(context, code, window = 60, perLine = 1).take(4)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NearbyScreen(contentPadding: PaddingValues, onStop: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = NearbyStore.state

    LaunchedEffect(Unit) {
        NearbyStore.load(context)
        while (true) {
            delay(30_000)
            NearbyStore.tick(context)
            if (NearbyStore.isStale()) NearbyStore.load(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) scope.launch { NearbyStore.load(context, force = true) }
    }

    val enterSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val exitSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = { fadeIn(enterSpec) togetherWith fadeOut(exitSpec) },
        label = "nearby"
    ) { s ->
        when (s) {
            NearbyState.NoPermission -> EmptyState(
                icon = Icons.Outlined.MyLocation,
                title = "Trova le fermate vicine",
                body = "Consenti l'accesso alla posizione per vedere le fermate e i prossimi passaggi intorno a te.",
                modifier = Modifier.padding(contentPadding),
                shapeIndex = 1
            ) {
                Button(onClick = {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                }) { Text("Consenti posizione") }
            }

            NearbyState.Loading -> Column(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LoadingIndicator(modifier = Modifier.size(72.dp))
                Spacer(Modifier.height(16.dp))
                Text("Cerco le fermate vicine…", style = MaterialTheme.typography.titleMedium)
            }

            NearbyState.NoLocation -> EmptyState(
                icon = Icons.Outlined.LocationOff,
                title = "Posizione non disponibile",
                body = "Attiva la localizzazione del telefono e riprova.",
                modifier = Modifier.padding(contentPadding),
                shapeIndex = 2
            ) {
                Button(onClick = { scope.launch { NearbyStore.load(context, force = true) } }) { Text("Riprova") }
            }

            NearbyState.Empty -> EmptyState(
                icon = Icons.Outlined.WrongLocation,
                title = "Nessuna fermata qui vicino",
                body = "Non ci sono fermate ATM entro 800 m. Usa Cerca per trovare una fermata o una linea.",
                modifier = Modifier.padding(contentPadding),
                shapeIndex = 3
            ) {
                Button(onClick = { scope.launch { NearbyStore.load(context, force = true) } }) { Text("Aggiorna") }
            }

            is NearbyState.Ready -> {
                val pullState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = NearbyStore.refreshing,
                    onRefresh = { scope.launch { NearbyStore.load(context, force = true) } },
                    state = pullState,
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullState,
                            isRefreshing = NearbyStore.refreshing,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = contentPadding.calculateTopPadding())
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp, end = 16.dp,
                            top = contentPadding.calculateTopPadding() + 8.dp,
                            bottom = contentPadding.calculateBottomPadding() + 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "hero") { NearbyHero(s.items) }
                        items(s.items, key = { it.stop.stop.code }) { item ->
                            NearbyStopCard(item, onClick = { onStop(item.stop.stop.code) }, modifier = Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyHero(items: List<NearbyItem>) {
    val hour = LocalTime.now(ZoneId.of("Europe/Rome")).hour
    val greeting = when (hour) {
        in 5..11 -> "Buongiorno"
        in 12..17 -> "Buon pomeriggio"
        in 18..22 -> "Buonasera"
        else -> "Buonanotte"
    }
    val next = items.flatMap { it.departures }.minByOrNull { it.minutes ?: 999 }
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(32.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box {
            // Forme decorative sullo sfondo
            Box(
                Modifier.size(140.dp).offset(x = 230.dp, y = (-30).dp)
                    .clip(expressiveShape(1)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            )
            Box(
                Modifier.size(70.dp).offset(x = 200.dp, y = 90.dp)
                    .clip(expressiveShape(2)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
            )
            Column(Modifier.padding(20.dp)) {
                Text(greeting, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${items.size} fermate vicino a te",
                    style = MaterialTheme.typography.headlineMedium
                )
                if (next != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Il primo in partenza:", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(8.dp))
                        LineBadge(next.line)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (next.minutes == 0) "ora" else "tra ${next.minutes} min",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                WaitLegend()
                Spacer(Modifier.height(8.dp))
                SourceNote(live = false)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyStopCard(item: NearbyItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mode = item.lines.firstOrNull()?.let { TransitData.lines(context)[it]?.mode }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModeIconBadge(mode, shapeIndex = item.stop.stop.code.hashCode())
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.stop.stop.name.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Fermata ${item.stop.stop.code}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.stop.distanceMeters >= 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.NearMe, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(AppData.formatDistance(item.stop.distanceMeters), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            if (item.lines.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item.lines.take(12).forEach { LineBadge(it) }
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(4.dp))
            if (item.departures.isNotEmpty()) {
                item.departures.forEach { DepartureRow(it) }
            } else {
                Text(
                    "Nessun passaggio nella prossima ora",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}
