package com.kiran.psccommand.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kiran.psccommand.alarm.AlarmService
import com.kiran.psccommand.alarm.TimerService
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import java.time.Duration

@Composable
fun FocusScreen(s: AppState, vm: AppViewModel, go: (String) -> Unit, back: () -> Unit) {
    val now by vm.now.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val a = s.prefs.active
    var subject by remember { mutableStateOf("") }

    if (a == null) return Page("Focus") {
        val slot = Sessions.startable(s.plan, now)
        if (slot != null) PscCard {
            Text("Scheduled now: ${slot.subject}", style = MaterialTheme.typography.titleLarge)
            Note("Until ${slot.end.format(timeFormat)}")
            Wide("Start scheduled session") { vm.act { Sessions.start(it) } }
        } else PscCard { Note("No scheduled session right now. You can use the free timer.") }
        Heading("Free Pomodoro timer")
        Note("For extra study. It does not change your timetable.")
        Picker("Subject", subject, s.subjects.map { it.name }) { subject = it }
        Wide("Start free timer", subject.isNotEmpty()) { vm.act { Sessions.startFree(it, subject) } }
        AmbientToggle(s, vm)
    }

    // When the slot is over, save it without waiting for the next alarm.
    LaunchedEffect(now.toInstant().toEpochMilli() >= a.end) {
        if (now.toInstant().toEpochMilli() >= a.end) vm.act { Sessions.sweep(it) }
    }
    val ms = now.toInstant().toEpochMilli()
    val (focused, pomodoros) = progress(a, s.plan, s.prefs, ms)
    val segment = if (a.free) null else currentBlock(s.plan, now).firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
    val free = if (a.free) freePhase(maxOf(0, ms - a.start - a.pausesAt(ms).sumOf { it.last - it.first }) / 1000, s.prefs.pomodoro) else null
    val resting = (free?.kind ?: segment?.kind) == Kind.BREAK
    val left = free?.remaining ?: segment?.let { Duration.between(now, it.end).seconds } ?: 0
    val length = free?.length ?: segment?.let { Duration.between(it.start, it.end).seconds } ?: 1
    val color = if (resting) Green else Blue

    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(if (a.pausedAt != null) "PAUSED" else if (resting) "BREAK" else "DEEP FOCUS", color = color, fontWeight = FontWeight.Bold)
        Text(a.subject, style = MaterialTheme.typography.headlineSmall)
        Box(Modifier.size(260.dp), Alignment.Center) {
            CircularProgressIndicator(progress = { 1f - left.toFloat() / length }, modifier = Modifier.fillMaxSize(), color = color,
                strokeWidth = 12.dp, trackColor = MaterialTheme.colorScheme.surface)
            Text(countdown(left), fontSize = 58.sp, fontWeight = FontWeight.Bold)
        }
        Note("Focused ${hours(focused / 60)} · $pomodoros Pomodoros done")
        val id = s.subjects.firstOrNull { it.name == a.subject }?.id
        val topics = s.topics.filter { it.subjectId == id }
        if (topics.isNotEmpty()) {
            Picker("Topic", a.topic, topics.map { it.name }) { name -> vm.act { Sessions.setTopic(it, name) } }
            topics.firstOrNull { it.name == a.topic && it.status != 2 }?.let { t ->
                TextButton({
                    val following = topics.firstOrNull { it.id != t.id && it.status != 2 }?.name.orEmpty()
                    vm.act { c -> setStatus(t.copy(status = 2), a.subject, s.prefs.intervals, t.status); Sessions.setTopic(c, following) }
                    go("coach:${a.subject}|${t.name}")
                }) { Text("Mark topic complete") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ vm.act { Sessions.togglePause(it) } }) { Text(if (a.pausedAt == null) "Pause" else "Resume") }
            OutlinedButton({ vm.act { Sessions.finish(it) }; go("coach:${a.subject}|${a.topic}") }) { Text("End session") }
        }
        AmbientToggle(s, vm)
        TextButton({
            context.startService(Intent(context, AlarmService::class.java).setAction(AlarmService.STOP))
            vm.act { Sessions.finish(it) }
        }) { Text("Emergency stop", color = Red) }
        TextButton(back) { Text("Leave focus screen") }
    }
}

@Composable
private fun AmbientToggle(s: AppState, vm: AppViewModel) = Toggle("Soft background noise", s.prefs.ambient) { on ->
    vm.act { c -> prefs.update { it.copy(ambient = on) }; if (prefs.get().active != null) TimerService.start(c) }
}
