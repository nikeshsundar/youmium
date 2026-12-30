package app.tubehaus.ui

import app.tubehaus.engine.Vtt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auto speed: what it makes of the captions, and how it gets there */
class AutoSpeedTest {
    /** a minute of talk, [rate] words a second, in lines of four seconds */
    private fun talk(rate: Int, seconds: Int = 60) = (0 until seconds / 4).map { i ->
        Vtt.Line(i * 4_000L, i * 4_000L + 4_000L, List(rate * 4) { "word" }.joinToString(" "))
    }

    @Test fun wordsAreCountedWithoutSigns() {
        assertEquals(3f, wordsIn("so here's why [Music]"), 0f)
        assertEquals(0f, wordsIn("♪ (applause) [Music]"), 0f)
        assertEquals(3f, wordsIn("今日は暑い!".take(6)), 0.6f)
    }

    @Test fun slowTalkPlaysFasterAndFastTalkAsItIs() {
        val slow = autoSpeedAt(talk(2), 20_000)!!
        val fast = autoSpeedAt(talk(4), 20_000)!!
        assertTrue("slow $slow", slow in 1.5f..AUTO_TOP)
        assertEquals(1f, fast, 0f)
    }

    @Test fun silenceGoesFasterAndNoCaptionsSayNothing() {
        assertEquals(1.5f, autoSpeedAt(talk(3), 200_000)!!, 0f)
        assertNull(autoSpeedAt(emptyList(), 0))
    }

    /** automatic captions show two lines at once: their time is counted once */
    @Test fun linesOverEachOtherDontSlowTheTalkDown() {
        val twice = talk(3).flatMap { listOf(it.copy(text = "word word word word word word"), it.copy(text = "word word word word word word")) }
        assertEquals(autoSpeedAt(talk(3), 20_000)!!, autoSpeedAt(twice, 20_000)!!, 0.001f)
    }

    @Test fun itNeverJumps() {
        assertEquals(1.05f, autoStep(1f, 1.6f), 0.001f)
        assertEquals(1.55f, autoStep(1.6f, 1f), 0.001f)
        assertEquals(1.32f, autoStep(1.3f, 1.32f), 0.001f)
    }

    /** the bar's red drop always ends inside the bar, tab beside tab */
    @Test fun theDropFillsTheBarFromEndToEnd() {
        for (n in 3..5) {
            assertEquals(0f, dropEnds(0, n).first, 0.001f)
            assertEquals(1f, dropEnds(n - 1, n).second, 0.001f)
        }
    }
}
