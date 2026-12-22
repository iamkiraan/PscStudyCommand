package com.kiran.psccommand.core

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.*
import java.time.DayOfWeek.*

class TimetableTest {
    private fun check(name: String, ok: Boolean) = assertTrue(name, ok)

    @Test
    fun timetable() {
    val plan = defaultPlan()
    val sun = LocalDate.of(2026, 12, 27)
    fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(NPT)

    check("Nepal offset is +05:45", at(sun, 12).offset == ZoneOffset.ofHoursMinutes(5, 45))

    val night = current(plan, at(sun.plusDays(1), 1))
    check("Monday 1 AM belongs to Sunday's block", night?.blockDate == sun)
    check("Monday 9 PM block ends Tuesday 3 AM",
        schedule(plan, sun.plusDays(1), sun.plusDays(1)).last().end == at(sun.plusDays(2), 3))

    val first = schedule(plan, sun, sun).take(4)
    check("3:00-3:25 study, 3:25-3:30 break, 3:30-3:55 study",
        first[0].end == at(sun, 3, 25) && first[1].kind == Kind.BREAK &&
        first[1].end == at(sun, 3, 30) && first[2].end == at(sun, 3, 55))

    var tiled = true
    var longest = 0L
    for (d in 0L..6L) {
        val date = sun.plusDays(d)
        for (b in plan.blocks.filter { it.day == date.dayOfWeek }) {
            val s = segments(b, date, plan.subjects.getValue(b.day), plan.pomodoro)
            tiled = tiled && s.sumOf { it.minutes } == (b.end - b.start).toLong() &&
                s.zipWithNext().all { it.first.end == it.second.start }
            var run = 0L
            for (x in s) { run = if (x.kind == Kind.STUDY) run + x.minutes else 0; longest = maxOf(longest, run) }
        }
    }
    check("segments fill every block with no gaps", tiled)
    check("never more than 25 minutes of work without a break", longest == 25L)

    val six = segments(plan.blocks[0], sun, plan.subjects.getValue(SUNDAY), plan.pomodoro)
    check("topics change at 5:00 and 7:00",
        six.filter { it.kind == Kind.STUDY }.groupBy { it.subject }.values.map { it.first().start }
            .drop(1).zip(listOf(at(sun, 5), at(sun, 7))).all { (a, b) -> !a.isBefore(b) && a.isBefore(b.plusMinutes(21)) })
    check("long break after 4th cycle", six.filter { it.kind == Kind.BREAK }[3].minutes == 20L)

    check("default plan has no overlaps", overlaps(plan.blocks).isEmpty())
    val wed = Block(WEDNESDAY, 2 * 60, 5 * 60)
    check("Wednesday 2 AM clashes with Tuesday night", overlaps(plan.blocks + wed).single().second == wed)
    check("clashing blocks are not armed", wed !in armable(plan.blocks + wed) &&
        armable(plan.blocks + wed).size == plan.blocks.size - 1)
    check("Sunday night into Monday is checked across the week end",
        overlaps(plan.blocks + Block(MONDAY, 60, 120)).size == 1)

    val warn = sleepWarnings(plan.blocks)
    check("sleep warning on Sunday and Thursday only", warn.map { it.day }.toSet() == setOf(THURSDAY, SUNDAY))
    check("they schedule 19 hours", warn.all { it.scheduledMinutes == 19 * 60 })

    check("Wednesday daytime is empty", current(plan, at(sun.plusDays(3), 12)) == null)
    check("next after Wednesday noon is Thursday 3 AM", next(plan, at(sun.plusDays(3), 12))?.start == at(sun.plusDays(4), 3))
    check("Saturday has no sessions", plan.blocks.none { it.day == SATURDAY })

        val block = currentBlock(plan, at(sun.plusDays(1), 1))
        check("current block is Sunday night", block.first().start == at(sun, 21) && block.last().end == at(sun.plusDays(1), 3))
        check("no current block on a break", currentBlock(plan, at(sun, 9, 30)).isEmpty())
    }
}
