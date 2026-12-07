package me.ttdrp.tagwerk.model

/**
 * Fortschritt für die Live-Update-Meldung, in Sekunden: ein Segment pro Step mit Dauer,
 * dazu ein Rest-Segment, wenn die geplante Zeit länger ist als die Steps. Ohne Steps gibt es ein Segment.
 */
object FocusLive {
    private const val SECOND_MS = 1000L

    data class Track(val segments: List<Int>, val points: List<Int>, val progress: Int) {
        val max: Int get() = segments.sum()
    }

    fun track(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Track {
        // Ein überziehender Step dehnt sein Segment, die folgenden rücken nach hinten.
        val overrun = FocusClock.overrunMs(s, subtasks, nowMs)
        val planned = ((s.plannedMs + overrun) / SECOND_MS).toInt().coerceAtLeast(1)
        // Grenzen: Beginn der offenen Steps (falls im Fokus schon welche abgehakt wurden) und das Ende jedes offenen Steps.
        val cuts = (listOf(s.stepsFromMs) + FocusClock.stepEnds(subtasks, s.stepsFromMs + overrun).map { it.second })
            .map { (it / SECOND_MS).toInt() }
            .filter { it in 1 until planned }
            .distinct()
            .sorted()
        val segments = (listOf(0) + cuts + planned).zipWithNext { a, b -> b - a }
        val elapsed = (FocusClock.elapsedMs(s, nowMs) / SECOND_MS).toInt().coerceIn(0, planned)
        return Track(segments, cuts, elapsed)
    }
}
