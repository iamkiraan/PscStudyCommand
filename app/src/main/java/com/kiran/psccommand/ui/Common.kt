package com.kiran.psccommand.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.DayOfWeek.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

val week = listOf(SUNDAY, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY)
fun DayOfWeek.label(style: TextStyle = TextStyle.SHORT): String = getDisplayName(style, Locale.US)
fun clock(minutes: Int): String = LocalTime.MIN.plusMinutes(minutes.toLong()).format(timeFormat)
fun dayText(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dateFormat)

/** A scrolling screen with a title and, for sub-screens, a back button. */
@Composable
fun Page(title: String, back: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(12.dp)) {
        if (back != null) TextButton(back) { Text("‹ Back") }
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        content()
    }

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))

@Composable
fun Note(text: String) = Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Wide(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled) { Text(text) }

@Composable
fun Link(text: String, onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(text) }

@Composable
fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f))
    Switch(on, change)
}

@Composable
fun Stepper(label: String, value: Int, range: IntRange, step: Int = 1, show: (Int) -> String = { "$it" }, change: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        TextButton({ change((value - step).coerceIn(range)) }) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Text(show(value))
        TextButton({ change((value + step).coerceIn(range)) }) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }

@Composable
fun Field(label: String, value: String, change: (String) -> Unit, number: Boolean = false, lines: Int = 1) =
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
    )

/** A button that opens the system time picker. [minutes] is after midnight. */
@Composable
fun TimeButton(label: String, minutes: Int, change: (Int) -> Unit) {
    val context = LocalContext.current
    OutlinedButton({
        TimePickerDialog(context, { _, h, m -> change(h * 60 + m) }, minutes / 60 % 24, minutes % 60, false).show()
    }, Modifier.fillMaxWidth()) { Text("$label: ${clock(minutes)}") }
}

/** Pick one of [options] from a drop-down. */
@Composable
fun Picker(label: String, selected: String, options: List<String>, pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text("$label: ${selected.ifEmpty { "choose" }}") }
        DropdownMenu(open, { open = false }) {
            options.forEach { DropdownMenuItem({ Text(it) }, { pick(it); open = false }) }
        }
    }
}

@Composable
fun Confirm(title: String, text: String, ok: String, dismiss: () -> Unit, yes: () -> Unit) = AlertDialog(
    onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ yes(); dismiss() }) { Text(ok) } },
    dismissButton = { TextButton(dismiss) { Text("Cancel") } },
)

/** Ask for a single line of text. */
@Composable
fun Prompt(title: String, initial: String, dismiss: () -> Unit, save: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(title) }, text = { Field("Name", text, { text = it }) },
        confirmButton = { TextButton({ save(text.trim()); dismiss() }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } },
    )
}

/** Grouped bars: each entry has a label and one value per series. */
@Composable
fun BarChart(data: List<Pair<String, List<Float>>>, colors: List<Color>, description: String, max: Float? = null) {
    val top = maxOf(max ?: data.flatMap { it.second }.maxOrNull() ?: 0f, 1f)
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = description }) {
            val group = size.width / data.size.coerceAtLeast(1)
            data.forEachIndexed { i, (_, values) ->
                val bar = group * 0.7f / values.size
                values.forEachIndexed { j, v ->
                    val h = size.height * (v / top).coerceIn(0f, 1f)
                    drawRoundRect(colors[j], Offset(i * group + group * 0.15f + j * bar, size.height - h), Size(bar * 0.85f, h), CornerRadius(6f))
                }
            }
        }
        Row { data.forEach { Text(it.first, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1) } }
    }
}

@Composable
fun Meter(label: String, fraction: Float, detail: String, color: Color = Blue) = Column {
    Row { Text(label, Modifier.weight(1f)); Text(detail, color = Muted) }
    LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = color)
}
