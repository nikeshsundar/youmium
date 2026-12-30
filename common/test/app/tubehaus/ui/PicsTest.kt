package app.tubehaus.ui

import app.tubehaus.engine.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PicsTest {
    @Test fun sharpFirstAndTheOneEveryVideoHasLast() {
        val v = Video("aaaaaaaaaaa", "")
        assertEquals(listOf("hq720", "hqdefault"), v.pictures.map { it.substringAfterLast('/').removeSuffix(".jpg") })
        val s = v.copy(id = "bbbbbbbbbbb", short = true)
        assertTrue(s.pictures.first().endsWith("/oardefault.jpg") && s.pictures.last() == s.thumb)
    }

    @Test fun oneThatIsMissingIsNotAskedForAgain() {
        val v = Video("ccccccccccc", "")
        assertEquals(v.pictures[0], Pics.url(v))
        Pics.missing(v, 0)
        assertEquals(v.thumb, Pics.url(v))
        // never past the last
        Pics.missing(v, 5)
        assertEquals(v.thumb, Pics.url(v))
    }
}
