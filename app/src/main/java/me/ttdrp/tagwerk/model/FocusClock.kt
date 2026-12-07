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

    /**
     * Gesamte Restzeit, für alle Anzeigen. Kann negativ werden: Dann läuft die Aufgabe über die geplante Zeit hinaus.
     * Überzieht ein Step, auf den noch weitere folgen, bleibt sie stehen: Die folgenden behalten ihre volle Dauer.
     */
    fun remainingMs(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Long =
        s.plannedMs + overrunMs(s, subtasks, nowMs) - elapsedMs(s, nowMs)

    fun progress(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Float {
        val planned = s.plannedMs + overrunMs(s, subtasks, nowMs)
        return if (planned <= 0) 1f else (elapsedMs(s, nowMs).toFloat() / planned).coerceIn(0f, 1f)
    }

    /** Der laufende Step ist abgelaufen, aber noch offen, und weitere warten. Solange steht [remainingMs] still. */
    fun isWaiting(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Boolean {
        val stage = currentStage(subtasks, elapsedMs(s, nowMs), s.stepsFromMs) ?: return false
        return stage.remainingMs <= 0 && hasNextStep(subtasks)
    }

    /** Um so viel verschiebt der laufende Step die folgenden. Der letzte verschiebt nichts, er überzieht die Aufgabe selbst. */
    fun overrunMs(s: FocusSession, subtasks: List<Subtask>, nowMs: Long): Long {
        if (!hasNextStep(subtasks)) return 0
        val stage = currentStage(subtasks, elapsedMs(s, nowMs), s.stepsFromMs) ?: return 0
        return (-stage.remainingMs).coerceAtLeast(0)
    }

    fun hasNextStep(subtasks: List<Subtask>): Boolean = openTimed(subtasks).size > 1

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
            boundary += openMs(sub) ?: return@mapIndexedNotNull null
            index to boundary
        }
    }

    /**
     * Der laufende Step ist der erste offene mit Dauer und bleibt es, bis er abgehakt wird. Seine Restzeit wird
     * negativ, wenn er überzieht. Null ohne offenen Step mit Dauer.
     */
    fun currentStage(subtasks: List<Subtask>, elapsedMs: Long, fromMs: Long = 0): Stage? =
        stepEnds(subtasks, fromMs).firstOrNull()?.let { (index, end) -> Stage(index, end - elapsedMs) }

    /**
     * Steps der Fokus-Aufgabe wurden abgehakt, wieder geöffnet oder in der Dauer geändert: Der Timer zieht nach.
     * - Bleibt der laufende Step derselbe, behält er seine Restzeit, und nur die folgenden Steps ändern die Gesamtzeit.
     * - Läuft danach ein anderer Step, beginnt er jetzt mit voller Dauer. Zusatzzeit aus [extend] bleibt erhalten.
     * - Ist kein Step mehr offen, bleibt nur die Zusatzzeit oder die schon aufgelaufene Überzeit.
     */
    fun followSteps(s: FocusSession, before: List<Subtask>, after: List<Subtask>, nowMs: Long): FocusSession {
        val old = openTimed(before)
        val new = openTimed(after)
        if (old == new) return s
        val current = old.firstOrNull()
        val next = new.firstOrNull()
        if (current != null && next != null && current.first == next.first) {
            return s.copy(
                stepsFromMs = s.stepsFromMs + current.second - next.second,
                plannedMs = s.plannedMs + new.drop(1).sumOf { it.second } - old.drop(1).sumOf { it.second },
            )
        }
        val elapsed = elapsedMs(s, nowMs)
        val currentLeft = currentStage(before, elapsed, s.stepsFromMs)?.remainingMs?.coerceAtLeast(0) ?: 0
        val extra = remainingMs(s, before, nowMs) - currentLeft - old.drop(1).sumOf { it.second }
        val left = if (next == null) extra else new.sumOf { it.second } + extra.coerceAtLeast(0)
        return s.copy(stepsFromMs = elapsed, plannedMs = elapsed + left)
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

    /** Offene Steps mit Dauer: id und Dauer in Millisekunden. */
    private fun openTimed(subtasks: List<Subtask>): List<Pair<String, Long>> =
        subtasks.mapNotNull { sub -> openMs(sub)?.let { sub.id to it } }

    private fun openMs(sub: Subtask): Long? = sub.minutes?.takeIf { !sub.done && it > 0 }?.let { it * MINUTE_MS }

    data class Stage(val index: Int, val remainingMs: Long)

    fun format(ms: Long): String {
        val total = kotlin.math.abs(ms) / 1000
        val text = "%02d:%02d".format(total / 60, total % 60)
        return if (ms < 0) "+$text" else text
    }
}
