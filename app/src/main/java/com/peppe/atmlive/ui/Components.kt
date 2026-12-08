package com.peppe.atmlive.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Subway
import androidx.compose.material.icons.outlined.Tram
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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

// ---------- Colori ----------

/** Colore di ogni tipo di mezzo, usato in tutta l'app per riconoscerli a colpo d'occhio. */
fun modeColor(mode: TransitData.Mode?): Color = when (mode) {
    TransitData.Mode.METRO -> Color(0xFFD7263D)
    TransitData.Mode.TRAM -> Color(0xFFEF8A00)
    TransitData.Mode.BUS -> Color(0xFF2E6BD6)
    else -> Color(0xFF6D5BD0)
}

private fun fallbackColor(line: String, mode: TransitData.Mode?): Color = when {
    line.equals("M1", true) -> Color(0xFFE2231A)
    line.equals("M2", true) -> Color(0xFF00A650)
    line.equals("M3", true) -> Color(0xFFFFCC00)
    line.equals("M4", true) -> Color(0xFF0065AE)
    line.equals("M5", true) -> Color(0xFF8F4DA4)
    else -> modeColor(mode)
}

data class LineColors(val background: Color, val content: Color)

@Composable
fun lineMode(line: String): TransitData.Mode? = TransitData.lines(LocalContext.current)[line]?.mode

@Composable
fun lineColors(line: String): LineColors {
    val meta = TransitData.lines(LocalContext.current)[line]
    // Colori GTFS solo per le metro (i bus/tram li coloriamo per tipo)
    val bg = meta?.color?.takeIf { meta.mode == TransitData.Mode.METRO }?.let { Color(it) }
        ?: fallbackColor(line, meta?.mode)
    val fg = if (bg.luminance() > 0.55f) Color(0xFF1B1B1B) else Color.White
    return LineColors(bg, fg)
}

/** Fascia di attesa: colore e testo descrittivo, uguali ovunque nell'app. */
data class WaitStyle(val container: Color, val content: Color, val label: String)

fun waitStyle(minutes: Int?): WaitStyle = when {
    minutes == null -> WaitStyle(Color(0xFF8A8A8A), Color.White, "")
    minutes <= 1 -> WaitStyle(Color(0xFFD7263D), Color.White, "In arrivo")
    minutes <= 5 -> WaitStyle(Color(0xFFEF8A00), Color(0xFF1B1B1B), "A breve")
    minutes <= 15 -> WaitStyle(Color(0xFF2E9E5B), Color.White, "Entro 15 min")
    else -> WaitStyle(Color(0xFF5E6B7A), Color.White, "Più tardi")
}

fun modeIcon(mode: TransitData.Mode?): ImageVector = when (mode) {
    TransitData.Mode.METRO -> Icons.Outlined.Subway
    TransitData.Mode.TRAM -> Icons.Outlined.Tram
    else -> Icons.Outlined.DirectionsBus
}

// ---------- Forme espressive ----------

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressiveShape(index: Int): Shape {
    val shapes = listOf(
        MaterialShapes.Cookie9Sided, MaterialShapes.Sunny, MaterialShapes.Clover4Leaf,
        MaterialShapes.SoftBurst, MaterialShapes.Cookie6Sided, MaterialShapes.Pill
    )
    return shapes[((index % shapes.size) + shapes.size) % shapes.size].toShape()
}

/** Icona del tipo di mezzo dentro una forma espressiva colorata. */
@Composable
fun ModeIconBadge(mode: TransitData.Mode?, size: Dp = 44.dp, shapeIndex: Int = 0) {
    val color = modeColor(mode)
    Box(
        modifier = Modifier.size(size).clip(expressiveShape(shapeIndex)).background(color.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(modeIcon(mode), null, tint = color, modifier = Modifier.size(size * 0.5f))
    }
}

// ---------- Badge linea ----------

@Composable
fun LineBadge(line: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val c = lineColors(line)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = if (large) 56.dp else 42.dp)
            .clip(RoundedCornerShape(if (large) 16.dp else 10.dp))
            .background(c.background)
            .padding(horizontal = if (large) 12.dp else 8.dp, vertical = if (large) 10.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = line,
            color = c.content,
            fontWeight = FontWeight.Black,
            fontSize = if (large) 20.sp else 14.sp,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

// ---------- Passaggi ----------

@Composable
fun DepartureRow(dep: UiDeparture, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineBadge(dep.line)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "→ " + dep.headsign.ifBlank { "—" }.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (dep.clock != null) {
                Text(
                    text = "Parte alle ${dep.clock}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        WaitChip(dep)
    }
}

@Composable
fun WaitChip(dep: UiDeparture) {
    val style = waitStyle(dep.minutes)
    Surface(color = style.container, contentColor = style.content, shape = RoundedCornerShape(50)) {
        AnimatedContent(
            targetState = dep.label,
            transitionSpec = {
                (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
            },
            label = "wait"
        ) { label ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                if (dep.live) {
                    Icon(Icons.Outlined.Sensors, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Legenda dei colori di attesa. */
@Composable
fun WaitLegend(modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(0, 4, 10, 30).forEach { m ->
            val s = waitStyle(m)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(s.container))
                Spacer(Modifier.width(4.dp))
                Text(s.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SourceNote(live: Boolean, modifier: Modifier = Modifier) {
    Surface(
        color = if (live) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (live) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (live) Icons.Outlined.Sensors else Icons.Outlined.Schedule, null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (live) "Tempo reale ATM" else "Orari programmati",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// ---------- Stati vuoti e titoli ----------

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    shapeIndex: Int = 0,
    action: @Composable (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(120.dp).clip(expressiveShape(shapeIndex)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            action()
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, topPadding: Dp = 16.dp, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = color,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 8.dp)
    )
}
