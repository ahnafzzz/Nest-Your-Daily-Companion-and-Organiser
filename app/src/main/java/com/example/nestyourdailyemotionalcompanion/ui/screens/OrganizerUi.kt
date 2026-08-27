package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

internal val organizerDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

internal fun formatOrganizerTime(value: Long?): String = value?.let {
    Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(organizerDateFormatter)
}.orEmpty()

internal fun parseOrganizerTime(value: String): Long? = try {
    value.trim().takeIf(String::isNotEmpty)?.let {
        LocalDateTime.parse(it, organizerDateFormatter).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
} catch (_: DateTimeParseException) {
    null
}

internal fun formatOrganizerDateTime(value: Long, includeTime: Boolean = true, now: LocalDate = LocalDate.now()): String {
    val dateTime = Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault())
    val dateText = when (dateTime.toLocalDate()) {
        now -> "Today"
        now.plusDays(1) -> "Tomorrow"
        else -> dateTime.format(DateTimeFormatter.ofPattern(if (dateTime.year == now.year) "d MMM" else "d MMM yyyy", Locale.getDefault()))
    }
    return if (includeTime) "$dateText, ${dateTime.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))}" else dateText
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OrganizerDateTimeField(
    label: String,
    value: Long?,
    hasTime: Boolean,
    onChange: (Long?, Boolean) -> Unit,
    allowClear: Boolean = true
) {
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1f)) {
                Text(value?.let { formatOrganizerDateTime(it, includeTime = false) } ?: "Select date")
            }
            OutlinedButton(onClick = { showTime = true }, enabled = value != null, modifier = Modifier.weight(1f)) {
                val time = value?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
                Text(if (hasTime && time != null) time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())) else "Select time")
            }
        }
        if (allowClear && value != null) TextButton(onClick = { onChange(null, false) }) { Text("Clear") }
    }
    if (showDate) {
        val selectedMillis = value?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = selectedMillis)
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        val time = value?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime() }
                            ?.takeIf { hasTime } ?: LocalTime.MIDNIGHT
                        onChange(LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), hasTime)
                    }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }
        ) { DatePicker(state = picker) }
    }
    if (showTime) {
        val current = value?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
        val picker = rememberTimePickerState(
            initialHour = current?.hour ?: 9,
            initialMinute = current?.minute ?: 0
        )
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("Select time") },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) { TimePicker(picker) } },
            confirmButton = {
                TextButton(onClick = {
                    val date = current?.toLocalDate() ?: LocalDate.now()
                    val updated = LocalDateTime.of(date, LocalTime.of(picker.hour, picker.minute))
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    onChange(updated, true)
                    showTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun OrganizerDialog(
    title: String,
    fields: List<Pair<String, String>>,
    error: String?,
    onValueChange: (Int, String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                fields.forEachIndexed { index, field ->
                    OutlinedTextField(
                        value = field.second,
                        onValueChange = { onValueChange(index, it) },
                        label = { Text(field.first) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = field.first != "Description" && field.first != "Memory"
                    )
                }
                error?.let { Text(it) }
            }
        },
        confirmButton = { Button(onClick = onSave) { Text("Save") } },
        dismissButton = { Button(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun OrganizerActions(onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onEdit) { Text("Edit") }
        Button(onClick = onDelete) { Text("Delete") }
    }
}

@Composable
internal fun ConfirmOrganizerDelete(
    itemName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $itemName?") },
        text = { Text("This removes it from this device and cannot be undone.") },
        confirmButton = { Button(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { Button(onClick = onDismiss) { Text("Cancel") } }
    )
}
