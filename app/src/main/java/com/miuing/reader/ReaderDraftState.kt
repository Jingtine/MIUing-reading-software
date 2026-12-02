package com.miuing.reader

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

internal class ReaderDraftState(
    private val preferences: SharedPreferences? = null,
    private val bookId: String? = null
) {
    var entry by mutableStateOf<Note?>(null)
        private set
    var original by mutableStateOf<Note?>(null)
        private set

    init {
        val saved = bookId?.let { preferences?.getString(it,null) }
        if (saved != null) runCatching {
            val record = JSONObject(saved)
            val passage = Note(record.getInt("chapter"), record.getString("text"),
                record.getString("draft"), record.getInt("start"), record.getInt("end"))
            original = if (record.has("original")) passage.copy(note=record.getString("original")) else null
            entry = passage
        }
    }

    fun start(note: Note, editing: Boolean) {
        original = if (editing) note else null
        update(note)
    }

    fun changeText(text: String) { entry?.let { update(it.copy(note=text)) } }

    private fun update(note: Note) {
        entry = note
        if (preferences == null || bookId == null) return
        val record = JSONObject().put("chapter",note.chapter).put("text",note.text)
            .put("draft",note.note).put("start",note.start).put("end",note.end)
        original?.let { record.put("original",it.note) }
        preferences.edit().putString(bookId,record.toString()).apply()
    }

    fun clear() {
        entry = null
        original = null
        if (bookId != null) preferences?.edit()?.remove(bookId)?.apply()
    }
}
