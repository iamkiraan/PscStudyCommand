package com.kiran.psccommand.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.kiran.psccommand.alarm.Scheduler
import com.kiran.psccommand.alarm.TimerService
import com.kiran.psccommand.data.Backup
import com.kiran.psccommand.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PomodoroSettings(p: Prefs, vm: AppViewModel) {
    fun save(change: (Prefs) -> Prefs) = vm.timetable { prefs.update(change) }
    Stepper("Work minutes", p.work, 5..90, 5) { v -> save { it.copy(work = v) } }
    Stepper("Break minutes", p.rest, 1..30) { v -> save { it.copy(rest = v) } }
    Stepper("Long break minutes", p.longRest, 5..45, 5) { v -> save { it.copy(longRest = v) } }
    Stepper("Long break after", p.every, 2..8, 1, { "$it cycles" }) { v -> save { it.copy(every = v) } }
}

@Composable
fun ZonePicker(s: AppState, vm: AppViewModel) {
    val zones = listOf("Asia/Kathmandu", "Asia/Kolkata", "Asia/Dubai", "Asia/Tokyo", "Australia/Sydney", "Europe/London", "America/New_York")
    Picker("Time zone", s.prefs.zone, zones) { z -> vm.timetable { prefs.update { it.copy(zone = z) } } }
}

@Composable
fun SettingsScreen(s: AppState, vm: AppViewModel, go: (String) -> Unit) {
    val p = s.prefs
    val context = LocalContext.current
    var name by remember(p.planName) { mutableStateOf(p.planName) }
    var exam by remember(p.exam) { mutableStateOf(p.exam) }
    var intervals by remember(p.intervals) { mutableStateOf(p.intervals.joinToString(", ")) }
    var message by remember { mutableStateOf("") }
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }
    var reset by remember { mutableStateOf(false) }

    fun write(uri: Uri?, content: suspend () -> String) {
        if (uri == null) return
        vm.act { c ->
            val text = content()
            withContext(Dispatchers.IO) { c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
            message = "Saved."
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> write(uri) { Backup.export(context) } }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> write(uri) { Backup.csv(s.sessions, s.mocks) } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }

    Page("Settings") {
        Heading("Profile and exam")
        Field("Plan name", name, { name = it })
        Field("Exam", exam, { exam = it })
        Link("Save profile") { vm.prefs { it.copy(planName = name, exam = exam) } }
        ZonePicker(s, vm)
        Heading("Timetable and alarms")
        Link("Weekly timetable") { go("timetable") }
        Link("Subjects and topics") { go("subjects") }
        Link("Alarms, sounds and permissions") { go("alarms") }
        Heading("Pomodoro")
        PomodoroSettings(p, vm)
        Heading("Learning")
        Stepper("Daily focus target", p.targetMinutes, 60..1080, 30, { hours(it.toLong()) }) { v -> vm.prefs { it.copy(targetMinutes = v) } }
        Field("Revision days after completing (for example 1, 3, 7, 14)", intervals, { intervals = it })
        Link("Save revision days") {
            val list = intervals.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }.distinct().sorted()
            if (list.isNotEmpty()) vm.prefs { it.copy(intervals = list) }
        }
        Heading("Theme")
        Toggle("Dark theme", p.dark) { on -> vm.prefs { it.copy(dark = on) } }
        Heading("Export and backup")
        Link("Export CSV") { csv.launch("psc-command.csv") }
        Link("Back up everything") { backup.launch("psc-command-backup.json") }
        Link("Restore a backup") { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        if (message.isNotEmpty()) Note(message)
        Heading("Reset")
        Link("Erase all data") { reset = true }
        Heading("About")
        Note("PSC Command 1.0. Works fully offline, with no account. Your data stays on this phone.")
    }
    restoreFrom?.let { uri ->
        Confirm("Restore this backup?", "It replaces all current data.", "Restore", { restoreFrom = null }) {
            vm.act { c ->
                val text = withContext(Dispatchers.IO) { c.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                TimerService.stop(c)
                Backup.restore(c, text)
                Scheduler.arm(c)
                message = "Restored."
            }
        }
    }
    if (reset) Confirm("Erase all data?", "History, topics, settings and timetable changes are deleted. This cannot be undone.", "Erase", { reset = false }) {
        vm.act { c -> TimerService.stop(c); Backup.reset(c); Scheduler.arm(c) }
    }
}
