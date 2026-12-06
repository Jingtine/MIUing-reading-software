package com.miuing.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EpubCompatibilityTest {
    private fun fixture(algorithm:String?)=BookReaderHarness(counts=listOf(650),sourceFactory={root,title->
        EpubCompatibilityFixtures.book(File(root,"font-compatibility.epub"),title,algorithm)
    })
    private fun loaded(h:BookReaderHarness) {
        assertEquals("true",h.js("document.fonts.size>0"))
        h.js("window.compatibilityFont='pending';document.fonts.load('16px CompatibilityFont').then(x=>window.compatibilityFont=x.length>0 && x.every(f=>f.status==='loaded')?'loaded':'fallback').catch(e=>window.compatibilityFont='error')")
        h.await {h.js("window.compatibilityFont!=='pending'")=="true"}
        assertEquals("Embedded publisher font failed; a CSS family name alone is insufficient","\"loaded\"",h.js("window.compatibilityFont"))
    }
    @Test fun plainPublisherFontIsAnIndependentLoaderControl()=fixture(null).use {loaded(it)}
    @Test fun adobePublisherFontLoadsInActualWebView()=fixture(EpubCompatibilityFixtures.adobe).use {loaded(it)}
    @Test fun idpfFontLoadsAndLongChapterPassageSurvivesReflowAndRecreation()=fixture(EpubCompatibilityFixtures.idpf).use {h->
        loaded(h)
        h.await {h.js("window.miuingPageMetrics()!==null")=="true"}
        val anchor=h.js("(()=>{const r=document.createRange();r.selectNodeContents(document.getElementById('miuing-content'));r.setEnd(document.getElementById('p320').firstChild,0);return r.toString().length})()").toInt()
        h.js("window.miuingJumpAnchor($anchor)")
        h.await {h.saved().anchor==anchor && h.saved().position>.2f}
        h.js("window.miuingConfigure(Object.assign({},window.miuingConfig,{fontSize:window.miuingConfig.fontSize+5,fontFamily:'sans'}))")
        h.await {h.js("window.miuingPageMetrics()!==null && window.miuingLocation().anchor===$anchor")=="true"}
        assertEquals("true",h.js("(()=>{const r=document.getElementById('p320').getBoundingClientRect(),s=document.getElementById('miuing-scroll').getBoundingClientRect();return r.left<s.right && r.right>s.left && r.top<s.bottom && r.bottom>s.top})()"))
        val record=h.saved()
        h.instrument.runOnMainSync {LibraryStore(h.instrument.targetContext).update(record.copy(
            marks=listOf(Mark(0,record.position,"兼容性书签",anchor)),notes=listOf(Note(0,"Reading passage 320","兼容性笔记"))))}
        h.reopen();loaded(h)
        h.await {h.saved().anchor==anchor && h.js("window.miuingProgress()>.2")=="true"}
        assertEquals(anchor,h.saved().marks.single().anchor);assertEquals("兼容性笔记",h.saved().notes.single().note)
        h.scenario.recreate()
        h.await {h.js("!!window.miuingConfig && window.miuingLocation().anchor===$anchor")=="true"}
        // Config/retained anchor exist before the deferred font/layout restoration finishes.
        h.await {h.js("window.miuingPageMetrics()!==null && (()=>{const r=document.getElementById('p320').getBoundingClientRect(),s=document.getElementById('miuing-scroll').getBoundingClientRect();return r.left<s.right && r.right>s.left && r.top<s.bottom && r.bottom>s.top})()")=="true"}
        h.js("window.miuingJump(1)");h.await {h.js("window.miuingProgress()>.99")=="true"}
        h.js("window.miuingJump(0)");h.await {h.js("window.miuingProgress()<.001")=="true"}
    }
    /** Runs on the Android 16 tablet emulator with the SystemUI split-screen shell command. */
    @Test fun tabletSplitKeepsHighlightedPassageVisible() {
        val instrument = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("tabletSplit") == "true")
        val device = androidx.test.uiautomator.UiDevice.getInstance(instrument)
        device.executeShellCommand("am start -W -a android.settings.SETTINGS")
        fixture(null).use { h ->
            val excerpt = "Reading passage 320"
            val anchor = h.js("document.getElementById('miuing-content').textContent.indexOf('$excerpt')").toInt()
            assertTrue(anchor > 0)
            val record = h.saved()
            h.instrument.runOnMainSync {
                LibraryStore(h.instrument.targetContext).update(record.copy(anchor = anchor,
                    notes = listOf(Note(0, excerpt, "平板高亮", anchor, anchor + excerpt.length))))
            }
            h.reopen()
            fun assertPassage() = h.await {
                h.js("""Array.from(document.querySelectorAll('mark[data-miuing]')).some(m =>
                    m.textContent === '$excerpt' && Array.from(m.getClientRects()).some(r =>
                    r.width > 0 && r.height > 0 && r.right > 0 && r.left < innerWidth && r.bottom > 0 && r.top < innerHeight))""") == "true"
            }
            assertPassage()
            var task = 0
            h.scenario.onActivity { task = it.taskId }
            val shell = "dumpsys activity service SystemUIService WMShell splitscreen"
            val expectedSize = h.js("window.miuingConfig.fontSize").toInt() + 1
            fun assertFontSize() = h.await {
                h.js("window.miuingConfig?.fontSize === $expectedSize && window.miuingPageMetrics() !== null") == "true"
            }
            try {
                device.setOrientationLeft()
                assertPassage()
                device.executeShellCommand("$shell moveToSideStage $task 1")
                h.await {
                    var split = false
                    h.scenario.onActivity { split = it.isInMultiWindowMode }
                    split
                }
                assertPassage()
                device.openReaderThemes()
                device.readerAction("增大字号").click()
                assertFontSize()
                device.readerAction("关闭主题与设置").click()
                assertTrue(device.wait(Until.gone(By.desc("关闭主题与设置")), 5000))
                assertPassage()
                val width = h.js("innerWidth").toInt()
                val bounds = android.graphics.Rect()
                h.scenario.onActivity { bounds.set(it.windowManager.currentWindowMetrics.bounds) }
                val divider = if (bounds.left > 0) bounds.left - 4 else bounds.right + 4
                device.swipe(divider, bounds.centerY(), divider + device.displayWidth / 5, bounds.centerY(), 45)
                h.await { h.js("innerWidth").toIntOrNull()?.let { kotlin.math.abs(it - width) > 40 } == true }
                assertPassage()
            } finally {
                device.executeShellCommand("$shell exitSplitScreen $task")
                device.setOrientationNatural()
            }
            h.reopen()
            assertFontSize()
            assertPassage()
        }
    }
}
