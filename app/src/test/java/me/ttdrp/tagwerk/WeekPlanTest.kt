package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Recurrence
import me.ttdrp.tagwerk.model.Repeat
import me.ttdrp.tagwerk.model.RepeatRule
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.WeekPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class WeekPlanTest {
    private val zone = ZoneOffset.UTC
    private val wednesday = LocalDate.of(2026, 12, 2)
    private val monday = LocalDate.of(2026, 11, 30)
    private fun ms(day: LocalDate, hour: Int, minute: Int = 0) = day.atTime(hour, minute).toInstant(zone).toEpochMilli()
    private fun event(begin: Long, end: Long, allDay: Boolean = false) = CalendarEvent(1, 1, "e", begin, end, allDay, 0, "c")

    @Test
    fun `sieben Tage ab Montag, Last aus offenen Aufgaben und Terminen`() {
        val tasks = listOf(
            Task(id = "a", title = "a", epochDay = wednesday.toEpochDay(), minutes = 30),
            Task(id = "b", title = "b", epochDay = wednesday.toEpochDay(), minutes = 45, doneAtMs = 1),
            Task(id = "c", title = "c", epochDay = wednesday.toEpochDay(), subtasks = listOf(Subtask(title = "s", minutes = 10))),
            Task(id = "todo", title = "todo", kind = Kind.TODO, minutes = 90),
            Task(id = "daily", title = "daily", epochDay = monday.toEpochDay(), minutes = 5, repeat = Repeat(RepeatRule.DAILY)),
        )
        val events = mapOf(
            wednesday to listOf(
                event(ms(wednesday, 9), ms(wednesday, 10, 30)),
                event(ms(wednesday.minusDays(1), 23), ms(wednesday, 1)),
                event(ms(wednesday, 0), ms(wednesday.plusDays(1), 0), allDay = true),
            ),
        )
        val week = WeekPlan.week(tasks, events, wednesday, zone)
        assertEquals(monday, week.first().date)
        assertEquals(7, week.size)
        val wed = week[2]
        assertEquals(listOf("a", "b", "c", "daily@${wednesday.toEpochDay()}"), wed.tasks.map { it.id })
        // 30 + 10 + 5 offen, dazu 90 + 60 Minuten Termine, ganztägig zählt nicht.
        assertEquals(30 + 10 + 5 + 90 + 60, wed.loadMinutes)
        assertEquals(5, week[0].loadMinutes)
    }

    @Test
    fun `Verschieben einer einzelnen Aufgabe geht direkt, eine Serie fragt nach`() {
        val single = Task(id = "a", title = "a", epochDay = monday.toEpochDay(), startMinute = 600)
        val master = Task(id = "s", title = "s", epochDay = monday.toEpochDay(), repeat = Repeat(RepeatRule.WEEKLY))
        val tasks = listOf(single, master)

        val direct = WeekPlan.move(tasks, single, wednesday) as WeekPlan.Move.Direct
        assertEquals(wednesday.toEpochDay(), direct.task.epochDay)
        assertEquals(600, direct.task.startMinute)

        assertEquals(WeekPlan.Move.None, WeekPlan.move(tasks, single, monday))

        val instance = Recurrence.forDay(tasks, monday).first { it.seriesId == "s" }
        val ask = WeekPlan.move(tasks, instance, wednesday) as WeekPlan.Move.AskScope
        assertEquals(Repeat(RepeatRule.WEEKLY), ask.repeat)
        // Nur dieser Termin: Er steht danach am Mittwoch, die Serie läuft montags weiter.
        val moved = Recurrence.applyEdit(tasks, ask.edited, ask.repeat, Recurrence.EditScope.THIS)
        assertTrue(Recurrence.forDay(moved, wednesday).any { it.title == "s" })
        assertTrue(Recurrence.forDay(moved, monday).none { it.title == "s" })
        assertTrue(Recurrence.forDay(moved, monday.plusWeeks(1)).any { it.title == "s" })
    }
}
