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
        assertEquals(FocusClock.Stage(4, 1 * min), FocusClock.currentStage(routine.toggled("fruehstueck"), 1 * min))
        assertNull(FocusClock.currentStage(routine.map { it.copy(done = true) }, 1 * min))
    }

    @Test
    fun `laufenden Step abhaken startet den naechsten sofort`() {
        val s = start(routine)
        val after = routine.toggled("fruehstueck")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        assertEquals(2 * min, FocusClock.remainingMs(next, after, 4 * min))
        assertEquals(FocusClock.Stage(4, 2 * min), FocusClock.currentStage(after, 4 * min, next.stepsFromMs))
    }

    @Test
    fun `spaeteren Step abhaken kuerzt, laufender Step behaelt seine Restzeit`() {
        val s = start(routine)
        val after = routine.toggled("medis")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        assertEquals(6 * min, FocusClock.remainingMs(next, after, 4 * min))
        assertEquals(FocusClock.Stage(3, 6 * min), FocusClock.currentStage(after, 4 * min, next.stepsFromMs))
    }

    @Test
    fun `wieder oeffnen eines spaeteren Steps verlaengert`() {
        val oneOpen = routine.toggled("medis")
        val s = start(oneOpen)
        val next = FocusClock.followSteps(s, oneOpen, routine, 4 * min)
        assertEquals(8 * min, FocusClock.remainingMs(next, routine, 4 * min))
    }

    @Test
    fun `letzten Step abhaken beendet die Zeit ohne Alarm`() {
        val s = start(routine)
        val noBreakfast = routine.toggled("fruehstueck")
        val s1 = FocusClock.followSteps(s, routine, noBreakfast, 4 * min)
        val allDone = noBreakfast.toggled("medis")
        val s2 = FocusClock.followSteps(s1, noBreakfast, allDone, 5 * min)
        assertEquals(0L, FocusClock.remainingMs(s2, allDone, 5 * min))
        assertNull(FocusAlarms.nextAtMs(s2, allDone, 5 * min))
    }

    @Test
    fun `Verlaengerung bleibt beim Abhaken erhalten`() {
        val s = FocusClock.extend(start(routine), 5)
        val after = routine.toggled("medis")
        val next = FocusClock.followSteps(s, routine, after, 4 * min)
        assertEquals(11 * min, FocusClock.remainingMs(next, after, 4 * min))
    }

    @Test
    fun `ueberzogener Step bleibt aktiv und die Gesamtzeit steht`() {
        val s = start(routine)
        val stage = FocusClock.currentStage(routine, 12 * min, s.stepsFromMs)!!
        assertEquals(3, stage.index)
        assertEquals("+02:00", FocusClock.format(stage.remainingMs))
        assertEquals(2 * min, FocusClock.remainingMs(s, routine, 12 * min))
        assertEquals(2 * min, FocusClock.remainingMs(s, routine, 30 * min))
        assertEquals(12f / 14f, FocusClock.progress(s, routine, 12 * min), 0.001f)
        val track = FocusLive.track(s, routine, 12 * min)
        assertEquals(listOf(720, 120), track.segments)
        assertEquals(720, track.progress)
    }

    @Test
    fun `nach dem Ueberziehen bekommt der naechste Step die volle Dauer`() {
        val after = routine.toggled("fruehstueck")
        val next = FocusClock.followSteps(start(routine), routine, after, 11 * min)
        assertEquals(FocusClock.Stage(4, 2 * min), FocusClock.currentStage(after, 11 * min, next.stepsFromMs))
        assertEquals(2 * min, FocusClock.remainingMs(next, after, 11 * min))
    }

    @Test
    fun `Verlaengerung bleibt auch beim Ueberziehen erhalten`() {
        val s = FocusClock.extend(start(routine), 5)
        val after = routine.toggled("fruehstueck")
        assertEquals(7 * min, FocusClock.remainingMs(s, routine, 12 * min))
        val next = FocusClock.followSteps(s, routine, after, 12 * min)
        assertEquals(FocusClock.Stage(4, 2 * min), FocusClock.currentStage(after, 12 * min, next.stepsFromMs))
        assertEquals(7 * min, FocusClock.remainingMs(next, after, 12 * min))
    }

    @Test
    fun `letzter Step verbraucht erst die Verlaengerung und laeuft dann in die Ueberzeit`() {
        val last = routine.toggled("fruehstueck")
        val s = FocusClock.extend(start(last), 5)
        assertEquals(4 * min, FocusClock.remainingMs(s, last, 3 * min))
        assertEquals(-1 * min, FocusClock.remainingMs(s, last, 8 * min))
        val allDone = last.toggled("medis")
        assertEquals(-1 * min, FocusClock.remainingMs(FocusClock.followSteps(s, last, allDone, 8 * min), allDone, 8 * min))
    }

    @Test
    fun `spaeteren Step abhaken, waehrend der laufende ueberzieht`() {
        val after = routine.toggled("medis")
        val next = FocusClock.followSteps(start(routine), routine, after, 12 * min)
        assertEquals(FocusClock.Stage(3, -2 * min), FocusClock.currentStage(after, 12 * min, next.stepsFromMs))
        assertEquals(-2 * min, FocusClock.remainingMs(next, after, 12 * min))
    }

    @Test
    fun `frueheren Step wieder oeffnen startet ihn jetzt mit voller Dauer`() {
        val ticked = routine.toggled("fruehstueck")
        val s = FocusClock.followSteps(start(routine), routine, ticked, 4 * min)
        val next = FocusClock.followSteps(s, ticked, routine, 5 * min)
        assertEquals(FocusClock.Stage(3, 10 * min), FocusClock.currentStage(routine, 5 * min, next.stepsFromMs))
        assertEquals(12 * min, FocusClock.remainingMs(next, routine, 5 * min))
    }

    @Test
    fun `wieder oeffnen nach dem letzten Step startet ihn mit voller Dauer`() {
        val allDone = routine.map { it.copy(done = true) }
        val last = allDone.toggled("medis")
        val s = FocusClock.followSteps(start(last), last, allDone, 1 * min)
        val next = FocusClock.followSteps(s, allDone, last, 9 * min)
        assertEquals(FocusClock.Stage(4, 2 * min), FocusClock.currentStage(last, 9 * min, next.stepsFromMs))
        assertEquals(2 * min, FocusClock.remainingMs(next, last, 9 * min))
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
