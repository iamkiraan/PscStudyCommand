package com.kiran.psccommand.core

import java.time.*
import java.time.DayOfWeek

/** One subject's share of one block: what a session is recorded against. */
data class Slot(val subject: String, val blockDate: LocalDate, val segments: List<Segment>) {
    val start get() = segments.first().start
    val end get() = segments.last().end
    val focusSeconds get() = segments.sumOf { it.minutes } * 60
}

fun slots(block: List<Segment>): List<Slot> {
    val out = mutableListOf<MutableList<Segment>>()
    for (s in block) if (s.kind == Kind.STUDY && s.subject != null) {
        if (out.lastOrNull()?.last()?.subject == s.subject) out.last() += s else out += mutableListOf(s)
    }
    return out.map { Slot(it[0].subject!!, it[0].blockDate, it) }
}

fun slotsOn(plan: Plan, date: LocalDate): List<Slot> =
    blocksOn(plan, date).flatMap(::slots).sortedBy { it.start.toInstant() }

/** Order is the priority when two alarms fall on the same minute. */
enum class AlarmType { WAKE, STUDY, TOPIC, RESUME, BREAK, FINISH, REVISION }

data class Event(val atMillis: Long, val type: AlarmType, val subject: String?)

/**
 * Every alarm after [from] up to [until]: at most one per instant, and none for weekly blocks that
 * overlap another block (the person has to resolve those first).
 */
fun events(plan: Plan, wake: Map<DayOfWeek, Int>, from: ZonedDateTime, until: ZonedDateTime): List<Event> {
    val clash = overlaps(plan.blocks).flatMap { listOf(it.first, it.second) }.toSet()
    val safe = plan.copy(blocks = plan.blocks.filter { it !in clash })
    val first = from.withZoneSameInstant(zone).toLocalDate().minusDays(1)
    val last = until.withZoneSameInstant(zone).toLocalDate()
    val out = mutableListOf<Event>()
    fun add(at: ZonedDateTime, type: AlarmType, subject: String?) {
        if (at.isAfter(from) && !at.isAfter(until)) out += Event(at.toInstant().toEpochMilli(), type, subject)
    }
    generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.forEach { date ->
        wake[date.dayOfWeek]?.let { add(date.atStartOfDay(zone).plusMinutes(it.toLong()), AlarmType.WAKE, null) }
        for (block in blocksOn(safe, date)) {
            if (!block.first().alarm) continue
            var studied: String? = null
            block.forEachIndexed { i, s ->
                val after = block.getOrNull(i - 1)?.kind
                if (s.kind == Kind.BREAK) add(s.start, AlarmType.BREAK, null)
                else {
                    when {
                        i == 0 -> add(s.start, AlarmType.STUDY, s.subject)
                        s.subject != studied -> add(s.start, AlarmType.TOPIC, s.subject)
                        after == Kind.BREAK -> add(s.start, AlarmType.RESUME, s.subject)
                    }
                    studied = s.subject
                }
            }
            add(block.last().end, AlarmType.FINISH, null)
        }
    }
    return out.groupBy { it.atMillis }.toSortedMap().values.map { same ->
        val best = same.minBy { it.type.ordinal }
        best.copy(subject = same.firstNotNullOfOrNull { it.subject })
    }
}

/** Seconds of [work] inside [from]..[to] that were not paused. All values are epoch milliseconds. */
fun focusedSeconds(work: List<LongRange>, from: Long, to: Long, pauses: List<LongRange>): Long =
    work.sumOf { w ->
        val s = maxOf(w.first, from)
        val e = minOf(w.last, to)
        if (e <= s) 0L else e - s - pauses.sumOf { p -> maxOf(0L, minOf(p.last, e) - maxOf(p.first, s)) }
    } / 1000

data class Phase(val kind: Kind, val remaining: Long, val cycle: Int, val focused: Long, val length: Long)

/** Free Pomodoro timer: where we are after [active] seconds of unpaused time. */
fun freePhase(active: Long, p: Pomodoro): Phase {
    var t = active
    var focused = 0L
    var cycle = 1
    while (true) {
        val work = p.work * 60L
        if (t < work) return Phase(Kind.STUDY, work - t, (cycle - 1) % p.every + 1, focused + t, work)
        t -= work
        focused += work
        val rest = (if (cycle % p.every == 0) p.longRest else p.rest) * 60L
        if (t < rest) return Phase(Kind.BREAK, rest - t, (cycle - 1) % p.every + 1, focused, rest)
        t -= rest
        cycle++
    }
}

enum class Recall { REMEMBERED, PARTIAL, FORGOT }

/** The next revision step and due date, or null once the last interval has been remembered. */
fun nextRevision(step: Int, result: Recall, intervals: List<Int>, today: LocalDate): Pair<Int, LocalDate>? {
    val next = when (result) {
        Recall.REMEMBERED -> step + 1
        Recall.PARTIAL -> step
        Recall.FORGOT -> 0
    }
    if (next >= intervals.size) return null
    val days = when (result) {
        Recall.FORGOT -> 1
        Recall.PARTIAL -> maxOf(1, intervals[next] / 2)
        Recall.REMEMBERED -> maxOf(1, intervals[next] - intervals[step.coerceIn(0, intervals.lastIndex)])
    }
    return next to today.plusDays(days.toLong())
}

/**
 * 0 to 100 from completed sessions (40), focused time (30), topics (15) and revisions (15).
 * Parts with nothing to measure are left out; null when there is nothing at all.
 */
fun disciplineScore(
    completed: Int, sessions: Int, focused: Long, target: Long,
    topics: Int, revisionsDone: Int, revisionsDue: Int,
): Int? {
    val parts = mutableListOf<Pair<Double, Int>>()
    if (sessions > 0) parts += completed.toDouble() / sessions to 40
    if (target > 0 && (sessions > 0 || focused > 0)) parts += minOf(1.0, focused.toDouble() / target) to 30
    if (sessions > 0) parts += minOf(1.0, topics / 3.0) to 15
    if (revisionsDone + revisionsDue > 0) parts += revisionsDone.toDouble() / (revisionsDone + revisionsDue) to 15
    if (parts.isEmpty()) return null
    return Math.round(parts.sumOf { it.first * it.second } * 100 / parts.sumOf { it.second }).toInt()
}
