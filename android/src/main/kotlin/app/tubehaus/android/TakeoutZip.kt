package app.tubehaus.android

import app.tubehaus.data.Transfer
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

/**
 * Files picked to import, as text. Google hands a Takeout over as one .zip: it is read as it is, without being
 * unpacked first, and only the files in it that can hold something for the library.
 */
internal object TakeoutZip {
    /** the most text kept of one zip, and of one plain file inside it: a phone holds no more */
    private const val MOST = 48_000_000

    /** whether a file that starts with [head] is a zip */
    fun isZip(head: ByteArray, n: Int) = n >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2].toInt() == 3 && head[3].toInt() == 4

    /** one picked file: itself, or what is inside when it is a zip (named [Transfer.ZIP] and the path in it) */
    fun open(name: String, ins: InputStream): List<Pair<String, String>> {
        val b = ins.buffered(1 shl 16)
        b.mark(8)
        val head = ByteArray(4)
        var n = 0
        while (n < 4) { val got = b.read(head, n, 4 - n); if (got <= 0) break; n += got }
        b.reset()
        return if (isZip(head, n)) entries(b) else listOf(name to text(b, Int.MAX_VALUE))
    }

    private fun entries(ins: InputStream): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var left = MOST
        // a damaged or half downloaded zip: what could be read before the break still counts
        runCatching {
            val zip = ZipInputStream(ins)
            while (out.size < 2000) {
                val e = zip.nextEntry ?: break
                if (e.isDirectory || !Transfer.zipWants(e.name)) continue
                val t = text(zip, left)
                left -= t.length
                out += Transfer.ZIP + e.name to t
            }
        }
        // nothing in it to read is still an answer: the import says so rather than nothing happening
        return out.ifEmpty { listOf(Transfer.ZIP to "") }
    }

    /**
     * [ins] as text, left open. Takeout's watch history (an HTML page that can be hundreds of MB) is read a
     * piece at a time, keeping only its videos (#110). Longer than [most]: nothing, as half a file reads wrong.
     */
    fun text(ins: InputStream, most: Int): String {
        val r = BufferedReader(InputStreamReader(ins, Charsets.UTF_8), 1 shl 16)
        val buf = CharArray(1 shl 20)
        fun piece(): String? { val got = r.read(buf); return if (got <= 0) null else String(buf, 0, got) }
        val first = piece() ?: return ""
        // any Takeout activity page or watch history CSV is read in pieces, never whole
        var pending: String? = first
        val next = { pending?.also { pending = null } ?: piece() }
        return when {
            "content-cell" in first -> Transfer.takeoutHtmlCells(next)
            Transfer.looksLikeHistoryCsv(first) -> Transfer.takeoutHistoryCsvCells(next)
            else -> {
                val all = StringBuilder()
                while (true) {
                    val p = next() ?: break
                    if (all.length.toLong() + p.length > most) return ""
                    all.append(p)
                }
                all.toString()
            }
        }
    }
}
