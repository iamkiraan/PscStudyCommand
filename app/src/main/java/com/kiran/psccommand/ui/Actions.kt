package com.kiran.psccommand.ui

import com.kiran.psccommand.core.zone
import com.kiran.psccommand.data.*
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** Saves a topic; completing it records the day and schedules its first revision. */
suspend fun Repo.setStatus(t: TopicRow, subject: String, intervals: List<Int>, before: Int) {
    dao.save(t)
    if (t.status != 2 || before == 2) return
    val today = LocalDate.now(zone).toEpochDay()
    dao.save(NoteRow(date = today, type = "done", subject = subject, topic = t.name, text = "Topic completed"))
    if (dao.revisions().first().none { it.done == null && it.subject == subject && it.topic == t.name })
        dao.save(RevisionRow(subject = subject, topic = t.name, due = today + intervals.first(), step = 0))
}
