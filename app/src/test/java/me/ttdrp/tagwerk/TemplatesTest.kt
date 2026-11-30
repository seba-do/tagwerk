package me.ttdrp.tagwerk

import kotlinx.serialization.json.Json
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.Daypart
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Repeat
import me.ttdrp.tagwerk.model.RepeatRule
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.Templates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TemplatesTest {
    private val source = Task(
        title = "Morgenroutine",
        emoji = "☀️",
        tint = 3,
        color = 0x123456,
        epochDay = 100,
        startMinute = 7 * 60,
        minutes = 20,
        repeat = Repeat(RepeatRule.DAILY),
        doneAtMs = 5,
        subtasks = listOf(Subtask(title = "Zähne", minutes = 5, done = true), Subtask(title = "Kaffee", minutes = 5)),
    )

    @Test
    fun `Vorlage ist ein Schnappschuss ohne Tag, Wiederholung und Erledigt`() {
        val template = Templates.fromTask(source)
        assertEquals("Morgenroutine", template.name)
        assertEquals("☀️", template.emoji)
        assertEquals(0x123456, template.color)
        assertEquals(20, template.minutes)
        assertEquals(Daypart.MORNING, template.daypart)
        assertTrue(template.steps.none { it.done })
        assertEquals(listOf("Zähne", "Kaffee"), template.steps.map { it.title })
    }

    @Test
    fun `Einfuegen auf einen Tag oder eine Liste`() {
        val template = Templates.fromTask(source)
        val day = LocalDate.of(2026, 12, 1)
        val planned = Templates.instantiate(template, Templates.Target.Day(day))
        assertEquals(Kind.PLAN, planned.kind)
        assertEquals(day.toEpochDay(), planned.epochDay)
        assertNull(planned.startMinute)
        assertNull(planned.repeat)
        assertNull(planned.doneAtMs)
        assertEquals(listOf(5, 5), planned.subtasks.map { it.minutes })

        val todo = Templates.instantiate(template, Templates.Target.OnList("l1"))
        assertEquals(Kind.TODO, todo.kind)
        assertEquals("l1", todo.listId)
        assertNull(todo.epochDay)
        assertNotEquals(planned.subtasks.map { it.id }, todo.subtasks.map { it.id })
        assertNotEquals(planned.id, todo.id)
    }

    @Test
    fun `Formular uebernimmt Inhalt, behaelt Ziel`() {
        val started = Task(title = "", kind = Kind.TODO, listId = "l2")
        val applied = Templates.applyTo(started, Templates.fromTask(source))
        assertEquals(Kind.TODO, applied.kind)
        assertEquals("l2", applied.listId)
        assertEquals("Morgenroutine", applied.title)
        assertEquals(2, applied.subtasks.size)
    }

    @Test
    fun `umbenennen und loeschen`() {
        val a = Templates.fromTask(source)
        val b = Templates.fromTask(source.copy(title = "B"))
        val renamed = Templates.rename(listOf(a, b), a.id, "  Früh  ")
        assertEquals("Früh", renamed.first().name)
        assertEquals("Morgenroutine", renamed.first().title)
        assertEquals(renamed, Templates.rename(renamed, a.id, " "))
        assertEquals(listOf(b), Templates.delete(renamed, a.id).map { if (it.id == b.id) b else it })
    }

    @Test
    fun `alte Daten ohne templates laden weiter`() {
        assertTrue(Json { ignoreUnknownKeys = true }.decodeFromString<AppState>("""{"seeded":true}""").templates.isEmpty())
    }
}
