package com.kiran.psccommand.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** [day] is 1 (Monday) to 7 (Sunday). Times are minutes; see core.Block. */
@Entity data class BlockRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val day: Int, val start: Int, val end: Int, val alarm: Boolean = true, val work: Int = 0, val rest: Int = 0)
@Entity data class ExtraRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val date: Long, val start: Int, val end: Int, val subject: String)
@Entity data class SubjectRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val position: Int)
@Entity data class DaySubjectRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val day: Int, val subjectId: Long, val weight: Int = 1, val position: Int)

/** A subtopic has a [parentId]. [status]: 0 not started, 1 in progress, 2 completed. */
@Entity data class TopicRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val subjectId: Long, val parentId: Long? = null,
    val name: String, val position: Int, val status: Int = 0, val difficulty: Int = 0,
    val confidence: Int = 0, val notes: String = "",
)

/** One study slot, or one free timer run. [key] makes a scheduled slot unique. */
@Entity(indices = [Index("key", unique = true)])
data class SessionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val key: String, val date: Long, val subject: String,
    val topic: String = "", val plannedStart: Long, val plannedEnd: Long, val plannedSeconds: Long,
    val actualSeconds: Long, val pomodoros: Int, val status: String,
)

/** Recall answers, explanations, block reviews and daily notes. */
@Entity data class NoteRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val date: Long, val type: String,
    val subject: String = "", val topic: String = "", val text: String, val confidence: Int = 0,
)

@Entity data class RevisionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val subject: String, val topic: String,
    val due: Long, val step: Int, val done: Long? = null, val result: String = "",
)

@Entity data class PracticeRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val date: Long, val subject: String,
    val attempted: Int, val correct: Int, val subjective: Int, val toRevise: String,
)

@Entity data class MockRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val date: Long,
    val correct: Int, val incorrect: Int, val unattempted: Int, val paper1: Double, val minutes1: Int,
    val a: Double, val b: Double, val c: Double, val d: Double, val minutes2: Int,
    val mistakes: String, val weakTopics: String, val nextWeek: String,
)

@Entity data class AlarmLogRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val title: String, val outcome: String)

@Dao
interface StudyDao {
    @Query("SELECT * FROM BlockRow ORDER BY day, start") fun blocks(): Flow<List<BlockRow>>
    @Query("SELECT * FROM ExtraRow ORDER BY date, start") fun extras(): Flow<List<ExtraRow>>
    @Query("SELECT * FROM SubjectRow ORDER BY position, id") fun subjects(): Flow<List<SubjectRow>>
    @Query("SELECT * FROM DaySubjectRow ORDER BY day, position") fun daySubjects(): Flow<List<DaySubjectRow>>
    @Query("SELECT * FROM TopicRow ORDER BY position, id") fun topics(): Flow<List<TopicRow>>
    @Query("SELECT * FROM SessionRow ORDER BY plannedStart DESC") fun sessions(): Flow<List<SessionRow>>
    @Query("SELECT * FROM NoteRow ORDER BY id DESC") fun notes(): Flow<List<NoteRow>>
    @Query("SELECT * FROM RevisionRow ORDER BY due, id") fun revisions(): Flow<List<RevisionRow>>
    @Query("SELECT * FROM PracticeRow ORDER BY date DESC, id DESC") fun practice(): Flow<List<PracticeRow>>
    @Query("SELECT * FROM MockRow ORDER BY date, id") fun mocks(): Flow<List<MockRow>>
    @Query("SELECT * FROM AlarmLogRow ORDER BY at DESC LIMIT 100") fun alarmLog(): Flow<List<AlarmLogRow>>

    @Upsert suspend fun save(row: BlockRow)
    @Upsert suspend fun save(row: ExtraRow)
    @Upsert suspend fun save(row: SubjectRow): Long
    @Upsert suspend fun save(row: DaySubjectRow)
    @Upsert suspend fun save(row: TopicRow)
    @Upsert suspend fun save(row: NoteRow)
    @Upsert suspend fun save(row: RevisionRow)
    @Upsert suspend fun save(row: PracticeRow)
    @Upsert suspend fun save(row: MockRow)
    @Insert suspend fun save(row: AlarmLogRow)
    /** Ignores a slot that already has a record, so a saved session is never overwritten. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(row: SessionRow): Long
    @Query("SELECT * FROM SessionRow WHERE `key` = :key") suspend fun session(key: String): SessionRow?
    @Update suspend fun update(row: SessionRow)

    @Delete suspend fun delete(row: BlockRow)
    @Delete suspend fun delete(row: ExtraRow)
    @Delete suspend fun delete(row: SubjectRow)
    @Delete suspend fun delete(row: DaySubjectRow)
    @Delete suspend fun delete(row: TopicRow)
    @Delete suspend fun delete(row: MockRow)
    @Query("DELETE FROM TopicRow WHERE parentId = :id") suspend fun deleteSubtopics(id: Long)
    @Query("DELETE FROM TopicRow WHERE subjectId = :id") suspend fun deleteTopicsOf(id: Long)
    @Query("DELETE FROM DaySubjectRow WHERE subjectId = :id") suspend fun unassign(id: Long)
    @Query("DELETE FROM BlockRow") suspend fun clearBlocks()
    @Query("DELETE FROM DaySubjectRow") suspend fun clearDaySubjects()
}

@Database(
    entities = [BlockRow::class, ExtraRow::class, SubjectRow::class, DaySubjectRow::class, TopicRow::class,
        SessionRow::class, NoteRow::class, RevisionRow::class, PracticeRow::class, MockRow::class, AlarmLogRow::class],
    version = 1, exportSchema = false,
)
abstract class Db : RoomDatabase() {
    abstract fun dao(): StudyDao

    companion object {
        @Volatile private var instance: Db? = null
        fun get(c: Context): Db = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "study.db").build().also { instance = it }
        }
    }
}
