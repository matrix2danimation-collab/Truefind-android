package app.truefind.android

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Home's three Live cards open the Live page on their own list (owner, 22 Dec 2026). The page is made beforehand and
 * kept off the screen, as in the app, then each card's ask is played: Singing, Live Dance, Live.
 */
@RunWith(AndroidJUnit4::class)
class HomeLiveFilterTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private lateinit var a: LiveTestActivity

    private fun shell(cmd: String) {
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
    }

    private fun onScreen(): String {
        val out = StringBuilder()
        fun walk(v: View) {
            if (!v.isShown) return
            v.contentDescription?.let { out.append(it).append(" | ") }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        inst.runOnMainSync { walk(a.window.decorView) }
        return out.toString()
    }

    @Test fun eachCardOpensItsOwnList() {
        val fake = FakeLive()
        val dances = FakeDance()
        LiveApi.fake = { n, p -> fake.handle(n, p) }
        DanceApi.fake = { n, p -> dances.handle(n, p) }
        shell("mkdir -p /data/local/tmp/tf-shots")
        val ready = CountDownLatch(1)
        LiveTestActivity.resumed = ready
        inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("the test screen did not open", ready.await(60, TimeUnit.SECONDS))
        a = LiveTestActivity.last!!
        Thread.sleep(1000)
        inst.runOnMainSync { a.screen.prepare() }   // the page is already made, as after Home shows
        Thread.sleep(800)
        val problems = ArrayList<String>()
        for ((i, k) in listOf("sing", "dance", "live", "sing").withIndex()) {
            inst.runOnMainSync { LiveHomePage.wanted = k; a.open("/live") }
            Thread.sleep(3500)
            shell("screencap -p /data/local/tmp/tf-shots/H0${i + 1}-$k.png")
            val s = onScreen()
            android.util.Log.i("TFTEST", "$k: ${s.take(600)}")
            val singing = s.contains("Sing With Me"); val talk = s.contains("Chill Talk Room")
            when (k) {
                "sing" -> if (!singing || talk) problems.add("Singing card: singing=$singing talk=$talk")
                "live" -> if (singing || !talk) problems.add("Live card: singing=$singing talk=$talk")
                else -> if (singing || talk) problems.add("Dance card shows lounges")
            }
            inst.runOnMainSync { a.screen.leave() }   // back to Home
            Thread.sleep(800)
        }
        inst.runOnMainSync { a.finish() }
        LiveApi.fake = null; DanceApi.fake = null
        assertTrue(problems.joinToString("; "), problems.isEmpty())
    }
}
