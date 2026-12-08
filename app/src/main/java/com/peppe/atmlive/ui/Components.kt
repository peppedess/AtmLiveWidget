package com.peppe.atmlive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Subway
import androidx.compose.material.icons.outlined.Tram
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.peppe.atmlive.api.TransitData

/** Colori di riserva quando il GTFS non specifica il colore della linea. */
private fun fallbackColor(line: String, mode: TransitData.Mode?): Color = when {
    line.equals("M1", true) -> Color(0xFFE2231A)
    line.equals("M2", true) -> Color(0xFF00A650)
    line.equals("M3", true) -> Color(0xFFFFCC00)
    line.equals("M4", true) -> Color(0xFF0065AE)
    line.equals("M5", true) -> Color(0xFF8F4DA4)
    mode == TransitData.Mode.TRAM -> Color(0xFFF29100)
    mode == TransitData.Mode.METRO -> Color(0xFF424242)
    else -> Color(0xFFE35205)
}

data class LineColors(val background: Color, val content: Color)

@Composable
fun lineColors(line: String): LineColors {
    val meta = TransitData.lines(LocalContext.current)[line]
    val bg = meta?.color?.let { Color(it) } ?: fallbackColor(line, meta?.mode)
    val fg = meta?.textColor?.let { Color(it) }?.takeIf { it != bg }
        ?: if (bg.luminance() > 0.5f) Color.Black else Color.White
    return LineColors(bg, fg)
}

fun modeIcon(mode: TransitData.Mode?): ImageVector = when (mode) {
    TransitData.Mode.METRO -> Icons.Outlined.Subway
    TransitData.Mode.TRAM -> Icons.Outlined.Tram
    else -> Icons.Outlined.DirectionsBus
}

@Composable
fun LineBadge(line: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val c = lineColors(line)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = if (large) 52.dp else 40.dp)
            .clip(RoundedCornerShape(if (large) 12.dp else 8.dp))
            .background(c.background)
            .padding(horizontal = if (large) 10.dp else 8.dp, vertical = if (large) 8.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = line,
            color = c.content,
            fontWeight = FontWeight.Bold,
            fontSize = if (large) 18.sp else 14.sp,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun DepartureRow(dep: UiDeparture, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineBadge(dep.line)
        Spacer(Modifier.width(12.dp))
        Text(
            text = dep.headsign.ifBlank { "—" },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        WaitChip(dep)
    }
}

@Composable
fun WaitChip(dep: UiDeparture) {
    val soon = (dep.minutes ?: 99) <= 2
    val bg = when {
        soon -> MaterialTheme.colorScheme.primary
        dep.live -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val fg = when {
        soon -> MaterialTheme.colorScheme.onPrimary
        dep.live -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50)) {
        Text(
            text = dep.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun SourceNote(live: Boolean, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Outlined.Schedule,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (live) "Tempo reale ATM" else "Orari programmati",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(88.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        Spacer(Modifier.padding(top = 20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.padding(top = 8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.padding(top = 20.dp))
            action()
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, topPadding: Dp = 16.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = topPadding, bottom = 8.dp)
    )
}
