package me.ttdrp.tagwerk.ui

import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.str
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FOCUS_LENGTHS = listOf(10, 15, 25, 30, 45, 60)

/** Fokus für eine Aufgabe ohne Dauer: Die Länge gilt nur für diesen Fokus, die Aufgabe bleibt ohne Dauer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusLengthDialog(task: Task, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(str(R.string.focus_ask_title)) },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FOCUS_LENGTHS.forEach { minutes ->
                    ChoicePill(formatMinutes(minutes), selected = false, onClick = { onPick(minutes) })
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.action_cancel)) } },
    )
}
