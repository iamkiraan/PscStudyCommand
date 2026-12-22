package com.kiran.psccommand.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class StudyTest {
    private val plan = defaultPlan()
    private val sun = LocalDate.of(2026, 12, 27)
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(NPT)
    private fun ms(h: Int, m: Int = 0) = at(sun, h, m).toInstant().toEpochMilli()

    @Test
    fun slotsAreOnePerSubjectPerBlock() {
        val s = slotsOn(plan, sun)
        assertEquals(12, s.size)
        assertEquals(at(sun, 3), s[0].start)
        assertTrue(s[0].focusSeconds < 2 * 3600)
    }

    @Test
    fun alarmsAreUniqueAndTyped() {
        val wake = mapOf(DayOfWeek.SUNDAY to 180)
        val e = events(plan, wake, at(sun, 2), at(sun, 9))
        assertEquals(e.size, e.map { it.atMillis }.distinct().size)
        assertEquals(AlarmType.WAKE, e[0].type)
        assertEquals("Electronics", e[0].subject)
        assertEquals(AlarmType.BREAK, e[1].type)
        assertEquals(AlarmType.RESUME, e[2].type)
        assertTrue(e.any { it.type == AlarmType.TOPIC && it.subject == "Digital Design" })
        assertEquals(AlarmType.FINISH, e.last().type)
    }

    @Test
    fun oneOffBlocksRingAndClashingBlocksDoNot() {
        val wed = sun.plusDays(3)
        val extra = plan.copy(extras = listOf(Extra(wed, 720, 750, "Electronics")))
        assertEquals(3, events(extra, emptyMap(), at(wed, 11), at(wed, 13)).size)
        val clash = plan.copy(blocks = plan.blocks + Block(DayOfWeek.WEDNESDAY, 120, 300))
        assertTrue(events(clash, emptyMap(), at(wed, 3, 30), at(wed, 6)).isEmpty())
    }

    @Test
    fun pausesAndBreaksDoNotCount() {
        val work = listOf(ms(3)..ms(3, 25), ms(3, 30)..ms(3, 55))
        assertEquals(50 * 60L, focusedSeconds(work, ms(3), ms(4), emptyList()))
        assertEquals(35 * 60L, focusedSeconds(work, ms(3), ms(4), listOf(ms(3, 20)..ms(3, 40))))
        assertEquals(0L, focusedSeconds(work, ms(3, 25), ms(3, 30), emptyList()))
    }

    @Test
    fun freeTimerTakesALongBreakAfterFour() {
        val p = Pomodoro()
        assertEquals(Kind.STUDY, freePhase(0, p).kind)
        assertEquals(Kind.BREAK, freePhase(25 * 60, p).kind)
        val fourth = freePhase((4 * 25 + 3 * 5) * 60L, p)
        assertEquals(20 * 60L, fourth.remaining)
        assertEquals(100 * 60L, fourth.focused)
    }

    @Test
    fun forgettingBringsRevisionForward() {
        val i = listOf(1, 3, 7, 14)
        assertEquals(3 to sun.plusDays(7), nextRevision(2, Recall.REMEMBERED, i, sun))
        assertEquals(0 to sun.plusDays(1), nextRevision(3, Recall.FORGOT, i, sun))
        assertNull(nextRevision(3, Recall.REMEMBERED, i, sun))
    }

    @Test
    fun scoreNeverInvents() {
        assertNull(disciplineScore(0, 0, 0, 3600, 0, 0, 0))
        assertEquals(100, disciplineScore(2, 2, 3600, 3600, 3, 1, 0))
        assertEquals(0, disciplineScore(0, 2, 0, 3600, 0, 0, 1))
    }
}
