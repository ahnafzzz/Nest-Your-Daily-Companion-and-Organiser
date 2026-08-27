package com.example.nestyourdailyemotionalcompanion.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

object NestSpacing {
    val xs = 4.dp; val sm = 8.dp; val md = 12.dp; val lg = 16.dp; val xl = 20.dp; val xxl = 24.dp; val xxxl = 32.dp
}

@Composable
fun NestSectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun NestPrimaryCard(modifier: Modifier = Modifier, containerColor: Color = MaterialTheme.colorScheme.surface, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) { Column(Modifier.fillMaxWidth().padding(NestSpacing.xl), content = content) }
}

@Composable
fun NestActionTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.heightIn(min = 92.dp).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(NestSpacing.lg), verticalArrangement = Arrangement.spacedBy(NestSpacing.md)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, null, Modifier.padding(9.dp).size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun NestMetricCard(label: String, value: String, trend: String, modifier: Modifier = Modifier) {
    val favorable = when {
        trend.startsWith("No") -> null
        label in setOf("Stress", "Anxiety") -> trend.startsWith("↓")
        else -> trend.startsWith("↑")
    }
    val trendColor = when (favorable) {
        true -> MaterialTheme.colorScheme.secondary
        false -> MaterialTheme.colorScheme.tertiary
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(Modifier.padding(NestSpacing.lg)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            val trendParts = trend.split(" vs ", limit = 2)
            Row {
                Text(trendParts.first(), style = MaterialTheme.typography.bodySmall, color = trendColor, maxLines = 1)
                if (trendParts.size == 2) Text(" vs ${trendParts[1]}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
fun NestEmptyState(title: String, message: String, icon: ImageVector = Icons.Default.Spa, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = NestSpacing.xxxl), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(NestSpacing.md))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

enum class NestTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home), TALK("Talk", Icons.AutoMirrored.Filled.Chat),
    NOTEBOOK("Notebook", Icons.Default.EditNote), PLAN("Plan", Icons.Default.CheckCircle),
    INSIGHTS("Insights", Icons.Default.Insights)
}

@Composable
fun NestBottomBar(selected: NestTab, onSelect: (NestTab) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        NestTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = selected == tab, onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label, maxLines = 1) }
            )
        }
    }
}

@Composable
fun NestStatTrend(changePercent: Double?, difference: Double?) {
    val text = when {
        changePercent == null && difference == null -> "No previous data"
        changePercent != null -> "${if (changePercent >= 0) "↑" else "↓"} ${kotlin.math.abs(changePercent).toInt()}% vs previous"
        else -> "${if ((difference ?: 0.0) >= 0) "+" else ""}${"%.1f".format(difference)} vs previous"
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun NestSettingsRow(title: String, subtitle: String? = null, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
