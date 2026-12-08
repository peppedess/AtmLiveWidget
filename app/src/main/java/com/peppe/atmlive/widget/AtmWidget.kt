package com.peppe.atmlive.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.peppe.atmlive.ui.MainActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.peppe.atmlive.location.TransitRepository
import com.peppe.atmlive.model.WidgetDepartureItem
import java.text.SimpleDateFormat
import java.util.*

class AtmWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = TransitRepository(context)
        val result = repo.fetchLiveDepartures(radiusMeters = 650)
        val updateTime = SimpleDateFormat("HH:mm", Locale.ITALY).format(Date())

        val openApp = appIntent(context)
        val stopIntent: (String) -> Intent = { appIntent(context, it) }

        provideContent {
            GlanceTheme {
                WidgetContent(
                    result = result,
                    updateTime = updateTime,
                    openApp = openApp,
                    stopIntent = stopIntent
                )
            }
        }
    }
}

@Composable
private fun WidgetContent(
    result: Result<List<WidgetDepartureItem>>,
    updateTime: String,
    openApp: Intent,
    stopIntent: (String) -> Intent
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(20.dp)
            .padding(12.dp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ATM Intorno a te",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(openApp))
            )
            Text(
                text = "↻ $updateTime",
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                modifier = GlanceModifier
                    .clickable(actionRunCallback<RefreshWidgetAction>())
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        result.fold(
            onSuccess = { departures ->
                if (departures.isEmpty()) {
                    Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Nessun mezzo in arrivo entro 650m",
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp)
                        )
                    }
                } else {
                    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                        items(departures) { item ->
                            DepartureRow(item, stopIntent(item.stopCode))
                        }
                    }
                }
            },
            onFailure = { err ->
                Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = err.message ?: "Errore caricamento dati",
                        style = TextStyle(color = GlanceTheme.colors.error, fontSize = 12.sp)
                    )
                }
            }
        )
    }
}

@Composable
private fun DepartureRow(item: WidgetDepartureItem, open: Intent) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .clickable(actionStartActivity(open))
            .padding(vertical = 4.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(12.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .background(ColorProvider(Color(0xFFE35205)))
                .cornerRadius(8.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = item.lineCode,
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            )
        }

        Spacer(modifier = GlanceModifier.width(10.dp))

        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = "→ ${item.direction}",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                ),
                maxLines = 1
            )
            Text(
                text = "${item.stopName} (${item.distanceMeters}m)",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }

        Spacer(modifier = GlanceModifier.width(6.dp))

        Text(
            text = item.waitTime,
            style = TextStyle(
                color = GlanceTheme.colors.primary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        )
    }
}

/** Apre l'app ATM Live, sulla fermata indicata (se presente). */
private fun appIntent(context: Context, stopCode: String? = null): Intent =
    Intent(context, MainActivity::class.java)
        .setData(Uri.parse("atmlive://stop/${stopCode.orEmpty()}"))
        .apply { if (!stopCode.isNullOrBlank()) putExtra(MainActivity.EXTRA_STOP, stopCode) }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        AtmWidget().update(context, glanceId)
    }
}

class AtmWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AtmWidget()
}
