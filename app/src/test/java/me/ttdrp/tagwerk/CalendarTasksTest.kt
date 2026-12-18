package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.CalendarTasks
import me.ttdrp.tagwerk.model.Daypart
import me.ttdrp.tagwerk.model.Subtask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CalendarTasksTest {
    init {
        TestStrings.install()
    }

    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 15)
    private val window = CalendarTasks.window(today, zone)
    private val hour = 3_600_000L

    private fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun event(
        uid: String = "u1",
        title: String = "Steuer abgeben",
        begin: Long = at(today, 14),
        end: Long = begin + hour,
        calendarId: Long = 5,
        allDay: Boolean = false,
    ) = CalendarEvent(
        eventId = 1, calendarId = calendarId, title = title, beginMs = begin, endMs = end,
        allDay = allDay, color = 0, calendarName = "Aufgaben", uid = uid,
    )

    private fun sync(state: AppState, vararg events: CalendarEvent, marked: Set<Long> = setOf(5L)) =
        CalendarTasks.sync(state, events.toList(), marked, window, zone)

    @Test
    fun `new event becomes a timed plan task`() {
        val task = sync(AppState(), event()).tasks.single()
        assertEquals("Steuer abgeben", task.title)
        assertEquals(today.toEpochDay(), task.epochDay)
        assertEquals(14 * 60, task.startMinute)
        assertEquals(Daypart.AFTERNOON, task.daypart)
        assertEquals(60, task.minutes)
        assertEquals("u1", task.calendar?.key)
    }

    @Test
    fun `events of unmarked calendars are ignored`() {
        assertTrue(sync(AppState(), event(calendarId = 9)).tasks.isEmpty())
    }

    @Test
    fun `all-day event lands on its UTC date without time`() {
        val begin = LocalDate.of(2026, 12, 16).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val task = sync(AppState(), event(begin = begin, end = begin + 24 * hour, allDay = true)).tasks.single()
        assertEquals(LocalDate.of(2026, 12, 16).toEpochDay(), task.epochDay)
        assertNull(task.startMinute)
        assertNull(task.minutes)
    }

    @Test
    fun `unchanged calendar keeps the same state`() {
        val once = sync(AppState(), event())
        assertSame(once, sync(once, event()))
    }

    @Test
    fun `moved event moves the task but keeps own edits`() {
        val once = sync(AppState(), event())
        val edited = once.copy(tasks = once.tasks.map { it.copy(title = "Steuer!", emoji = "💶", notes = "Belege") })
        val moved = sync(edited, event(begin = at(today.plusDays(1), 9))).tasks.single()
        assertEquals("Steuer!", moved.title)
        assertEquals("💶", moved.emoji)
        assertEquals(today.plusDays(1).toEpochDay(), moved.epochDay)
        assertEquals(9 * 60, moved.startMinute)
    }

    @Test
    fun `renamed event renames the task`() {
        val once = sync(AppState(), event())
        assertEquals("Steuer bezahlen", sync(once, event(title = "Steuer bezahlen")).tasks.single().title)
    }

    @Test
    fun `deleted event removes open task, keeps done and edited ones`() {
        val once = sync(AppState(), event(uid = "a"), event(uid = "b"), event(uid = "c"))
        val tasks = once.tasks.map {
            when (it.calendar?.key) {
                "b" -> it.copy(doneAtMs = 1)
                "c" -> it.copy(subtasks = listOf(Subtask(title = "Belege")))
                else -> it
            }
        }
        val after = sync(once.copy(tasks = tasks)).tasks
        assertEquals(listOf("b", "c"), after.map { it.calendar?.key ?: "c" })
        assertNull(after.last().calendar)
    }

    @Test
    fun `past tasks are left alone`() {
        val past = event(begin = at(today.minusDays(2), 10))
        val state = AppState(tasks = listOf(CalendarTasks.create(past, zone)))
        assertSame(state, sync(state))
    }

    @Test
    fun `dismissed task does not come back`() {
        val once = sync(AppState(), event())
        val dismissed = CalendarTasks.dismiss(once, once.tasks.single()).copy(tasks = emptyList())
        assertTrue(sync(dismissed, event()).tasks.isEmpty())
    }

    @Test
    fun `unmarking a calendar removes its open tasks`() {
        val once = sync(AppState(), event())
        assertTrue(sync(once, event(), marked = emptySet()).tasks.isEmpty())
    }
}
