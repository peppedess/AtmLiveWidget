package com.peppe.atmlive.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.WrongLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppe.atmlive.api.TransitData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NearbyItem(
    val stop: TransitData.NearbyStop,
    val lines: List<String>,
    val departures: List<UiDeparture>
)

private sealed interface NearbyState {
    data object NoPermission : NearbyState
    data object Loading : NearbyState
    data object NoLocation : NearbyState
    data object Empty : NearbyState
    data class Ready(val items: List<NearbyItem>) : NearbyState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(contentPadding: PaddingValues, onStop: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember {
        mutableStateOf<NearbyState>(if (AppData.hasLocationPermission(context)) NearbyState.Loading else NearbyState.NoPermission)
    }
    var refreshing by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    suspend fun load() {
        if (!AppData.hasLocationPermission(context)) {
            state = NearbyState.NoPermission
            return
        }
        val loc = AppData.currentLocation(context)
        if (loc == null) {
            state = NearbyState.NoLocation
            return
        }
        val items = withContext(Dispatchers.Default) {
            TransitData.nearby(context, loc.latitude, loc.longitude, 800, 20).map { ns ->
                NearbyItem(
                    stop = ns,
                    lines = TransitData.linesAtStop(context, ns.stop.code),
                    departures = AppData.scheduled(context, ns.stop.code, window = 60, perLine = 1).take(4)
                )
            }
        }
        state = if (items.isEmpty()) NearbyState.Empty else NearbyState.Ready(items)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            state = NearbyState.Loading
            reloadKey++
        }
    }

    LaunchedEffect(reloadKey) {
        if (state != NearbyState.NoPermission) load()
    }

    when (val s = state) {
        NearbyState.NoPermission -> EmptyState(
            icon = Icons.Outlined.MyLocation,
            title = "Trova le fermate vicine",
            body = "Concedi l'accesso alla posizione per vedere le fermate e i prossimi passaggi intorno a te.",
            modifier = Modifier.padding(contentPadding)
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
            androidx.compose.material3.CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text("Cerco le fermate vicine…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        NearbyState.NoLocation -> EmptyState(
            icon = Icons.Outlined.LocationOff,
            title = "Posizione non disponibile",
            body = "Attiva la localizzazione del telefono e riprova.",
            modifier = Modifier.padding(contentPadding)
        ) {
            Button(onClick = { state = NearbyState.Loading; reloadKey++ }) { Text("Riprova") }
        }

        NearbyState.Empty -> EmptyState(
            icon = Icons.Outlined.WrongLocation,
            title = "Nessuna fermata qui vicino",
            body = "Non ci sono fermate ATM entro 800 m. Usa la ricerca per trovare una fermata o una linea.",
            modifier = Modifier.padding(contentPadding)
        ) {
            Button(onClick = { state = NearbyState.Loading; reloadKey++ }) { Text("Aggiorna") }
        }

        is NearbyState.Ready -> PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    load()
                    refreshing = false
                }
            },
            modifier = Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    SourceNote(live = false, modifier = Modifier.padding(horizontal = 4.dp))
                }
                items(s.items, key = { it.stop.stop.code }) { item ->
                    NearbyStopCard(item, onClick = { onStop(item.stop.stop.code) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyStopCard(item: NearbyItem, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                if (item.stop.distanceMeters >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.NearMe, null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        AppData.formatDistance(item.stop.distanceMeters),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (item.lines.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item.lines.take(10).forEach { LineBadge(it) }
                }
            }
            if (item.departures.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                item.departures.forEach { DepartureRow(it) }
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nessun passaggio nella prossima ora",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
