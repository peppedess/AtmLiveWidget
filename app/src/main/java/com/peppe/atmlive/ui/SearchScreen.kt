package com.peppe.atmlive.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppe.atmlive.api.OfflineStops
import com.peppe.atmlive.api.TransitData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class SearchResults(val lines: List<String>, val stops: List<Pair<OfflineStops.Row, List<String>>>)

@Composable
fun SearchScreen(contentPadding: PaddingValues, onStop: (String) -> Unit, onLine: (String) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }

    val results by produceState(SearchResults(emptyList(), emptyList()), query) {
        delay(150) // attende che l'utente smetta di scrivere
        value = withContext(Dispatchers.Default) {
            val q = TransitData.normalize(query)
            if (q.isEmpty()) return@withContext SearchResults(emptyList(), emptyList())
            val meta = TransitData.lines(context)
            val lines = meta.keys
                .filter { TransitData.normalize(it) == q || TransitData.normalize(it).startsWith(q) }
                .sortedWith(TransitData.lineComparator(meta))
                .take(20)
            val stops = TransitData.searchStops(context, query).map { it to TransitData.linesAtStop(context, it.code) }
            SearchResults(lines, stops)
        }
    }

    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Fermata, via o numero linea") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, "Cancella") }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (query.isBlank()) {
            EmptyState(
                icon = Icons.Outlined.TravelExplore,
                title = "Cerca nella rete ATM",
                body = "Scrivi il nome di una fermata (es. \"Duomo\", \"Sarca\"), il codice della palina o il numero di una linea (es. \"90\", \"M5\").",
                shapeIndex = 4
            )
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (results.lines.isNotEmpty()) {
                item { SectionTitle("Linee", topPadding = 8.dp) }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(results.lines) { line ->
                            LineBadge(line, large = true, modifier = Modifier.clickable { onLine(line) })
                        }
                    }
                }
            }
            if (results.stops.isNotEmpty()) {
                item { SectionTitle("Fermate") }
                items(results.stops, key = { it.first.code }) { (stop, lines) ->
                    ListItem(
                        headlineContent = {
                            Text(stop.name.replaceFirstChar { it.uppercase() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text(
                                buildString {
                                    append("Fermata ${stop.code}")
                                    if (lines.isNotEmpty()) append(" · " + lines.take(8).joinToString(" "))
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingContent = {
                            ModeIconBadge(
                                lines.firstOrNull()?.let { TransitData.lines(context)[it]?.mode },
                                size = 40.dp,
                                shapeIndex = stop.code.hashCode()
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.animateItem().clickable { onStop(stop.code) }
                    )
                }
            }
            if (results.lines.isEmpty() && results.stops.isEmpty()) {
                item {
                    Text(
                        "Nessun risultato per \"$query\"",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        }
    }
}
