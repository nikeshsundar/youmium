package app.tubehaus.android

import app.tubehaus.data.Imported
import app.tubehaus.data.Transfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Google's Takeout .zip picked as it was downloaded */
class TakeoutZipTest {
    private val a = "UC" + "a".repeat(22)
    private val b = "UC" + "b".repeat(22)
    private val subs = "Channel Id,Channel Url,Channel Title\n$a,http://www.youtube.com/channel/$a,First\n$b,http://www.youtube.com/channel/$b,\"Second, too\"\n\n"
    private val list = "Video ID,Playlist Video Creation Timestamp\naaaaaaaaaaa,2024-01-02T03:04:05+00:00\n"
    private val history = "<html><body><div class=\"outer-cell\"><div class=\"content-cell mdl-cell body-1\">Watched <a href=\"https://www.youtube.com/watch?v=ccccccccccc\">A video</a><br>" +
        "<a href=\"https://www.youtube.com/channel/$a\">First</a><br>1 Jan 2026</div></div></body></html>"

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, t) in files) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray, kind: String? = null): List<Imported> =
        TakeoutZip.open("takeout-1.zip", bytes.inputStream()).map { (n, t) -> Transfer.fromZip(n, t, kind) }.filter { it.format != null && !it.empty }

    private val top = "Takeout/YouTube and YouTube Music"
    private val whole get() = zip(
        "Takeout/archive_browser.html" to "<html></html>",
        "$top/subscriptions/subscriptions.csv" to subs,
        "$top/history/watch-history.html" to history,
        "$top/history/search-history.html" to history,
        "$top/playlists/playlists.csv" to "Playlist ID,Title\nPLx,Mine\n",
        "$top/playlists/Watch later-videos.csv" to list,
        "$top/channels/channel.csv" to "Channel ID,Channel Title (Original),Channel Visibility\n$b,Me,Public\n",
        "$top/videos/holiday.mp4" to "x",
    )

    @Test fun theWholeZip() {
        val r = read(whole)
        assertEquals(listOf("First", "Second, too"), r.flatMap { it.subs.values }.map { it.name })
        assertEquals(listOf("ccccccccccc"), r.flatMap { it.hist }.map { it.id })
        assertEquals(listOf("aaaaaaaaaaa"), r.flatMap { it.wl }.map { it.id })
        assertEquals(3, r.size)
    }

    @Test fun onlySubscriptionsWhenThoseWereAskedFor() {
        val r = read(whole, "subs")
        assertEquals(setOf(a, b), r.single().subs.keys)
        assertTrue(r.single().hist.isEmpty())
    }

    /** a folder named in a language the app has no word for: the list is known by its rows */
    @Test fun inAnyLanguage() =
        assertEquals(setOf(a, b), read(zip("Takeout/YouTube మరియు YouTube Music/సభ్యత్వాలు/సభ్యత్వాలు.csv" to subs)).single().subs.keys)

    @Test fun nothingForUsStillAnswers() {
        val files = TakeoutZip.open("t.zip", zip("Takeout/Drive/a.txt" to "x").inputStream())
        assertEquals(listOf(Transfer.ZIP to ""), files)
        assertTrue(read(zip("Takeout/Drive/a.txt" to "x")).isEmpty())
    }

    /** a download cut off half way: what came before the cut is read, and nothing throws */
    @Test fun aBrokenZip() {
        val z = zip("$top/subscriptions/subscriptions.csv" to subs, "$top/history/watch-history.html" to history.repeat(50))
        assertEquals(setOf(a, b), read(z.copyOf(z.size - 200)).flatMap { it.subs.keys }.toSet())
    }

    @Test fun aPlainFileStaysAsItIs() =
        assertEquals(listOf("subscriptions.csv" to subs), TakeoutZip.open("subscriptions.csv", subs.byteInputStream()))

    @Test fun anEmptyFile() = assertEquals(listOf("x" to ""), TakeoutZip.open("x", ByteArray(0).inputStream()))
}
