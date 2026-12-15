package me.ttdrp.tagwerk.model

import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import me.ttdrp.tagwerk.R
import java.util.UUID

@Serializable
enum class Kind { PLAN, TODO }

@Serializable
enum class Daypart(@StringRes private val labelRes: Int) {
    ANYTIME(R.string.daypart_anytime),
    MORNING(R.string.daypart_morning),
    AFTERNOON(R.string.daypart_afternoon),
    EVENING(R.string.daypart_evening),
    ;

    val label: String get() = str(labelRes)
}

@Serializable
enum class Priority(@StringRes private val labelRes: Int) {
    HIGH(R.string.priority_high),
    MEDIUM(R.string.priority_medium),
    LOW(R.string.priority_low),
    ;

    val label: String get() = str(labelRes)
}

@Serializable
enum class Quadrant(@StringRes private val labelRes: Int) {
    NOW(R.string.quadrant_now),
    SCHEDULE(R.string.quadrant_schedule),
    DELEGATE(R.string.quadrant_delegate),
    DROP(R.string.quadrant_drop),
    ;

    val label: String get() = str(labelRes)
}

fun newId(): String = UUID.randomUUID().toString()

@Serializable
data class Subtask(
    val id: String = newId(),
    val title: String,
    val minutes: Int? = null,
    val done: Boolean = false,
    val emoji: String? = null,
    val color: Int? = null,
)

@Serializable
data class Task(
    val id: String = newId(),
    val title: String,
    val emoji: String = "✅",
    val tint: Int = 0,
    val kind: Kind = Kind.PLAN,
    val listId: String? = null,
    val epochDay: Long? = null,
    val startMinute: Int? = null,
    val daypart: Daypart = Daypart.ANYTIME,
    /** Geplante Dauer, null = keine Dauer gewählt. Alte Daten tragen ihre gespeicherten 30 weiter. */
    val minutes: Int? = null,
    val priority: Priority = Priority.MEDIUM,
    val quadrant: Quadrant = Quadrant.SCHEDULE,
    val subtasks: List<Subtask> = emptyList(),
    val doneAtMs: Long? = null,
    val notes: String = "",
    val color: Int? = null,
    val repeat: Repeat? = null,
    val seriesId: String? = null,
    val exceptions: List<Long> = emptyList(),
    /** Wie oft die Aufgabe schon auf einen späteren Tag übertragen wurde. */
    val carriedCount: Int = 0,
    /** Kommt aus einem Aufgaben-Kalender, siehe [CalendarTasks]. */
    val calendar: CalendarLink? = null,
) {
    val isDone: Boolean get() = doneAtMs != null

    /** Timed steps determine the duration, otherwise the task's own value applies. null = no duration. */
    val durationMinutes: Int?
        get() = subtasks.sumOf { it.minutes ?: 0 }.takeIf { it > 0 } ?: minutes

    /** Für den Fokus zählen nur Steps, die noch offen sind. Ist keiner mit Dauer mehr offen, gilt der Wert der Aufgabe (ggf. null). */
    val openMinutes: Int?
        get() = subtasks.filterNot { it.done }.sumOf { it.minutes ?: 0 }.takeIf { it > 0 } ?: minutes

    /** For sums (week load, wrap-up): a task without duration counts as 0. */
    val effectiveMinutes: Int get() = durationMinutes ?: 0
}

@Serializable
data class TodoList(val id: String = newId(), val name: String)

@Serializable
data class FocusSession(
    val taskId: String,
    val startedAtMs: Long,
    val plannedMs: Long,
    val pausedAtMs: Long? = null,
    val pausedTotalMs: Long = 0,
    /** Ab dieser verstrichenen Zeit liegen die offenen Steps hintereinander. Beginn des laufenden Steps. */
    val stepsFromMs: Long = 0,
)

/** Ein beendeter Focus: [durationMs] ohne Pausen, [completed] ob er mit "Erledigt" endete statt mit Abbrechen. */
@Serializable
data class FocusRecord(
    val taskId: String,
    val startedAtMs: Long,
    val durationMs: Long,
    val completed: Boolean,
)

/** Abendlicher Check-in: Stimmung 1..5, Energie 1..3, beides optional, dazu eine Zeile Notiz. */
@Serializable
data class DayLog(
    val epochDay: Long,
    val mood: Int? = null,
    val energy: Int? = null,
    val note: String = "",
)

/** Wiederverwendbarer Schnappschuss einer Aufgabe. Ohne Tag, Liste, Wiederholung und Erledigt-Stand. */
@Serializable
data class TaskTemplate(
    val id: String = newId(),
    val name: String,
    val title: String,
    val emoji: String = "✅",
    val tint: Int = 0,
    val color: Int? = null,
    val minutes: Int? = null,
    val daypart: Daypart = Daypart.ANYTIME,
    val steps: List<Subtask> = emptyList(),
)

@Serializable
data class AppState(
    val tasks: List<Task> = emptyList(),
    val lists: List<TodoList> = emptyList(),
    val focus: FocusSession? = null,
    val seeded: Boolean = false,
    val focusLog: List<FocusRecord> = emptyList(),
    val dayLogs: List<DayLog> = emptyList(),
    val templates: List<TaskTemplate> = emptyList(),
    val eventPreps: List<EventPrep> = emptyList(),
    /** Termine aus Aufgaben-Kalendern, deren Aufgabe gelöscht wurde: Sie kommen nicht wieder. */
    val dismissedCalendarTasks: List<DismissedCalendarTask> = emptyList(),
)
