package com.kiran.psccommand.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

private val tables = listOf(
    "BlockRow", "ExtraRow", "SubjectRow", "DaySubjectRow", "TopicRow", "SessionRow",
    "NoteRow", "RevisionRow", "PracticeRow", "MockRow", "AlarmLogRow",
)

object Backup {
    suspend fun export(c: Context): String {
        val db = Db.get(c).openHelper.writableDatabase
        val out = JSONObject().put("app", "psc-command").put("version", 1)
        for (t in tables) {
            val rows = JSONArray()
            db.query("SELECT * FROM `$t`").use { cur ->
                while (cur.moveToNext()) rows.put(JSONObject().also { o ->
                    for (i in 0 until cur.columnCount) o.put(
                        cur.getColumnName(i),
                        when (cur.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                            Cursor.FIELD_TYPE_INTEGER -> cur.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> cur.getDouble(i)
                            else -> cur.getString(i)
                        },
                    )
                })
            }
            out.put(t, rows)
        }
        return out.put("prefs", JSONObject(Repo.get(c).prefs.get().copy(active = null).toJson())).toString()
    }

    /** All or nothing: a bad file throws and leaves the current data as it was. */
    suspend fun restore(c: Context, text: String) {
        val json = JSONObject(text)
        require(json.optString("app") == "psc-command" && json.optInt("version") == 1) { "Not a PSC Command backup" }
        val prefs = Prefs.fromJson(json.getJSONObject("prefs").toString())
        val db = Db.get(c)
        val sql = db.openHelper.writableDatabase
        db.runInTransaction {
            for (t in tables) {
                sql.execSQL("DELETE FROM `$t`")
                val rows = json.getJSONArray(t)
                for (r in 0 until rows.length()) {
                    val o = rows.getJSONObject(r)
                    val values = ContentValues()
                    for (k in o.keys()) when (val v = o.get(k)) {
                        JSONObject.NULL -> values.putNull(k)
                        is Int -> values.put(k, v.toLong())
                        is Long -> values.put(k, v)
                        is Number -> values.put(k, v.toDouble())
                        else -> values.put(k, v.toString())
                    }
                    sql.insert(t, SQLiteDatabase.CONFLICT_REPLACE, values)
                }
            }
        }
        // Raw writes do not notify open queries by themselves.
        db.invalidationTracker.refreshVersionsAsync()
        Repo.get(c).prefs.update { prefs.copy(since = System.currentTimeMillis(), active = null) }
    }

    suspend fun reset(c: Context) {
        val db = Db.get(c)
        db.runInTransaction { tables.forEach { db.openHelper.writableDatabase.execSQL("DELETE FROM `$it`") } }
        db.invalidationTracker.refreshVersionsAsync()
        Repo.get(c).prefs.update { Prefs() }
        c.getSharedPreferences("armed", Context.MODE_PRIVATE).edit().clear().commit()
        Repo.get(c).seed()
    }

    fun csv(s: List<SessionRow>, mocks: List<MockRow>): String {
        fun q(v: Any) = "\"" + v.toString().replace("\"", "\"\"").let { if (it.startsWith("=") || it.startsWith("+") || it.startsWith("@")) "'$it" else it } + "\""
        val sessions = s.joinToString("\n") {
            listOf(java.time.LocalDate.ofEpochDay(it.date), it.subject, it.topic, it.status, it.plannedSeconds / 60, it.actualSeconds / 60, it.pomodoros)
                .joinToString(",") { v -> q(v) }
        }
        val marks = mocks.joinToString("\n") {
            listOf(java.time.LocalDate.ofEpochDay(it.date), it.paper1, it.a, it.b, it.c, it.d, it.paper1 + it.a + it.b + it.c + it.d).joinToString(",") { v -> q(v) }
        }
        return "date,subject,topic,status,planned_minutes,focused_minutes,pomodoros\n$sessions\n\ndate,paper1,A,B,C,D,total\n$marks\n"
    }
}
