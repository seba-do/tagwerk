package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.AlarmText
import me.ttdrp.tagwerk.model.FocusAlarms
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusAlarmsTest {
    init {
        TestStrings.install()
    }

    private val min = 60_000L
    private val start = 1_000_000L
    private val steps = listOf(
        Subtask(title = "Belege", minutes = 5),
        Subtask(title = "ohne Zeit"),
        Subtask(title = "Formular", minutes = 10),
    )

    private val lastOpen = steps.mapIndexed { i, sub -> if (i == 0) sub.copy(done = true) else sub }

    private fun at(minutes: Long) = start + minutes * min

    @Test
    fun `ohne Schritte klingelt nur das Ende`() {
        val s = FocusClock.start("t", 30, start)
        assertEquals(at(30), FocusAlarms.nextAtMs(s, emptyList(), start))
        assertEquals(at(30), FocusAlarms.nextAtMs(s, emptyList(), at(29)))
        assertNull(FocusAlarms.nextAtMs(s, emptyList(), at(30)))
    }

    @Test
    fun `jeder Schritt klingelt einmal, das Ende erst wenn keiner mehr wartet`() {
        val s = FocusClock.start("t", 15, start)
        assertEquals(at(5), FocusAlarms.nextAtMs(s, steps, start))
        assertNull(FocusAlarms.nextAtMs(s, steps, at(5)))
        assertNull(FocusAlarms.nextAtMs(s, steps, at(16)))
        val next = FocusClock.followSteps(s, steps, lastOpen, at(7))
        assertEquals(at(17), FocusAlarms.nextAtMs(next, lastOpen, at(7)))
        assertNull(FocusAlarms.nextAtMs(next, lastOpen, at(17)))
    }

    @Test
    fun `pausiert klingelt nichts und danach verschiebt sich der Alarm`() {
        val paused = FocusClock.pause(FocusClock.start("t", 30, start), at(10))
        assertNull(FocusAlarms.nextAtMs(paused, emptyList(), at(11)))
        val resumed = FocusClock.resume(paused, at(20))
        assertEquals(at(40), FocusAlarms.nextAtMs(resumed, emptyList(), at(20)))
    }

    @Test
    fun `verlaengern schiebt das Ende und klingelt auch nach Ablauf wieder`() {
        val s = FocusClock.extend(FocusClock.start("t", 30, start), 5)
        assertEquals(at(35), FocusAlarms.nextAtMs(s, emptyList(), at(31)))
    }

    @Test
    fun `letzter Schritt hinter dem geplanten Ende zaehlt nicht`() {
        val s = FocusClock.start("t", 7, start)
        assertEquals(at(7), FocusAlarms.nextAtMs(s, lastOpen, at(5)))
    }

    @Test
    fun `Meldung nennt abgelaufenen und naechsten Schritt`() {
        val task = Task(title = "Steuer", subtasks = steps)
        val s = FocusClock.start("t", 15, start)
        assertEquals(AlarmText("Steuer", "Time for \"Belege\" is up. Up next: Formular"), FocusAlarms.message(s, task, at(5)))
    }

    @Test
    fun `Meldung am Ende nennt die Aufgabe`() {
        val task = Task(title = "Steuer", subtasks = lastOpen)
        val s = FocusClock.start("t", 10, start)
        assertEquals(AlarmText("Steuer", "The planned time is up."), FocusAlarms.message(s, task, at(10)))
        assertEquals("The planned time is up.", FocusAlarms.message(s, task, at(40))?.text)
    }

    @Test
    fun `solange ein Schritt ueberzieht und weitere warten ist die Aufgabe nicht um`() {
        val task = Task(title = "Steuer", subtasks = steps)
        val s = FocusClock.start("t", 15, start)
        assertEquals("Time for \"Belege\" is up. Up next: Formular", FocusAlarms.message(s, task, at(40))?.text)
    }

    @Test
    fun `letzter Schritt mit Zusatzzeit klingelt zweimal`() {
        val task = Task(title = "Steuer", subtasks = lastOpen)
        val s = FocusClock.extend(FocusClock.start("t", 10, start), 5)
        assertEquals(AlarmText("Steuer", "Time for \"Formular\" is up."), FocusAlarms.message(s, task, at(10)))
        assertEquals(at(15), FocusAlarms.nextAtMs(s, lastOpen, at(10)))
    }

    @Test
    fun `verpasstes Schritt-Ende wird nachgeholt, solange weitere warten`() {
        val s = FocusClock.start("t", 15, start)
        assertFalse(FocusAlarms.missedFinish(s, steps, at(4)))
        assertTrue(FocusAlarms.missedFinish(s, steps, at(5)))
        assertTrue(FocusAlarms.missedFinish(s, steps, at(64)))
        assertFalse(FocusAlarms.missedFinish(s, steps, at(65)))
    }

    @Test
    fun `veralteter Alarm bleibt stumm`() {
        val task = Task(title = "Steuer", subtasks = steps)
        val s = FocusClock.start("t", 15, start)
        assertNull(FocusAlarms.message(s, task, at(4)))
        assertNull(FocusAlarms.message(FocusClock.pause(s, at(5)), task, at(6)))
    }

    @Test
    fun `verpasstes Ende wird nur kurz danach nachgeholt`() {
        val s = FocusClock.start("t", 15, start)
        assertFalse(FocusAlarms.missedFinish(s, emptyList(), at(14)))
        assertTrue(FocusAlarms.missedFinish(s, emptyList(), at(20)))
        assertFalse(FocusAlarms.missedFinish(s, emptyList(), at(15 + 61)))
        assertFalse(FocusAlarms.missedFinish(FocusClock.pause(s, at(5)), emptyList(), at(20)))
    }
}
