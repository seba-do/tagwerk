package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.DayLog
import me.ttdrp.tagwerk.model.Daypart
import me.ttdrp.tagwerk.model.FocusRecord
import me.ttdrp.tagwerk.model.Insights
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class InsightsTest {
    init {
        TestStrings.install()
    }

    private val zone = ZoneOffset.UTC
    // Sonntag
    private val sunday = LocalDate.of(2026, 11, 29)
    private val monday = LocalDate.of(2026, 11, 23)
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).toInstant(zone).toEpochMilli()
    private fun plan(id: String, day: LocalDate, doneHour: Int? = null, carried: Int = 0) =
        Task(id = id, title = id, kind = Kind.PLAN, epochDay = day.toEpochDay(), doneAtMs = doneHour?.let { at(day, it) }, carriedCount = carried)

    @Test
    fun `Woche von Montag bis Sonntag mit erledigt, geplant, Focus und Check-in`() {
        val state = AppState(
            tasks = listOf(
                plan("a", monday, doneHour = 9),
                plan("b", monday),
                plan("c", sunday, doneHour = 20),
                plan("d", sunday, doneHour = 21),
                plan("e", sunday.plusDays(1), doneHour = 9),
                Task(id = "todo", title = "todo", kind = Kind.TODO, doneAtMs = at(monday, 10)),
            ),
            focusLog = listOf(
                FocusRecord("a", at(monday, 8), 25 * 60_000, completed = true),
                FocusRecord("a", at(monday, 15), 10 * 60_000, completed = false),
                FocusRecord("c", at(sunday.minusDays(7), 8), 60 * 60_000, completed = true),
            ),
            dayLogs = listOf(DayLog(sunday.toEpochDay(), mood = 4, energy = 2)),
        )
        val week = Insights.week(state, sunday, zone)
        assertEquals(monday, week.start)
        assertEquals(7, week.days.size)
        assertEquals(2, week.days.first().planned)
        assertEquals(1, week.days.first().done)
        assertEquals(35, week.days.first().focusMinutes)
        assertEquals(2, week.days.last().done)
        assertEquals(4, week.days.last().mood)
        assertEquals(2, week.days.last().energy)
        assertNull(week.days.first().mood)
        assertEquals(35, week.focusMinutes)
        assertTrue(week.hasCheckIns)
        // Abends zweimal, morgens zweimal (a und das To-do): Gleichstand geht an die frühere Tageszeit.
        assertEquals(Daypart.MORNING to 2, week.bestDaypart)
    }

    @Test
    fun `festgefahren sind offene Aufgaben ab drei Verschiebungen`() {
        val state = AppState(tasks = listOf(plan("x", monday, carried = 3), plan("y", monday, carried = 5), plan("z", monday, carried = 2), plan("w", monday, doneHour = 9, carried = 4)))
        assertEquals(listOf("y", "x"), Insights.week(state, monday, zone).stuck.map { it.id })
    }

    @Test
    fun `leere Woche hat keine staerkste Tageszeit`() {
        assertNull(Insights.week(AppState(), sunday, zone).bestDaypart)
    }

    @Test
    fun `aelter als 90 Tage wird verworfen`() {
        val today = sunday
        val old = today.minusDays(91)
        val state = AppState(
            dayLogs = listOf(DayLog(old.toEpochDay(), mood = 1), DayLog(today.minusDays(90).toEpochDay(), mood = 2)),
            focusLog = listOf(FocusRecord("a", at(old, 12), 1, true), FocusRecord("a", at(today, 12), 1, true)),
        )
        val pruned = Insights.prune(state, today, zone)
        assertEquals(listOf(2), pruned.dayLogs.map { it.mood })
        assertEquals(1, pruned.focusLog.size)
        assertSame(pruned, Insights.prune(pruned, today, zone))
    }
}
