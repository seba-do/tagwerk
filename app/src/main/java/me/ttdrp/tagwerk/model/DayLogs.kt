package me.ttdrp.tagwerk.model

import java.time.LocalDate

/** Ein Eintrag pro Tag. Ein leerer Check-in zählt als übersprungen und wird nicht gespeichert. */
object DayLogs {
    const val MOOD_LEVELS = 5
    const val ENERGY_LEVELS = 3

    fun forDay(logs: List<DayLog>, day: LocalDate): DayLog? = logs.firstOrNull { it.epochDay == day.toEpochDay() }

    /** Ersetzt den Eintrag des Tages; Werte außerhalb der Skala fallen weg, die Notiz bleibt einzeilig. */
    fun record(logs: List<DayLog>, log: DayLog): List<DayLog> {
        val clean = log.copy(
            mood = log.mood?.takeIf { it in 1..MOOD_LEVELS },
            energy = log.energy?.takeIf { it in 1..ENERGY_LEVELS },
            note = log.note.replace('\n', ' ').trim(),
        )
        val others = logs.filterNot { it.epochDay == log.epochDay }
        return if (clean.isEmpty) others else (others + clean).sortedBy { it.epochDay }
    }

    val DayLog.isEmpty: Boolean get() = mood == null && energy == null && note.isBlank()
}
