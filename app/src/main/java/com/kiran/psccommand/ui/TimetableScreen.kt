package com.kiran.psccommand.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import java.time.DayOfWeek.SATURDAY
import java.time.LocalDate
import java.time.format.TextStyle

private const val DAY_MINUTES = 24 * 60

private fun BlockRow.core() = Block(java.time.DayOfWeek.of(day), start, end, alarm)
private fun span(start: Int, end: Int) = "${clock(start)} – ${clock(end)}" + if (end > DAY_MINUTES) " (next day)" else ""

/** A coloured band for breaks and sleep, so they look different from study cards. */
@Composable
private fun Band(text: String, color: androidx.compose.ui.graphics.Color) =
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(14.dp), color = color)
    }

@Composable
fun TimetableScreen(s: AppState, vm: AppViewModel, go: (String) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(week.indexOf(LocalDate.now(zone).dayOfWeek)) }
    val day = week[selected]
    var editing by remember { mutableStateOf<BlockRow?>(null) }
    var reset by remember { mutableStateOf(false) }
    val blocks = s.blocks.filter { it.day == day.value }.sortedBy { it.start }

    Page("Weekly timetable") {
        ScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp) {
            week.forEachIndexed { i, d -> Tab(i == selected, { selected = i }, text = { Text(d.label()) }) }
        }
        overlaps(s.plan.blocks).forEach { (a, b) ->
            PscCard {
                Text("Overlap: resolve this", color = Red)
                Text("${a.day.label()} ${span(a.start, a.end)} and ${b.day.label()} ${span(b.start, b.end)}. Neither block will ring until one is changed.")
            }
        }
        sleepWarnings(s.plan.blocks).firstOrNull { it.day == day }?.let {
            PscCard {
                Text("Sleep warning", color = Amber)
                Text("In the 24 hours from your first block, ${hours(it.scheduledMinutes.toLong())} are scheduled and the longest gap is ${hours(it.longestGapMinutes.toLong())}. Consider shortening the night block.")
            }
        }
        val wake = s.prefs.wake[day.value - 1]
        if (wake >= 0) Band("Wake up at ${clock(wake)}", Purple)

        if (blocks.isEmpty()) PscCard {
            Note(if (day == SATURDAY) "No automatic subject sessions: freshen up, sit the mock, analyse it and plan next week." else "Study times are not decided yet. Add a block when you have them.")
        }
        if (day == SATURDAY) Link("Open mock exam") { go("mock") }

        blocks.forEachIndexed { i, b ->
            PscCard {
                Text(span(b.start, b.end), color = Blue, style = MaterialTheme.typography.titleMedium)
                val block = segments(b.core(), LocalDate.now(zone).let { it.plusDays(((b.day - it.dayOfWeek.value + 7) % 7).toLong()) },
                    s.plan.subjects[day].orEmpty(), if (b.work > 0) Pomodoro(b.work, b.rest, s.prefs.longRest, s.prefs.every) else s.prefs.pomodoro)
                slots(block).forEach { Note("${it.subject}: ${it.start.format(timeFormat)} – ${it.end.format(timeFormat)}, ${hours(it.focusSeconds / 60)} focus") }
                if (b.work > 0) Note("Pomodoro ${b.work}/${b.rest} for this block")
                Toggle("Alarm", b.alarm) { on -> vm.timetable { dao.save(b.copy(alarm = on)) } }
                TextButton({ editing = b }) { Text("Edit or reschedule") }
            }
            blocks.getOrNull(i + 1)?.let { n -> if (n.start > b.end) Band("Break ${clock(b.end)} – ${clock(n.start)}", Green) }
        }
        val last = blocks.lastOrNull()
        if (last != null && last.end > DAY_MINUTES) Band("Sleep after ${clock(last.end)}", Purple)
        s.extras.filter { LocalDate.ofEpochDay(it.date).dayOfWeek == day && it.date >= LocalDate.now(zone).toEpochDay() }.forEach { x ->
            PscCard {
                Text("One-off: ${x.subject}")
                Note("${dayText(x.date)}, ${span(x.start, x.end)}")
                TextButton({ vm.timetable { dao.delete(x) } }) { Text("Remove") }
            }
        }

        Wide("Add study block") { editing = BlockRow(day = day.value, start = 12 * 60, end = 14 * 60) }

        Heading("Subjects on ${day.label(TextStyle.FULL)}")
        Note("Block time is split by share. Equal numbers mean equal time.")
        val own = s.daySubjects.filter { it.day == day.value }.sortedBy { it.position }
        own.forEachIndexed { i, row ->
            val name = s.subjects.firstOrNull { it.id == row.subjectId }?.name ?: return@forEachIndexed
            PscCard {
                Text(name)
                Stepper("Share", row.weight, 1..9) { w -> vm.timetable { dao.save(row.copy(weight = w)) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({
                        val other = own[i - 1]
                        vm.timetable { dao.save(row.copy(position = other.position)); dao.save(other.copy(position = row.position)) }
                    }, enabled = i > 0) { Text("Move up") }
                    TextButton({ vm.timetable { dao.delete(row) } }) { Text("Remove") }
                }
            }
        }
        Picker("Add subject", "", s.subjects.filter { sub -> own.none { it.subjectId == sub.id } }.map { it.name }) { name ->
            val id = s.subjects.first { it.name == name }.id
            vm.timetable { dao.save(DaySubjectRow(day = day.value, subjectId = id, position = (own.maxOfOrNull { it.position } ?: -1) + 1)) }
        }
        Heading("More")
        Link("Manage subjects and topics") { go("subjects") }
        Link("Reset to the default week") { reset = true }
    }

    editing?.let { b -> BlockDialog(b, s, vm) { editing = null } }
    if (reset) Confirm("Reset timetable?", "Your blocks and daily subjects return to the default. History is kept.", "Reset", { reset = false }) {
        vm.timetable { resetTimetable() }
    }
}

