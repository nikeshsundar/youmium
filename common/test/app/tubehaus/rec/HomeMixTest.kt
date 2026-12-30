package app.tubehaus.rec

import app.tubehaus.data.Library
import app.tubehaus.data.Meta
import app.tubehaus.data.Store
import app.tubehaus.data.Sub
import app.tubehaus.data.Taste
import app.tubehaus.engine.Video
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random

/** Home made of YouTube's own "up next" lists for what was watched, also right after an import. */
class HomeMixTest {
    @get:Rule val tmp = TemporaryFolder()

    private val sec get() = System.currentTimeMillis() / 1000
    private fun hist(n: Int) = (0 until n).map { Meta("h$it", "Watched ${('a' + it % 26)}lpha$it", "Maker ${it % 9}", "UCh${it % 9}") }
    private fun store(l: Library) = Store(tmp.newFolder().toOkioPath()).also { s -> s.lib.update { l } }
    private fun feed(s: Store) = Feed(s, readFeed = { cid -> (0 until 5).map { Video("$cid-$it", "Upload $cid number$it", channelId = cid, publishedAt = sec - 3600 * (it + 1)) } },
        readLiveTab = { throw IllegalStateException() })
    private fun next(id: String) = (0 until 15).map { Video("$id-r$it", "Related$id thing$it", "R", "UCr$id$it", 600, views = 50_000, publishedText = "2 days ago") }

    @Test fun anImportedHistoryBringsYouTubesOwnLists() = runBlocking {
        val s = store(Library(hist = hist(60), subs = (1..12).associate { "UCs$it" to Sub("Sub $it") }))
        val asked = ConcurrentLinkedQueue<String>()
        val rec = Recommender(s, feed(s), { asked += it; next(it) }, { q, _ -> (0 until 20).map { Video("$q-k$it", "$q found$it", channelId = "UCk$q$it") } }, polish = true)
        val home = withTimeout(20_000) { rec.home(30) }
        assertEquals(8, asked.size)
        assertEquals(8, s.taste.value.related.size)
        assertEquals(30, home.size)
        val related = home.count { "-r" in it.id }
        val subs = home.count { it.channelId.startsWith("UCs") }
        assertTrue("half of it YouTube's lists: $related", related in 12..20)
        assertTrue("and the subscriptions: $subs", subs in 8..15)
        assertTrue("both at the top", home.take(6).any { "-r" in it.id } && home.take(6).any { it.channelId.startsWith("UCs") })
        for (w in home.map { it.channelId }.windowed(2)) assertFalse("one channel twice in a row", w[0] == w[1])
        assertTrue("none that was watched", home.none { v -> s.lib.value.hist.any { it.id == v.id } })
        // further down: others are asked, none of them twice
        val more = withTimeout(20_000) { rec.home(30, home.map { it.id }.toSet()) }
        assertEquals(11, asked.size); assertEquals(11, asked.toSet().size)
        assertTrue(more.none { v -> home.any { it.id == v.id } })
        // "2 days ago" is kept as a time
        assertTrue(s.taste.value.related.values.first().first().published in sec - 3 * 86400..sec - 86400)
    }

    @Test fun subscriptionsAloneDoToo() = runBlocking {
        val s = store(Library(subs = (1..12).associate { "UCs$it" to Sub("Sub $it") }))
        val rec = Recommender(s, feed(s), ::next, { _, _ -> emptyList() }, polish = true)
        assertTrue(withTimeout(20_000) { rec.home(30) }.count { "-r" in it.id } >= 10)
    }

    @Test fun aListThatNeverComesOrFailsDoesntHoldHomeUp() = runBlocking {
        val s = store(Library(hist = hist(60), subs = (1..12).associate { "UCs$it" to Sub("Sub $it") }))
        var n = 0
        val rec = Recommender(s, feed(s), { if (n++ % 2 == 0) throw IllegalStateException("no") else awaitCancellation() }, { _, _ -> emptyList() }, polish = true)
        assertTrue(withTimeout(12_000) { rec.home(30) }.size >= 20)
    }

    @Test fun seedsLeaveOutShortsHiddenAndDisliked() {
        val h = listOf(Meta("s1", "Fun #Shorts", authorId = "a"), Meta("s2", "Clip", authorId = "b", len = 40), Meta("x", "Hidden", authorId = "hid"),
            Meta("d", "Disliked", authorId = "c"), Meta("have", "Known", authorId = "e"), Meta("live", "Live", authorId = "f", live = true)) +
            (1..5).map { Meta("same$it", "Same channel", authorId = "g") } + Meta("ok", "Good", authorId = "h", len = 900)
        val got = relatedSeeds(Library(hist = h, dislikes = listOf("d")), Taste(hiddenChannels = listOf("hid")), setOf("have"), 20, Random(1))
        assertEquals(3, got.size)
        assertTrue("ok" in got && got.count { it.startsWith("same") } == 2)
    }

    @Test fun dealtInTurnsAndNothingLost() {
        val got = deal(listOf("S1", "S2", "S3", "R1", "N1", "R2", "S4"), "RSN") { it[0] }
        assertEquals(listOf("R1", "S1", "N1", "R2", "S2", "S3", "S4"), got)
        assertEquals(listOf("a", "b", "a", "a"), apart(listOf("a", "a", "a", "b").mapIndexed { i, c -> Video("$i", "", channelId = c) }, 1).map { it.channelId })
    }
}
