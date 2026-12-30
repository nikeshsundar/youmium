package app.tubehaus.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** what each version of Youmium brings */
class StagesTest {
    private fun at(v: String) = listOf("1.0", "1.5", "2.0").map { Stages.reached(v, it) }

    @Test fun eachStepAddsToTheLast() {
        assertEquals(listOf(false, false, false), at("0.5"))
        assertEquals(listOf(true, false, false), at("1.0"))
        assertEquals(listOf(true, true, false), at("1.5"))
        assertEquals(listOf(true, true, true), at("2.0"))
    }

    /** a fix between two steps brings nothing early, and loses nothing */
    @Test fun fixesInBetween() {
        assertEquals(at("0.5"), at("0.5.3"))
        assertEquals(at("1.0"), at("1.0.1"))
        assertEquals(at("1.0"), at("1"))
        assertEquals(at("1.5"), at("1.10"))
    }
}
