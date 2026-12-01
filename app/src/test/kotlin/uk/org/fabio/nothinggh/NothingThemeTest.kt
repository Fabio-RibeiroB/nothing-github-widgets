package uk.org.fabio.nothinggh

import org.junit.Assert.assertEquals
import org.junit.Test

class NothingThemeTest {
    @Test fun raisesTranslucentAlphaToContrastFloor() {
        val raw = 0x40121418
        val raised = NothingTheme.withMinAlpha(raw, NothingTheme.MIN_UNBLURRED_FROST_ALPHA_DARK)
        assertEquals(0x85121418.toInt(), raised)
    }

    @Test fun preservesHigherAlphaUntouched() {
        val raw = 0xCCFFFFFF.toInt()
        val kept = NothingTheme.withMinAlpha(raw, NothingTheme.MIN_UNBLURRED_FROST_ALPHA_LIGHT)
        assertEquals(raw, kept)
    }
}
