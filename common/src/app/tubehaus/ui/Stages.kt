package app.tubehaus.ui

/**
 * Youmium 2 comes out in steps: 0.5, 1.0, 1.5 and 2.0, each with something new. What a step brings is in the code
 * from the start and shows from its version on, so raising [APP_VERSION] is all a step takes. Fixes never wait.
 */
object Stages {
    /** 1.0 */
    val autoSpeed = reached(APP_VERSION, "1.0")
    /** 1.5 */
    val onTheGo = reached(APP_VERSION, "1.5")
    val shortsWindow = reached(APP_VERSION, "1.5")
    /** 2.0: every benefit on one page of tiles, and the red way to it on You */
    val premiumPage = reached(APP_VERSION, "2.0")

    /** whether version [now] is [step] or later ("1.10" comes after "1.5") */
    internal fun reached(now: String, step: String): Boolean {
        fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(now); val b = parts(step)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = (a.getOrNull(i) ?: 0) - (b.getOrNull(i) ?: 0)
            if (d != 0) return d > 0
        }
        return true
    }
}
