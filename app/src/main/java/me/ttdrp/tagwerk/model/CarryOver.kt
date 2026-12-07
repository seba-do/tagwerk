package me.ttdrp.tagwerk.model

import java.time.LocalDate

/**
 * Was von vergangenen Tagen offen geblieben ist und wohin es als Nächstes kommt.
 * Nichts wandert von selbst, außer der Nutzer hat den automatischen Übertrag eingeschaltet.
 */
object CarryOver {
    /** Ab so vielen Übertragungen schlägt die App vor, die Aufgabe auf eine Liste zu legen. */
    const val STUCK_AFTER = 3

    /**
     * Offene Einträge im Plan vor [today], ältester Tag zuerst, sonst in gespeicherter Reihenfolge.
     * Termine einer Serie zählen nicht: Die kommen am nächsten Tag ohnehin wieder.
     */
    fun leftovers(tasks: List<Task>, today: LocalDate): List<Task> {
        val todayDay = today.toEpochDay()
        return tasks
            .filter { it.isLeftover(todayDay) }
            .sortedBy { it.epochDay }
    }

    /** Offene, einmalige Einträge eines Tages: das, worüber der Tagesabschluss entscheidet. */
    fun openOn(tasks: List<Task>, day: LocalDate): List<Task> =
        tasks.filter { it.kind == Kind.PLAN && !it.isDone && it.isSingle && it.epochDay == day.toEpochDay() }

    /**
     * Offene Serien-Termine eines Tages. Sie brauchen keinen neuen Platz, weil sie ohnehin wiederkommen,
     * aber der Tagesabschluss bietet sie zum Abhaken an.
     */
    fun openRoutinesOn(tasks: List<Task>, day: LocalDate): List<Task> =
        Recurrence.forDay(tasks, day).filter { it.kind == Kind.PLAN && !it.isDone && it.seriesId != null }

    /**
     * Auf einen anderen Tag. Eine feste Uhrzeit passt dort selten, also bleibt nur die Tageszeit.
     * Der Zähler steigt nur beim Schieben nach vorn, nicht beim Zurückholen in die Vergangenheit.
     */
    fun moveTo(task: Task, day: LocalDate): Task {
        val target = day.toEpochDay()
        val forward = (task.epochDay ?: target) < target
        return task.copy(
            kind = Kind.PLAN,
            epochDay = target,
            startMinute = null,
            daypart = task.startMinute?.let(::daypartOf) ?: task.daypart,
            carriedCount = if (forward) task.carriedCount + 1 else task.carriedCount,
        )
    }

    /** Raus aus dem Plan, rauf auf eine Liste. Dort zählt kein Datum mehr, also auch kein Zähler. */
    fun toList(task: Task, listId: String?): Task =
        task.copy(kind = Kind.TODO, epochDay = null, startMinute = null, listId = listId ?: task.listId, carriedCount = 0)

    /** Verschiebt alle [ids] auf [day] und lässt alles andere, auch die Reihenfolge, unangetastet. */
    fun moveAll(tasks: List<Task>, ids: Set<String>, day: LocalDate): List<Task> =
        tasks.map { if (it.id in ids) moveTo(it, day) else it }

    /** Automatischer Übertrag: alles Liegengebliebene auf heute. */
    fun carryToToday(tasks: List<Task>, today: LocalDate): List<Task> =
        moveAll(tasks, leftovers(tasks, today).map { it.id }.toSet(), today)

    fun isStuck(task: Task): Boolean = task.carriedCount >= STUCK_AFTER

    fun summary(tasks: List<Task>, day: LocalDate): DaySummary {
        val planned = Recurrence.forDay(tasks, day).filter { it.kind == Kind.PLAN }
        val done = planned.filter { it.isDone }
        return DaySummary(doneCount = done.size, doneMinutes = done.sumOf { it.effectiveMinutes }, openCount = planned.size - done.size)
    }

    private val Task.isSingle: Boolean get() = repeat == null && seriesId == null

    private fun Task.isLeftover(todayDay: Long): Boolean =
        kind == Kind.PLAN && !isDone && isSingle && (epochDay ?: todayDay) < todayDay
}

data class DaySummary(val doneCount: Int, val doneMinutes: Int, val openCount: Int)
