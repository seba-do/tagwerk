package me.ttdrp.tagwerk.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.TaskTemplate
import me.ttdrp.tagwerk.model.Templates
import me.ttdrp.tagwerk.model.TodoList
import me.ttdrp.tagwerk.model.str
import java.time.LocalDate

/** Eine Vorlage in der Bibliothek. Antippen öffnet Einfügen und Verwalten. */
@Composable
fun TemplateRow(template: TaskTemplate, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val meta = listOfNotNull(
        (template.steps.sumOf { it.minutes ?: 0 }.takeIf { it > 0 } ?: template.minutes)?.let(::formatMinutes),
        str(R.string.template_steps, template.steps.size).takeIf { template.steps.isNotEmpty() },
        template.daypart.label,
    ).joinToString(" · ")
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.surfaceContainer, CardShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiBadge(template.emoji, template.tint, color = template.color)
        Column(Modifier.weight(1f).padding(horizontal = 9.dp, vertical = 5.dp)) {
            Text(template.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
        }
    }
}

/** Einfügen nach heute, auf einen anderen Tag oder die gerade offene Liste; dazu umbenennen und löschen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateActions(template: TaskTemplate, list: TodoList?, vm: AppViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var acting by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!acting) {
            acting = true
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                onDismiss()
                action()
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(template.name) }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(str(R.string.template_rename)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text(str(R.string.name)) }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.renameTemplate(template.id, name)
                    onDismiss()
                }) { Text(str(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.action_cancel)) } },
        )
        return
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = null,
    ) {
        Text(
            "${template.emoji} ${template.name}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
        )
        TemplateActionRow(Icons.Outlined.Today, str(R.string.template_insert_today)) {
            closeThen { vm.insertTemplate(template, Templates.Target.Day(LocalDate.now())) }
        }
        TemplateActionRow(Icons.Outlined.Event, str(R.string.template_insert_day)) {
            closeThen {
                val start = LocalDate.now().plusDays(1)
                DatePickerDialog(
                    context,
                    { _, year, month, dayOfMonth -> vm.insertTemplate(template, Templates.Target.Day(LocalDate.of(year, month + 1, dayOfMonth))) },
                    start.year,
                    start.monthValue - 1,
                    start.dayOfMonth,
                ).show()
            }
        }
        if (list != null) {
            TemplateActionRow(Icons.Outlined.Checklist, str(R.string.template_insert_list, list.name)) {
                closeThen { vm.insertTemplate(template, Templates.Target.OnList(list.id)) }
            }
        }
        TemplateActionRow(Icons.Outlined.Edit, str(R.string.template_rename)) { renaming = true }
        TemplateActionRow(Icons.Outlined.Delete, str(R.string.template_delete), MaterialTheme.colorScheme.error) {
            closeThen { vm.deleteTemplate(template) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TemplateActionRow(icon: ImageVector, label: String, color: Color = MaterialTheme.colorScheme.onBackground, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .height(48.dp)
            .padding(horizontal = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}
