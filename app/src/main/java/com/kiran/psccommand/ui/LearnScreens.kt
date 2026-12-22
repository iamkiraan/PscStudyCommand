package com.kiran.psccommand.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.kiran.psccommand.alarm.Scheduler
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import java.time.LocalDate

private val ratings = listOf("1 Don't understand", "2 Poor", "3 Average", "4 Good", "5 Excellent")
private val modes = listOf("Active recall", "Feynman explanation", "End of block review", "Practice", "Concept connection")

@Composable
fun CoachScreen(s: AppState, vm: AppViewModel, arg: String, back: () -> Unit) {
    var subject by remember(arg) { mutableStateOf(arg.substringBefore('|')) }
    var topic by remember(arg) { mutableStateOf(arg.substringAfter('|', "")) }
    var mode by remember { mutableStateOf(modes[0]) }
    var rating by remember { mutableIntStateOf(3) }
    val fields = remember(mode, subject, topic) { mutableStateListOf("", "", "", "") }
    var saved by remember(mode, subject, topic) { mutableStateOf(false) }
    val today = LocalDate.now(zone).toEpochDay()
    val id = s.subjects.firstOrNull { it.name == subject }?.id
    val topics = s.topics.filter { it.subjectId == id }

    Page("Learning coach", back) {
        Picker("Subject", subject, s.subjects.map { it.name }) { subject = it; topic = "" }
        if (topics.isNotEmpty()) Picker("Topic", topic, topics.map { it.name }) { topic = it }
        else Field("Topic", topic, { topic = it })
        Picker("Method", mode, modes) { mode = it }

        fun note(type: String, text: String) = vm.act {
            dao.save(NoteRow(date = today, type = type, subject = subject, topic = topic, text = text, confidence = rating))
            topics.firstOrNull { it.name == topic }?.let { dao.save(it.copy(confidence = rating, status = maxOf(it.status, 1))) }
        }

        @Composable
        fun answer(i: Int, label: String) = Field(label, fields[i], { fields[i] = it; saved = false }, lines = 3)

        val ready = subject.isNotEmpty() && fields.any { it.isNotBlank() }
        when (mode) {
            modes[0] -> { Note("Close your notes first."); answer(0, "What did you learn?") }
            modes[1] -> answer(0, "Explain this topic as if teaching someone who knows nothing about it.")
            modes[2] -> {
                answer(0, "What did I complete?"); answer(1, "What did I not understand?")
                answer(2, "What should I revise?")
            }
            modes[3] -> {
                Field("MCQs attempted", fields[0], { fields[0] = it; saved = false }, number = true)
                Field("MCQs correct", fields[1], { fields[1] = it; saved = false }, number = true)
                Field("Subjective questions done", fields[2], { fields[2] = it; saved = false }, number = true)
                answer(3, "Questions to revise")
            }
            else -> {
                Note(related[subject]?.let { "Link this to ${it.joinToString(" or ")}." } ?: "Link this to another subject you know.")
                answer(0, "How are they connected?")
            }
        }
        if (mode != modes[3]) Picker("How confident am I?", ratings[rating - 1], ratings) { rating = ratings.indexOf(it) + 1 }

        val attempted = fields[0].toIntOrNull() ?: 0
        val correct = fields[1].toIntOrNull() ?: 0
        val valid = ready && (mode != modes[3] || (correct in 0..attempted))
        Wide(if (saved) "Saved" else "Save", valid && !saved) {
            when (mode) {
                modes[0] -> note("recall", fields[0])
                modes[1] -> note("feynman", fields[0])
                modes[2] -> note("review", "Completed: ${fields[0]}\nNot understood: ${fields[1]}\nTo revise: ${fields[2]}")
                modes[3] -> vm.act {
                    dao.save(PracticeRow(date = today, subject = subject, attempted = attempted, correct = correct,
                        subjective = fields[2].toIntOrNull() ?: 0, toRevise = fields[3]))
                }
                else -> note("connection", fields[0])
            }
            saved = true
        }
        if (mode == modes[3] && correct > attempted) Text("Correct cannot be more than attempted.", color = Red)
        if (mode == modes[3]) s.practice.filter { it.subject == subject }.take(10).forEach {
            Note("${dayText(it.date)}: ${it.correct}/${it.attempted} correct, ${it.attempted - it.correct} wrong, ${it.subjective} subjective. ${it.toRevise}")
        }

        val open = topics.firstOrNull { it.name == topic && it.status != 2 }
        if (open != null) Link("Mark topic complete and schedule revision") {
            vm.act { c -> setStatus(open.copy(status = 2, confidence = rating), subject, s.prefs.intervals, open.status); Scheduler.arm(c) }
        }
    }
}

@Composable
fun RevisionScreen(s: AppState, vm: AppViewModel, back: () -> Unit) {
    val today = LocalDate.now(zone).toEpochDay()
    var subject by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    Page("Revision center", back) {
        val open = s.revisions.filter { it.done == null }
        val due = open.filter { it.due <= today }
        Heading("Due now")
        if (due.isEmpty()) PscCard { Note("Nothing due. Completing a topic schedules its revisions.") }
        due.forEach { r ->
            PscCard {
                Text(r.topic, style = MaterialTheme.typography.titleMedium)
                Note("${r.subject} · round ${r.step + 1} of ${s.prefs.intervals.size}")
                Note("Recall it without notes, then choose honestly.")
                listOf(Recall.REMEMBERED to "Remembered", Recall.PARTIAL to "Partially remembered", Recall.FORGOT to "Forgot").forEach { (result, label) ->
                    Link(label) {
                        vm.act { c ->
                            dao.save(r.copy(done = today, result = label))
                            nextRevision(r.step, result, s.prefs.intervals, LocalDate.ofEpochDay(today))?.let { (step, date) ->
                                dao.save(RevisionRow(subject = r.subject, topic = r.topic, due = date.toEpochDay(), step = step))
                            }
                            Scheduler.arm(c)
                        }
                    }
                }
            }
        }
        Heading("Coming up")
        open.filter { it.due > today }.take(20).forEach { Note("${dayText(it.due)} · ${it.subject}: ${it.topic}") }
        Heading("Add something to revise")
        Picker("Subject", subject, s.subjects.map { it.name }) { subject = it }
        Field("Topic", topic, { topic = it })
        Wide("Schedule", subject.isNotEmpty() && topic.isNotBlank()) {
            val row = RevisionRow(subject = subject, topic = topic.trim(), due = today + s.prefs.intervals.first(), step = 0)
            vm.act { c -> dao.save(row); Scheduler.arm(c) }
            topic = ""
        }
    }
}
