package com.kiran.psccommand.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.kiran.psccommand.core.zone
import com.kiran.psccommand.data.MockRow
import java.time.LocalDate
import java.util.Locale

private const val PASS = 40.0
private fun MockRow.paper2() = a + b + c + d
private fun mark(v: Double) = "%.1f".format(Locale.US, v)

@Composable
fun MockScreen(s: AppState, vm: AppViewModel, back: () -> Unit) {
    val f = remember { mutableStateListOf(*Array(15) { "" }) }
    var deleting by remember { mutableStateOf<MockRow?>(null) }
    // 0 correct, 1 incorrect, 2 unattempted, 3 marks each, 4 penalty, 5 time, 6-9 sections, 10 time,
    // 11 mistakes, 12 weak sections, 13 next week
    fun n(i: Int) = f[i].toDoubleOrNull()
    val each = n(3) ?: 1.0
    val penalty = n(4) ?: (each * 0.2)
    val paper1 = maxOf(0.0, (n(0) ?: 0.0) * each - (n(1) ?: 0.0) * penalty)
    val sections = (6..9).map { n(it) ?: 0.0 }
    val valid = n(0) != null && n(1) != null && paper1 <= 100 && sections.sum() <= 100 && sections.all { it >= 0 } && (6..9).any { n(it) != null }

    Page("Mock exam", back) {
        Note("The minimum is $PASS in EACH paper. A high total cannot make up for a low paper.")
        s.mocks.lastOrNull()?.let { last ->
            val before = s.mocks.getOrNull(s.mocks.size - 2)
            PscCard {
                Note("Latest: ${dayText(last.date)}")
                listOf("Paper I" to last.paper1, "Paper II" to last.paper2()).forEach { (name, v) ->
                    Meter(name, (v / 100).toFloat(), "${mark(v)} / 100" + if (v < PASS) " · BELOW 40" else "", if (v < PASS) Red else Green)
                }
                Text("Total ${mark(last.paper1 + last.paper2())} / 200", style = MaterialTheme.typography.titleLarge)
                before?.let {
                    fun change(x: Double) = (if (x >= 0) "+" else "") + mark(x)
                    Note("Since last mock: Paper I ${change(last.paper1 - it.paper1)}, Paper II ${change(last.paper2() - it.paper2())}")
                }
                Note("Weakest Paper II section: " + listOf("A" to last.a, "B" to last.b, "C" to last.c, "D" to last.d).minBy { it.second }.first)
                if (last.nextWeek.isNotBlank()) Note("Revise next week: ${last.nextWeek}")
            }
            Heading("Trend (Paper I blue, Paper II purple)")
            BarChart(s.mocks.takeLast(8).map { LocalDate.ofEpochDay(it.date).let { d -> "${d.dayOfMonth}/${d.monthValue}" } to listOf(it.paper1.toFloat(), it.paper2().toFloat()) },
                listOf(Blue, Purple), "Marks in recent mock exams", 100f)
            val repeated = s.mocks.flatMap { "${it.mistakes},${it.weakTopics}".split(",", "\n") }
                .map { it.trim().lowercase() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().filter { it.value > 1 }
            if (repeated.isNotEmpty()) PscCard {
                Text("Repeated mistakes", color = Amber)
                repeated.entries.sortedByDescending { it.value }.forEach { Note("${it.key} (${it.value} times)") }
            }
        }

        Heading("Record today's mock: Paper I")
        Field("Correct", f[0], { f[0] = it }, true)
        Field("Incorrect", f[1], { f[1] = it }, true)
        Field("Unattempted", f[2], { f[2] = it }, true)
        Field("Marks per question (default 1)", f[3], { f[3] = it }, true)
        Field("Negative marks per wrong answer (default 20%)", f[4], { f[4] = it }, true)
        Field("Minutes taken", f[5], { f[5] = it }, true)
        Text("Paper I: ${mark(paper1)}", color = if (paper1 < PASS) Red else Green)
        Note("Check the negative marking rule in your exam notice.")
        Heading("Paper II")
        listOf("A", "B", "C", "D").forEachIndexed { i, name -> Field("Section $name marks", f[6 + i], { f[6 + i] = it }, true) }
        Field("Minutes taken", f[10], { f[10] = it }, true)
        Text("Paper II: ${mark(sections.sum())}", color = if (sections.sum() < PASS) Red else Green)
        Heading("Analysis")
        Field("Mistakes (separate with commas)", f[11], { f[11] = it }, lines = 2)
        Field("Weak topics (separate with commas)", f[12], { f[12] = it }, lines = 2)
        Field("Topics to revise next week", f[13], { f[13] = it }, lines = 2)
        if (paper1 > 100 || sections.sum() > 100) Text("A paper cannot exceed 100.", color = Red)
        Wide("Save mock", valid) {
            val row = MockRow(0, LocalDate.now(zone).toEpochDay(), n(0)!!.toInt(), n(1)!!.toInt(), n(2)?.toInt() ?: 0, paper1,
                n(5)?.toInt() ?: 0, sections[0], sections[1], sections[2], sections[3], n(10)?.toInt() ?: 0, f[11], f[12], f[13])
            vm.act { dao.save(row) }
            f.indices.forEach { f[it] = "" }
        }
        Heading("History")
        if (s.mocks.isEmpty()) Note("No mocks recorded yet.")
        s.mocks.reversed().forEach { m ->
            PscCard {
                Text(dayText(m.date))
                Note("I ${mark(m.paper1)} (${m.correct} right, ${m.incorrect} wrong, ${m.unattempted} left, ${m.minutes1} min)")
                Note("II ${mark(m.paper2())} (A ${mark(m.a)}, B ${mark(m.b)}, C ${mark(m.c)}, D ${mark(m.d)}, ${m.minutes2} min)")
                if (m.paper1 < PASS || m.paper2() < PASS) Text("Below the minimum in a paper", color = Red)
                TextButton({ deleting = m }) { Text("Delete") }
            }
        }
    }
    deleting?.let { m -> Confirm("Delete this mock?", dayText(m.date), "Delete", { deleting = null }) { vm.act { dao.delete(m) } } }
}
