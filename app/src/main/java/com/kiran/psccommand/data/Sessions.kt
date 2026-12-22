package com.kiran.psccommand.data

import android.content.Context
import com.kiran.psccommand.alarm.Scheduler
import com.kiran.psccommand.alarm.TimerService
import com.kiran.psccommand.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

const val COMPLETED = "Completed"
const val PARTIAL = "Partially completed"
const val MISSED = "Missed"
const val SKIPPED = "Skipped"

fun Slot.key() = "$blockDate|${start.toInstant().toEpochMilli()}|$subject"
private fun ZonedDateTime.ms() = toInstant().toEpochMilli()

/** Focused seconds and finished Pomodoros of the running session at [now]. */
fun progress(a: Active, plan: Plan, prefs: Prefs, now: Long): Pair<Long, Int> {
    if (a.free) {
        val paused = a.pausesAt(now).sumOf { it.last - it.first }
        val focused = freePhase(maxOf(0, now - a.start - paused) / 1000, prefs.pomodoro).focused
        return focused to (focused / (prefs.work * 60)).toInt()
    }
    val date = LocalDate.parse(a.key.substringBefore('|'))
    val slot = slotsOn(plan, date).firstOrNull { it.key() == a.key }
    val work = slot?.segments?.map { it.start.ms()..it.end.ms() }
        // The timetable was edited mid-session: count the session's own window.
        ?: listOf(a.start..a.end)
    val to = minOf(now, a.end)
    val pauses = a.pausesAt(now)
    val done = work.count { it.last <= to && it.last > a.start && focusedSeconds(listOf(it), a.start, to, pauses) >= (it.last - it.first) / 1000 * 9 / 10 }
    return focusedSeconds(work, a.start, to, pauses) to done
}

object Sessions {
    private val lock = Mutex()

    /** The scheduled slot that is running now or starts within ten minutes. */
    fun startable(plan: Plan, now: ZonedDateTime): Slot? {
        val today = now.toLocalDate()
        val all = slotsOn(plan, today.minusDays(1)) + slotsOn(plan, today)
        return all.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
            ?: all.firstOrNull { it.start.isAfter(now) && Duration.between(now, it.start).toMinutes() < 10 }
    }

    suspend fun start(c: Context): Boolean {
        val repo = Repo.get(c)
        finish(c)
        val plan = repo.plan()
        val slot = startable(plan, ZonedDateTime.now(zone)) ?: return false
        begin(c, Active(slot.key(), slot.subject, nextTopic(repo, slot.subject), System.currentTimeMillis(), slot.end.ms(), false))
        return true
    }

    /** A manual Pomodoro timer outside the timetable. */
    suspend fun startFree(c: Context, subject: String) {
        val repo = Repo.get(c)
        finish(c)
        val now = System.currentTimeMillis()
        begin(c, Active("free|$now", subject, nextTopic(repo, subject), now, now + 12 * 3_600_000L, true))
    }

    private suspend fun nextTopic(repo: Repo, subject: String): String {
        val id = repo.dao.subjects().first().firstOrNull { it.name == subject }?.id
        val topics = repo.dao.topics().first().filter { it.subjectId == id && it.status != 2 }
        return (topics.firstOrNull { it.status == 1 } ?: topics.firstOrNull())?.name.orEmpty()
    }

    private suspend fun begin(c: Context, a: Active) {
        Repo.get(c).prefs.update { it.copy(active = a) }
        TimerService.start(c)
        Scheduler.arm(c)
    }

    suspend fun setTopic(c: Context, topic: String) =
        Repo.get(c).prefs.update { p -> p.copy(active = p.active?.copy(topic = topic)) }

    suspend fun togglePause(c: Context) {
        val now = System.currentTimeMillis()
        Repo.get(c).prefs.update { p ->
            val a = p.active ?: return@update p
            val since = a.pausedAt
            p.copy(active = if (since == null) a.copy(pausedAt = now) else a.copy(pausedAt = null, pauses = a.pauses + listOf(since..now)))
        }
        TimerService.start(c)
        Scheduler.arm(c)
    }

    /** Saves the running session. A second run of the same slot adds to its record. */
    suspend fun finish(c: Context): SessionRow? = lock.withLock {
        val repo = Repo.get(c)
        val prefs = repo.prefs.get()
        val a = prefs.active ?: return@withLock null
        val plan = repo.plan()
        val now = System.currentTimeMillis()
        val (focused, pomodoros) = progress(a, plan, prefs, now)
        val date = if (a.free) Instant.ofEpochMilli(a.start).atZone(zone).toLocalDate() else LocalDate.parse(a.key.substringBefore('|'))
        val slot = if (a.free) null else slotsOn(plan, date).firstOrNull { it.key() == a.key }
        val planned = slot?.focusSeconds ?: if (a.free) prefs.work * 60L else (a.end - a.start) / 1000
        val old = repo.dao.session(a.key)
        val actual = (old?.actualSeconds ?: 0) + focused
        val status = when {
            actual >= planned * 9 / 10 -> COMPLETED
            actual >= 60 -> PARTIAL
            else -> SKIPPED
        }
        val row = SessionRow(
            old?.id ?: 0, a.key, date.toEpochDay(), a.subject, a.topic,
            slot?.start?.ms() ?: a.start, slot?.end?.ms() ?: minOf(now, a.end), planned, actual,
            (old?.pomodoros ?: 0) + pomodoros, status,
        )
        if (old == null) repo.dao.add(row) else repo.dao.update(row)
        repo.prefs.update { it.copy(active = null) }
        TimerService.stop(c)
        row
    }.also { if (it != null) Scheduler.arm(c) }

    suspend fun skip(c: Context, slot: Slot) {
        val s = slot.start.ms()
        Repo.get(c).dao.add(SessionRow(0, slot.key(), slot.blockDate.toEpochDay(), slot.subject, "", s, slot.end.ms(), slot.focusSeconds, 0, 0, SKIPPED))
    }

    /** Closes a session whose slot is over and records slots that passed without one. */
    suspend fun sweep(c: Context) {
        val repo = Repo.get(c)
        var prefs = repo.prefs.get()
        val now = System.currentTimeMillis()
        if (prefs.active?.let { now >= it.end } == true) {
            finish(c)
            prefs = repo.prefs.get()
        }
        if (prefs.since == 0L) return
        val plan = repo.plan()
        val today = LocalDate.now(zone)
        for (i in 7L downTo 0L) {
            for (slot in slotsOn(plan, today.minusDays(i))) {
                val end = slot.end.ms()
                if (end <= now && slot.start.ms() >= prefs.since && slot.key() != prefs.active?.key) {
                    repo.dao.add(SessionRow(0, slot.key(), slot.blockDate.toEpochDay(), slot.subject, "", slot.start.ms(), end, slot.focusSeconds, 0, 0, MISSED))
                }
            }
        }
    }

    /**
     * Run around every timetable change: record what already happened under the old timetable, then
     * stop the new one from being applied to the past.
     */
    suspend fun edit(c: Context, change: suspend () -> Unit) {
        sweep(c)
        change()
        Repo.get(c).prefs.update { it.copy(since = System.currentTimeMillis()) }
        Scheduler.arm(c)
    }
}
