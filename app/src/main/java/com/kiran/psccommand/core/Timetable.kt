package com.kiran.psccommand.core

import java.time.*
import java.time.DayOfWeek.*

/** Nepal time, UTC+05:45. */
val NPT: ZoneId = ZoneId.of("Asia/Kathmandu")

/** The zone the timetable is read in; Nepal unless changed in settings. */
@Volatile var zone: ZoneId = NPT

private const val DAY = 24 * 60
private const val WEEK = 7 * DAY

/**
 * A study block. Times are minutes from 00:00 of [day]; an [end] past 1440 runs into the next date,
 * so Sunday 21:00 to Monday 03:00 is start=1260, end=1620.
 */
data class Block(val day: DayOfWeek, val start: Int, val end: Int, val alarm: Boolean = true, val pomodoro: Pomodoro? = null) {
    init {
        require(start in 0 until DAY) { "start must be within the day" }
        require(end > start && end - start <= DAY) { "block must last between 1 minute and 24 hours" }
    }
}

/** [weight] allows a custom split; equal weights give equal shares. */
data class Subject(val name: String, val weight: Int = 1) {
    init { require(weight > 0) }
}

data class Pomodoro(val work: Int = 25, val rest: Int = 5, val longRest: Int = 20, val every: Int = 4) {
    init { require(work > 0 && rest >= 0 && longRest >= 0 && every > 0) }
}

data class Plan(
    val blocks: List<Block>,
    val subjects: Map<DayOfWeek, List<Subject>>,
    val pomodoro: Pomodoro = Pomodoro(),
    val extras: List<Extra> = emptyList(),
)

/** A one-off block, used to reschedule a missed session. It never changes the weekly timetable. */
data class Extra(val date: LocalDate, val start: Int, val end: Int, val subject: String, val alarm: Boolean = true)

fun blocksOn(plan: Plan, date: LocalDate): List<List<Segment>> =
    plan.blocks.filter { it.day == date.dayOfWeek }.map {
        segments(it, date, plan.subjects[date.dayOfWeek].orEmpty(), it.pomodoro ?: plan.pomodoro)
    } + plan.extras.filter { it.date == date }.map {
        segments(Block(date.dayOfWeek, it.start, it.end, it.alarm), date, listOf(Subject(it.subject)), plan.pomodoro)
    }

enum class Kind { STUDY, BREAK }

/** [blockDate] is the date the block began, which is the day an overnight segment counts toward. */
data class Segment(
    val start: ZonedDateTime,
    val end: ZonedDateTime,
    val kind: Kind,
    val subject: String?,
    val blockDate: LocalDate,
    val alarm: Boolean,
) {
    val minutes: Long get() = Duration.between(start, end).toMinutes()
}

/**
 * Splits one block into study and break segments. The Pomodoro cycle runs across the whole block;
 * a topic change splits a work period in two without restarting it, so nobody studies longer than
 * one work period without a break. Subject shares are shares of the block's clock time.
 */
fun segments(block: Block, date: LocalDate, subjects: List<Subject>, p: Pomodoro): List<Segment> {
    require(date.dayOfWeek == block.day)
    val length = block.end - block.start
    val total = subjects.sumOf { it.weight }
    // Cumulative boundaries, so rounding never loses or adds a minute.
    var acc = 0
    val bounds = subjects.map { acc += it.weight; length * acc / total }

    fun at(offset: Int) = date.atStartOfDay(zone).plusMinutes((block.start + offset).toLong())
    val out = mutableListOf<Segment>()
    var t = 0
    var cycle = 0
    var worked = 0
    while (t < length) {
        val i = bounds.indexOfFirst { t < it }
        val boundary = if (i < 0) length else bounds[i]
        val stop = minOf(t + p.work - worked, boundary)
        out += Segment(at(t), at(stop), Kind.STUDY, subjects.getOrNull(i)?.name, date, block.alarm)
        worked += stop - t
        t = stop
        if (worked == p.work && t < length) {
            worked = 0
            val rest = if (++cycle % p.every == 0) p.longRest else p.rest
            val restEnd = minOf(t + rest, length)
            if (restEnd > t) out += Segment(at(t), at(restEnd), Kind.BREAK, null, date, block.alarm)
            t = restEnd
        }
    }
    return out
}

/** All segments for blocks that begin on [from] through [to], inclusive. */
fun schedule(plan: Plan, from: LocalDate, to: LocalDate): List<Segment> =
    generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }
        .flatMap { blocksOn(plan, it).flatten() }.sortedBy { it.start.toInstant() }.toList()

