package com.miuing.reader

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LongTxtTest {
    @Test fun openAndNavigateUnbrokenParagraph() {
        val started = SystemClock.elapsedRealtime()
        BookReaderHarness(sourceFactory = { dir, title ->
            File(dir, "$title.txt").apply { writeText("夜色渐深，窗外依然下着雨。".repeat(12000)) }
        }).use { reader ->
            val elapsed = SystemClock.elapsedRealtime() - started
            val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val pages = reader.js("window.miuingPageMetrics().total").toInt()
            Log.i("LongTxtTest", "openMs=$elapsed appPssKiB=${memory.totalPss} firstChapterPages=$pages")
            assertTrue(pages > 1)
            reader.js("window.miuingJump(1)")
            reader.await { reader.js("window.miuingProgress()>.99") == "true" }
            reader.js("window.miuingJump(0)")
            reader.await { reader.js("window.miuingProgress()<.01") == "true" }
            if (reader.book.txtLayoutVersion >= 3) {
                reader.js("window.miuingJump(1)")
                reader.await { reader.js("window.miuingProgress()>.99") == "true" }
                reader.device.click(reader.device.displayWidth * 9 / 10, reader.device.displayHeight / 2)
                reader.await { reader.saved().chapter == 1 }
                reader.reopen()
                reader.await { reader.saved().chapter == 1 && reader.js("window.miuingPageMetrics().total>1") == "true" }
            }
        }
    }
}
