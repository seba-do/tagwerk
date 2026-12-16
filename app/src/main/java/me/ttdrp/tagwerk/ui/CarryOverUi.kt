package me.ttdrp.tagwerk.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.MoreHoriz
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CarryOver
import me.ttdrp.tagwerk.model.DayLog
import me.ttdrp.tagwerk.model.DayLogs
import me.ttdrp.tagwerk.model.EventPrep
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.WrapUp
import me.ttdrp.tagwerk.model.str
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Eine offene Aufgabe mit einem naheliegenden Ziel als Knopf und allem anderen hinter "Mehr". */
@Composable
fun CarryRow(
    task: Task,
    primaryLabel: String,
    onPrimary: () -> Unit,
    onMore: (() -> Unit)?,
    showOrigin: Boolean,
    modifier: Modifier = Modifier,
) {
    val stuck = CarryOver.isStuck(task)
    val meta = listOfNotNull(
        task.epochDay?.takeIf { showOrigin }?.let { leftoverFrom(LocalDate.ofEpochDay(it)) },
        task.durationMinutes?.let(::formatMinutes),
        str(R.string.leftover_stuck, task.carriedCount).takeIf { stuck },
    ).joinToString(" · ")
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        EmojiBadge(task.emoji, task.tint, color = task.color)
        Column(Modifier.weight(1f)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                color = if (stuck) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PillLabel(primaryLabel, container = MaterialTheme.colorScheme.surfaceVariant, tight = true, onClick = onPrimary)
        onMore?.let { RoundIconButton(Icons.Outlined.MoreHoriz, str(R.string.cd_more_options), it, size = 36.dp) }
    }
}

/** Der Stapel oben im heutigen Plan. Er bleibt, bis jede Aufgabe einen Platz hat. */
@Composable
fun LeftoverStack(
    leftovers: List<Task>,
    orphans: List<EventPrep> = emptyList(),
    expanded: Boolean,
    onToggle: () -> Unit,
    vm: AppViewModel,
    onMore: (Task) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(MaterialTheme.colorScheme.surface, CARD)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillLabel(
                "${str(R.string.leftover_header)} · ${leftovers.size + orphans.size}",
                expanded = expanded,
                onClick = onToggle,
            )
            Spacer(Modifier.weight(1f))
            if (leftovers.size > 1) {
                InversePill(str(R.string.carry_all_today), null, onClick = { vm.carryAllTo(leftovers, today) })
            }
        }
        if (expanded) {
            Text(
                str(if (leftovers.any(CarryOver::isStuck)) R.string.leftover_stuck_hint else R.string.leftover_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 4.dp),
            )
            orphans.forEach { prep ->
                OrphanRow(prep, onToTodo = { vm.prepToTodo(prep) }, onDrop = { vm.dropPrep(prep) })
            }
            leftovers.forEach { task ->
                CarryRow(
                    task = task,
                    primaryLabel = str(R.string.today),
                    onPrimary = { vm.carryTo(task, today) },
                    onMore = { onMore(task) },
                    showOrigin = true,
                )
            }
        }
    }
}

/** Ein Termin mit Checkliste ist aus dem Kalender verschwunden. Was noch offen war, kann ein To-do werden. */
@Composable
private fun OrphanRow(prep: EventPrep, onToTodo: () -> Unit, onDrop: () -> Unit) {
    val open = prep.openItems
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.EventBusy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(str(R.string.prep_orphan_title, prep.title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    listOf(str(R.string.prep_orphan_open, open.size), open.joinToString(", ") { it.title })
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            PillLabel(str(R.string.prep_orphan_drop), container = MaterialTheme.colorScheme.surfaceVariant, tight = true, onClick = onDrop)
            if (open.isNotEmpty()) {
                PillLabel(str(R.string.prep_orphan_to_todo), container = MaterialTheme.colorScheme.surfaceVariant, tight = true, onClick = onToTodo)
            }
        }
    }
}

