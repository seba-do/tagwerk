package me.ttdrp.tagwerk.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.CalendarEvents
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.WeekPlan
import me.ttdrp.tagwerk.model.shortDayName
import me.ttdrp.tagwerk.model.str
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Sieben kompakte Tageszeilen. Antippen öffnet den Tag, langes Drücken auf eine Aufgabe hebt sie an,
 * und sie landet auf dem Tag, über dem man sie loslässt.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeekView(
    days: List<WeekPlan.Day>,
    today: LocalDate,
    onOpenDay: (LocalDate) -> Unit,
    onDrop: (Task, LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val feedback = LocalFeedback.current
    val zone = ZoneId.systemDefault()
    val rowBounds = remember { mutableStateMapOf<LocalDate, Rect>() }
    var dragged by remember { mutableStateOf<Task?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Liest den Zustand zum Zeitpunkt des Aufrufs: Die Gesten-Callbacks leben länger als eine Komposition.
    fun dayUnderFinger(): LocalDate? = rowBounds.entries.firstOrNull { (_, rect) -> finger.y in rect.top..rect.bottom }?.key
    val hovered = dragged?.let { dayUnderFinger() }

    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = dragged == null)
                .padding(contentPadding)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                str(R.string.week_drag_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 6.dp),
            )
            days.forEach { day ->
                DayRow(
                    day = day,
                    today = today,
                    zone = zone,
                    highlighted = hovered == day.date && dragged?.epochDay != day.date.toEpochDay(),
                    draggedId = dragged?.id,
                    onOpen = { onOpenDay(day.date) },
                    modifier = Modifier.onGloballyPositioned { rowBounds[day.date] = it.boundsInRoot() },
                    onDragStart = { task, at ->
                        dragged = task
                        finger = at
                        feedback.tick()
                    },
                    onDrag = { finger += it },
                    onDragEnd = {
                        val task = dragged
                        val target = dayUnderFinger()
                        dragged = null
                        if (task != null && target != null) onDrop(task, target)
                    },
                    onDragCancel = { dragged = null },
                )
            }
        }
        dragged?.let { task ->
            TaskChip(
                task = task,
                modifier = Modifier
                    .offset { IntOffset((finger.x - origin.x).roundToInt() - 40, (finger.y - origin.y).roundToInt() - 40) }
                    .shadow(8.dp, CircleShape),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayRow(
    day: WeekPlan.Day,
    today: LocalDate,
    zone: ZoneId,
    highlighted: Boolean,
    draggedId: String?,
    onOpen: () -> Unit,
    onDragStart: (Task, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier,
) {
    val startDrag by rememberUpdatedState(onDragStart)
    val moveDrag by rememberUpdatedState(onDrag)
    val endDrag by rememberUpdatedState(onDragEnd)
    val cancelDrag by rememberUpdatedState(onDragCancel)
    val colors = MaterialTheme.colorScheme
    val outline by animateColorAsState(if (highlighted) colors.primary else colors.surfaceContainer, tween(120), label = "week-row")
    val fill by animateColorAsState(if (highlighted) colors.primary.copy(alpha = 0.12f) else colors.surface, tween(120), label = "week-fill")
    val isToday = day.date == today
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(CardShape)
            .background(fill)
            .border(if (highlighted) 1.5.dp else 1.dp, outline, CardShape)
            .clickable(onClick = onOpen)
            .semantics { contentDescription = str(R.string.cd_open_day, shortDayName(day.date.dayOfWeek.value) + " " + day.date.dayOfMonth) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                shortDayName(day.date.dayOfWeek.value),
                style = MaterialTheme.typography.labelMedium,
                color = if (isToday) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 28.dp),
            )
            Text(
                day.date.dayOfMonth.toString(),
                fontFamily = SerifFamily,
                fontSize = 20.sp,
                color = if (isToday) colors.primary else colors.onSurface,
                modifier = Modifier.padding(start = 4.dp).weight(1f),
            )
            Text(
                if (day.loadMinutes == 0) str(R.string.week_load_none) else str(R.string.week_load, formatMinutes(day.loadMinutes)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (day.tasks.isEmpty() && day.events.isEmpty()) {
            Text(
                str(R.string.week_empty_day),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp),
            )
        } else {
            FlowRow(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                day.events.forEach { EventChip(it, CalendarEvents.timeLabel(it, day.date, zone)) }
                day.tasks.forEach { task ->
                    var chipOrigin by remember { mutableStateOf(Offset.Zero) }
                    TaskChip(
                        task = task,
                        modifier = Modifier
                            .alpha(if (task.id == draggedId) 0.3f else 1f)
                            .onGloballyPositioned { chipOrigin = it.positionInRoot() }
                            .then(
                                if (task.isDone) {
                                    Modifier
                                } else {
                                    Modifier.pointerInput(task) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { startDrag(task, chipOrigin + it) },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                moveDrag(amount)
                                            },
                                            onDragEnd = { endDrag() },
                                            onDragCancel = { cancelDrag() },
                                        )
                                    }
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskChip(task: Task, modifier: Modifier = Modifier) {
    val background = task.color?.let { Color(it or 0xFF000000.toInt()).copy(alpha = 0.35f) } ?: MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier
            .clip(CircleShape)
            .background(background)
            .padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp)
            .alpha(if (task.isDone) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiBadge(task.emoji, task.tint, size = 22.dp, color = task.color)
        Text(
            task.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
            modifier = Modifier.padding(start = 6.dp).widthIn(max = 140.dp),
        )
    }
}

@Composable
private fun EventChip(event: CalendarEvent, time: String) {
    Row(
        Modifier
            .clip(CircleShape)
            .border(1.dp, Color(event.color or 0xFF000000.toInt()), CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Event, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Text(
            "$time ${event.title}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp).widthIn(max = 160.dp),
        )
    }
}

