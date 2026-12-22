package com.kiran.psccommand.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.kiran.psccommand.MainActivity
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

const val EXTRA_TYPE = "type"
const val EXTRA_SUBJECT = "subject"
const val EXTRA_AT = "at"
const val EXTRA_SNOOZES = "snoozes"

/** Alarm types beyond the timetable ones in core. */
const val MOCK = "MOCK"
const val TIMER_WORK = "TIMER_WORK"
const val TIMER_BREAK = "TIMER_BREAK"
const val TEST = "TEST"

fun alarmTitle(type: String, subject: String?): String = when (type) {
    "WAKE" -> "Wake up" + (subject?.let { ", then study $it" } ?: "")
    "STUDY" -> "Time to study ${subject.orEmpty()}"
    "TOPIC" -> "Next topic: ${subject.orEmpty()}"
    "RESUME" -> "Break over: ${subject.orEmpty()}"
    "BREAK" -> "Take a break"
    "FINISH" -> "Study block finished"
    "REVISION" -> "Revision is due"
    MOCK -> "Full mock exam time"
    TIMER_WORK -> "Break over, focus again"
    TIMER_BREAK -> "Pomodoro done, take a break"
    else -> "Test alarm"
}

object Scheduler {
    private const val SLOTS = 5
    private const val BASE = 100
    private const val TIMER = 200
    private const val SNOOZE = 300
    private const val TEST_CODE = 400
    private val lock = Mutex()

    fun canExact(c: Context) = Build.VERSION.SDK_INT < 31 ||
        c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun pending(c: Context, code: Int, intent: Intent = Intent(c, AlarmReceiver::class.java)) =
        PendingIntent.getBroadcast(c, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun set(c: Context, code: Int, at: Long, type: String, subject: String?, snoozes: Int = 0): Boolean {
        if (!canExact(c)) return false
        val intent = Intent(c, AlarmReceiver::class.java).putExtra(EXTRA_TYPE, type)
            .putExtra(EXTRA_SUBJECT, subject).putExtra(EXTRA_AT, at).putExtra(EXTRA_SNOOZES, snoozes)
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return runCatching {
            c.getSystemService(AlarmManager::class.java)
                .setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pending(c, code, intent))
        }.isSuccess
    }

    fun snooze(c: Context, minutes: Int, type: String, subject: String?, snoozes: Int) =
        set(c, SNOOZE, System.currentTimeMillis() + minutes * 60_000L, type, subject, snoozes)

    fun test(c: Context) = set(c, TEST_CODE, System.currentTimeMillis() + 10_000, TEST, null)

    private fun armedPrefs(c: Context) = c.getSharedPreferences("armed", Context.MODE_PRIVATE)

    /** Called by the receiver so that a delivered alarm is not later reported as missed. */
    fun delivered(c: Context, at: Long) {
        val p = armedPrefs(c)
        val left = p.getStringSet("list", emptySet())!!.filterNot { it.substringBefore('|') == at.toString() }
        p.edit().putStringSet("list", left.toSet()).commit()
    }

    /** Upcoming alarms, soonest first. */
    suspend fun upcoming(c: Context, limit: Int = SLOTS): List<Pair<Long, String>> {
        val repo = Repo.get(c)
        val prefs = repo.prefs.get()
        if (!prefs.alarmsOn) return emptyList()
        val plan = repo.plan()
        val now = ZonedDateTime.now(zone)
        val until = now.plusDays(8)
        val wake = DayOfWeek.entries.mapNotNull { d -> prefs.wake.getOrNull(d.value - 1)?.takeIf { it >= 0 }?.let { d to it } }.toMap()
        val list = events(plan, wake, now, until).map { Triple(it.atMillis, it.type.name, it.subject) }.toMutableList()
        val revisions = repo.dao.revisions().first().filter { it.done == null }
        for (i in 0L..7L) {
            val date = now.toLocalDate().plusDays(i)
            fun at(minute: Int) = date.atStartOfDay(zone).plusMinutes(minute.toLong())
            val revise = at(prefs.revisionMinute)
            if (revise.isAfter(now) && revisions.any { it.due <= date.toEpochDay() })
                list += Triple(revise.toInstant().toEpochMilli(), AlarmType.REVISION.name, null)
            val mock = at(prefs.mockMinute)
            if (date.dayOfWeek == DayOfWeek.SATURDAY && mock.isAfter(now))
                list += Triple(mock.toInstant().toEpochMilli(), MOCK, null)
        }
        return list.sortedBy { it.first }.distinctBy { it.first }.take(limit)
            .map { it.first to "${it.second}|${it.third.orEmpty()}" }
    }

    /** Cancels and re-creates every alarm, so edits never leave old or duplicate alarms behind. */
    suspend fun arm(c: Context) = lock.withLock {
        val manager = c.getSystemService(AlarmManager::class.java)
        val repo = Repo.get(c)
        val store = armedPrefs(c)
        val now = System.currentTimeMillis()

        // Anything that should have rung more than two minutes ago and never arrived was missed.
        val old = store.getStringSet("list", emptySet())!!
        old.filter { it.substringBefore('|').toLong() < now - 120_000 }.forEach {
            val (at, type, subject) = it.split("|", limit = 3)
            repo.dao.save(AlarmLogRow(at = at.toLong(), title = alarmTitle(type, subject.ifEmpty { null }), outcome = "Missed"))
        }

        (BASE until BASE + SLOTS).forEach { manager.cancel(pending(c, it)) }
        manager.cancel(pending(c, TIMER))
        val armed = mutableSetOf<String>()
        // Keep anything due within the last two minutes: it may still be on its way.
        armed += old.filter { it.substringBefore('|').toLong() in (now - 120_000)..now }
        upcoming(c).forEachIndexed { i, (at, info) ->
            val (type, subject) = info.split("|", limit = 2)
            if (set(c, BASE + i, at, type, subject.ifEmpty { null })) armed += "$at|$info"
        }

        val prefs = repo.prefs.get()
        val a = prefs.active
        if (a != null && a.free && a.pausedAt == null && prefs.alarmsOn) {
            val paused = a.pauses.sumOf { it.last - it.first }
            val phase = freePhase((now - a.start - paused) / 1000, prefs.pomodoro)
            val type = if (phase.kind == Kind.STUDY) TIMER_BREAK else TIMER_WORK
            set(c, TIMER, now + phase.remaining * 1000, type, a.subject)
        }
        store.edit().putStringSet("list", armed).commit()
        Unit
    }
}