@Composable
private fun BlockDialog(original: BlockRow, s: AppState, vm: AppViewModel, close: () -> Unit) {
    var start by remember { mutableIntStateOf(original.start) }
    var end by remember { mutableIntStateOf(original.end % DAY_MINUTES) }
    var work by remember { mutableIntStateOf(original.work) }
    var rest by remember { mutableIntStateOf(if (original.work > 0) original.rest else s.prefs.rest) }
    // An end at or before the start belongs to the next day.
    val row = original.copy(start = start, end = if (end > start) end else end + DAY_MINUTES, work = work, rest = rest)
    val clash = overlaps(s.blocks.filter { it.id != original.id }.map { it.core() } + row.core())
        .firstOrNull { it.second == row.core() || it.first == row.core() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (original.id == 0L) "New block" else "Edit block") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeButton("Start", start) { start = it }
                TimeButton("End", end) { end = it }
                Note("Lasts ${hours((row.end - row.start).toLong())}" + if (row.end > DAY_MINUTES) ", ending next day" else "")
                Toggle("Own Pomodoro for this block", work > 0) { work = if (it) s.prefs.work else 0 }
                if (work > 0) {
                    Stepper("Work minutes", work, 5..90, 5) { work = it }
                    Stepper("Break minutes", rest, 1..30) { rest = it }
                }
                clash?.let { (a, b) ->
                    val other = if (a == row.core()) b else a
                    Text("Overlaps ${other.day.label(TextStyle.FULL)} ${span(other.start, other.end)}. Change the times to save.", color = Red)
                }
            }
        },
        confirmButton = { TextButton({ vm.timetable { dao.save(row) }; close() }, enabled = clash == null) { Text("Save") } },
        dismissButton = {
            Row {
                if (original.id != 0L) TextButton({ vm.timetable { dao.delete(original) }; close() }) { Text("Delete") }
                TextButton(close) { Text("Cancel") }
            }
        },
    )
}
