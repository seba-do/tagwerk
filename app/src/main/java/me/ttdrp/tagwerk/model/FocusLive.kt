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
        val planned = (s.plannedMs / SECOND_MS).toInt().coerceAtLeast(1)
        val segments = mutableListOf<Int>()
        var used = 0
        subtasks.mapNotNull { it.minutes }.forEach { minutes ->
            val length = minOf(minutes * 60, planned - used)
            if (length > 0) {
                segments += length
                used += length
            }
        }
        if (used < planned) segments += planned - used
        val points = segments.runningReduce(Int::plus).dropLast(1)
        val elapsed = (FocusClock.elapsedMs(s, nowMs) / SECOND_MS).toInt().coerceIn(0, planned)
        return Track(segments, points, elapsed)
    }
}
