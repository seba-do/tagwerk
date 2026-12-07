package me.ttdrp.tagwerk.model

import me.ttdrp.tagwerk.R

data class AlarmText(val title: String, val text: String)

/** Wann der Timer sich meldet und was er dann sagt. Wie der Timer selbst nur aus Zeitstempeln berechnet. */
object FocusAlarms {
    private const val MINUTE_MS = 60_000L
    private const val MISSED_LIMIT_MS = 60 * MINUTE_MS

    /** Nächster Zeitpunkt, an dem sich der Timer meldet, oder null, wenn pausiert oder nichts mehr aussteht. */
    fun nextAtMs(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Long? {
        if (s.pausedAtMs != null) return null
        val elapsed = FocusClock.elapsedMs(s, nowMs)
        val offset = offsets(s, subtasks).firstOrNull { it > elapsed } ?: return null
        return s.startedAtMs + s.pausedTotalMs + offset
    }

    /** Was ein ausgelöster Alarm meldet. Null, wenn er überholt ist: Dann bleibt er stumm. */
    fun message(s: FocusSession, task: Task, nowMs: Long): AlarmText? {
        if (s.pausedAtMs != null) return null
        if (FocusClock.remainingMs(s, task.subtasks, nowMs) <= 0) return AlarmText(task.title, str(R.string.alarm_time_up))
        val ends = FocusClock.stepEnds(task.subtasks, s.stepsFromMs)
        val (index, end) = ends.firstOrNull() ?: return null
        if (FocusClock.elapsedMs(s, nowMs) < end) return null
        val over = str(R.string.alarm_step_up, task.subtasks[index].title)
        val next = ends.getOrNull(1)?.let { (i, _) -> " " + str(R.string.alarm_next_step, task.subtasks[i].title) }.orEmpty()
        return AlarmText(task.title, over + next)
    }

    /**
     * Nach einem Neustart des Geräts: Ist das Ende gerade erst verpasst worden? Alte Timer klingeln nicht mehr.
     * Wartet ein abgelaufener Step aufs Abhaken, zählt sein Ende, denn vorher kommt kein weiterer Alarm.
     */
    fun missedFinish(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Boolean {
        if (s.pausedAtMs != null) return false
        val overtime = if (FocusClock.isWaiting(s, subtasks, nowMs)) {
            FocusClock.overrunMs(s, subtasks, nowMs)
        } else {
            -FocusClock.remainingMs(s, subtasks, nowMs)
        }
        return overtime in 0 until MISSED_LIMIT_MS
    }

    /** Das Ende des laufenden Steps. Das Ende der Aufgabe steht erst fest, wenn kein weiterer Step mehr wartet. */
    private fun offsets(s: FocusSession, subtasks: List<Subtask>): List<Long> {
        val stepEnd = FocusClock.stepEnds(subtasks, s.stepsFromMs).firstOrNull()?.second
        if (stepEnd != null && FocusClock.hasNextStep(subtasks)) return listOf(stepEnd)
        return listOfNotNull(stepEnd?.takeIf { it < s.plannedMs }, s.plannedMs)
    }
}
