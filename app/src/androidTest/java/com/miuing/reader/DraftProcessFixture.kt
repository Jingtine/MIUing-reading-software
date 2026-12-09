package com.miuing.reader

import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test

/** Run the two stages with the same UUID, force-stopping the app between stages. */
class DraftProcessFixture {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val device = UiDevice.getInstance(instrument)
    private val title: String get() {
        val token = InstrumentationRegistry.getArguments().getString("draftToken")
        assumeNotNull(token)
        return "草稿恢复-${UUID.fromString(token)}"
    }
    private fun click(text: String) = device.wait(Until.findObject(By.text(text)),5000)!!.click()
    private fun editor() = device.wait(Until.findObject(By.clazz("android.widget.EditText")),5000)!!
    private val excerpt = Note(0,"正文","原笔记",4,6)

    @Test fun seed(): Unit = runBlocking {
        val file = File(context.cacheDir,"$title.txt")
        val store = LibraryStore(context)
        try {
            file.writeText("第一章\n正文\n$title")
            val book = store.import(Uri.fromFile(file))
            store.update(book.copy(notes=listOf(excerpt)))
        } finally { file.delete() }
        ActivityScenario.launch(MainActivity::class.java).use {
            click(title)
            device.readerAction("高亮标记和笔记").click()
            click("编辑")
            editor().text = "restored draft"
            assertNotNull(device.wait(Until.findObject(By.text("restored draft")),5000))
            device.pressHome()
        }
    }

    @Test fun changedOriginalKeepsBothVersions() = verifyConflict("另一版本")
    @Test fun alreadySavedDraftIsNotDuplicated() = verifyConflict("restored draft")

    private fun verifyConflict(currentText: String) = runBlocking {
        seed()
        val store = LibraryStore(context)
        val book = store.books.single { it.title == title }
        val changed = excerpt.copy(note = currentText)
        try {
            store.update(book.copy(notes = listOf(changed)))
            ActivityScenario.launch(MainActivity::class.java).use {
                click(title)
                assertEquals("restored draft", editor().text)
                click("完成")
                assertTrue(device.wait(Until.gone(By.clazz("android.widget.EditText")), 5000))
                assertEquals(listOf(changed, excerpt.copy(note = "restored draft")).distinct(),
                    LibraryStore(context).current(book.id).notes)
            }
        } finally { LibraryStore(context).delete(book.id) }
    }

    @Test fun verify() {
        val store = LibraryStore(context)
        val fixtureTitle = title
        val book = store.books.single { it.title == fixtureTitle }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                click(title)
                assertEquals("restored draft",editor().text)
                assertEquals(listOf(excerpt),book.notes)
                click("完成")
                assertTrue(device.wait(Until.gone(By.clazz("android.widget.EditText")),5000))
                val updated = LibraryStore(context).current(book.id)
                assertEquals(listOf(excerpt.copy(note="restored draft")),updated.notes)
                val prefs=context.getSharedPreferences("reader-note-drafts",0)
                assertFalse(prefs.contains(book.id))
                device.readerAction("高亮标记和笔记").click()
                click("编辑")
                editor().text = "discard me"
                if (device.hasObject(By.pkg("com.google.android.inputmethod.latin"))) device.pressBack()
                device.pressBack()
                if (device.hasObject(By.clazz("android.widget.EditText"))) device.pressBack()
                assertTrue(device.wait(Until.gone(By.clazz("android.widget.EditText")),5000))
                assertFalse(prefs.contains(book.id))
            }
        } finally { LibraryStore(context).delete(book.id) }
    }
}
