package com.kiran.psccommand.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kiran.psccommand.data.*

private val statuses = listOf("Not started", "In progress", "Completed")

/** Subjects that share ideas, used to prompt connections between them. */
val related = mapOf(
    "Operating System" to listOf("Database Management System", "Computer Organization and Architecture"),
    "Database Management System" to listOf("Operating System", "Data Structures and Algorithms"),
    "Computer Organization and Architecture" to listOf("Operating System", "Digital Design"),
    "Digital Design" to listOf("Electronics", "Computer Organization and Architecture"),
    "Electronics" to listOf("Digital Design", "Principles of Electronic Communication"),
    "Principles of Electronic Communication" to listOf("Electronics", "Computer Networks"),
    "Computer Networks" to listOf("Operating System", "Principles of Electronic Communication"),
    "Compiler Design" to listOf("Theory of Computation", "Data Structures and Algorithms"),
    "Theory of Computation" to listOf("Compiler Design"),
    "Data Structures and Algorithms" to listOf("Compiler Design", "Artificial Intelligence"),
    "Object-Oriented Programming" to listOf("Software Engineering Fundamentals"),
    "Software Engineering Fundamentals" to listOf("Object-Oriented Programming"),
    "Artificial Intelligence" to listOf("Data Structures and Algorithms", "Emerging Technologies"),
)

@Composable
fun SubjectsScreen(s: AppState, vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Page("Subjects", back) {
        s.subjects.forEachIndexed { i, sub ->
            val topics = s.topics.filter { it.subjectId == sub.id }
            val done = topics.count { it.status == 2 }
            PscCard {
                Text(sub.name, style = MaterialTheme.typography.titleMedium)
                Meter("$done of ${topics.size} topics", if (topics.isEmpty()) 0f else done.toFloat() / topics.size,
                    if (topics.isEmpty()) "" else "${done * 100 / topics.size}%", Green)
                Row {
                    TextButton({ go("subject:${sub.id}") }) { Text("Open") }
                    TextButton({
                        val o = s.subjects[i - 1]
                        vm.act { dao.save(sub.copy(position = o.position)); dao.save(o.copy(position = sub.position)) }
                    }, enabled = i > 0) { Text("Move up") }
                }
            }
        }
        Wide("Add subject") { adding = true }
    }
    if (adding) Prompt("New subject", "", { adding = false }) { name ->
        if (s.subjects.none { it.name.equals(name, true) })
            vm.act { dao.save(SubjectRow(name = name, position = (s.subjects.maxOfOrNull { it.position } ?: -1) + 1)) }
    }
}

@Composable
fun SubjectScreen(s: AppState, vm: AppViewModel, id: Long, go: (String) -> Unit, back: () -> Unit) {
    val sub = s.subjects.firstOrNull { it.id == id } ?: return Page("Subject not found", back) {}
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    /** null is closed; otherwise the parent of the topic being added (0 for a top level topic). */
    var addingUnder by remember { mutableStateOf<Long?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    val topics = s.topics.filter { it.subjectId == id }

    Page(sub.name, back) {
        related[sub.name]?.let { Note("Connects with: ${it.joinToString()}") }
        val own = s.sessions.filter { it.subject == sub.name }
        Note("Studied ${hours(own.sumOf { it.actualSeconds } / 60)} across ${own.count { it.actualSeconds > 0 }} sessions")
        if (topics.isEmpty()) PscCard { Note("No topics yet. Add the ones from your syllabus.") }

        fun children(parent: Long?) = topics.filter { it.parentId == parent }
        (children(null).flatMap { listOf(it) + children(it.id) }).forEach { t ->
            PscCard(if (t.parentId != null) Modifier.padding(start = 24.dp) else Modifier) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                Note(statuses[t.status] + (if (t.confidence > 0) " · confidence ${t.confidence}/5" else "") +
                    (if (t.difficulty > 0) " · difficulty ${t.difficulty}/5" else ""))
                TextButton({ open = if (open == t.id) null else t.id }) { Text(if (open == t.id) "Close" else "Details") }
                if (open == t.id) TopicDetail(s, vm, sub.name, t, go) { addingUnder = t.id }
            }
        }
        Wide("Add topic") { addingUnder = 0 }
        Link("Rename subject") { renaming = true }
        Link("Delete subject") { deleting = true }
    }

    addingUnder?.let { parent ->
        Prompt(if (parent == 0L) "New topic" else "New subtopic", "", { addingUnder = null }) { name ->
            vm.act { dao.save(TopicRow(subjectId = id, parentId = parent.takeIf { it != 0L }, name = name, position = (topics.maxOfOrNull { it.position } ?: -1) + 1)) }
        }
    }
    if (renaming) Prompt("Rename subject", sub.name, { renaming = false }) { name ->
        if (s.subjects.none { it.id != id && it.name.equals(name, true) }) vm.timetable { dao.save(sub.copy(name = name)) }
    }
    if (deleting) Confirm("Delete ${sub.name}?", "Its topics are removed and it leaves the timetable. Past sessions stay in history.", "Delete", { deleting = false }) {
        back()
        vm.timetable { dao.deleteTopicsOf(id); dao.unassign(id); dao.delete(sub) }
    }
}

@Composable
private fun TopicDetail(s: AppState, vm: AppViewModel, subject: String, t: TopicRow, go: (String) -> Unit, addSub: () -> Unit) {
    var notes by remember(t.id) { mutableStateOf(t.notes) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Picker("Status", statuses[t.status], statuses) { pick -> vm.act { c -> setStatus(t.copy(status = statuses.indexOf(pick)), subject, s.prefs.intervals, t.status) } }
    Stepper("Difficulty", t.difficulty, 0..5) { v -> vm.act { dao.save(t.copy(difficulty = v)) } }
    Stepper("Confidence", t.confidence, 0..5) { v -> vm.act { dao.save(t.copy(confidence = v)) } }
    Field("Notes", notes, { notes = it }, lines = 3)
    TextButton({ vm.act { dao.save(t.copy(notes = notes)) } }, enabled = notes != t.notes) { Text("Save notes") }
    TextButton({ go("coach:$subject|${t.name}") }) { Text("Explain or recall this topic") }
    val revisions = s.revisions.filter { it.subject == subject && it.topic == t.name }
    revisions.forEach { Note(if (it.done == null) "Revision due ${dayText(it.due)}" else "Revised ${dayText(it.done)}: ${it.result.lowercase()}") }
    s.notes.filter { it.subject == subject && it.topic == t.name && it.type != "done" }.forEach { Note("${dayText(it.date)} · ${it.type}: ${it.text}") }
    Row {
        if (t.parentId == null) TextButton(addSub) { Text("Add subtopic") }
        TextButton({ renaming = true }) { Text("Rename") }
        TextButton({ deleting = true }) { Text("Delete") }
    }
    val siblings = s.topics.filter { it.subjectId == t.subjectId && it.parentId == t.parentId }
    val i = siblings.indexOfFirst { it.id == t.id }
    if (i > 0) TextButton({
        val o = siblings[i - 1]
        vm.act { dao.save(t.copy(position = o.position)); dao.save(o.copy(position = t.position)) }
    }) { Text("Move up") }
    if (renaming) Prompt("Rename topic", t.name, { renaming = false }) { name -> vm.act { dao.save(t.copy(name = name)) } }
    if (deleting) Confirm("Delete ${t.name}?", "Subtopics are deleted too.", "Delete", { deleting = false }) {
        vm.act { dao.deleteSubtopics(t.id); dao.delete(t) }
    }
}
