package com.peppe.atmlive.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppe.atmlive.api.OfflineStops
import com.peppe.atmlive.api.Schedule
import com.peppe.atmlive.api.TransitData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StopDetailScreen(code: String, onBack: () -> Unit, onLine: (String) -> Unit) {
    val context = LocalContext.current
    val stop = remember(code) { OfflineStops.byCode(context, code) }
    val lines = remember(code) { TransitData.linesAtStop(context, code) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }

    val departures by produceState<StopDepartures?>(null, code, refreshKey) {
        loading = true
        value = AppData.departures(context, code)
        loading = false
    }
    // Aggiornamento automatico ogni minuto
    LaunchedEffect(code) {
        while (true) {
            delay(60_000)
            refreshKey++
        }
    }
    val timetable by produceState<List<Schedule.Timetable>>(emptyList(), code) {
        value = withContext(Dispatchers.Default) {
            Schedule.timetable(context, code)
                .sortedWith(compareBy(TransitData.lineComparator(TransitData.lines(context))) { it.line })
        }
    }

    val name = stop?.name?.replaceFirstChar { it.uppercase() } ?: "Fermata $code"
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val favorite = Favorites.isFavorite(code)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        "Fermata $code" + if (lines.isNotEmpty()) " · ${lines.size} linee" else "",
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Indietro") }
                },
                actions = {
                    IconButton(onClick = { refreshKey++ }) { Icon(Icons.Outlined.Refresh, "Aggiorna") }
                    FilledTonalIconToggleButton(checked = favorite, onCheckedChange = { Favorites.toggle(context, code) }) {
                        if (favorite) Icon(Icons.Filled.Favorite, "Rimuovi dai preferiti")
                        else Icon(Icons.Outlined.FavoriteBorder, "Aggiungi ai preferiti")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (lines.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            lines.forEach { LineBadge(it, large = true, modifier = Modifier.clickable { onLine(it) }) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (stop != null) {
                            AssistChip(
                                onClick = { AppData.openWalkingDirections(context, stop.lat, stop.lng, name) },
                                label = { Text("Indicazioni") },
                                leadingIcon = { Icon(Icons.Outlined.DirectionsWalk, null) }
                            )
                        }
                        AssistChip(
                            onClick = { AppData.openAtmApp(context) },
                            label = { Text("App ATM") },
                            leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) }
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(32.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                        .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Prossimi passaggi", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            if (loading) LoadingIndicator(Modifier.height(32.dp).width(32.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        WaitLegend()
                        Spacer(Modifier.height(4.dp))
                        val d = departures
                        if (d != null) {
                            SourceNote(d.live)
                            Spacer(Modifier.height(8.dp))
                            if (d.departures.isEmpty()) {
                                Text(
                                    "Nessun passaggio nelle prossime due ore",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                d.departures.forEachIndexed { i, dep ->
                                    if (i > 0) HorizontalDivider()
                                    DepartureRow(dep)
                                }
                            }
                        }
                    }
                }
            }

            if (timetable.isNotEmpty()) {
                item { SectionTitle("Orario completo di oggi · tocca una linea", topPadding = 4.dp) }
                items(timetable, key = { "${it.line}|${it.headsign}" }) { t ->
                    TimetableCard(t, onLine = { onLine(t.line) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimetableCard(t: Schedule.Timetable, onLine: () -> Unit) {
    var expanded by rememberSaveable("${t.line}|${t.headsign}") { mutableStateOf(false) }
    val nowMin = remember { LocalTime.now(ZoneId.of("Europe/Rome")).let { it.hour * 60 + it.minute } }
    val upcoming = t.minutes.filter { it % 1440 >= nowMin || it >= 1440 }

    Card(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LineBadge(t.line, modifier = Modifier.clickable(onClick = onLine))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("→ " + t.headsign.ifBlank { "—" }.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (upcoming.isEmpty()) "Servizio terminato per oggi"
                        else "Prossime: " + upcoming.take(3).joinToString("  ") { AppData.formatClock(it) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(top = 12.dp)) {
                    // Orari raggruppati per ora: "08  02 10 18 …"
                    t.minutes.groupBy { (it / 60) % 24 to (it >= 1440) }
                        .toSortedMap(compareBy<Pair<Int, Boolean>>({ it.second }, { it.first }))
                        .forEach { (hour, mins) ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text(
                                    String.format(java.util.Locale.ITALY, "%02d", hour.first),
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(32.dp)
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    mins.forEach { m ->
                                        val past = m < 1440 && m < nowMin
                                        Text(
                                            String.format(java.util.Locale.ITALY, "%02d", m % 60),
                                            fontFamily = FontFamily.Monospace,
                                            color = if (past) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                }
            }
        }
    }
}

@Composable
fun FavoritesScreen(contentPadding: PaddingValues, onStop: (String) -> Unit) {
    val context = LocalContext.current
    val codes = Favorites.codes.toList()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) { delay(60_000); tick++ }
    }
    val items by produceState<List<NearbyItem>>(emptyList(), codes, tick) {
        value = withContext(Dispatchers.Default) {
            codes.mapNotNull { code ->
                val stop = OfflineStops.byCode(context, code) ?: return@mapNotNull null
                NearbyItem(
                    stop = TransitData.NearbyStop(stop, -1),
                    lines = TransitData.linesAtStop(context, code),
                    departures = AppData.scheduled(context, code, window = 60, perLine = 1).take(4)
                )
            }
        }
    }

    if (codes.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.FavoriteBorder,
            title = "Nessuna fermata preferita",
            body = "Apri una fermata e tocca il cuore per ritrovarla qui con i prossimi passaggi.",
            modifier = Modifier.padding(contentPadding),
            shapeIndex = 5
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { WaitLegend(modifier = Modifier.padding(horizontal = 4.dp)) }
        items(items, key = { it.stop.stop.code }) { item ->
            NearbyStopCard(item, onClick = { onStop(item.stop.stop.code) }, modifier = Modifier.animateItem())
        }
    }
}
