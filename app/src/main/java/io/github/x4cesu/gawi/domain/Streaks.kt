package io.github.x4cesu.gawi.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

const val EVERY_DAY = 0b1111111

/** How a habit is planned from [since] on. A changed plan never changes how earlier days count. */
data class Plan(
    val since: LocalDate,
    /** One bit per weekday, Monday first. Not used when [perWeek] is set. */
    val days: Int = EVERY_DAY,
    /** Any this many days in a week, Monday to Sunday. Zero means [days] decides. */
    val perWeek: Int = 0,
    /** From this amount on, a day is done. One for a simple yes or no. */
    val target: Int = 1,
) {
    fun isOn(day: LocalDate) = perWeek == 0 && days and dayBit(day.dayOfWeek) != 0
}

fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

data class Mark(val amount: Int = 0, val skipped: Boolean = false)

/** Both days are part of the pause. Without [until] it is still going on. */
data class Break(val from: LocalDate, val until: LocalDate? = null) {
    operator fun contains(day: LocalDate) = day >= from && (until == null || day <= until)
}

enum class DayState(val word: String) {
    DONE("done"), MISSED("missed"), SKIPPED("skipped"), PAUSED("paused"),
    /** Planned today and not done yet. */
    OPEN("not done yet"),
    /** Nothing was planned. */
    FREE("not planned"),
}

class Progress(val streak: Int, val best: Int, val total: Int, val missed: Int, val inWeeks: Boolean)

/** Everything that can be worked out from the marks of one habit. Has no clock of its own. */
class History(
    created: LocalDate,
    plans: List<Plan>,
    private val marks: Map<LocalDate, Mark>,
    private val breaks: List<Break>,
    /** The streak ends when this many planned days, or weeks, are missed in a row. */
    private val allowed: Int,
    val today: LocalDate,
) {
    private val plans = plans.sortedBy { it.since }
    private val created = minOf(created, today)

    /** Days filled in from before the habit was made count when they are done, and are never missed. */
    val start: LocalDate = (marks.keys.filter { it <= today && isDone(it) } + this.created).min()

    /** The first plan also covers the days before it. */
    fun planOn(day: LocalDate): Plan = plans.lastOrNull { it.since <= day } ?: plans.first()

    fun isDone(day: LocalDate): Boolean = marks[day]?.let { !it.skipped && it.amount >= planOn(day).target } == true

    fun isPaused(day: LocalDate): Boolean = breaks.any { day in it }

    fun amountOn(day: LocalDate): Int = marks[day]?.amount ?: 0

    private fun doneInWeek(day: LocalDate): Int = weekOf(day).count(::isDone)

    fun stateOn(day: LocalDate): DayState {
        val plan = planOn(day)
        return when {
            isDone(day) -> DayState.DONE
            isPaused(day) -> DayState.PAUSED
            marks[day]?.skipped == true -> DayState.SKIPPED
            day < created || day > today -> DayState.FREE
            plan.perWeek > 0 -> if (day == today && doneInWeek(day) < plan.perWeek) DayState.OPEN else DayState.FREE
            !plan.isOn(day) -> DayState.FREE
            day == today -> DayState.OPEN
            else -> DayState.MISSED
        }
    }

    val progress: Progress by lazy {
        val inWeeks = planOn(today).perWeek > 0
        val steps = if (inWeeks) weeks() else days()
        var streak = 0
        var best = 0
        var missed = 0
        steps.forEach { kept ->
            if (kept) {
                streak++
                missed = 0
                best = maxOf(best, streak)
            } else {
                missed++
                if (missed >= allowed) streak = 0
            }
        }
        Progress(streak, best, marks.keys.count { it <= today && isDone(it) }, missed, inWeeks)
    }

    /** True for a kept day, false for a missed one. Days that do not count are left out. */
    private fun days(): Sequence<Boolean> = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= today }.mapNotNull {
        when (stateOn(it)) {
            DayState.DONE -> true
            DayState.MISSED -> false
            // From a time with a weekly plan: a missed week is one miss, at its end.
            else -> if (it.dayOfWeek == DayOfWeek.SUNDAY && planOn(it).perWeek > 0 && isWeekKept(it) == false) false else null
        }
    }

    private fun weeks(): Sequence<Boolean> = generateSequence(monday(start)) { it.plusWeeks(1) }.takeWhile { it <= today }.mapNotNull(::isWeekKept)

    /** Null when the week does not count. */
    private fun isWeekKept(day: LocalDate): Boolean? {
        val week = weekOf(day)
        val plan = planOn(week.last())
        // A week from before the weekly plan never needs more days than were planned then.
        val need = if (plan.perWeek > 0) plan.perWeek else minOf(plan.days.countOneBits(), planOn(today).perWeek)
        val possible = week.count { isDone(it) || it >= created && !isPaused(it) && marks[it]?.skipped != true }
        return when {
            week.count(::isDone) >= need -> true
            // The week is not over, or was too short to reach the number.
            week.last() >= today || possible < need -> null
            else -> false
        }
    }
}

fun monday(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun weekOf(day: LocalDate): List<LocalDate> = monday(day).let { first -> List(7) { first.plusDays(it.toLong()) } }
