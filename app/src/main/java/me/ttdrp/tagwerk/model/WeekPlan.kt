package me.ttdrp.tagwerk.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Die Wochenansicht: sieben Tage mit Aufgaben, Terminen und der Last in Minuten. */
object WeekPlan {
    data class Day(
        val date: LocalDate,
        val tasks: List<Task>,
        val events: List<CalendarEvent>,
        /** Offene Aufgaben plus Termine mit Uhrzeit, auf den Tag zugeschnitten. Ganztägiges zählt nicht. */
        val loadMinutes: Int,
    )

    fun monday(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun week(tasks: List<Task>, events: Map<LocalDate, List<CalendarEvent>>, anyDay: LocalDate, zone: ZoneId): List<Day> {
        val start = monday(anyDay)
        return (0L until 7L).map { offset ->
            val date = start.plusDays(offset)
            val planned = Recurrence.forDay(tasks, date).filter { it.kind == Kind.PLAN }
            val dayEvents = events[date].orEmpty().filter { CalendarEvents.occursOn(it, date, zone) }
            val taskMinutes = planned.filterNot { it.isDone }.sumOf { it.effectiveMinutes }
            Day(date, planned, dayEvents, taskMinutes + dayEvents.sumOf { eventMinutesOn(it, date, zone) })
        }
    }

    fun eventMinutesOn(event: CalendarEvent, day: LocalDate, zone: ZoneId): Int {
        if (event.allDay) return 0
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val clipped = minOf(event.endMs, end) - maxOf(event.beginMs, start)
        return (clipped.coerceAtLeast(0) / 60_000L).toInt()
    }

    /** Was ein Ziehen auf [target] auslöst: nichts, ein direktes Verschieben oder erst die Frage nach dem Umfang. */
    sealed interface Move {
        data object None : Move
        data class Direct(val task: Task) : Move
        data class AskScope(val edited: Task, val repeat: Repeat?) : Move
    }

    fun move(tasks: List<Task>, task: Task, target: LocalDate): Move {
        if (task.kind == Kind.PLAN && task.epochDay == target.toEpochDay()) return Move.None
        val moved = task.copy(kind = Kind.PLAN, epochDay = target.toEpochDay())
        val master = Recurrence.masterOf(tasks, task) ?: return Move.Direct(moved)
        return Move.AskScope(moved, master.repeat)
    }
}
