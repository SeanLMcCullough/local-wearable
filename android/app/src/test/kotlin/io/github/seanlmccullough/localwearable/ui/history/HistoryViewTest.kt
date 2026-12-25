package io.github.seanlmccullough.localwearable.ui.history

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryViewTest {
    private val today = LocalDate.of(2026, 12, 25)

    @Test
    fun `the latest period ends today`() {
        assertEquals(today, lastDay(HistoryView(Span.WEEK), today))
    }

    @Test
    fun `a chosen day stays in view when the span changes`() {
        val day = LocalDate.of(2026, 12, 10)
        assertEquals(day, lastDay(HistoryView(Span.DAY, day), today))
        val week = lastDay(HistoryView(Span.WEEK, day), today)
        assertEquals(LocalDate.of(2026, 12, 11), week)
        assert(day in week.minusDays(6)..week)
        val month = lastDay(HistoryView(Span.MONTH, day), today)
        assert(day in month.minusDays(29)..month)
        assertEquals(today, month, "the month around it is the latest")
        assertEquals(day, lastDay(HistoryView(Span.DAY, day), today), "and the day is kept")
    }
}
