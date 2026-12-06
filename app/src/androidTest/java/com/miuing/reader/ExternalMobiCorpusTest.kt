package com.miuing.reader

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** Optional local corpus; third-party ebook bytes are deliberately not committed or shipped. */
@RunWith(AndroidJUnit4::class)
class ExternalMobiCorpusTest {
    @Test fun realKf8HuffPalmDocAndCp1252Samples()=runBlocking<Unit> {
        val corpus=InstrumentationRegistry.getArguments().getString("mobiCorpusDirectory")
        assumeTrue("Run with -e mobiCorpusDirectory for the external sample matrix",corpus!=null)
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.cacheDir,"mobi-corpus-${System.nanoTime()}").apply {mkdirs()}
        try {
            val store=LibraryStore(context,File(root,"library"))
            val chapterHashes = mutableMapOf<String, List<String>>()
            fun fingerprint(file: File) = MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            data class Destination(val title: String, val chapter: Int, val fragment: String, val depth: Int)
            fun destinations(p: com.miuing.core.Publication) = p.navigation.map {
                Destination(it.title, it.chapter, it.fragment, it.depth)
            }
            val navigation = mutableMapOf<String, List<Destination>>()
            for((name,ext) in listOf("sample-obfuscated-fonts.mobi" to "azw3","sample-unicode-huffdic.mobi" to "mobi","sample-unicode-uncompressed.mobi" to "mobi","sample-cp1252.mobi" to "azw","sample-ncx.mobi" to "mobi")) {
                val input=File(corpus!!,name);assertTrue("Missing sample $name",input.isFile)
                val source=File(root,name.substringBeforeLast('.')+".$ext");input.copyTo(source)
                val book=try {store.import(Uri.fromFile(source))} catch(e:Exception) {throw AssertionError("Cannot import corpus sample $name",e)}
                val p=store.open(book)
                assertTrue("No chapters in $name",p.chapters.isNotEmpty());assertTrue(p.navigation.isNotEmpty())
                val text=p.chapters.joinToString("") {it.path.toFile().readText()}
                assertTrue("No real text in $name",text.length>200)
                assertFalse("Temporary blob reference in $name",text.contains("blob:"))
                assertEquals(ext.uppercase(),book.format)
                chapterHashes[book.id] = p.chapters.map { fingerprint(it.path.toFile()) }
                navigation[book.id] = destinations(p)
                assertTrue(source.delete())
            }
            assertEquals(5,store.books.size)
            val archive = File(root, "books.zip")
            archive.outputStream().use { LibraryBackup(store).export(it) }
            assertTrue(store.directory.deleteRecursively())
            val restored = LibraryStore(context, File(root, "restored"))
            val result = archive.inputStream().use { LibraryBackup(restored).restore(it) }
            assertEquals(RestoreResult(5, 0), result)
            assertEquals(chapterHashes.keys, restored.books.map { it.id }.toSet())
            for (book in restored.books) {
                val publication = restored.open(book)
                assertEquals(book.title, chapterHashes.getValue(book.id),
                    publication.chapters.map { fingerprint(it.path.toFile()) })
                assertEquals(book.title, navigation.getValue(book.id), destinations(publication))
            }
        } finally {root.deleteRecursively()}
    }
}
