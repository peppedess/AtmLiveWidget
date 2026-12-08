package com.peppe.atmlive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppe.atmlive.api.OfflineStops
import com.peppe.atmlive.api.TransitData

@Composable
fun LinesScreen(contentPadding: PaddingValues, onLine: (String) -> Unit) {
    val context = LocalContext.current
    val meta = remember { TransitData.lines(context) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val modes = remember(meta) { meta.values.map { it.mode }.distinct().sortedBy { it.order } }
    val grouped = remember(meta, filter) {
        meta.values
            .filter { filter == null || it.mode.name == filter }
            .groupBy { it.mode }
            .toSortedMap(compareBy<TransitData.Mode> { it.order })
            .mapValues { (_, v) -> v.map { it.name }.sortedWith(TransitData.lineComparator(meta)) }
    }

    if (meta.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.Route,
            title = "Dati linee non disponibili",
            body = "Questa versione dell'app non contiene l'elenco delle linee.",
            modifier = Modifier.padding(contentPadding)
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(76.dp),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 24.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
            LazyRow(
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Tutte") })
                }
                items(modes.size) { i ->
                    val mode = modes[i]
                    val color = modeColor(mode)
                    FilterChip(
                        selected = filter == mode.name,
                        onClick = { filter = if (filter == mode.name) null else mode.name },
                        label = { Text(mode.label) },
                        leadingIcon = { Icon(modeIcon(mode), null, Modifier.size(18.dp), tint = if (filter == mode.name) Color.White else color) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = color,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }
        grouped.forEach { (mode, lines) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h-${mode.name}") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).animateItem()) {
                    ModeIconBadge(mode, size = 36.dp, shapeIndex = mode.order)
                    Spacer(Modifier.width(10.dp))
                    Text(mode.label, style = MaterialTheme.typography.titleLarge, color = modeColor(mode))
                    Spacer(Modifier.width(8.dp))
                    Text("${lines.size} linee", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(lines, key = { "l-$it" }) { line ->
                Surface(
                    onClick = { onLine(line) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.animateItem()
                ) {
                    Box(Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                        LineBadge(line, large = true)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LineDetailScreen(line: String, onBack: () -> Unit, onStop: (String) -> Unit) {
    val context = LocalContext.current
    val info = remember(line) { TransitData.lines(context)[line] }
    val routes = remember(line) { TransitData.routesOf(context, line) }
    var selected by rememberSaveable(line) { mutableIntStateOf(0) }
    val route = routes.getOrNull(selected)
    val colors = lineColors(line)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        // Intestazione colorata con il colore della linea
        item(key = "hero") {
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                    .background(colors.background)
            ) {
                Box(
                    Modifier.size(180.dp).offset(x = 220.dp, y = 10.dp)
                        .clip(expressiveShape(0)).background(colors.content.copy(alpha = 0.12f))
                )
                Column(Modifier.statusBarsPadding().padding(16.dp)) {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Indietro")
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(modeIcon(info?.mode), null, tint = colors.content, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(info?.mode?.label ?: "Linea", color = colors.content, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(line, color = colors.content, style = MaterialTheme.typography.displayLarge)
                    Text(
                        info?.longName?.ifBlank { null }?.replaceFirstChar { it.uppercase() } ?: "Linea $line",
                        color = colors.content,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        if (route == null) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Route,
                    title = "Percorso non disponibile",
                    body = "Non ci sono dati sul percorso di questa linea."
                )
            }
            return@LazyColumn
        }

        item(key = "dir") {
            SectionTitle("Scegli la direzione")
            if (routes.size in 2..3) {
                // Pulsanti collegati (Material 3 Expressive)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    routes.forEachIndexed { i, r ->
                        ToggleButton(
                            checked = i == selected,
                            onCheckedChange = { selected = i },
                            shapes = when (i) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                routes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "→ " + r.headsign.ifBlank { "Direzione ${i + 1}" }.replaceFirstChar { it.uppercase() },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(routes) { i, r ->
                        FilterChip(
                            selected = i == selected,
                            onClick = { selected = i },
                            label = { Text("→ " + r.headsign.ifBlank { "Direzione ${i + 1}" }.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
            SectionTitle("${route.stops.size} fermate · tocca per gli orari")
        }

        itemsIndexed(route.stops, key = { i, code -> "$selected-$i-$code" }) { i, code ->
            val stop = OfflineStops.byCode(context, code)
            val end = i == 0 || i == route.stops.lastIndex
            Row(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .height(60.dp)
                    .clickable { onStop(code) }
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Linea del percorso con il pallino della fermata
                Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.width(6.dp).weight(1f).background(if (i == 0) Color.Transparent else colors.background))
                        Box(Modifier.width(6.dp).weight(1f).background(if (i == route.stops.lastIndex) Color.Transparent else colors.background))
                    }
                    Box(
                        Modifier.size(if (end) 22.dp else 14.dp)
                            .clip(CircleShape)
                            .background(colors.background)
                            .padding(if (end) 5.dp else 3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stop?.name?.replaceFirstChar { it.uppercase() } ?: "Fermata $code",
                        style = if (end) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (end) {
                        Text(
                            if (i == 0) "Capolinea di partenza" else "Capolinea di arrivo",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
