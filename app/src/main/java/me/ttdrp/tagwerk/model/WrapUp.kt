package me.ttdrp.tagwerk.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** [minuteOfDay] ist die Uhrzeit der abendlichen Meldung, [autoCarry] schiebt Liegengebliebenes ohne Rückfrage. */
data class WrapUpSettings(
    val reminder: Boolean = true,
    val minuteOfDay: Int = 20 * 60,
    val autoCarry: Boolean = false,
)

/** Wann sich der Tagesabschluss meldet und ob es überhaupt etwas abzuschließen gibt. */
object WrapUp {
    /** Bis zu dieser Stunde gehört ein Abschluss noch zum Vortag: wer nach Mitternacht abschließt, meint den Tag davor. */
    const val NIGHT_CUTOFF_HOUR = 4

    /** Der Tag, den ein Abschluss zum Zeitpunkt [now] bewertet. */
    fun reviewDay(now: LocalDateTime): LocalDate =
        if (now.hour < NIGHT_CUTOFF_HOUR) now.toLocalDate().minusDays(1) else now.toLocalDate()

    /** Der nächste Zeitpunkt nach [nowMs], an dem die Meldung kommen soll. */
    fun nextAtMs(settings: WrapUpSettings, zone: ZoneId, nowMs: Long): Long? {
        if (!settings.reminder) return null
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val minute = settings.minuteOfDay
        fun at(day: LocalDate) = day.atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli()
        return at(today).takeIf { it > nowMs } ?: at(today.plusDays(1))
    }

    /**
     * Die Meldung kommt jeden Abend, weil der Abschluss auch fragt, wie der Tag lief.
     * Was offen ist, entscheidet nur über den Text.
     */
    fun nudge(state: AppState, day: LocalDate): Nudge = when {
        CarryOver.openOn(state.tasks, day).isNotEmpty() -> Nudge.SORT_OPEN
        CarryOver.openRoutinesOn(state.tasks, day).isNotEmpty() -> Nudge.ROUTINES_OPEN
        else -> Nudge.ALL_DONE
    }

    enum class Nudge { SORT_OPEN, ROUTINES_OPEN, ALL_DONE }
}
