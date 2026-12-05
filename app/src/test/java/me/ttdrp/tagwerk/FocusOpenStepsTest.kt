package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.FocusAlarms
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.FocusLive
import me.ttdrp.tagwerk.model.FocusSession
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Fokus zählt nur offene Steps, auch wenn sie während des Fokus abgehakt werden. */
class FocusOpenStepsTest {
    init {
        TestStrings.install()
    }

    private val min = 60_000L

    // Wie die Morgenroutine im Screenshot: drei Steps erledigt, zwei offen.
    private val routine = listOf(
        Subtask(id = "aufstehen", title = "Aufstehen", minutes = 2, done = true),
        Subtask(id = "bett", title = "Bett machen", minutes = 3, done = true),
        Subtask(id = "zaehne", title = "Zähne putzen", minutes = 3, done = true),
        Subtask(id = "fruehstueck", title = "Frühstücken", minutes = 10),
        Subtask(id = "medis", title = "Medis nehmen", minutes = 2),
    )

    private fun List<Subtask>.toggled(id: String) = map { if (it.id == id) it.copy(done = !it.done) else it }

    private fun start(steps: List<Subtask>) = FocusClock.start("t", Task(title = "x", subtasks = steps).openMinutes!!, 0)

    @Test
    fun `Dauer zaehlt nur offene Steps`() {
        assertEquals(12, Task(title = "x", minutes = 30, subtasks = routine).openMinutes)
        assertEquals(20, Task(title = "x", minutes = 30, subtasks = routine).effectiveMinutes)
    }

    @Test
    fun `ohne offene Steps mit Dauer gilt die Dauer der Aufgabe`() {
        val allDone = routine.map { it.copy(done = true) }
        assertEquals(30, Task(title = "x", minutes = 30, subtasks = allDone).openMinutes)
        assertEquals(30, Task(title = "x", minutes = 30).openMinutes)
    }

    @Test
    fun `erledigte Steps werden beim Ablauf uebersprungen`() {
        assertEquals(FocusClock.Stage(3, 6 * min), FocusClock.currentStage(routine, 4 * min))
        assertEquals(FocusClock.Stage(4, 1 * min), FocusClock.currentStage(routine, 11 * min))
        assertNull(FocusClock.currentStage(routine, 12 * min))
    }

    @Test
    fun `laufenden Step abhaken startet den naechsten sofort`() {
        val s = start(routine)
        val after = routine.toggled("fruehstueck")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        assertEquals(2 * min, FocusClock.remainingMs(next, 4 * min))
        assertEquals(FocusClock.Stage(4, 2 * min), FocusClock.currentStage(after, 4 * min, next.stepsFromMs))
    }

    @Test
    fun `spaeteren Step abhaken kuerzt, laufender Step behaelt seine Restzeit`() {
        val s = start(routine)
        val after = routine.toggled("medis")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        assertEquals(6 * min, FocusClock.remainingMs(next, 4 * min))
        assertEquals(FocusClock.Stage(3, 6 * min), FocusClock.currentStage(after, 4 * min, next.stepsFromMs))
    }

    @Test
    fun `wieder oeffnen eines spaeteren Steps verlaengert`() {
        val oneOpen = routine.toggled("medis")
        val s = start(oneOpen)
        val next = FocusClock.followSteps(s, oneOpen, routine, 4 * min)
        assertEquals(8 * min, FocusClock.remainingMs(next, 4 * min))
    }

    @Test
    fun `letzten Step abhaken beendet die Zeit ohne Alarm`() {
        val s = start(routine)
        val noBreakfast = routine.toggled("fruehstueck")
        val s1 = FocusClock.followSteps(s, routine, noBreakfast, 4 * min)
        val allDone = noBreakfast.toggled("medis")
        val s2 = FocusClock.followSteps(s1, noBreakfast, allDone, 5 * min)
        assertEquals(0L, FocusClock.remainingMs(s2, 5 * min))
        assertNull(FocusAlarms.nextAtMs(s2, allDone, 5 * min))
    }

    @Test
    fun `Verlaengerung bleibt beim Abhaken erhalten`() {
        val s = FocusClock.extend(start(routine), 5)
        val next = FocusClock.followSteps(s, routine, routine.toggled("medis"), 4 * min)
        assertEquals(11 * min, FocusClock.remainingMs(next, 4 * min))
    }

    @Test
    fun `in der Ueberzeit kuerzt Abhaken nichts`() {
        val s = start(routine)
        val next = FocusClock.followSteps(s, routine, routine.toggled("medis"), 15 * min)
        assertEquals(s.plannedMs, next.plannedMs)
    }

    @Test
    fun `Step-Alarm folgt der neuen Reihe`() {
        val s = start(routine)
        val after = routine.toggled("fruehstueck")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        assertEquals(6 * min, FocusAlarms.nextAtMs(next, after, 4 * min))
    }

    @Test
    fun `Fortschrittsbalken zeigt bereits verbrauchte Zeit als eigenes Segment`() {
        val s = start(routine)
        val after = routine.toggled("fruehstueck")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        val track = FocusLive.track(next, after, 4 * min)
        assertEquals(listOf(240, 120), track.segments)
        assertEquals(listOf(240), track.points)
    }

    @Test
    fun `Zustandswechsel ohne Step-Aenderung bleibt unveraendert`() {
        val task = Task(id = "t", title = "x", subtasks = routine)
        val state = AppState(tasks = listOf(task), focus = FocusSession("t", 0, 12 * min))
        val renamed = state.copy(tasks = listOf(task.copy(title = "y")))
        assertSame(renamed, FocusClock.followSteps(state, renamed, 4 * min))
    }

    @Test
    fun `Zustandswechsel mit abgehaktem Step zieht den Timer nach`() {
        val task = Task(id = "t", title = "x", subtasks = routine)
        val state = AppState(tasks = listOf(task), focus = FocusSession("t", 0, 12 * min))
        val ticked = state.copy(tasks = listOf(task.copy(subtasks = routine.toggled("medis"))))
        assertEquals(10 * min, FocusClock.followSteps(state, ticked, 4 * min).focus?.plannedMs)
    }
}
