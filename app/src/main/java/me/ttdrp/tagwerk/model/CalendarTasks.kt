package me.ttdrp.tagwerk.model

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Verbindung einer Aufgabe zu ihrem Termin. Titel und Zeiten sind der Stand beim letzten Abgleich:
 * Nur was sich im Kalender seitdem geändert hat, wird übernommen. Eigene Änderungen in Tagwerk bleiben so stehen.
 */
@Serializable
data class CalendarLink(
    val calendarId: Long,
    /** Schlüssel aus [EventPrepLogic.key], überlebt das Verschieben. */
    val key: String,
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val allDay: Boolean,
)

/** Gelöschte Aufgabe eines Termins. [beginMs] dient nur zum Aufräumen. */
@Serializable
data class DismissedCalendarTask(val key: String, val beginMs: Long)

/**
 * Termine aus Kalendern, die der Nutzer als Aufgaben-Kalender markiert hat, werden zu echten Aufgaben im Plan:
 * mit Steps, Fokus, Erinnerung und Abhaken. Der Kalender bleibt read-only, Erledigt lebt nur in Tagwerk.
 */
object CalendarTasks {
    /** So weit voraus entstehen Aufgaben. Weiter weg liegt noch nichts, was man heute planen müsste. */
    const val DAYS_AHEAD = 60L
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Ab Beginn von heute bis [DAYS_AHEAD] Tage voraus. Früheres fasst der Abgleich nicht an. */
    fun window(today: LocalDate, zone: ZoneId): LongRange {
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(DAYS_AHEAD + 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from..to
    }

    /**
     * Gleicht die Aufgaben mit den Terminen der Aufgaben-Kalender im [window] ab.
     * - Neuer Termin: neue Aufgabe, außer sie wurde schon einmal gelöscht.
     * - Geänderter Termin: Titel und Zeit ziehen nach, aber nur die Teile, die sich im Kalender geändert haben.
     * - Entfallener Termin oder Kalender nicht mehr markiert: offene Aufgabe verschwindet, erledigte bleibt.
     *   Hat die offene Aufgabe Steps oder Notizen, bleibt sie als normale Aufgabe ohne Verbindung.
     * Aufgaben vor dem Fenster (vergangene Tage, auch übertragene) bleiben unberührt.
     */
    fun sync(
        state: AppState,
        events: List<CalendarEvent>,
        taskCalendars: Set<Long>,
        window: LongRange,
        zone: ZoneId,
    ): AppState {
        val dismissed = state.dismissedCalendarTasks.map { it.key }.toSet()
        val inWindow = events
            .filter { it.calendarId in taskCalendars && it.endMs > window.first && it.beginMs < window.last }
            .associateBy { it.prepKey }
        val linked = state.tasks.mapNotNull { t -> t.calendar?.let { it.key to t } }.toMap()

        val tasks = state.tasks.mapNotNull { task ->
            val link = task.calendar ?: return@mapNotNull task
            val event = inWindow[link.key]
            when {
                event != null -> follow(task, link, event, zone)
                task.isDone -> task
                link.endMs <= window.first -> task
                link.beginMs >= window.last && link.calendarId in taskCalendars -> task
                // Steps oder Notizen sind Arbeit des Nutzers: lieber als normale Aufgabe behalten als löschen.
                task.subtasks.isNotEmpty() || task.notes.isNotBlank() -> task.copy(calendar = null)
                else -> null
            }
        }
        val created = inWindow.values
            .filter { it.prepKey !in linked && it.prepKey !in dismissed }
            .sortedBy { it.beginMs }
            .map { create(it, zone) }
        // Gelöschtes merken, solange der Termin noch kommen kann.
        val kept = state.dismissedCalendarTasks.filter { it.beginMs >= window.first - DAY_MS }
        val next = state.copy(tasks = tasks + created, dismissedCalendarTasks = kept)
        return if (next == state) state else next
    }

    /** Die Aufgabe wurde gelöscht: Der Termin soll sie beim nächsten Abgleich nicht neu anlegen. */
    fun dismiss(state: AppState, task: Task): AppState {
        val link = task.calendar ?: return state
        if (state.dismissedCalendarTasks.any { it.key == link.key }) return state
        return state.copy(dismissedCalendarTasks = state.dismissedCalendarTasks + DismissedCalendarTask(link.key, link.beginMs))
    }

    fun create(event: CalendarEvent, zone: ZoneId): Task {
        val timing = timing(event, zone)
        return Task(
            title = event.title,
            emoji = EmojiGuess.forTitle(event.title),
            tint = EmojiGuess.tintFor(event.title),
            kind = Kind.PLAN,
            epochDay = timing.day.toEpochDay(),
            startMinute = timing.startMinute,
            daypart = timing.startMinute?.let(::daypartOf) ?: Daypart.ANYTIME,
            minutes = timing.minutes,
            calendar = linkOf(event),
        )
    }

    private fun follow(task: Task, link: CalendarLink, event: CalendarEvent, zone: ZoneId): Task {
        val fresh = linkOf(event)
        if (fresh == link) return task
        if (task.isDone) return task.copy(calendar = fresh)
        var next = task.copy(calendar = fresh)
        if (event.title != link.title) next = next.copy(title = event.title)
        val moved = event.beginMs != link.beginMs || event.endMs != link.endMs || event.allDay != link.allDay
        if (moved) {
            val timing = timing(event, zone)
            next = next.copy(
                epochDay = timing.day.toEpochDay(),
                startMinute = timing.startMinute,
                daypart = timing.startMinute?.let(::daypartOf) ?: Daypart.ANYTIME,
                minutes = if (task.subtasks.any { it.minutes != null }) task.minutes else timing.minutes,
            )
        }
        return next
    }

    private data class Timing(val day: LocalDate, val startMinute: Int?, val minutes: Int?)

    /** Ganztägige Termine liegen in UTC-Mitternacht, siehe [CalendarEvents.occursOn]. */
    private fun timing(event: CalendarEvent, zone: ZoneId): Timing {
        if (event.allDay) {
            return Timing(Instant.ofEpochMilli(event.beginMs).atZone(ZoneOffset.UTC).toLocalDate(), null, null)
        }
        val start = Instant.ofEpochMilli(event.beginMs).atZone(zone)
        val minutes = ((event.endMs - event.beginMs) / 60_000).toInt().takeIf { it > 0 }
        return Timing(start.toLocalDate(), start.hour * 60 + start.minute, minutes)
    }

    private fun linkOf(event: CalendarEvent) =
        CalendarLink(event.calendarId, event.prepKey, event.title, event.beginMs, event.endMs, event.allDay)
}
