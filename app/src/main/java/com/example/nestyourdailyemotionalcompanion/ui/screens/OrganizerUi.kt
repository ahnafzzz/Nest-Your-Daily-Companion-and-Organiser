package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
