package com.kiran.psccommand.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import java.time.Instant
import java.time.LocalDate

private fun startText(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { "${it.format(dateFormat)}, ${it.format(timeFormat)}" }

@Composable
fun ProgressScreen(s: AppState, vm: AppViewModel, go: (String) -> Unit) {
    val today = LocalDate.now(zone)
    val days = (6L downTo 0L).map { today.minusDays(it) }
    val from = days.first().toEpochDay()
    val recent = s.sessions.filter { it.date >= from }
    var reschedule by remember { mutableStateOf<SessionRow?>(null) }

    Page("Progress") {
        val planned = days.map { d -> slotsOn(s.plan, d).sumOf { it.focusSeconds } / 3600f }
        val actual = days.map { s.focusedOn(it.toEpochDay()) / 3600f }
        PscCard {
            Text("Last 7 days", style = MaterialTheme.typography.titleMedium)
            Note("Planned (purple) and focused (blue) hours. Planned follows the current timetable.")
            BarChart(days.mapIndexed { i, d -> d.dayOfWeek.label() to listOf(planned[i], actual[i]) }, listOf(Purple, Blue), "Planned and focused hours per day")
            Note(days.indices.joinToString("\n") { "${days[it].dayOfWeek.label()}: %.1f of %.1f h".format(actual[it], planned[it]) })
        }
        val done = recent.count { it.status == COMPLETED }
        PscCard {
            Note("Pomodoros ${recent.sumOf { it.pomodoros }} · sessions completed $done of ${recent.size} · missed ${recent.count { it.status == MISSED }}")
            Note("Topics completed ${s.notes.count { it.type == "done" && it.date >= from }}")
            val revised = s.revisions.filter { (it.done ?: 0) >= from }
            Note("Revisions ${revised.size}: ${revised.count { it.result == "Remembered" }} remembered, ${revised.count { it.result == "Forgot" }} forgot")
            Note("Days studied this week: ${days.count { s.focusedOn(it.toEpochDay()) > 0 }} of 7")
        }
        val bySubject = s.subjects.map { sub -> sub.name to recent.filter { it.subject == sub.name }.sumOf { it.actualSeconds } }
        val top = bySubject.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
        Heading("Hours by subject")
        if (bySubject.all { it.second == 0L }) Note("No study time recorded this week.")
        bySubject.filter { it.second > 0 }.sortedByDescending { it.second }.forEach { (name, sec) -> Meter(name, sec.toFloat() / top, hours(sec / 60)) }
        Heading("Least studied")
        Note(bySubject.sortedBy { it.second }.take(5).joinToString("\n") { "${it.first}: ${hours(it.second / 60)}" })

        Link("Daily closing report") { go("report") }
        Link("Search history") { go("search") }
        Link("Subjects and topic completion") { go("subjects") }

        Heading("Session history")
        if (s.sessions.isEmpty()) PscCard { Note("Start a session and it will appear here.") }
        s.sessions.take(30).forEach { x ->
            PscCard {
                Text(x.subject + if (x.topic.isNotEmpty()) " · ${x.topic}" else "")
                Note(startText(x.plannedStart))
                Text("${x.status} · ${hours(x.actualSeconds / 60)} of ${hours(x.plannedSeconds / 60)}",
                    color = when (x.status) { COMPLETED -> Green; MISSED -> Red; else -> Amber })
                if (x.status != COMPLETED) TextButton({ reschedule = x }) { Text("Reschedule") }
            }
        }
    }
    reschedule?.let { RescheduleDialog(it, s, vm) { reschedule = null } }
}

@Composable
private fun RescheduleDialog(x: SessionRow, s: AppState, vm: AppViewModel, close: () -> Unit) {
    val now = java.time.ZonedDateTime.now(zone)
    var offset by remember { mutableIntStateOf(0) }
    var start by remember { mutableIntStateOf((now.hour + 1) % 24 * 60) }
    val minutes = maxOf(25, ((x.plannedSeconds - x.actualSeconds) / 60).toInt())
    var length by remember { mutableIntStateOf(minutes.coerceAtMost(240)) }
    val date = now.toLocalDate().plusDays(offset.toLong())
    val from = date.atStartOfDay(zone).plusMinutes(start.toLong())
    val to = from.plusMinutes(length.toLong())
    val clash = schedule(s.plan, date.minusDays(1), date.plusDays(1)).any { it.start.isBefore(to) && from.isBefore(it.end) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Reschedule ${x.subject}") },
        text = {
            androidx.compose.foundation.layout.Column {
                Stepper("Day", offset, 0..6, 1, { if (it == 0) "Today" else date.dayOfWeek.label() }) { offset = it }
                TimeButton("Start", start) { start = it }
                Stepper("Minutes", length, 25..240, 5) { length = it }
                if (clash) Text("That time already has a block.", color = Red)
                else if (!from.isAfter(now)) Text("Choose a time in the future.", color = Red)
                Note("This adds a one-off block. Your weekly timetable is unchanged.")
            }
        },
        confirmButton = {
            TextButton({
                vm.act { c ->
                    dao.save(ExtraRow(date = date.toEpochDay(), start = start, end = start + length, subject = x.subject))
                    com.kiran.psccommand.alarm.Scheduler.arm(c)
                }
                close()
            }, enabled = !clash && from.isAfter(now)) { Text("Add") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
fun ReportScreen(s: AppState, vm: AppViewModel, back: () -> Unit) {
    val now = java.time.ZonedDateTime.now(zone)
    // Until the night block ends, the report is still about the previous day.
    var date by remember { mutableStateOf(now.minusHours(4).toLocalDate()) }
    val day = date.toEpochDay()
    val own = s.sessions.filter { it.date == day }
    val answers = remember(date) { mutableStateListOf("", "", "") }
    var followed by remember(date) { mutableStateOf("") }
    var daily by remember(date) { mutableStateOf("") }

    Page("Daily closing report", back) {
        Stepper("Day", (date.toEpochDay() - now.toLocalDate().toEpochDay()).toInt(), -30..0, 1, { date.format(dateFormat) }) {
            date = now.toLocalDate().plusDays(it.toLong())
        }
        PscCard {
            Text("Focused ${hours(s.focusedOn(day) / 60)}", style = MaterialTheme.typography.headlineSmall)
            Note("Planned ${hours(slotsOn(s.plan, date).sumOf { it.focusSeconds } / 60)}")
            Note("Pomodoros ${own.sumOf { it.pomodoros }} · topics ${s.topicsDoneOn(day)}")
            Note("Missed sessions ${own.count { it.status == MISSED }}")
            Note("Discipline score ${s.score(date)?.toString() ?: "not enough data"}")
        }
        PscCard {
            Text("Tomorrow's preparation")
            val tomorrow = slotsOn(s.plan, date.plusDays(1))
            Note(tomorrow.map { it.subject }.distinct().joinToString().ifEmpty { "No subject sessions." })
            tomorrow.firstOrNull()?.let { Note("First session ${it.start.format(timeFormat)}") }
            Note("Revisions due by then: ${s.revisions.count { it.done == null && it.due <= day + 1 }}")
        }
        val written = s.notes.filter { it.date == day && it.type in listOf("report", "daily") }
        written.forEach { PscCard { Note(it.text) } }
        Field("What did I learn today?", answers[0], { answers[0] = it }, lines = 2)
        Field("What was difficult?", answers[1], { answers[1] = it }, lines = 2)
        Field("What should I revise?", answers[2], { answers[2] = it }, lines = 2)
        Picker("Did I follow my timetable?", followed, listOf("Yes", "Partly", "No")) { followed = it }
        Wide("Save report", answers.any { it.isNotBlank() } || followed.isNotEmpty()) {
            val text = "Learned: ${answers[0]}\nDifficult: ${answers[1]}\nRevise: ${answers[2]}\nFollowed timetable: $followed"
            vm.act { dao.save(NoteRow(date = day, type = "report", text = text)) }
            answers.indices.forEach { answers[it] = "" }
            followed = ""
        }
        Field("Daily note", daily, { daily = it }, lines = 2)
        Wide("Save note", daily.isNotBlank()) {
            val text = daily
            vm.act { dao.save(NoteRow(date = day, type = "daily", text = text)) }
            daily = ""
        }
    }
}

@Composable
fun SearchScreen(s: AppState, back: () -> Unit) {
    var query by remember { mutableStateOf("") }
    Page("Search history", back) {
        Field("Subject, topic or words", query, { query = it })
        val q = query.trim()
        if (q.length < 2) Note("Type at least two letters.")
        else {
            val results = s.sessions.filter { "${it.subject} ${it.topic}".contains(q, true) }
                .map { it.date to "${it.subject} ${it.topic}: ${it.status}, ${hours(it.actualSeconds / 60)}" } +
                s.notes.filter { "${it.subject} ${it.topic} ${it.text}".contains(q, true) }.map { it.date to "${it.type}: ${it.subject} ${it.topic}\n${it.text}" } +
                s.revisions.filter { "${it.subject} ${it.topic}".contains(q, true) }.map { (it.done ?: it.due) to "Revision: ${it.subject} ${it.topic} ${it.result}" }
            if (results.isEmpty()) Note("Nothing found.")
            results.sortedByDescending { it.first }.take(100).forEach { (day, text) -> PscCard { Note(dayText(day)); Text(text) } }
        }
    }
}
