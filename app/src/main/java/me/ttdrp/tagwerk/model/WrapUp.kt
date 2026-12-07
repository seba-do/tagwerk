package me.ttdrp.tagwerk.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** [minuteOfDay] ist die Uhrzeit der abendlichen Meldung, [autoCarry] schiebt Liegengebliebenes ohne Rückfrage. */
data class WrapUpSettings(
    val reminder: Boolean = true,
    val minuteOfDay: Int = 20 * 60,
    val autoCarry: Boolean = false,
)

/** Wann sich der Tagesabschluss meldet und ob es überhaupt etwas abzuschließen gibt. */
object WrapUp {
    /** Der nächste Zeitpunkt nach [nowMs], an dem die Meldung kommen soll. */
    fun nextAtMs(settings: WrapUpSettings, zone: ZoneId, nowMs: Long): Long? {
        if (!settings.reminder) return null
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val minute = settings.minuteOfDay
        fun at(day: LocalDate) = day.atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli()
        return at(today).takeIf { it > nowMs } ?: at(today.plusDays(1))
    }

    /**
     * Ohne offene Einträge gibt es nichts abzuschließen, also auch keine Meldung.
     * Zählt alle Plan-Einträge des Tages, Serien-Termine eingeschlossen: Sonst bleibt ein Tag voller Routinen stumm.
     */
    fun worthAsking(state: AppState, day: LocalDate): Boolean = CarryOver.summary(state.tasks, day).openCount > 0
}
