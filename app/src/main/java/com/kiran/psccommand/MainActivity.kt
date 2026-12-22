package com.kiran.psccommand

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kiran.psccommand.ui.*

private val tabs = listOf(
    Triple("home", "Dashboard", Icons.Filled.Home), Triple("timetable", "Timetable", Icons.Filled.DateRange),
    Triple("focus", "Focus", Icons.Filled.PlayArrow), Triple("progress", "Progress", Icons.Filled.Star),
    Triple("settings", "Settings", Icons.Filled.Settings),
)

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        vm.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            val s = state
            PscTheme(s?.prefs?.dark ?: true) {
                Surface(Modifier.fillMaxSize()) {
                    var splashDone by rememberSaveable { mutableStateOf(false) }
                    when {
                        !splashDone -> Splash { splashDone = true }
                        s == null || s.subjects.isEmpty() ->
                            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        !s.prefs.onboarded -> Onboarding { vm.prefs { it.copy(onboarded = true) } }
                        !s.prefs.setupDone -> Box(Modifier.safeDrawingPadding()) { SetupScreen(s, vm) }
                        else -> Home(s, vm)
                    }
                }
            }
        }
    }
}

/** Routes are strings; "name:argument" opens a sub-screen on top of a tab. */
@Composable
private fun Home(s: AppState, vm: AppViewModel) {
    var stack by rememberSaveable { mutableStateOf("home") }
    val routes = stack.split("/")
    val route = routes.last()
    val go: (String) -> Unit = { to -> stack = if (tabs.any { it.first == to }) to else "$stack/$to" }
    val back: () -> Unit = { stack = if (routes.size > 1) routes.dropLast(1).joinToString("/") else "home" }
    BackHandler(stack != "home", back)

    Scaffold(
        bottomBar = {
            // The focus screen hides navigation while a session runs, to avoid distraction.
            if (!(route == "focus" && s.prefs.active != null)) NavigationBar {
                tabs.forEach { (key, label, icon) ->
                    NavigationBarItem(routes.first() == key, { stack = key }, { Icon(icon, null) }, label = { Text(label, maxLines = 1) })
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            val arg = route.substringAfter(':', "")
            when (route.substringBefore(':')) {
                "home" -> Dashboard(s, vm, go)
                "timetable" -> TimetableScreen(s, vm, go)
                "focus" -> FocusScreen(s, vm, go, back)
                "progress" -> ProgressScreen(s, vm, go)
                "settings" -> SettingsScreen(s, vm, go)
                "subjects" -> SubjectsScreen(s, vm, go, back)
                "subject" -> SubjectScreen(s, vm, arg.toLong(), go, back)
                "alarms" -> AlarmScreen(s, vm, back)
                "coach" -> CoachScreen(s, vm, arg, back)
                "revision" -> RevisionScreen(s, vm, back)
                "mock" -> MockScreen(s, vm, back)
                "report" -> ReportScreen(s, vm, back)
                "search" -> SearchScreen(s, back)
            }
        }
    }
}
