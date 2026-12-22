package com.kiran.psccommand.ui

import androidx.compose.runtime.*

@Composable
fun SetupScreen(s: AppState, vm: AppViewModel) {
    val p = s.prefs
    var name by remember { mutableStateOf(p.planName) }
    var exam by remember { mutableStateOf(p.exam) }
    var step by remember { mutableIntStateOf(0) }
    if (step == 0) Page("Set up your plan") {
        Field("Plan name", name, { name = it })
        Field("Exam", exam, { exam = it })
        ZonePicker(s, vm)
        Heading("Study rhythm")
        PomodoroSettings(p, vm)
        Stepper("Daily focus target", p.targetMinutes, 60..1080, 30, { hours(it.toLong()) }) { v -> vm.prefs { it.copy(targetMinutes = v) } }
        Heading("Alarm sound")
        SoundSettings(p, vm)
        Toggle("Dark theme", p.dark) { on -> vm.prefs { it.copy(dark = on) } }
        Wide("Continue to permissions") { vm.prefs { it.copy(planName = name, exam = exam) }; step = 1 }
    } else Page("Permissions", { step = 0 }) {
        Note("Alarms need these. Work through them in order.")
        PermissionList(p, vm)
        Wide("Finish") { vm.prefs { it.copy(setupDone = true) } }
    }
}
