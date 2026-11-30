package me.ttdrp.tagwerk

import kotlinx.serialization.json.Json
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.DayLog
import me.ttdrp.tagwerk.model.DayLogs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DayLogsTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test
    fun `ein Eintrag pro Tag, der neue ersetzt den alten`() {
        val first = DayLogs.record(emptyList(), DayLog(today.toEpochDay(), mood = 2))
        val second = DayLogs.record(first, DayLog(today.toEpochDay(), mood = 4, energy = 1, note = "ok"))
        assertEquals(listOf(DayLog(today.toEpochDay(), 4, 1, "ok")), second)
        assertEquals(4, DayLogs.forDay(second, today)?.mood)
    }

    @Test
    fun `sortiert nach Tag`() {
        val logs = DayLogs.record(DayLogs.record(emptyList(), DayLog(today.toEpochDay(), mood = 3)), DayLog(today.minusDays(1).toEpochDay(), mood = 1))
        assertEquals(listOf(today.minusDays(1).toEpochDay(), today.toEpochDay()), logs.map { it.epochDay })
    }

    @Test
    fun `leerer Check-in loescht den Tag, Werte ausserhalb der Skala fallen weg`() {
        val logs = DayLogs.record(emptyList(), DayLog(today.toEpochDay(), mood = 3))
        assertTrue(DayLogs.record(logs, DayLog(today.toEpochDay(), note = "  ")).isEmpty())
        val clamped = DayLogs.record(emptyList(), DayLog(today.toEpochDay(), mood = 9, energy = 0, note = "a\nb"))
        assertEquals(DayLog(today.toEpochDay(), null, null, "a b"), clamped.single())
    }

    @Test
    fun `alte Daten ohne dayLogs laden weiter`() {
        val json = Json { ignoreUnknownKeys = true }
        val state = json.decodeFromString<AppState>("""{"tasks":[],"lists":[],"seeded":true}""")
        assertTrue(state.dayLogs.isEmpty())
        assertNull(DayLogs.forDay(state.dayLogs, today))
    }
}
