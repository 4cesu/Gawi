package io.github.x4cesu.gawi.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Letters are days from Monday, 2026-11-30: x done, . nothing, s skipped. The last letter is today. */
class StreaksTest {
    private val first = LocalDate.of(2026, 11, 30)
    private fun day(index: Int) = first.plusDays(index.toLong())

    private fun history(days: String, plans: List<Plan> = listOf(Plan(first)), breaks: List<Break> = emptyList(), allowed: Int = 3, created: LocalDate = first): History {
        val marks = days.mapIndexedNotNull { i, c -> if (c == '.') null else day(i) to Mark(if (c == 'x') 1 else 0, c == 's') }.toMap()
        return History(created, plans, marks, breaks, allowed, day(days.lastIndex))
    }

    private fun assertProgress(streak: Int, best: Int, total: Int, missed: Int, history: History) =
        history.progress.let { assertEquals(listOf(streak, best, total, missed), listOf(it.streak, it.best, it.total, it.missed)) }

    @Test
    fun `a missed day adds nothing and does not reset`() = assertProgress(5, 5, 5, 0, history("xxx.xx"))

    @Test
    fun `two missed days in a row still wait, the third ends the streak`() {
        assertProgress(3, 3, 3, 2, history("xxx..."))
        assertProgress(0, 3, 3, 3, history("xxx...."))
        assertProgress(1, 3, 4, 0, history("xxx...x"))
    }

    @Test
    fun `today is not missed until it is over`() {
        assertProgress(3, 3, 3, 0, history("xxx."))
        assertEquals(DayState.OPEN, history("xxx.").stateOn(day(3)))
        assertProgress(0, 3, 3, 1, history("xxx..", allowed = 1))
        assertProgress(3, 3, 3, 0, history("xxx.", allowed = 1))
    }

    @Test
    fun `skipped and paused days never count as missed`() {
        assertProgress(2, 2, 2, 0, history("xsssssx"))
        assertProgress(2, 2, 2, 0, history("x.....x", breaks = listOf(Break(day(1), day(5)))))
        assertProgress(1, 1, 1, 0, history("x......", breaks = listOf(Break(day(1)))))
        assertEquals(DayState.PAUSED, history("x......", breaks = listOf(Break(day(1)))).stateOn(day(6)))
        // Done during a pause still counts.
        assertProgress(3, 3, 3, 0, history("x..x..x", breaks = listOf(Break(day(1), day(5)))))
    }

    @Test
    fun `days that are not planned do not matter, unless they are done`() {
        val weekdays = listOf(Plan(first, days = 0b0011111))
        assertProgress(6, 6, 6, 0, history("xxxxx..x", weekdays))
        assertProgress(6, 6, 6, 0, history("xxxxxx.", weekdays))
        assertEquals(DayState.FREE, history("xxxxx..", weekdays).stateOn(day(6)))
    }

    @Test
    fun `weekly habits count weeks, and this week is still open`() {
        val twice = listOf(Plan(first, perWeek = 2))
        assertProgress(2, 2, 5, 0, history("x..x..." + "xx.x..." + "...", twice))
        assertTrue(history("x..x...x", twice).progress.inWeeks)
        assertProgress(1, 1, 3, 1, history("xx....." + "x......" + ".", twice))
        assertProgress(3, 3, 6, 0, history("xx....." + "xx....." + "xx.", twice))
        // Once the number is reached, the other days are free.
        assertEquals(DayState.FREE, history("xx.", twice).stateOn(day(2)))
        assertEquals(DayState.OPEN, history("x..", twice).stateOn(day(2)))
        assertEquals(DayState.FREE, history("x..", twice).stateOn(day(1)))
    }

    @Test
    fun `a week too short to reach the number is not missed`() {
        val four = listOf(Plan(first, perWeek = 4))
        assertProgress(0, 0, 0, 0, history("........", four, created = day(5)))
        assertProgress(0, 0, 1, 0, history("x.......", four, breaks = listOf(Break(day(2), day(6)))))
    }

    @Test
    fun `a changed plan does not change earlier days`() {
        val plans = listOf(Plan(first, days = 0b0000001), Plan(day(7)))
        val history = history("x......" + "xx.", plans)
        assertProgress(3, 3, 3, 0, history)
        assertEquals(DayState.FREE, history.stateOn(day(1)))
        // A higher goal does not take back what was done.
        val counted = History(first, listOf(Plan(first, target = 5), Plan(day(1), target = 10)), mapOf(first to Mark(5), day(1) to Mark(5)), emptyList(), 3, day(2))
        assertTrue(counted.isDone(first))
        assertEquals(DayState.MISSED, counted.stateOn(day(1)))
    }

    @Test
    fun `from daily to weekly, earlier weeks are judged as weeks`() {
        val history = history("xxxxxxx" + "xx.....", listOf(Plan(first), Plan(day(7), perWeek = 2)))
        assertProgress(2, 2, 9, 0, history)
        assertProgress(9, 9, 9, 0, history("xx....." + "xxxxxxx" + ".", listOf(Plan(first, perWeek = 2), Plan(day(7)))))
    }

    @Test
    fun `changing how often keeps the best streak and still sees missed weeks`() {
        // Monday to Friday, all kept. Six times a week from now on must not undo that.
        val weekdays = listOf(Plan(first, days = 0b0011111), Plan(day(14), perWeek = 6))
        assertProgress(2, 2, 10, 0, history("xxxxx.." + "xxxxx.." + ".", weekdays))
        // Three weeks were missed before the change to every day, so that streak is over.
        val weekly = listOf(Plan(first, perWeek = 1), Plan(day(28)))
        assertProgress(1, 1, 2, 0, history("x......" + "......." + "......." + "......." + "x", weekly))
        assertProgress(3, 3, 3, 0, history("x......" + "......." + "x......" + "......." + "x", weekly))
    }

    @Test
    fun `filling in an early day does not make the days after it missed`() {
        val history = History(day(5), listOf(Plan(day(5), target = 2)), mapOf(day(0) to Mark(2), day(2) to Mark(1), day(5) to Mark(2)), emptyList(), 3, day(5))
        assertProgress(2, 2, 2, 0, history)
        assertEquals(DayState.FREE, history.stateOn(day(2)))
    }

    @Test
    fun `days filled in from before the habit count, and future marks do not`() {
        val history = History(day(3), listOf(Plan(day(3))), mapOf(day(1) to Mark(1), day(2) to Mark(1), day(9) to Mark(1)), emptyList(), 3, day(3))
        assertProgress(2, 2, 2, 0, history)
        assertEquals(day(1), history.start)
        assertEquals(DayState.FREE, history.stateOn(first))
        assertFalse(history.isDone(day(4)))
    }

    @Test
    fun `a week starts on Monday, also around new year`() {
        assertEquals(LocalDate.of(2026, 12, 28), monday(LocalDate.of(2027, 1, 3)))
        assertEquals(7, weekOf(LocalDate.of(2027, 1, 1)).distinct().size)
    }
}
