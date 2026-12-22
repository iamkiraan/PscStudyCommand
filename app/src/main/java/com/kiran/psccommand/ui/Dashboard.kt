package com.kiran.psccommand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kiran.psccommand.alarm.Scheduler
import com.kiran.psccommand.alarm.alarmTitle
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

private val quotes = listOf(
    "Small sessions, done daily, beat rare marathons.", "Start before you feel ready.",
    "The next 25 minutes are the only ones you need to win.", "Revise it before you forget it.",
    "Both papers matter. Do not hide from the weak one.", "Rest is part of the plan, so protect your sleep.",
    "Discipline today. Selection tomorrow.",
)

@Composable
fun Dashboard(s: AppState, vm: AppViewModel, go: (String) -> Unit) {
    val now by vm.now.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val today = now.toLocalDate().toEpochDay()
    var next by remember { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(s.prefs, s.blocks, s.extras, now.minute) { next = Scheduler.upcoming(context, 1).firstOrNull() }
    val greeting = when (now.hour) { in 3..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    Page(greeting) {
        Note("${now.format(dateFormat)} · ${now.format(timeFormat)}")
        PermissionWarning { go("alarms") }
        FocusCard(s, vm, now, go)

        val running = s.prefs.active?.let { progress(it, s.plan, s.prefs, now.toInstant().toEpochMilli()) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Focused", hours((s.focusedOn(today) + (running?.first ?: 0)) / 60), Modifier.weight(1f))
            Stat("Topics", "${s.topicsDoneOn(today)}", Modifier.weight(1f))
            Stat("Pomodoros", "${s.sessions.filter { it.date == today }.sumOf { it.pomodoros } + (running?.second ?: 0)}", Modifier.weight(1f))
            Stat("Score", s.score(now.toLocalDate())?.let { "$it" } ?: "–", Modifier.weight(1f))
        }

        PscCard {
            Note("Next alarm")
            val n = next
            if (n == null) Text(if (s.prefs.alarmsOn) "No alarm scheduled" else "Alarms are switched off")
            else {
                val at = Instant.ofEpochMilli(n.first).atZone(zone)
                Text("${at.format(timeFormat)} · ${at.format(dateFormat)}", style = MaterialTheme.typography.titleLarge)
                Note(alarmTitle(n.second.substringBefore('|'), n.second.substringAfter('|').ifEmpty { null }))
            }
        }

        val missed = s.sessions.filter { it.date >= today - 1 && it.status == MISSED }
        if (missed.isNotEmpty()) PscCard {
            Text("Missed sessions: ${missed.size} · ${hours(missed.sumOf { it.plannedSeconds } / 60)} lost", color = Red, fontWeight = FontWeight.Bold)
            missed.take(3).forEach { Note("${it.subject}, ${Instant.ofEpochMilli(it.plannedStart).atZone(zone).format(timeFormat)}") }
            TextButton({ go("progress") }) { Text("Reschedule") }
        }

        val due = s.revisions.count { it.done == null && it.due <= today }
        Link(if (due == 0) "Revision center: nothing due" else "Revision center: $due due") { go("revision") }
        Link("Learning coach") { go("coach") }
        Link("Saturday mock exam") { go("mock") }
        Link("Daily closing report") { go("report") }

        Heading("Today's timetable")
        val slots = slotsOn(s.plan, now.toLocalDate())
        if (slots.isEmpty()) PscCard {
            Note(if (week.indexOf(now.dayOfWeek) == 6) "Mock exam and review day." else "No study blocks today.")
        }
        slots.forEach { slot ->
            val record = s.sessions.firstOrNull { it.key == slot.key() }
            PscCard {
                Text("${slot.start.format(timeFormat)} – ${slot.end.format(timeFormat)}", color = Blue)
                Text(slot.subject)
                Note(record?.let { "${it.status} · ${hours(it.actualSeconds / 60)}" }
                    ?: if (now.isBefore(slot.end)) "${hours(slot.focusSeconds / 60)} of focus planned" else "Not recorded")
            }
        }
        Note(quotes[(today % quotes.size).toInt()])
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) = PscCard(modifier) {
    Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    Text(label, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1)
}

@Composable
private fun FocusCard(s: AppState, vm: AppViewModel, now: ZonedDateTime, go: (String) -> Unit) {
    val active = s.prefs.active
    val block = currentBlock(s.plan, now)
    val segment = block.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
    val upcoming = next(s.plan, now)
    val resting = segment?.kind == Kind.BREAK
    val tint = if (resting) Green else Blue
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.22f), Purple.copy(alpha = 0.18f))), RoundedCornerShape(22.dp))
            .padding(22.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
        Text(
            when { active?.pausedAt != null -> "PAUSED"; active != null -> "IN PROGRESS"; segment == null -> "UP NEXT"; resting -> "BREAK"; else -> "SCHEDULED NOW" },
            color = tint, fontWeight = FontWeight.Bold,
        )
        Text(
            active?.subject ?: (segment ?: upcoming)?.subject ?: if (resting) "Rest your eyes" else "Nothing scheduled",
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        active?.topic?.takeIf { it.isNotEmpty() }?.let { Note(it) }
        if (active?.free != true) {
            val target = segment?.end ?: upcoming?.start
            Text(target?.let { countdown(Duration.between(now, it).seconds) } ?: "--:--", fontSize = 56.sp, fontWeight = FontWeight.Bold)
            if (segment != null) {
                val cycle = block.count { it.kind == Kind.BREAK && !it.end.isAfter(now) } % s.prefs.every + 1
                LinearProgressIndicator(
                    progress = { Duration.between(segment.start, now).seconds.toFloat() / Duration.between(segment.start, segment.end).seconds },
                    modifier = Modifier.fillMaxWidth(), color = tint,
                )
                Note("Pomodoro $cycle of ${s.prefs.every} · ends ${segment.end.format(timeFormat)}")
            } else if (upcoming != null) Note("Starts ${upcoming.start.format(dateFormat)}, ${upcoming.start.format(timeFormat)}")
            val current = segment?.subject
            block.firstOrNull { it.kind == Kind.STUDY && it.start.isAfter(now) && it.subject != current }
                ?.let { Note("Next topic: ${it.subject} at ${it.start.format(timeFormat)}") }
        } else Note("Free timer running. Open Focus for the countdown.")

        when {
            active != null -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button({ vm.act { Sessions.togglePause(it) } }) { Text(if (active.pausedAt == null) "Pause" else "Resume") }
                OutlinedButton({ vm.act { Sessions.finish(it) }; go("coach:${active.subject}") }) { Text("End") }
                TextButton({ go("focus") }) { Text("Focus") }
            }
            Sessions.startable(s.plan, now) != null -> Button({ vm.act { Sessions.start(it) }; go("focus") }) { Text("Start session") }
        }
    }
}
