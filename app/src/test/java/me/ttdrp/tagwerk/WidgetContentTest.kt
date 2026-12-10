package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.CalendarEvent
import me.ttdrp.tagwerk.model.Daypart
import me.ttdrp.tagwerk.model.Kind
import me.ttdrp.tagwerk.model.Priority
import me.ttdrp.tagwerk.model.Recurrence
import me.ttdrp.tagwerk.model.Repeat
import me.ttdrp.tagwerk.model.RepeatRule
import me.ttdrp.tagwerk.model.Subtask
import me.ttdrp.tagwerk.model.Task
import me.ttdrp.tagwerk.model.TodayWidget
import me.ttdrp.tagwerk.model.WidgetContent
import me.ttdrp.tagwerk.model.WidgetContent.Row
import me.ttdrp.tagwerk.model.withDoneToggled
import me.ttdrp.tagwerk.ui.formatMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class WidgetContentTest {
    init {
        TestStrings.install()
    }

    private val day = LocalDate.of(2026, 11, 9)
    private val zone = ZoneId.of("Europe/Berlin")

    private fun plan(id: String, part: Daypart = Daypart.ANYTIME, start: Int? = null, done: Boolean = false, onDay: LocalDate = day) = Task(
        id = id,
        title = id,
        kind = Kind.PLAN,
        epochDay = onDay.toEpochDay(),
        daypart = part,
        startMinute = start,
        doneAtMs = if (done) 1 else null,
    )

    private fun todo(id: String, list: String?, priority: Priority = Priority.MEDIUM, done: Boolean = false) =
        Task(id = id, title = id, kind = Kind.TODO, listId = list, priority = priority, doneAtMs = if (done) 1 else null)

    // ---- Gruppierung nach Tageszeit ----

    @Test
    fun daypartsRunMorningToEveningWithAnytimeLast() {
        val tasks = listOf(plan("any"), plan("eve", Daypart.EVENING), plan("morn", Daypart.MORNING), plan("noon", Daypart.AFTERNOON))
        val groups = WidgetContent.byDaypart(tasks, day, zone)
        assertEquals(listOf(Daypart.MORNING, Daypart.AFTERNOON, Daypart.EVENING, Daypart.ANYTIME), groups.map { it.key })
    }

    @Test
    fun emptyDaypartsAreLeftOut() {
        val groups = WidgetContent.byDaypart(listOf(plan("a", Daypart.EVENING)), day, zone)
        assertEquals(listOf(Daypart.EVENING), groups.map { it.key })
    }

    @Test
    fun startTimeDecidesTheDaypartAndTheOrder() {
        val tasks = listOf(plan("late", Daypart.MORNING, start = 14 * 60), plan("early", Daypart.EVENING, start = 13 * 60))
        val groups = WidgetContent.byDaypart(tasks, day, zone)
        assertEquals(listOf(Daypart.AFTERNOON), groups.map { it.key })
        assertEquals(listOf("early", "late"), groups.single().tasks.map { it.id })
    }

    @Test
    fun todayTakesOnlyPlannedTasksOfTheDay() {
        val state = AppState(
            tasks = listOf(plan("today"), plan("tomorrow", onDay = day.plusDays(1)), todo("todo", list = null)),
        )
        assertEquals(listOf("today"), WidgetContent.todayTasks(state, day).map { it.id })
    }

    @Test
    fun recurringTasksAppearAsTheInstanceOfTheDay() {
        val master = Task(id = "s", title = "Series", kind = Kind.PLAN, epochDay = day.minusDays(3).toEpochDay(), repeat = Repeat(RepeatRule.DAILY))
        val tasks = WidgetContent.todayTasks(AppState(tasks = listOf(master)), day)
        assertEquals(listOf(Recurrence.occurrenceId("s", day.toEpochDay())), tasks.map { it.id })
    }

    @Test
    fun openTodayDropsDoneTasks() {
        val state = AppState(tasks = listOf(plan("a", Daypart.MORNING), plan("b", Daypart.MORNING, done = true), plan("c")))
        assertEquals(listOf("a", "c"), WidgetContent.openToday(state, day, zone).map { it.id })
    }

    @Test
    fun rowsPutAHeaderBeforeEachGroup() {
        val groups = WidgetContent.byDaypart(listOf(plan("a", Daypart.MORNING), plan("b")), day, zone)
        val rows = WidgetContent.rows(groups) { it.label }
        assertEquals(
            listOf(Row.Header("Morning"), Row.Item(groups[0].tasks[0]), Row.Header("Anytime"), Row.Item(groups[1].tasks[0])),
            rows,
        )
    }

    // ---- Bläschen ----

    @Test
    fun upToSevenBubblesWithoutOverflow() {
        val tasks = (1..7).map { plan("t$it") }
        val bubbles = WidgetContent.bubbles(tasks)
        assertEquals(7, bubbles.shown.size)
        assertEquals(0, bubbles.overflow)
    }

    @Test
    fun moreThanSevenBubblesCountTheRest() {
        val tasks = (1..10).map { plan("t$it") }
        val bubbles = WidgetContent.bubbles(tasks)
        assertEquals(tasks.take(7), bubbles.shown)
        assertEquals(3, bubbles.overflow)
    }

    @Test
    fun noTasksNoBubbles() {
        val bubbles = WidgetContent.bubbles(emptyList())
        assertTrue(bubbles.shown.isEmpty())
        assertEquals(0, bubbles.overflow)
    }

    // ---- Liste ----

    @Test
    fun openTodosOfOneList() {
        val state = AppState(tasks = listOf(todo("a", "home"), todo("b", "work"), todo("c", "home", done = true), plan("d")))
        assertEquals(listOf("a"), WidgetContent.openTodos(state, "home").map { it.id })
    }

    @Test
    fun nullListMeansTodosWithoutList() {
        val state = AppState(tasks = listOf(todo("a", "home"), todo("b", null), plan("c")))
        assertEquals(listOf("b"), WidgetContent.openTodos(state, null).map { it.id })
    }

    @Test
    fun priorityGroupsRunHighToLowAndSkipEmptyOnes() {
        val tasks = listOf(todo("low", null, Priority.LOW), todo("high", null, Priority.HIGH), todo("high2", null, Priority.HIGH))
        val groups = WidgetContent.byPriority(tasks)
        assertEquals(listOf(Priority.HIGH, Priority.LOW), groups.map { it.key })
        assertEquals(listOf("high", "high2"), groups[0].tasks.map { it.id })
    }

    // ---- Zeit ----

    @Test
    fun timeRangeFromStartAndDuration() {
        assertEquals("09:00 → 10:30", WidgetContent.timeRange(9 * 60, 90))
    }

    @Test
    fun timeRangeWrapsPastMidnight() {
        assertEquals("23:30 → 00:15", WidgetContent.timeRange(23 * 60 + 30, 45))
    }

    @Test
    fun timeLabelUsesStepMinutesForTheEnd() {
        val task = plan("a", start = 8 * 60).copy(subtasks = listOf(Subtask(title = "x", minutes = 10), Subtask(title = "y", minutes = 15)))
        assertEquals("08:00 → 08:25", WidgetContent.timeLabel(task, ::formatMinutes))
    }

    @Test
    fun timeLabelWithoutStartShowsDuration() {
        assertEquals("15 min", WidgetContent.timeLabel(plan("a").copy(minutes = 15), ::formatMinutes))
    }

    // ---- Abhaken ----

    @Test
    fun toggleDoneChecksAndUnchecks() {
        val done = TodayWidget.toggleDone(listOf(plan("a")), "a", 42)
        assertEquals(42L, done.single().doneAtMs)
        assertNull(TodayWidget.toggleDone(done, "a", 43).single().doneAtMs)
    }

    @Test
    fun toggleDoneOnASeriesStoresOnlyThatDay() {
        val master = Task(id = "s", title = "Series", kind = Kind.PLAN, epochDay = day.toEpochDay(), repeat = Repeat(RepeatRule.DAILY))
        val id = Recurrence.occurrenceId("s", day.toEpochDay())
        val tasks = TodayWidget.toggleDone(listOf(master), id, 42)
        assertEquals(42L, Recurrence.find(tasks, id)?.doneAtMs)
        assertNull(Recurrence.find(tasks, Recurrence.occurrenceId("s", day.plusDays(1).toEpochDay()))?.doneAtMs)
    }

    @Test
    fun toggleDoneIgnoresUnknownIds() {
        val tasks = listOf(plan("a"))
        assertEquals(tasks, TodayWidget.toggleDone(tasks, "nope", 1))
    }

    @Test
    fun withDoneToggledMatchesTheApp() {
        assertEquals(5L, plan("a").withDoneToggled(5).doneAtMs)
        assertNull(plan("a", done = true).withDoneToggled(5).doneAtMs)
    }

    // ---- Termine im Tages-Widget ----

    private fun at(hour: Int, minute: Int = 0): Long = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun event(id: Long, beginHour: Int, endHour: Int = beginHour + 1, allDay: Boolean = false) = CalendarEvent(
        eventId = id,
        calendarId = 2,
        title = "e$id",
        beginMs = if (allDay) day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else at(beginHour),
        endMs = if (allDay) day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else at(endHour),
        allDay = allDay,
        color = 0,
        calendarName = "Personal",
    )

    private fun shape(rows: List<Row>): List<String> = rows.map {
        when (it) {
            is Row.Header -> "#${it.title}"
            is Row.Item -> it.task.id
            is Row.Event -> it.event.title
        }
    }

    @Test
    fun eventsSitBetweenTasksByTimeOfDay() {
        val tasks = listOf(plan("early", start = 8 * 60), plan("late", start = 11 * 60), plan("any"))
        val rows = WidgetContent.dayRows(tasks, listOf(event(1, 9)), day, zone) { it.name }
        assertEquals(listOf("#MORNING", "early", "e1", "late", "#ANYTIME", "any"), shape(rows))
    }

    @Test
    fun eventsAloneOpenTheirDaypart() {
        val rows = WidgetContent.dayRows(emptyList(), listOf(event(1, 19)), day, zone) { it.name }
        assertEquals(listOf("#EVENING", "e1"), shape(rows))
    }

    @Test
    fun allDayEventsGoToAnytime() {
        val rows = WidgetContent.dayRows(emptyList(), listOf(event(1, 0, allDay = true)), day, zone) { it.name }
        assertEquals(listOf("#ANYTIME", "e1"), shape(rows))
    }

    @Test
    fun eventsOfOtherDaysAreLeftOut() {
        val tomorrow = event(1, 9).let { it.copy(beginMs = it.beginMs + 86_400_000, endMs = it.endMs + 86_400_000) }
        assertTrue(WidgetContent.dayRows(emptyList(), listOf(tomorrow), day, zone) { it.name }.isEmpty())
    }

    @Test
    fun withoutEventsTheRowsMatchTheTaskGrouping() {
        val tasks = listOf(plan("a", Daypart.EVENING), plan("b", Daypart.MORNING), plan("c"))
        assertEquals(
            WidgetContent.rows(WidgetContent.byDaypart(tasks, day, zone)) { it.name },
            WidgetContent.dayRows(tasks, emptyList(), day, zone) { it.name },
        )
    }

    @Test
    fun nextEventEndSkipsPastAndAllDayEvents() {
        val events = listOf(event(1, 8, 9), event(2, 10, 12), event(3, 11, 11 + 2), event(4, 0, allDay = true))
        assertEquals(at(12), WidgetContent.nextEventEndMs(events, at(10, 30)))
        assertNull(WidgetContent.nextEventEndMs(events, at(14)))
    }

    @Test
    fun eventIsPastOnceItEndsButAllDayStays() {
        assertTrue(WidgetContent.isPast(event(1, 8, 9), at(9)))
        assertFalse(WidgetContent.isPast(event(1, 8, 9), at(8, 59)))
        assertFalse(WidgetContent.isPast(event(2, 0, allDay = true), at(23)))
    }
}
