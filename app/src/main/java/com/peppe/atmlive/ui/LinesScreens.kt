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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
    val lines = remember(meta, filter) {
        meta.values
            .filter { filter == null || it.mode.name == filter }
            .map { it.name }
            .sortedWith(TransitData.lineComparator(meta))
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

    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Tutte") })
                }
                items(modes) { mode ->
                    FilterChip(
                        selected = filter == mode.name,
                        onClick = { filter = if (filter == mode.name) null else mode.name },
                        label = { Text(mode.label) },
                        leadingIcon = { Icon(modeIcon(mode), null, Modifier.size(18.dp)) }
                    )
                }
            }
        }
        items(lines, key = { it }) { line ->
            val info = meta[line]
            ListItem(
                leadingContent = { LineBadge(line, large = true) },
                headlineContent = {
                    Text(
                        info?.longName?.ifBlank { null } ?: "Linea $line",
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                supportingContent = { Text(info?.mode?.label ?: "") },
                modifier = Modifier.clickable { onLine(line) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LineDetailScreen(line: String, onBack: () -> Unit, onStop: (String) -> Unit) {
    val context = LocalContext.current
    val info = remember(line) { TransitData.lines(context)[line] }
    val routes = remember(line) { TransitData.routesOf(context, line) }
    var selected by rememberSaveable(line) { mutableIntStateOf(0) }
    val route = routes.getOrNull(selected)
    val colors = lineColors(line)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineBadge(line)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            info?.longName?.ifBlank { null } ?: "Linea $line",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Indietro") }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        if (route == null) {
            EmptyState(
                icon = Icons.Outlined.Route,
                title = "Percorso non disponibile",
                body = "Non ci sono dati sul percorso di questa linea.",
                modifier = Modifier.padding(padding)
            )
            return@Scaffold
        }
        LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            item {
                SectionTitle("Direzione", topPadding = 8.dp)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(routes) { i, r ->
                        FilterChip(
                            selected = i == selected,
                            onClick = { selected = i },
                            label = { Text(r.headsign.ifBlank { "Direzione ${i + 1}" }) }
                        )
                    }
                }
                SectionTitle("${route.stops.size} fermate")
            }
            itemsIndexed(route.stops, key = { i, code -> "$i-$code" }) { i, code ->
                val stop = OfflineStops.byCode(context, code)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clickable { onStop(code) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Linea del percorso con il pallino della fermata
                    Box(Modifier.width(24.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.width(4.dp).weight(1f)
                                    .background(if (i == 0) androidx.compose.ui.graphics.Color.Transparent else colors.background)
                            )
                            Box(
                                Modifier.width(4.dp).weight(1f)
                                    .background(if (i == route.stops.lastIndex) androidx.compose.ui.graphics.Color.Transparent else colors.background)
                            )
                        }
                        val end = i == 0 || i == route.stops.lastIndex
                        Box(
                            Modifier.size(if (end) 16.dp else 12.dp)
                                .clip(CircleShape)
                                .background(colors.background)
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface)
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Text(
                        stop?.name?.replaceFirstChar { it.uppercase() } ?: "Fermata $code",
                        style = if (i == 0 || i == route.stops.lastIndex) MaterialTheme.typography.titleMedium
                        else MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
