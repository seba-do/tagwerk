package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.WrapUp
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class WrapUpDayTest {
    private val day = LocalDate.of(2026, 12, 15)

    @Test
    fun `abends zaehlt der aktuelle Tag`() {
        assertEquals(day, WrapUp.reviewDay(day.atTime(20, 0)))
        assertEquals(day, WrapUp.reviewDay(day.atTime(23, 59)))
    }

    @Test
    fun `nach Mitternacht bis vier Uhr zaehlt der Vortag`() {
        val next = day.plusDays(1)
        assertEquals(day, WrapUp.reviewDay(next.atStartOfDay()))
        assertEquals(day, WrapUp.reviewDay(LocalDateTime.of(next, java.time.LocalTime.of(3, 59))))
        assertEquals(next, WrapUp.reviewDay(next.atTime(WrapUp.NIGHT_CUTOFF_HOUR, 0)))
    }
}
