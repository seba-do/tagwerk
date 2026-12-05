package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.ListSort
import me.ttdrp.tagwerk.model.SizeBucket
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.TaskTemplate
import me.ttdrp.tagwerk.model.sortTasks
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OptionalDurationTest {
    init {
        TestStrings.install()
    }

    @Test
    fun `neue Aufgabe hat keine Dauer`() {
        val task = Task(title = "x")
        assertNull(task.minutes)
        assertNull(task.durationMinutes)
        assertEquals(0, task.effectiveMinutes)
        assertNull(TaskTemplate(name = "t", title = "t").minutes)
    }

    @Test
    fun `Steps mit Zeit liefern die Dauer auch ohne eigene Dauer`() {
        val task = Task(title = "x", subtasks = listOf(Subtask(title = "a", minutes = 5)))
        assertEquals(5, task.durationMinutes)
    }

    @Test
    fun `gespeicherte Dauer bleibt beim Laden erhalten`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString<Task>("""{"id":"a","title":"alt","minutes":30}""")
        assertEquals(30, old.durationMinutes)
        val none = json.decodeFromString<Task>(json.encodeToString(Task.serializer(), Task(id = "b", title = "neu")))
        assertNull(none.minutes)
    }

    @Test
    fun `ohne Dauer landet im eigenen Bucket und beim Sortieren hinten`() {
        assertEquals(SizeBucket.UNSIZED, SizeBucket.of(null))
        val sorted = sortTasks(listOf(Task(title = "ohne"), Task(title = "lang", minutes = 90), Task(title = "kurz", minutes = 5)), ListSort.DURATION)
        assertEquals(listOf("kurz", "lang", "ohne"), sorted.map { it.title })
    }
}
