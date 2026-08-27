package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.ui.components.*
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.DashboardViewModel
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.WellnessRange
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.WellnessStatisticsCalculator

@Composable
fun InsightsScreen(viewModel: DashboardViewModel, onTab: (NestTab) -> Unit) {
    val records by viewModel.emotionRecords.collectAsStateWithLifecycle()
    val conversationInsights by viewModel.conversationInsights.collectAsStateWithLifecycle()
    val emotionLabels = remember(conversationInsights) {
        conversationInsights?.conversations.orEmpty().flatMap { it.emotionScores.keys }.distinct().sorted()
    }
    var selectedEmotion by remember(emotionLabels) {
        mutableStateOf(emotionLabels.firstOrNull { it == "nervousness" } ?: emotionLabels.firstOrNull())
    }
    var range by remember { mutableStateOf(WellnessRange.WEEK) }
    var conversationTab by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.refreshNestContext() }
    val stats = remember(records, range) { WellnessStatisticsCalculator.calculate(records, range) }
    val currentPoints = remember(records, range) {
        val cutoff = range.days?.let { System.currentTimeMillis() - it * 86_400_000L }
        records.filter { cutoff == null || it.timestamp >= cutoff }.sortedBy { it.timestamp }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = { NestBottomBar(NestTab.INSIGHTS, onTab) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Text("Insights", style = MaterialTheme.typography.headlineLarge)
                Text("Your wellness patterns, at a glance", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !conversationTab,
                        onClick = { conversationTab = false },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) { Text("Wellbeing") }
                    SegmentedButton(
                        selected = conversationTab,
                        onClick = { conversationTab = true; viewModel.refreshNestContext() },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) { Text("Conversations") }
                }
                if (!conversationTab) Spacer(Modifier.height(12.dp))
                if (!conversationTab) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    WellnessRange.entries.forEachIndexed { index, item ->
                        SegmentedButton(
                            selected = range == item, onClick = { range = item },
                            shape = SegmentedButtonDefaults.itemShape(index, WellnessRange.entries.size)
                        ) { Text(item.label) }
                    }
                }
                }
            }
            if (!conversationTab) item {
                NestPrimaryCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Wellness note", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp)); Text(stats.summary)
                    Spacer(Modifier.height(8.dp)); Text("${stats.checkIns} check-ins", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!conversationTab) item { NestSectionTitle("Overview") }
            if (!conversationTab) item { MetricGrid(listOf("Mood", "Stress", "Anxiety", "Energy"), stats) }
            if (!conversationTab) item {
                NestSectionTitle("Mood pattern")
                if (currentPoints.size < 2) NestEmptyState("Not enough data yet", "Two check-ins are needed to draw a trend.")
                else WellnessLineChart(currentPoints.map { it.mood }, range.label, color = MaterialTheme.colorScheme.primary)
            }
            if (!conversationTab) item { NestSectionTitle("Wellbeing") }
            if (!conversationTab) item { MetricGrid(listOf("Hope", "Confidence", "Productivity", "Sleep", "Social"), stats) }
            if (conversationTab) {
                val insights = conversationInsights
                if (insights == null || insights.conversationCount == 0) {
                    item { NestEmptyState("No conversation insights yet", "Complete a conversation to begin seeing patterns.") }
                } else {
                    item {
                        NestPrimaryCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                            Text("This week", style = MaterialTheme.typography.labelLarge)
                            Text("${insights.conversationCount} conversation${if (insights.conversationCount == 1) "" else "s"}", style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    item { InsightRows("Top topics", insights.topTopics, percentageMeaning = "of topic mentions", countNoun = "mention") }
                    item { InsightRows("Emotional signals", insights.emotionSignals, percentageMeaning = "of signal mix", countNoun = "conversation", detected = true) }
                    item {
                        ConversationEmotionChart(
                            insights.conversations,
                            emotionLabels,
                            selectedEmotion,
                            onEmotion = { selectedEmotion = it }
                        )
                    }
                    item { InsightRows("Recurring themes", insights.recurringThemes, countNoun = "mention") }
                    item { InsightRows("Goals mentioned", insights.goalsMentioned, countNoun = "mention") }
                    item { InsightRows("Recurring stressors", insights.recurringStressors, countNoun = "conversation") }
                    item { InsightRows("Positive events", insights.positiveEventCounts, countNoun = "mention") }
                    insights.nestNoticed?.let { noticed ->
                        item {
                            NestPrimaryCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                                Text("Nest noticed", style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(6.dp)); Text(noticed)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun ConversationEmotionChart(
    conversations: List<com.example.nestyourdailyemotionalcompanion.data.remote.ConversationEmotionSummaryDto>,
    labels: List<String>,
    selectedEmotion: String?,
    onEmotion: (String) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    var selectedConversation by remember { mutableStateOf<com.example.nestyourdailyemotionalcompanion.data.remote.ConversationEmotionSummaryDto?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NestSectionTitle("Emotional signals by conversation")
        if (labels.isEmpty() || selectedEmotion == null) {
            Text("No conversation emotion signals yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Box {
            OutlinedButton(onClick = { menuOpen = true }) {
                Text(consumerLabel(selectedEmotion))
                Spacer(Modifier.width(8.dp)); Text("▾")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                labels.forEach { label ->
                    DropdownMenuItem(
                        text = { Text(consumerLabel(label)) },
                        onClick = { onEmotion(label); menuOpen = false }
                    )
                }
            }
        }
        conversations.forEach { conversation ->
            val score = conversation.emotionScores[selectedEmotion] ?: 0.0
            Column(
                Modifier.fillMaxWidth().clickable { selectedConversation = conversation },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(conversation.title, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("%.2f".format(score), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(
                    progress = { score.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
        selectedConversation?.let { conversation ->
            NestPrimaryCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                Text(conversation.title, style = MaterialTheme.typography.titleMedium)
                Text("Top emotional signals", style = MaterialTheme.typography.labelLarge)
                conversation.emotionScores.entries.sortedByDescending { it.value }.take(4).forEach { (label, score) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(consumerLabel(label))
                        Text("%.2f".format(score))
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightRows(
    title: String,
    values: List<com.example.nestyourdailyemotionalcompanion.data.remote.InsightCountDto>,
    percentageMeaning: String? = null,
    countNoun: String,
    detected: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NestSectionTitle(title)
        if (values.isEmpty()) {
            Text("Not enough data yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else values.take(6).forEach { item ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(consumerLabel(item.label), style = MaterialTheme.typography.bodyLarge)
                    val noun = if (item.count == 1) countNoun else "${countNoun}s"
                    Text(
                        if (detected) "Detected in ${item.count} $noun" else "${item.count} $noun",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (percentageMeaning != null) {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        Text("${item.percentage.toInt()}%", style = MaterialTheme.typography.titleMedium)
                        Text(percentageMeaning, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

internal fun consumerLabel(value: String): String = value
    .replace('_', ' ')
    .trim()
    .replaceFirstChar { it.uppercase() }

@Composable
private fun MetricGrid(names: List<String>, stats: com.example.nestyourdailyemotionalcompanion.ui.viewmodel.WellnessStatistics) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        names.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { name ->
                    val metric = stats.metrics.getValue(name)
                    NestMetricCard(name, "${metric.displayValue}${if (metric.current != null) " / 10" else ""}", metric.percentageChange?.let {
                        "${if (it >= 0) "↑" else "↓"} ${kotlin.math.abs(it).toInt()}% vs previous"
                    } ?: "No comparison", Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
