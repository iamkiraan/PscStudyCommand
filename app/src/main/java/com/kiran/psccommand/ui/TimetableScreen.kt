package com.kiran.psccommand.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kiran.psccommand.core.*
import java.time.DayOfWeek
import java.time.DayOfWeek.*
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private val week = listOf(SUNDAY, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY)

private fun DayOfWeek.label(style: TextStyle = TextStyle.SHORT) = getDisplayName(style, Locale.US)
private fun clock(minutes: Int) = LocalTime.MIN.plusMinutes(minutes.toLong()).format(timeFormat)

@Composable
fun BlockRow(block: Block, subjects: List<Subject>) = PscCard {
    val overnight = if (block.end > 24 * 60) " (next day)" else ""
    Text("${clock(block.start)} to ${clock(block.end)}$overnight", color = Blue)
    Text(subjects.joinToString(" · ") { it.name })
    Text("${hours((block.end - block.start).toLong())} including Pomodoro breaks", color = Muted)
}

@Composable
fun TimetableScreen(plan: Plan, today: DayOfWeek) {
    var selected by rememberSaveable { mutableIntStateOf(week.indexOf(today)) }
    val day = week[selected]
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selected, edgePadding = 12.dp) {
            week.forEachIndexed { i, d -> Tab(i == selected, { selected = i }, text = { Text(d.label()) }) }
        }
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            sleepWarnings(plan.blocks).firstOrNull { it.day == day }?.let {
                item {
                    PscCard {
                        Text("Sleep warning", color = Amber)
                        Text(
                            "In the 24 hours from your first block on ${day.label(TextStyle.FULL)}, " +
                                "${hours(it.scheduledMinutes.toLong())} are scheduled and the longest gap is " +
                                "${hours(it.longestGapMinutes.toLong())}.",
                        )
                    }
                }
            }
            val blocks = plan.blocks.filter { it.day == day }.sortedBy { it.start }
            if (blocks.isEmpty()) item {
                PscCard {
                    Text(
                        if (day == SATURDAY) "Mock exam and review day. No automatic subject sessions."
                        else "Study times are not decided yet.",
                        color = Muted,
                    )
                }
            }
            items(blocks) { BlockRow(it, plan.subjects[day].orEmpty()) }
            item { Text("Editing blocks is not built yet.", color = Muted) }
        }
    }
}
