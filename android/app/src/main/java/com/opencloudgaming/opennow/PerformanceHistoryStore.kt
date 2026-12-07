package com.opencloudgaming.opennow

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerializationException

internal data class SessionHistoryEntry(
    val id: String, val startEpochMs: Long, val game: String, val elapsedMs: Long, val end: String?,
)

/** Call on IO. The summary, graph and retention delete commit in a single transaction. */
internal class PerformanceHistoryStore(context: Context, name: String = "stream-performance.db") :
    SQLiteOpenHelper(context.applicationContext, name, null, 1) {

    private val mutableChanges = MutableStateFlow(0L)
    val changes = mutableChanges.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE sessions (
            id TEXT PRIMARY KEY, started INTEGER NOT NULL, revision INTEGER NOT NULL, game TEXT NOT NULL,
            elapsed INTEGER NOT NULL, ending TEXT, payload TEXT NOT NULL
        )""")
        db.execSQL("CREATE INDEX session_start ON sessions(started DESC, id DESC)")
        db.execSQL("CREATE TABLE policy (max_sessions INTEGER NOT NULL)")
        db.execSQL("INSERT INTO policy VALUES (30)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unsupported stream history migration from $oldVersion to $newVersion")
    }

    fun save(record: SessionPerformance) {
        val payload = OpenNowJson.encodeToString(record)
        val values = ContentValues().apply {
            put("id", record.id)
            put("started", record.startedAtEpochMs)
            put("revision", record.revision)
            put("game", record.game)
            put("elapsed", record.elapsedMs)
            put("ending", record.end)
            put("payload", payload)
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (db.insertWithOnConflict("sessions", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
                db.update("sessions", values, "id = ? AND revision < ?", arrayOf(record.id, record.revision.toString()))
            }
            prune(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        mutableChanges.update { it + 1 }
    }

    fun retention(): Int = readableDatabase.rawQuery("SELECT max_sessions FROM policy", null).use {
        check(it.moveToFirst())
        it.getInt(0)
    }

    fun setRetention(limit: Int) {
        require(limit in 1..100)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE policy SET max_sessions = ?", arrayOf(limit))
            prune(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        mutableChanges.update { it + 1 }
    }

    fun clear() {
        writableDatabase.delete("sessions", null, null)
        mutableChanges.update { it + 1 }
    }

    private fun prune(db: SQLiteDatabase) {
        db.execSQL("""DELETE FROM sessions WHERE id IN (
            SELECT id FROM sessions ORDER BY started DESC, id DESC LIMIT -1 OFFSET (SELECT max_sessions FROM policy)
        )""")
    }

    fun entries(): List<SessionHistoryEntry> =
        readableDatabase.rawQuery("SELECT id, started, game, elapsed, ending FROM sessions ORDER BY started DESC, id DESC", null)
            .use { cursor -> buildList {
                while (cursor.moveToNext()) add(SessionHistoryEntry(
                    cursor.getString(0), cursor.getLong(1), cursor.getString(2), cursor.getLong(3), cursor.getString(4),
                ))
            } }

    fun read(id: String): SessionPerformance? =
        readableDatabase.rawQuery("SELECT payload FROM sessions WHERE id = ?", arrayOf(id)).use { cursor ->
            if (!cursor.moveToFirst()) return null
            try { OpenNowJson.decodeFromString<SessionPerformance>(cursor.getString(0)) }
            catch (_: SerializationException) { null }
        }
}
