package me.ttdrp.tagwerk

import kotlinx.serialization.json.Json
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.FocusClock
import me.ttdrp.tagwerk.model.FocusLive
import me.ttdrp.tagwerk.model.FocusRecord
import me.ttdrp.tagwerk.model.FocusSession
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusLogTest {
    private val min = 60_000L
    private val task = Task(id = "a", title = "a")

    @Test
    fun `Erledigen schreibt einen abgeschlossenen Eintrag ohne Pausen`() {
        val session = FocusSession("a", startedAtMs = 0, plannedMs = 30 * min, pausedTotalMs = 5 * min)
        val result = FocusClock.finish(AppState(tasks = listOf(task), focus = session), 25 * min)
        assertEquals(listOf(FocusRecord("a", 0, 20 * min, completed = true)), result.focusLog)
    }

    @Test
    fun `Abbrechen schreibt einen offenen Eintrag und laesst die Aufgabe offen`() {
        val session = FocusSession("a", startedAtMs = 0, plannedMs = 30 * min)
        val result = FocusClock.stop(AppState(tasks = listOf(task), focus = session), 10 * min)
        assertNull(result.focus)
        assertNull(result.tasks.single().doneAtMs)
        assertEquals(listOf(FocusRecord("a", 0, 10 * min, completed = false)), result.focusLog)
    }

    @Test
    fun `ohne Timer kein Eintrag`() {
        assertTrue(FocusClock.stop(AppState(), 5).focusLog.isEmpty())
    }

    @Test
    fun `alte Daten ohne focusLog laden weiter`() {
        val state = Json { ignoreUnknownKeys = true }.decodeFromString<AppState>("""{"seeded":true}""")
        assertTrue(state.focusLog.isEmpty())
    }

    @Test
    fun `Segmente folgen den Steps, Rest kommt hinten dran`() {
        val session = FocusSession("a", startedAtMs = 0, plannedMs = 30 * min)
        val steps = listOf(Subtask(title = "1", minutes = 5), Subtask(title = "x"), Subtask(title = "2", minutes = 10))
        val track = FocusLive.track(session, steps, 6 * min)
        assertEquals(listOf(300, 600, 900), track.segments)
        assertEquals(listOf(300, 900), track.points)
        assertEquals(360, track.progress)
        assertEquals(1800, track.max)
    }

    @Test
    fun `Steps laenger als geplant werden gekappt, Ueberzeit bleibt am Ende`() {
        val session = FocusSession("a", startedAtMs = 0, plannedMs = 10 * min)
        val track = FocusLive.track(session, listOf(Subtask(title = "1", minutes = 8), Subtask(title = "2", minutes = 8)), 15 * min)
        assertEquals(listOf(480, 120), track.segments)
        assertEquals(listOf(480), track.points)
        assertEquals(600, track.progress)
    }

    @Test
    fun `ohne Steps ein Segment`() {
        val track = FocusLive.track(FocusSession("a", 0, 25 * min), emptyList(), 0)
        assertEquals(listOf(1500), track.segments)
        assertTrue(track.points.isEmpty())
    }
}
