package app.tubehaus.ui

/** What shows from which version on ([APP_VERSION]) */
object Stages {
    val autoSpeed = reached(APP_VERSION, "1.0")
    val onTheGo = reached(APP_VERSION, "1.5")
    val shortsWindow = reached(APP_VERSION, "1.5")
    val premiumPage = reached(APP_VERSION, "2.0")
    val polish = reached(APP_VERSION, "2.5")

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
