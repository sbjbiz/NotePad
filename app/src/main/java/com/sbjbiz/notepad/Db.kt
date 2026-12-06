package com.sbjbiz.notepad

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class Note(val id: Long, val text: String, val updated: Long, val deleted: Boolean)

/** Notes on disk are AES-256-GCM ciphertext; only dates and bin state are stored in the clear. */
class Db(private val ctx: Context) : SQLiteOpenHelper(ctx, "notes.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE notes(_id INTEGER PRIMARY KEY, body TEXT NOT NULL, " +
                    "updated INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    private fun seal(text: String) = Aes.seal(Vault.key(ctx), text.toByteArray(Charsets.UTF_8))

    // shortcut: search decrypts every note in the list, fine for thousands of notes; index if it ever lags.
    fun notes(bin: Boolean, query: String): List<Note> =
        read("deleted=?", arrayOf(if (bin) "1" else "0"))
            .filter { query.isBlank() || it.text.contains(query, ignoreCase = true) }

    fun note(id: Long): Note? = read("_id=?", arrayOf(id.toString())).firstOrNull()

    fun count(bin: Boolean): Long =
        DatabaseUtils.queryNumEntries(readableDatabase, "notes", "deleted=?", arrayOf(if (bin) "1" else "0"))

    private fun read(where: String?, args: Array<String>?): List<Note> {
        val key = Vault.key(ctx)
        return readableDatabase.query("notes", arrayOf("_id", "body", "updated", "deleted"), where, args, null, null, "updated DESC")
            .use { c ->
                List(c.count) {
                    c.moveToNext()
                    Note(c.getLong(0), String(Aes.open(key, c.getString(1)), Charsets.UTF_8), c.getLong(2), c.getInt(3) == 1)
                }
            }
    }

    /** Inserts when id is 0, otherwise updates. Returns the note id. */
    fun save(id: Long, text: String): Long {
        val v = ContentValues().apply {
            put("body", seal(text))
            put("updated", System.currentTimeMillis())
        }
        if (id == 0L) return writableDatabase.insertOrThrow("notes", null, v)
        writableDatabase.update("notes", v, "_id=?", arrayOf(id.toString()))
        return id
    }

    fun setDeleted(id: Long, deleted: Boolean) =
        writableDatabase.update("notes", ContentValues().apply { put("deleted", if (deleted) 1 else 0) }, "_id=?", arrayOf(id.toString()))

    fun purge(id: Long) = writableDatabase.delete("notes", "_id=?", arrayOf(id.toString()))

    fun emptyBin() = writableDatabase.delete("notes", "deleted=1", null)

    fun wipe() = writableDatabase.delete("notes", null, null)

    /** Plain JSON of every note. Settings encrypts it with the user's password before it touches a file. */
    fun export(): String {
        val notes = JSONArray()
        read(null, null).forEach { n ->
            notes.put(JSONObject().put("text", n.text).put("updated", n.updated).put("deleted", n.deleted))
        }
        return JSONObject().put("notes", notes).toString()
    }

    // shortcut: import always adds, so importing the same backup twice duplicates notes; de-dupe if that bites.
    /** Adds every note in the JSON. Returns how many. Throws on anything that isn't a NotePad note list. */
    fun import(json: String): Int {
        val notes = JSONObject(json).getJSONArray("notes")
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (i in 0 until notes.length()) {
                val o = notes.getJSONObject(i)
                db.insertOrThrow("notes", null, ContentValues().apply {
                    put("body", seal(o.getString("text")))
                    put("updated", o.optLong("updated", System.currentTimeMillis()))
                    put("deleted", if (o.optBoolean("deleted")) 1 else 0)
                })
            }
            db.setTransactionSuccessful()
            return notes.length()
        } finally {
            db.endTransaction()
        }
    }
}
