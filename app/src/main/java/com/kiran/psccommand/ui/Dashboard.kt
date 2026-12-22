package com.kiran.psccommand.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiran.psccommand.core.*
import java.time.Duration
import java.time.ZonedDateTime

@Composable
fun Dashboard(plan: Plan, now: ZonedDateTime) {
    val block = currentBlock(plan, now)
    val segment = block.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }
    val upcoming = next(plan, now)
    val today = now.toLocalDate()
    val todays = schedule(plan, today, today)
    val greeting = when (now.hour) { in 3..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(greeting, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("${now.format(dateFormat)} · ${now.format(timeFormat)}", color = Muted)
        }
        item { FocusCard(block, segment, upcoming, now) }
        item {
            PscCard {
                Text("Planned study today", color = Muted)
                Text(
                    hours(todays.filter { it.kind == Kind.STUDY }.sumOf { it.minutes }),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text("This is the plan, not time you have studied. Tracking is not built yet.", color = Muted)
            }
        }
        item {
            PscCard {
                Text("Alarms are not active yet", color = Amber, fontWeight = FontWeight.Bold)
                Text("This build will not ring. Keep using another alarm for now.", color = Muted)
            }
        }
        item { Text("Today's blocks", style = MaterialTheme.typography.titleMedium) }
        val blocks = plan.blocks.filter { it.day == today.dayOfWeek }.sortedBy { it.start }
        if (blocks.isEmpty()) item { PscCard { Text("No study blocks are set for today.", color = Muted) } }
        items(blocks) { BlockRow(it, plan.subjects[it.day].orEmpty()) }
    }
}

@Composable
private fun FocusCard(block: List<Segment>, segment: Segment?, upcoming: Segment?, now: ZonedDateTime) {
    val resting = segment?.kind == Kind.BREAK
    val tint = if (resting) Green else Blue
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.22f), Purple.copy(alpha = 0.18f))), RoundedCornerShape(22.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val target = segment?.end ?: upcoming?.start
        Text(
            when { segment == null -> "UP NEXT"; resting -> "BREAK"; else -> "STUDY NOW" },
            color = tint, fontWeight = FontWeight.Bold,
        )
        Text(
            (segment ?: upcoming)?.subject ?: if (resting) "Rest your eyes" else "Nothing scheduled",
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp)) {
            val done = segment?.let {
                Duration.between(it.start, now).seconds.toFloat() / Duration.between(it.start, it.end).seconds
            } ?: 0f
            CircularProgressIndicator(
                progress = { done }, modifier = Modifier.fillMaxSize(), color = tint,
                strokeWidth = 10.dp, trackColor = MaterialTheme.colorScheme.surface,
            )
            Text(
                target?.let { countdown(Duration.between(now, it).seconds) } ?: "--:--",
                fontSize = 44.sp, fontWeight = FontWeight.Bold,
            )
        }
        if (segment != null) {
            val cycle = block.count { it.kind == Kind.BREAK && !it.end.isAfter(now) } % 4 + 1
            Text("Pomodoro $cycle of 4 · ends ${segment.end.format(timeFormat)}", color = Muted)
            block.firstOrNull { it.kind == Kind.STUDY && it.start.isAfter(now) && it.subject != segment.subject }
                ?.let { Text("Next topic: ${it.subject} at ${it.start.format(timeFormat)}", color = Muted) }
        } else if (upcoming != null) {
            Text("Starts ${upcoming.start.format(dateFormat)}, ${upcoming.start.format(timeFormat)}", color = Muted, textAlign = TextAlign.Center)
        }
    }
}
