package me.ttdrp.tagwerk.model

/**
 * Der Timer zählt nie selbst mit: Der Stand wird immer aus Zeitstempeln berechnet.
 * So überlebt er Neustarts der App, und alle Anzeigen sehen denselben Wert.
 */
object FocusClock {
    private const val MINUTE_MS = 60_000L

    fun start(taskId: String, minutes: Int, nowMs: Long) =
        FocusSession(taskId = taskId, startedAtMs = nowMs, plannedMs = minutes * MINUTE_MS)

    fun elapsedMs(s: FocusSession, nowMs: Long): Long =
        (s.pausedAtMs ?: nowMs) - s.startedAtMs - s.pausedTotalMs

    /** Kann negativ werden: Dann läuft die Aufgabe über die geplante Zeit hinaus. */
    fun remainingMs(s: FocusSession, nowMs: Long): Long = s.plannedMs - elapsedMs(s, nowMs)

    fun progress(s: FocusSession, nowMs: Long): Float =
        if (s.plannedMs <= 0) 1f else (elapsedMs(s, nowMs).toFloat() / s.plannedMs).coerceIn(0f, 1f)

    fun pause(s: FocusSession, nowMs: Long): FocusSession =
        if (s.pausedAtMs != null) s else s.copy(pausedAtMs = nowMs)

    fun resume(s: FocusSession, nowMs: Long): FocusSession {
        val pausedAt = s.pausedAtMs ?: return s
        return s.copy(pausedAtMs = null, pausedTotalMs = s.pausedTotalMs + (nowMs - pausedAt))
    }

    fun extend(s: FocusSession, minutes: Int): FocusSession =
        s.copy(plannedMs = s.plannedMs + minutes * MINUTE_MS)

    fun finish(state: AppState, nowMs: Long): AppState {
        val session = state.focus ?: return state
        val id = session.taskId
        return state.copy(
            focus = null,
            tasks = state.tasks.map { if (it.id == id) it.copy(doneAtMs = nowMs) else it },
            focusLog = state.focusLog + record(session, nowMs, completed = true),
        )
    }

    /** Abbrechen: Die Aufgabe bleibt offen, die Zeit landet trotzdem im Log. */
    fun stop(state: AppState, nowMs: Long): AppState {
        val session = state.focus ?: return state
        return state.copy(focus = null, focusLog = state.focusLog + record(session, nowMs, completed = false))
    }

    fun record(s: FocusSession, nowMs: Long, completed: Boolean) =
        FocusRecord(s.taskId, s.startedAtMs, elapsedMs(s, nowMs).coerceAtLeast(0), completed)

    /**
     * Ende jedes offenen Steps mit Dauer als verstrichene Zeit, ab [fromMs] hintereinander. Erledigte Steps belegen
     * keine Zeit. Liefert Paare aus Index in [subtasks] und Ende.
     */
    fun stepEnds(subtasks: List<Subtask>, fromMs: Long = 0): List<Pair<Int, Long>> {
        var boundary = fromMs
        return subtasks.mapIndexedNotNull { index, sub ->
            val minutes = sub.minutes?.takeUnless { sub.done } ?: return@mapIndexedNotNull null
            boundary += minutes * MINUTE_MS
            index to boundary
        }
    }

    /** Index der gerade laufenden Teilaufgabe und ihre Restzeit, oder null ohne Teil-Timer. */
    fun currentStage(subtasks: List<Subtask>, elapsedMs: Long, fromMs: Long = 0): Stage? =
        stepEnds(subtasks, fromMs)
            .firstOrNull { (_, end) -> elapsedMs < end }
            ?.let { (index, end) -> Stage(index, end - elapsedMs) }

    /**
     * Steps der Fokus-Aufgabe wurden abgehakt, wieder geöffnet oder in der Dauer geändert: Der Timer zieht nach.
     * - Der laufende Step behält seine Restzeit, die übrigen offenen Steps reihen sich davor und dahinter ein.
     * - Ist der laufende Step selbst erledigt, beginnen die übrigen offenen Steps jetzt.
     * - Sind alle Steps schon abgelaufen, kürzt Abhaken nichts mehr, wieder Öffnen hängt Zeit an.
     * Zusatzzeit aus [extend] bleibt erhalten, weil nur die Differenz der Steps auf [FocusSession.plannedMs] wirkt.
     */
    fun followSteps(s: FocusSession, before: List<Subtask>, after: List<Subtask>, nowMs: Long): FocusSession {
        if (openTimed(before) == openTimed(after)) return s
        val elapsed = elapsedMs(s, nowMs)
        val oldEnd = stepEnds(before, s.stepsFromMs).lastOrNull()?.second ?: s.stepsFromMs
        val current = currentStage(before, elapsed, s.stepsFromMs)
        val from = if (current == null) {
            s.stepsFromMs
        } else {
            val id = before[current.index].id
            // Ende des laufenden Steps in der neuen Reihe, gerechnet ab 0. Null, wenn er jetzt erledigt ist.
            val endFromZero = stepEnds(after).firstOrNull { (index, _) -> after[index].id == id }?.second
            if (endFromZero == null) elapsed else elapsed + current.remainingMs - endFromZero
        }
        val newEnd = stepEnds(after, from).lastOrNull()?.second ?: from
        val delta = if (current == null) (newEnd - oldEnd).coerceAtLeast(0) else newEnd - oldEnd
        return s.copy(stepsFromMs = from, plannedMs = s.plannedMs + delta)
    }

    /** Wendet [followSteps] auf einen Zustandswechsel an. Gilt nur, solange derselbe Fokus weiterläuft. */
    fun followSteps(before: AppState, after: AppState, nowMs: Long): AppState {
        val old = before.focus ?: return after
        val session = after.focus ?: return after
        if (old.taskId != session.taskId || old.startedAtMs != session.startedAtMs) return after
        val stepsBefore = before.tasks.firstOrNull { it.id == old.taskId }?.subtasks ?: return after
        val stepsAfter = after.tasks.firstOrNull { it.id == session.taskId }?.subtasks ?: return after
        val next = followSteps(session, stepsBefore, stepsAfter, nowMs)
        return if (next == session) after else after.copy(focus = next)
    }

    private fun openTimed(subtasks: List<Subtask>) =
        subtasks.filter { !it.done && it.minutes != null }.map { it.id to it.minutes }

    data class Stage(val index: Int, val remainingMs: Long)

    fun format(ms: Long): String {
        val total = kotlin.math.abs(ms) / 1000
        val text = "%02d:%02d".format(total / 60, total % 60)
        return if (ms < 0) "+$text" else text
    }
}