/** Alles außer dem naheliegenden Ziel: anderer Tag, Liste, erledigt oder loslassen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarryActions(task: Task, vm: AppViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var acting by remember { mutableStateOf(false) }
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!acting) {
            acting = true
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                onDismiss()
                action()
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = null,
    ) {
        Text(
            "${task.emoji} ${task.title}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
        )
        ActionRow(Icons.Outlined.Event, str(R.string.carry_other_day)) {
            closeThen {
                val start = LocalDate.now().plusDays(1)
                DatePickerDialog(
                    context,
                    { _, year, month, dayOfMonth -> vm.carryTo(task, LocalDate.of(year, month + 1, dayOfMonth)) },
                    start.year,
                    start.monthValue - 1,
                    start.dayOfMonth,
                ).show()
            }
        }
        ActionRow(Icons.Outlined.Checklist, str(R.string.carry_to_list)) { closeThen { vm.carryToList(task) } }
        ActionRow(Icons.Outlined.CheckCircle, str(R.string.carry_done)) { closeThen { vm.toggleDone(task) } }
        ActionRow(Icons.Outlined.Delete, str(R.string.carry_drop), MaterialTheme.colorScheme.error) {
            closeThen { vm.deleteWithUndo(task) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Abends: kurz sehen, was geschafft ist, und dem Rest einen Platz geben. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WrapUpSheet(state: AppState, vm: AppViewModel, onDismiss: () -> Unit, onOpenInsights: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Nach Mitternacht (bis WrapUp.NIGHT_CUTOFF_HOUR) bewertet der Abschluss noch den Vortag;
    // Offenes wandert dann auf das aktuelle Datum, also "heute" statt "morgen".
    val now = LocalDateTime.now()
    val today = WrapUp.reviewDay(now)
    val tomorrow = today.plusDays(1)
    val afterMidnight = tomorrow == now.toLocalDate()
    val open = CarryOver.openOn(state.tasks, today)
    val routines = CarryOver.openRoutinesOn(state.tasks, today)
    val summary = CarryOver.summary(state.tasks, today)
    var moreFor by remember { mutableStateOf<Task?>(null) }
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
    var checkIn by rememberSaveable { mutableStateOf(false) }
    var log by remember { mutableStateOf(DayLogs.forDay(state.dayLogs, today) ?: DayLog(today.toEpochDay())) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        ) {
            if (checkIn) {
                CheckInStep(log, onChange = { log = it })
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillLabel(str(R.string.checkin_skip), onClick = close)
                    InversePill(str(R.string.checkin_save), null, onClick = {
                        vm.saveDayLog(log)
                        close()
                    })
                }
                return@Column
            }
            Text(str(R.string.wrapup_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (summary.doneCount == 0) {
                    str(R.string.wrapup_summary_none)
                } else {
                    str(R.string.wrapup_summary, summary.doneCount, formatMinutes(summary.doneMinutes))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            // Sonntags schließt der Abschluss auch die Woche ab.
            if (today.dayOfWeek == DayOfWeek.SUNDAY) {
                InsightsTeaser(
                    onOpen = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss(); onOpenInsights() } },
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            if (open.isEmpty() && routines.isEmpty()) {
                Text(
                    str(R.string.wrapup_all_sorted),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
            if (open.isNotEmpty()) {
                Row(Modifier.padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(str(R.string.wrapup_open_header), Modifier.weight(1f))
                    if (open.size > 1) {
                        PillLabel(str(if (afterMidnight) R.string.carry_all_today else R.string.carry_all_tomorrow), tight = true, onClick = { vm.carryAllTo(open, tomorrow) })
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(open, key = { it.id }) { task ->
                        CarryRow(
                            task = task,
                            primaryLabel = str(if (afterMidnight) R.string.today else R.string.carry_tomorrow),
                            onPrimary = { vm.carryTo(task, tomorrow) },
                            onMore = { moreFor = task },
                            showOrigin = false,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            // Serien-Termine kommen morgen von selbst wieder: hier nur abhaken, kein Verschieben.
            if (routines.isNotEmpty()) {
                SectionTitle(str(R.string.wrapup_routines_header), Modifier.padding(top = 16.dp, bottom = 4.dp))
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(routines, key = { it.id }) { task ->
                        CarryRow(
                            task = task,
                            primaryLabel = str(R.string.wrapup_routine_done),
                            onPrimary = { vm.toggleDone(task) },
                            onMore = null,
                            showOrigin = false,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), horizontalArrangement = Arrangement.End) {
                InversePill(str(R.string.wrapup_next), null, onClick = { checkIn = true })
            }
        }
    }

    moreFor?.let { task -> CarryActions(task, vm, onDismiss = { moreFor = null }) }
}

private val CARD = RoundedCornerShape(20.dp)

private fun leftoverFrom(day: LocalDate): String =
    str(R.string.leftover_from, day.format(DateTimeFormatter.ofPattern(str(R.string.leftover_from_pattern), Locale.getDefault())))

@Composable
private fun ActionRow(icon: ImageVector, label: String, color: Color = MaterialTheme.colorScheme.onBackground, onClick: () -> Unit) {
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
