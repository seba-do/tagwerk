package me.ttdrp.tagwerk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.EventPrepLogic
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.str

/**
 * Checkliste zu einem Termin: was mit muss oder vorher erledigt sein soll.
 * Die Punkte gelten nur für diesen einen Termin, auch in einer Serie.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventPrepSheet(
    event: CalendarEvent,
    timeLabel: String,
    state: AppState,
    vm: AppViewModel,
    onOpenCalendar: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val key = event.prepKey
    val prep = state.eventPreps.firstOrNull { it.key == key }
    val items = prep?.items.orEmpty()
    val readOnly = prep?.archived == true || event.endMs < System.currentTimeMillis()
    val previous = if (!readOnly && items.isEmpty()) EventPrepLogic.previousItems(state.eventPreps, key) else emptyList()
    val colors = MaterialTheme.colorScheme
    val setItems: (List<Subtask>) -> Unit = { vm.setPrepItems(event, it) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surfaceContainer,
        dragHandle = null,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(top = 24.dp, bottom = 16.dp),
        ) {
            Header(event, timeLabel)
            Spacer(Modifier.height(16.dp))
            Text(
                if (items.isEmpty()) str(R.string.prep_title)
                else "${str(R.string.prep_title)} · ${items.count { it.done }}/${items.size}",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
            )
            if (readOnly) {
                Text(
                    str(R.string.prep_archived, EventPrepLogic.ARCHIVE_DAYS),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
                )
            } else if (items.isEmpty()) {
                Text(
                    str(R.string.prep_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                )
            }
            items.forEach { item ->
                ItemRow(
                    item = item,
                    readOnly = readOnly,
                    onToggle = { setItems(items.map { if (it.id == item.id) it.copy(done = !it.done) else it }) },
                    onDelete = { setItems(items.filterNot { it.id == item.id }) },
                )
            }
            if (!readOnly) {
                AddField(onAdd = { title -> setItems(items + Subtask(title = title)) })
                if (previous.isNotEmpty()) {
                    SheetAction(Icons.Outlined.ContentCopy, str(R.string.prep_copy_previous)) { vm.copyPreviousPrep(event) }
                }
            }
            SheetAction(Icons.Outlined.Event, str(R.string.prep_open_calendar)) {
                scope.launch { sheetState.hide() }.invokeOnCompletion {
                    onDismiss()
                    onOpenCalendar()
                }
            }
        }
    }
}

@Composable
private fun Header(event: CalendarEvent, timeLabel: String) {
    val badge = Color(event.color or 0xFF000000.toInt())
    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(badge, CircleShape), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Event,
                contentDescription = str(R.string.cd_calendar_event),
                tint = if (badge.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(
                listOf(timeLabel, event.calendarName).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ItemRow(item: Subtask, readOnly: Boolean, onToggle: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(colors.surface)
            .border(1.dp, colors.surfaceContainerHigh, RoundedCornerShape(23.dp))
            .heightIn(min = 52.dp)
            .padding(start = 4.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (readOnly) {
            Spacer(Modifier.width(10.dp))
        } else {
            CheckButton(done = item.done, onToggle = onToggle, taskCenterLabel = item.title, step = true)
        }
        Text(
            item.title,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface.copy(alpha = if (item.done) 0.5f else 1f),
            textDecoration = if (item.done) TextDecoration.LineThrough else null,
        )
        if (!readOnly) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = str(R.string.cd_prep_remove), tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Schnell hintereinander tippen: Nach dem Hinzufügen bleibt das Feld offen und leer. */
@Composable
private fun AddField(onAdd: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var text by remember { mutableStateOf("") }
    val submit = {
        val title = text.trim()
        if (title.isNotEmpty()) onAdd(title)
        text = ""
    }
    val style = MaterialTheme.typography.titleSmall.copy(color = colors.onSurface)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(colors.surface)
            .heightIn(min = 52.dp)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f).semantics { contentDescription = str(R.string.prep_add_placeholder) },
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text(str(R.string.prep_add_placeholder), style = style.copy(color = colors.onSurfaceVariant))
                    field()
                }
            },
        )
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, enabled = text.isNotBlank(), onClick = submit),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Add,
                contentDescription = str(R.string.cd_prep_add),
                tint = if (text.isNotBlank()) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(23.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .height(48.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    }
}