/** The segment running at [now], including one from a block that began yesterday. */
fun current(plan: Plan, now: ZonedDateTime): Segment? {
    val today = now.withZoneSameInstant(zone).toLocalDate()
    return schedule(plan, today.minusDays(1), today)
        .firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
}

fun next(plan: Plan, now: ZonedDateTime): Segment? {
    val today = now.withZoneSameInstant(zone).toLocalDate()
    return schedule(plan, today.minusDays(1), today.plusDays(7)).firstOrNull { it.start.isAfter(now) }
}

private val Block.weekStart get() = (day.value - 1) * DAY + start
private val Block.weekEnd get() = (day.value - 1) * DAY + end

/** Pairs of blocks that overlap, including across midnight and across the end of the week. */
fun overlaps(blocks: List<Block>): List<Pair<Block, Block>> = buildList {
    for (i in blocks.indices) for (j in i + 1 until blocks.size) {
        val a = blocks[i]
        val b = blocks[j]
        val hit = listOf(-WEEK, 0, WEEK).any { a.weekStart < b.weekEnd + it && b.weekStart + it < a.weekEnd }
        if (hit) add(a to b)
    }
}

/** Alarms may only be armed for blocks that conflict with nothing. */
fun armable(blocks: List<Block>): List<Block> {
    val bad = overlaps(blocks).flatMap { listOf(it.first, it.second) }.toSet()
    return blocks.filter { it.alarm && it !in bad }
}

data class SleepWarning(val day: DayOfWeek, val scheduledMinutes: Int, val longestGapMinutes: Int)

/**
 * Looks at the 24 hours from each day's first block. Warns if there is no uninterrupted gap of
 * [minSleep] minutes between blocks. It never edits the plan.
 */
fun sleepWarnings(blocks: List<Block>, minSleep: Int = 6 * 60): List<SleepWarning> =
    blocks.groupBy { it.day }.toSortedMap().mapNotNull { (day, own) ->
        val from = own.minOf { it.weekStart }
        val to = from + DAY
        val busy = blocks.flatMap { b -> listOf(-WEEK, 0, WEEK).map { b.weekStart + it to b.weekEnd + it } }
            .map { maxOf(it.first, from) to minOf(it.second, to) }
            .filter { it.first < it.second }
            .sortedBy { it.first }
        var free = from
        var gap = 0
        var scheduled = 0
        for ((s, e) in busy) {
            gap = maxOf(gap, s - free)
            scheduled += maxOf(0, e - maxOf(s, free))
            free = maxOf(free, e)
        }
        gap = maxOf(gap, to - free)
        if (gap < minSleep) SleepWarning(day, scheduled, gap) else null
    }

private fun hm(h: Int, m: Int = 0) = h * 60 + m

/** The default week from the brief. Wednesday has no blocks until times are chosen. */
fun defaultPlan(): Plan {
    fun full(d: DayOfWeek) = listOf(
        Block(d, hm(3), hm(9)), Block(d, hm(10, 30), hm(15)),
        Block(d, hm(16), hm(18, 30)), Block(d, hm(21), hm(27)),
    )
    fun late(d: DayOfWeek) = listOf(
        Block(d, hm(11, 30), hm(15)), Block(d, hm(16), hm(18, 30)), Block(d, hm(21), hm(27)),
    )
    fun s(vararg names: String) = names.map { Subject(it) }
    return Plan(
        blocks = full(SUNDAY) + late(MONDAY) + late(TUESDAY) + full(THURSDAY) + late(FRIDAY),
        subjects = mapOf(
            SUNDAY to s("Electronics", "Digital Design", "Principles of Electronic Communication"),
            MONDAY to s("Compiler Design", "Data Structures and Algorithms", "Computer Graphics"),
            TUESDAY to s("Computer Organization and Architecture", "Database Management System", "Theory of Computation"),
            WEDNESDAY to s("Artificial Intelligence", "Operating System", "General Knowledge"),
            THURSDAY to s("General Knowledge", "Object-Oriented Programming", "Computer Networks"),
            FRIDAY to s("Software Engineering Fundamentals", "Emerging Technologies", "IQ and Reasoning"),
        ),
    )
}

/** Every segment of the block running at [now], or an empty list between blocks. */
fun currentBlock(plan: Plan, now: ZonedDateTime): List<Segment> {
    val today = now.withZoneSameInstant(zone).toLocalDate()
    return listOf(today.minusDays(1), today).flatMap { blocksOn(plan, it) }
        .firstOrNull { !now.isBefore(it.first().start) && now.isBefore(it.last().end) }.orEmpty()
}
