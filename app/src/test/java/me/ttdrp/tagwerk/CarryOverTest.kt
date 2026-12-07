package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CarryOver
import me.ttdrp.tagwerk.model.Daypart
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Repeat
import me.ttdrp.tagwerk.model.RepeatRule
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.WrapUp
import me.ttdrp.tagwerk.model.WrapUpSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CarryOverTest {
    init {
        TestStrings.install()
    }

    private val today = LocalDate.of(2026, 11, 27)
    private fun day(offset: Long) = today.plusDays(offset).toEpochDay()
    private fun plan(id: String, offset: Long, done: Boolean = false, minute: Int? = null) =
        Task(id = id, title = id, kind = Kind.PLAN, epochDay = day(offset), startMinute = minute, doneAtMs = if (done) 1L else null)

    @Test
    fun `nur offene einmalige Aufgaben vergangener Tage bleiben liegen, aelteste zuerst`() {
        val series = Task(id = "s", title = "Serie", epochDay = day(-5), repeat = Repeat(RepeatRule.DAILY))
        val tasks = listOf(
            plan("gestern", -1),
            plan("erledigt", -1, done = true),
            plan("heute", 0),
            plan("vorgestern", -2),
            Task(id = "liste", title = "Liste", kind = Kind.TODO),
            series,
            // Ein einmal geänderter Termin einer Serie ist gespeichert, bleibt aber Teil der Serie.
            Task(id = "s@${day(-1)}", title = "Serie", epochDay = day(-1), seriesId = "s"),
        )
        assertEquals(listOf("vorgestern", "gestern"), CarryOver.leftovers(tasks, today).map { it.id })
    }

    @Test
    fun `Uebertrag nimmt die Uhrzeit weg, behaelt die Tageszeit und zaehlt mit`() {
        val moved = CarryOver.moveTo(plan("a", -1, minute = 19 * 60), today)
        assertEquals(today.toEpochDay(), moved.epochDay)
        assertNull(moved.startMinute)
        assertEquals(Daypart.EVENING, moved.daypart)
        assertEquals(1, moved.carriedCount)
    }

    @Test
    fun `zurueck in die Vergangenheit zaehlt nicht`() {
        val moved = CarryOver.moveTo(plan("a", 0).copy(carriedCount = 2), today.minusDays(1))
        assertEquals(2, moved.carriedCount)
    }

    @Test
    fun `ab drei Uebertraegen gilt eine Aufgabe als festgefahren`() {
        var task = plan("a", -3)
        repeat(2) { task = CarryOver.moveTo(task, LocalDate.ofEpochDay(task.epochDay!! + 1)) }
        assertFalse(CarryOver.isStuck(task))
        task = CarryOver.moveTo(task, today)
        assertTrue(CarryOver.isStuck(task))
    }

    @Test
    fun `auf die Liste setzt Datum und Zaehler zurueck`() {
        val listed = CarryOver.toList(plan("a", -1, minute = 600).copy(carriedCount = 4), "inbox")
        assertEquals(Kind.TODO, listed.kind)
        assertNull(listed.epochDay)
        assertNull(listed.startMinute)
        assertEquals("inbox", listed.listId)
        assertEquals(0, listed.carriedCount)
    }

    @Test
    fun `automatischer Uebertrag laesst Reihenfolge und Rest unangetastet`() {
        val tasks = listOf(plan("heute", 0), plan("gestern", -1), plan("erledigt", -1, done = true))
        val result = CarryOver.carryToToday(tasks, today)
        assertEquals(listOf("heute", "gestern", "erledigt"), result.map { it.id })
        assertEquals(listOf(day(0), day(0), day(-1)), result.map { it.epochDay })
    }

    @Test
    fun `Zusammenfassung zaehlt Erledigtes samt Minuten`() {
        val tasks = listOf(plan("a", 0, done = true).copy(minutes = 30), plan("b", 0), plan("c", 0, done = true).copy(minutes = 15))
        val summary = CarryOver.summary(tasks, today)
        assertEquals(2, summary.doneCount)
        assertEquals(45, summary.doneMinutes)
        assertEquals(1, summary.openCount)
    }

    @Test
    fun `Abendmeldung kommt heute oder morgen und nur bei Offenem`() {
        val utc = ZoneOffset.UTC
        val settings = WrapUpSettings(minuteOfDay = 20 * 60)
        val morning = today.atTime(9, 0).toInstant(utc).toEpochMilli()
        val late = today.atTime(21, 0).toInstant(utc).toEpochMilli()
        assertEquals(today.atTime(20, 0).toInstant(utc).toEpochMilli(), WrapUp.nextAtMs(settings, utc, morning))
        assertEquals(today.plusDays(1).atTime(20, 0).toInstant(utc).toEpochMilli(), WrapUp.nextAtMs(settings, utc, late))
        assertNull(WrapUp.nextAtMs(settings.copy(reminder = false), utc, morning))

        assertEquals(WrapUp.Nudge.SORT_OPEN, WrapUp.nudge(AppState(tasks = listOf(plan("a", 0))), today))
        assertEquals(WrapUp.Nudge.ALL_DONE, WrapUp.nudge(AppState(tasks = listOf(plan("a", 0, done = true))), today))
        assertEquals(WrapUp.Nudge.ALL_DONE, WrapUp.nudge(AppState(), today))
    }

    @Test
    fun `Abendmeldung erkennt, wenn nur Serien-Termine offen sind`() {
        val series = Task(id = "s", title = "Serie", kind = Kind.PLAN, epochDay = day(-5), repeat = Repeat(RepeatRule.DAILY))
        assertEquals(WrapUp.Nudge.ROUTINES_OPEN, WrapUp.nudge(AppState(tasks = listOf(series)), today))
        // Abgehakt wird ein Serien-Termin als gespeicherte Ausnahme: dann ist nichts mehr offen.
        val doneToday = plan("s-heute", 0, done = true).copy(seriesId = "s")
        assertEquals(WrapUp.Nudge.ALL_DONE, WrapUp.nudge(AppState(tasks = listOf(series.copy(exceptions = listOf(day(0))), doneToday)), today))
    }

    @Test
    fun `Tagesabschluss bietet nur offene Serien-Termine von heute zum Abhaken an`() {
        val series = Task(id = "s", title = "Serie", kind = Kind.PLAN, epochDay = day(-5), repeat = Repeat(RepeatRule.DAILY))
        val routines = CarryOver.openRoutinesOn(listOf(series, plan("einmalig", 0)), today)
        assertEquals(listOf("s"), routines.map { it.seriesId })
        val doneToday = plan("s-heute", 0, done = true).copy(seriesId = "s")
        assertTrue(CarryOver.openRoutinesOn(listOf(series.copy(exceptions = listOf(day(0))), doneToday), today).isEmpty())
    }
}
