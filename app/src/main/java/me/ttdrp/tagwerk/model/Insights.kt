package me.ttdrp.tagwerk.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Wochenrückblick: nur Zahlen zum Ansehen, keine Serien, keine Abzeichen.
 * Grundlage sind erledigte Aufgaben, [AppState.focusLog] und [AppState.dayLogs].
 */
object Insights {
    /** So weit reicht der Rückblick; ältere Check-ins und Focus-Einträge werden verworfen. */
    const val KEEP_DAYS = 90L

    data class DayStat(
        val day: LocalDate,
        val planned: Int,
        val done: Int,
        val focusMinutes: Int,
        val mood: Int?,
        val energy: Int?,
    )

    data class Week(
        val start: LocalDate,
        val days: List<DayStat>,
        val stuck: List<Task>,
        /** Tageszeit, zu der in dieser Woche am meisten abgehakt wurde, mit der Anzahl. */
        val bestDaypart: Pair<Daypart, Int>?,
    ) {
        val done: Int get() = days.sumOf { it.done }
        val planned: Int get() = days.sumOf { it.planned }
        val focusMinutes: Int get() = days.sumOf { it.focusMinutes }
        val hasCheckIns: Boolean get() = days.any { it.mood != null || it.energy != null }
    }

    fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Die früheste Woche, die der Rückblick noch zeigt. */
    fun earliestWeek(today: LocalDate): LocalDate = weekStart(today.minusDays(KEEP_DAYS))

    fun week(state: AppState, anyDay: LocalDate, zone: ZoneId): Week {
        val start = weekStart(anyDay)
        val days = (0L until 7L).map { start.plusDays(it) }
        val focusByDay = state.focusLog.groupBy { localDate(it.startedAtMs, zone) }
        val stats = days.map { day ->
            val planned = Recurrence.forDay(state.tasks, day).filter { it.kind == Kind.PLAN }
            val log = DayLogs.forDay(state.dayLogs, day)
            DayStat(
                day = day,
                planned = planned.size,
                done = planned.count { it.isDone },
                focusMinutes = (focusByDay[day].orEmpty().sumOf { it.durationMs } / 60_000L).toInt(),
                mood = log?.mood,
                energy = log?.energy,
            )
        }
        val range = days.first()..days.last()
        val doneTimes = state.tasks.mapNotNull { task ->
            task.doneAtMs?.let { Instant.ofEpochMilli(it).atZone(zone) }?.takeIf { it.toLocalDate() in range }
        }
        val best = doneTimes
            .groupingBy { daypartOf(it.hour * 60 + it.minute) }
            .eachCount()
            .maxWithOrNull(compareBy<Map.Entry<Daypart, Int>> { it.value }.thenBy { -it.key.ordinal })
            ?.toPair()
        val stuck = state.tasks.filter { !it.isDone && CarryOver.isStuck(it) }.sortedByDescending { it.carriedCount }
        return Week(start, stats, stuck, best)
    }

    /** Schneidet Check-ins und Focus-Einträge ab, die älter als [KEEP_DAYS] sind. Unverändert, wenn nichts zu alt ist. */
    fun prune(state: AppState, today: LocalDate, zone: ZoneId): AppState {
        val cutoff = today.minusDays(KEEP_DAYS)
        val cutoffMs = cutoff.atStartOfDay(zone).toInstant().toEpochMilli()
        val logs = state.dayLogs.filter { it.epochDay >= cutoff.toEpochDay() }
        val focus = state.focusLog.filter { it.startedAtMs >= cutoffMs }
        if (logs.size == state.dayLogs.size && focus.size == state.focusLog.size) return state
        return state.copy(dayLogs = logs, focusLog = focus)
    }

    private fun localDate(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
