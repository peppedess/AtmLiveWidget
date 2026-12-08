package com.peppe.atmlive.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.unit.IntOffset
import com.peppe.atmlive.api.OfflineStops
import com.peppe.atmlive.api.TransitData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.peppe.atmlive.api.Schedule
import java.time.format.DateTimeFormatter

enum class Tab(val title: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    NEARBY("Vicino a te", Icons.Outlined.NearMe, Icons.Filled.NearMe),
    SEARCH("Cerca", Icons.Outlined.Search, Icons.Filled.Search),
    LINES("Linee", Icons.Outlined.Route, Icons.Filled.Route),
    FAVORITES("Preferiti", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite)
}

sealed interface Dest {
    data class Stop(val code: String) : Dest
    data class Line(val line: String) : Dest
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AtmApp(openStop: String?, onStopOpened: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        Favorites.load(context)
        // Precarica i dati in memoria: le schermate si aprono subito
        withContext(Dispatchers.Default) {
            OfflineStops.all(context)
            TransitData.lines(context)
            TransitData.routes(context)
            Schedule.validity(context)
        }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.NEARBY) }
    val stack = remember { mutableStateListOf<Dest>() }
    var showInfo by remember { mutableStateOf(false) }
    val tabStates = rememberSaveableStateHolder()
    val lastDepth = remember { intArrayOf(0) }

    // Apertura di una fermata dal widget
    LaunchedEffect(openStop) {
        if (!openStop.isNullOrBlank()) {
            stack.clear()
            stack.add(Dest.Stop(openStop))
            onStopOpened()
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.isEmpty() && tab != Tab.NEARBY) { tab = Tab.NEARBY }
    val openStopFn: (String) -> Unit = { stack.add(Dest.Stop(it)) }
    val openLineFn: (String) -> Unit = { stack.add(Dest.Line(it)) }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Box(Modifier.fillMaxSize()) {
        // La Home resta sempre in memoria (niente ricaricamenti tornando indietro)
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (tab == Tab.NEARBY) "ATM Live" else tab.title,
                            style = MaterialTheme.typography.headlineSmall
                        )
                    },
                    actions = {
                        IconButton(onClick = { showInfo = true }) { Icon(Icons.Outlined.Info, "Informazioni") }
                    }
                )
            },
            bottomBar = {
                ShortNavigationBar {
                    Tab.entries.forEach { t ->
                        ShortNavigationBarItem(
                            selected = t == tab,
                            onClick = { tab = t },
                            icon = { Icon(if (t == tab) t.selectedIcon else t.icon, null) },
                            label = { Text(t.title) }
                        )
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(spatial) { dir * it / 5 } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { -dir * it / 5 } + fadeOut(effects))
                },
                label = "tabs"
            ) { t ->
                tabStates.SaveableStateProvider(t.name) {
                    when (t) {
                        Tab.NEARBY -> NearbyScreen(padding, onStop = openStopFn)
                        Tab.SEARCH -> SearchScreen(padding, onStop = openStopFn, onLine = openLineFn)
                        Tab.LINES -> LinesScreen(padding, onLine = openLineFn)
                        Tab.FAVORITES -> FavoritesScreen(padding, onStop = openStopFn)
                    }
                }
            }
        }

        // Schermate di dettaglio sopra la Home
        AnimatedContent(
            targetState = stack.lastOrNull(),
            transitionSpec = {
                // Avanti se la pila è cresciuta, indietro se si è ridotta
                val forward = stack.size >= lastDepth[0]
                lastDepth[0] = stack.size
                if (forward) {
                    (slideInHorizontally(spatial) { it } + fadeIn(effects)) togetherWith fadeOut(effects)
                } else {
                    fadeIn(effects) togetherWith (slideOutHorizontally(spatial) { it } + fadeOut(effects))
                }
            },
            label = "detail"
        ) { dest ->
            when (dest) {
                is Dest.Stop -> Surface(Modifier.fillMaxSize()) {
                    StopDetailScreen(code = dest.code, onBack = back, onLine = openLineFn)
                }
                is Dest.Line -> Surface(Modifier.fillMaxSize()) {
                    LineDetailScreen(line = dest.line, onBack = back, onStop = openStopFn)
                }
                null -> Spacer(Modifier)
            }
        }
    }

    if (showInfo) InfoDialog(onDismiss = { showInfo = false })
}

@Composable
private fun InfoDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val validity = remember { Schedule.validity(context) }
    val fmt = DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ITALY)
    // Il widget si aggiorna in background: serve "Consenti sempre" per la posizione
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Info, null) },
        title = { Text("ATM Live") },
        text = {
            Column {
                Text(
                    "Fermate, linee e orari provengono dagli open data GTFS del Comune di Milano e sono inclusi nell'app: funzionano anche offline.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (validity != null) "Orari validi dal ${validity.first.format(fmt)} al ${validity.second.format(fmt)}."
                    else "Orari non inclusi in questa versione.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "I tempi reali compaiono solo quando ATM li rende disponibili; altrimenti vedi gli orari programmati. Per i tempi reali usa \"App ATM\" dalla pagina della fermata.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Widget: tieni premuto sulla Home → Widget → ATM Live. Per aggiornarlo in automatico concedi la posizione \"sempre\".",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                TextButton(onClick = { bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) {
                    Text("Posizione per il widget")
                }
            }
        }
    )
}

