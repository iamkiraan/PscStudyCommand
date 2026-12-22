package com.kiran.psccommand.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kiran.psccommand.core.Pomodoro
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.store by preferencesDataStore("settings")
private val KEY = stringPreferencesKey("prefs")

/** The running study session, saved so it survives a crash or restart. Times are epoch milliseconds. */
data class Active(
    val key: String, val subject: String, val topic: String, val start: Long, val end: Long,
    val free: Boolean, val pauses: List<LongRange> = emptyList(), val pausedAt: Long? = null,
) {
    fun pausesAt(now: Long) = pauses + listOfNotNull(pausedAt?.let { it..now })
}

data class Prefs(
    val onboarded: Boolean = false,
    val setupDone: Boolean = false,
    val planName: String = "PSC preparation",
    val exam: String = "Nepal PSC Computer Engineer Level 7",
    val zone: String = "Asia/Kathmandu",
    /** Sound per alarm group; empty means the built-in sound. */
    val soundStudy: String = "", val soundBreak: String = "", val soundResume: String = "", val soundWake: String = "",
    val volume: Int = 100, val vibrate: Boolean = true, val alarmsOn: Boolean = true,
    val snoozeMinutes: Int = 5, val snoozeLimit: Int = 2,
    val work: Int = 25, val rest: Int = 5, val longRest: Int = 20, val every: Int = 4,
    val targetMinutes: Int = 600,
    val dark: Boolean = true,
    val intervals: List<Int> = listOf(1, 3, 7, 14),
    val revisionMinute: Int = 17 * 60,
    val mockMinute: Int = 9 * 60,
    val autostartConfirmed: Boolean = false,
    /** Minutes after midnight for Monday..Sunday; -1 is off. */
    val wake: List<Int> = listOf(600, 600, 420, 180, 600, -1, 180),
    val ambient: Boolean = false,
    /** Missed sessions are only detected after this moment. */
    val since: Long = 0,
    val active: Active? = null,
) {
    val pomodoro get() = Pomodoro(work, rest, longRest, every)

    fun toJson(): String = JSONObject().apply {
        put("onboarded", onboarded); put("setupDone", setupDone); put("planName", planName); put("exam", exam); put("zone", zone)
        put("soundStudy", soundStudy); put("soundBreak", soundBreak); put("soundResume", soundResume); put("soundWake", soundWake)
        put("volume", volume); put("vibrate", vibrate); put("alarmsOn", alarmsOn)
        put("snoozeMinutes", snoozeMinutes); put("snoozeLimit", snoozeLimit)
        put("work", work); put("rest", rest); put("longRest", longRest); put("every", every)
        put("targetMinutes", targetMinutes); put("dark", dark); put("intervals", intervals.joinToString(","))
        put("revisionMinute", revisionMinute); put("mockMinute", mockMinute); put("autostartConfirmed", autostartConfirmed)
        put("wake", wake.joinToString(",")); put("ambient", ambient); put("since", since)
        active?.let { a ->
            put("active", JSONObject().apply {
                put("key", a.key); put("subject", a.subject); put("topic", a.topic); put("start", a.start); put("end", a.end)
                put("free", a.free); put("pauses", a.pauses.joinToString(",") { "${it.first}:${it.last}" })
                a.pausedAt?.let { put("pausedAt", it) }
            })
        }
    }.toString()

    companion object {
        fun fromJson(s: String): Prefs = JSONObject(s).run {
            val d = Prefs()
            Prefs(
                optBoolean("onboarded"), optBoolean("setupDone"), optString("planName", d.planName), optString("exam", d.exam),
                optString("zone", d.zone), optString("soundStudy"), optString("soundBreak"), optString("soundResume"),
                optString("soundWake"), optInt("volume", d.volume), optBoolean("vibrate", true), optBoolean("alarmsOn", true),
                optInt("snoozeMinutes", 5), optInt("snoozeLimit", 2), optInt("work", 25), optInt("rest", 5),
                optInt("longRest", 20), optInt("every", 4), optInt("targetMinutes", 600), optBoolean("dark", true),
                ints(optString("intervals"), d.intervals), optInt("revisionMinute", d.revisionMinute),
                optInt("mockMinute", d.mockMinute), optBoolean("autostartConfirmed"), ints(optString("wake"), d.wake),
                optBoolean("ambient"), optLong("since"),
                optJSONObject("active")?.run {
                    Active(
                        getString("key"), getString("subject"), optString("topic"), getLong("start"), getLong("end"),
                        getBoolean("free"),
                        optString("pauses").split(",").filter { it.isNotBlank() }
                            .map { it.substringBefore(':').toLong()..it.substringAfter(':').toLong() },
                        if (has("pausedAt")) getLong("pausedAt") else null,
                    )
                },
            )
        }

        private fun ints(s: String, or: List<Int>) =
            s.split(",").mapNotNull { it.trim().toIntOrNull() }.ifEmpty { or }
    }
}

class PrefsStore(private val context: Context) {
    private fun read(p: Preferences) = p[KEY]?.let(Prefs::fromJson) ?: Prefs()
    val flow: Flow<Prefs> = context.applicationContext.store.data.map(::read)
    suspend fun get() = flow.first()
    suspend fun update(change: (Prefs) -> Prefs) {
        context.applicationContext.store.edit { it[KEY] = change(read(it)).toJson() }
    }
}
