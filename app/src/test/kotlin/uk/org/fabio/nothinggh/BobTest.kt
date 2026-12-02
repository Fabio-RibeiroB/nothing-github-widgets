package uk.org.fabio.nothinggh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BobTest {
    @Test fun startsAndEndsStill() {
        assertEquals(0f, Bob.offset(0), 0f)
        assertEquals(0f, Bob.offset(Bob.FRAMES), 0f)
        assertEquals(0f, Bob.offset(Bob.FRAMES + 5), 0f)
    }

    @Test fun movesBothWaysAndIsOverInAFewSeconds() {
        val offsets = (0..Bob.FRAMES).map(Bob::offset)
        assertTrue(offsets.max() >= 2f)
        assertTrue(offsets.min() <= -1.5f)
        assertTrue(Bob.FRAMES * Bob.FRAME_MS <= 5_000L)
    }
}
