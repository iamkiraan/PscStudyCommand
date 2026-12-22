package com.kiran.psccommand.ui

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kiran.psccommand.alarm.Scheduler
import com.kiran.psccommand.core.*
import com.kiran.psccommand.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime

data class AppState(
    val prefs: Prefs, val blocks: List<BlockRow>, val extras: List<ExtraRow>, val subjects: List<SubjectRow>,
    val daySubjects: List<DaySubjectRow>, val topics: List<TopicRow>, val sessions: List<SessionRow>,
    val notes: List<NoteRow>, val revisions: List<RevisionRow>, val practice: List<PracticeRow>,
    val mocks: List<MockRow>, val log: List<AlarmLogRow>,
) {
    val plan: Plan = buildPlan(blocks, extras, subjects, daySubjects, prefs)

    fun focusedOn(day: Long) = sessions.filter { it.date == day }.sumOf { it.actualSeconds }
    fun topicsDoneOn(day: Long) = notes.count { it.type == "done" && it.date == day }

    fun score(day: LocalDate): Int? {
        val d = day.toEpochDay()
        val own = sessions.filter { it.date == d }
        return disciplineScore(
            own.count { it.status == COMPLETED }, own.size, focusedOn(d), prefs.targetMinutes * 60L,
            topicsDoneOn(d), revisions.count { it.done == d }, revisions.count { it.done == null && it.due <= d },
        )
    }
}

@Suppress("UNCHECKED_CAST")
class AppViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repo.get(app)

    /** Null while the database and settings are loading. */
    val state: StateFlow<AppState?> = with(repo.dao) {
        combine(
            listOf<Flow<Any>>(repo.prefs.flow, blocks(), extras(), subjects(), daySubjects(), topics(), sessions(), notes(), revisions(), practice(), mocks(), alarmLog()),
        ) { v ->
            AppState(
                v[0] as Prefs, v[1] as List<BlockRow>, v[2] as List<ExtraRow>, v[3] as List<SubjectRow>,
                v[4] as List<DaySubjectRow>, v[5] as List<TopicRow>, v[6] as List<SessionRow>, v[7] as List<NoteRow>,
                v[8] as List<RevisionRow>, v[9] as List<PracticeRow>, v[10] as List<MockRow>, v[11] as List<AlarmLogRow>,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Ticks once a second, only while a screen is visible. */
    val now = flow {
        while (true) {
            emit(ZonedDateTime.now(zone))
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ZonedDateTime.now(zone))

    fun act(block: suspend Repo.(Context) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.block(getApplication()) }.onFailure {
                Toast.makeText(getApplication(), "That did not work: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun prefs(change: (Prefs) -> Prefs) = act { c -> prefs.update(change); Scheduler.arm(c) }

    /** A change that alters what the timetable means. */
    fun timetable(change: suspend Repo.() -> Unit) = act { c -> Sessions.edit(c) { change() } }

    fun refresh() = act { c -> seed(); Sessions.sweep(c); Scheduler.arm(c) }
}
