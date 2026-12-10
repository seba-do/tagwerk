package me.ttdrp.tagwerk.model

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Was die Widgets "Heute" und "Liste" zeigen. Ohne Android, damit es sich testen lässt. */
object WidgetContent {
    const val MAX_BUBBLES = 7
    private const val MINUTES_PER_DAY = 24 * 60

    /** In den Widgets steht "Jederzeit" am Ende, nach den festen Tageszeiten. */
    val DAYPART_ORDER = listOf(Daypart.MORNING, Daypart.AFTERNOON, Daypart.EVENING, Daypart.ANYTIME)

    data class Group<K>(val key: K, val tasks: List<Task>)

    data class Bubbles(val shown: List<Task>, val overflow: Int)

    /** Eine Zeile einer Widget-Liste: Überschrift einer Gruppe, eine Aufgabe oder ein Termin. */
    sealed interface Row {
        data class Header(val title: String) : Row
        data class Item(val task: Task) : Row
        data class Event(val event: CalendarEvent) : Row
    }

    /** Die geplanten Aufgaben des Tages, Serien als Instanz des Tages aufgelöst, wie in der App. */
    fun todayTasks(state: AppState, today: LocalDate): List<Task> =
        Recurrence.forDay(state.tasks, today).filter { it.kind == Kind.PLAN }

    /** Nach Tageszeit gruppiert, innerhalb einer Gruppe in der Reihenfolge des Plans. Leere Gruppen fallen weg. */
    fun byDaypart(tasks: List<Task>, today: LocalDate, zone: ZoneId): List<Group<Daypart>> {
        val sections = groupDayEntries(tasks, emptyList(), today, zone).associateBy { it.part }
        return DAYPART_ORDER.mapNotNull { part ->
            val inPart = sections[part]?.entries.orEmpty().filterIsInstance<TaskEntry>().map { it.task }
            inPart.takeIf { it.isNotEmpty() }?.let { Group(part, it) }
        }
    }

    /**
     * Aufgaben und Termine des Tages nach Tageszeit, innerhalb einer Tageszeit nach Uhrzeit wie in der App
     * ([groupDayEntries]). Leere Tageszeiten fallen weg, "Jederzeit" steht am Ende.
     */
    fun dayRows(tasks: List<Task>, events: List<CalendarEvent>, today: LocalDate, zone: ZoneId, title: (Daypart) -> String): List<Row> {
        val sections = groupDayEntries(tasks, events, today, zone).associateBy { it.part }
        return DAYPART_ORDER.flatMap { part ->
            val entries = sections[part]?.entries.orEmpty()
            if (entries.isEmpty()) {
                emptyList()
            } else {
                listOf(Row.Header(title(part))) + entries.map {
                    when (it) {
                        is TaskEntry -> Row.Item(it.task)
                        is EventEntry -> Row.Event(it.event)
                    }
                }
            }
        }
    }

    /** Ende des nächsten Termins, der noch läuft: Dann wird er im Widget blass. Null ohne solchen Termin. */
    fun nextEventEndMs(events: List<CalendarEvent>, nowMs: Long): Long? =
        events.filter { !it.allDay && it.endMs > nowMs }.minOfOrNull { it.endMs }

    /** Vorbei ist ein Termin mit Uhrzeit, sobald er endet. Ganztägige bleiben den Tag über stehen. */
    fun isPast(event: CalendarEvent, nowMs: Long): Boolean = !event.allDay && event.endMs <= nowMs

    /** Die offenen Aufgaben des Tages in der Reihenfolge, in der das Widget sie zeigt. */
    fun openToday(state: AppState, today: LocalDate, zone: ZoneId): List<Task> =
        byDaypart(todayTasks(state, today).filterNot { it.isDone }, today, zone).flatMap { it.tasks }

    /** Höchstens [max] Bläschen, der Rest wird als "+N" gezählt. */
    fun bubbles(tasks: List<Task>, max: Int = MAX_BUBBLES): Bubbles =
        Bubbles(tasks.take(max), (tasks.size - max).coerceAtLeast(0))

    /** Offene To-dos einer Liste, [listId] null steht für To-dos ohne Liste. */
    fun openTodos(state: AppState, listId: String?): List<Task> =
        state.tasks.filter { it.kind == Kind.TODO && it.listId == listId && !it.isDone }

    fun byPriority(tasks: List<Task>): List<Group<Priority>> =
        Priority.entries.mapNotNull { p -> tasks.filter { it.priority == p }.takeIf { it.isNotEmpty() }?.let { Group(p, it) } }

    fun <K> rows(groups: List<Group<K>>, title: (K) -> String): List<Row> =
        groups.flatMap { group -> listOf(Row.Header(title(group.key))) + group.tasks.map { Row.Item(it) } }

    /** "09:00 → 10:30". Über Mitternacht hinaus geht es auf der Uhr weiter. */
    fun timeRange(startMinute: Int, minutes: Int): String =
        clock(startMinute) + " → " + clock(startMinute + minutes)

    /** Mit Uhrzeit die Spanne, sonst nur die Dauer. */
    fun timeLabel(task: Task, duration: (Int) -> String): String =
        task.startMinute?.let { timeRange(it, task.effectiveMinutes) } ?: duration(task.effectiveMinutes)

    private fun clock(minute: Int): String {
        val m = Math.floorMod(minute, MINUTES_PER_DAY)
        return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)
    }
}

/** Abhaken und wieder öffnen, für App und Widget gleich. */
fun Task.withDoneToggled(nowMs: Long): Task = copy(doneAtMs = if (isDone) null else nowMs)

fun Task.withStepToggled(stepId: String): Task =
    copy(subtasks = subtasks.map { if (it.id == stepId) it.copy(done = !it.done) else it })
