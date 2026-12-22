package com.kiran.psccommand.data

import android.content.Context
import com.kiran.psccommand.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*

private val subjectNames = listOf(
    "Electronics", "Digital Design", "Principles of Electronic Communication", "Compiler Design",
    "Data Structures and Algorithms", "Computer Graphics", "Computer Organization and Architecture",
    "Database Management System", "Theory of Computation", "Artificial Intelligence", "Operating System",
    "General Knowledge", "Object-Oriented Programming", "Computer Networks", "Software Engineering Fundamentals",
    "Emerging Technologies", "IQ and Reasoning",
)
private val networkTopics = listOf(
    "Introduction to Networking", "OSI and TCP/IP", "Network Devices", "IP Addressing and Subnetting",
    "Routing Protocols", "Network Security",
)

class Repo private constructor(context: Context) {
    val dao = Db.get(context).dao()
    val prefs = PrefsStore(context)
    private val lock = Mutex()

    /** Preloads the subjects and weekly timetable on first run. */
    suspend fun seed() = lock.withLock {
        if (dao.subjects().first().isNotEmpty()) return@withLock
        val ids = subjectNames.mapIndexed { i, n -> n to dao.save(SubjectRow(name = n, position = i)) }.toMap()
        networkTopics.forEachIndexed { i, n ->
            dao.save(TopicRow(subjectId = ids.getValue("Computer Networks"), name = n, position = i))
        }
        resetTimetable()
        prefs.update { if (it.since == 0L) it.copy(since = System.currentTimeMillis()) else it }
    }

    /** Restores the default week. History is not touched. */
    suspend fun resetTimetable() {
        dao.clearBlocks()
        dao.clearDaySubjects()
        val plan = defaultPlan()
        plan.blocks.forEach { dao.save(BlockRow(day = it.day.value, start = it.start, end = it.end)) }
        val ids = dao.subjects().first().associate { it.name to it.id }
        plan.subjects.forEach { (day, list) ->
            list.forEachIndexed { i, s ->
                ids[s.name]?.let { dao.save(DaySubjectRow(day = day.value, subjectId = it, position = i)) }
            }
        }
    }

    suspend fun plan(): Plan = buildPlan(
        dao.blocks().first(), dao.extras().first(), dao.subjects().first(), dao.daySubjects().first(), prefs.get(),
    )

    companion object {
        @Volatile private var instance: Repo? = null
        fun get(c: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(c.applicationContext).also { instance = it }
        }
    }
}

fun buildPlan(
    blocks: List<BlockRow>, extras: List<ExtraRow>, subjects: List<SubjectRow>,
    daySubjects: List<DaySubjectRow>, prefs: Prefs,
): Plan {
    zone = runCatching { ZoneId.of(prefs.zone) }.getOrDefault(NPT)
    val names = subjects.associate { it.id to it.name }
    return Plan(
        blocks.map {
            val own = if (it.work > 0) Pomodoro(it.work, it.rest, prefs.longRest, prefs.every) else null
            Block(DayOfWeek.of(it.day), it.start, it.end, it.alarm, own)
        },
        daySubjects.sortedBy { it.position }.groupBy { DayOfWeek.of(it.day) }.mapValues { (_, rows) ->
            rows.mapNotNull { r -> names[r.subjectId]?.let { Subject(it, maxOf(1, r.weight)) } }
        },
        prefs.pomodoro,
        extras.map { Extra(LocalDate.ofEpochDay(it.date), it.start, it.end, it.subject) },
    )
}
