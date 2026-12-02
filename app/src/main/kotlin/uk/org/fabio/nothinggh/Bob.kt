package uk.org.fabio.nothinggh

import kotlin.math.PI
import kotlin.math.sin

/**
 * One short bob: two swells over about four seconds that die away while gusts blow past,
 * ending exactly still.
 * Offsets are in the renderer's virtual pixels (positive is down).
 */
object Bob {
    const val FRAME_MS = 200L
    const val FRAMES = 20
    private const val SWELLS = 2
    private const val HEIGHT = 3.0
    private const val GUSTS = 3

    fun offset(frame: Int): Float {
        if (frame <= 0 || frame >= FRAMES) return 0f
        val t = frame.toDouble() / FRAMES
        return (sin(t * SWELLS * 2.0 * PI) * HEIGHT * (1.0 - 0.5 * t)).toFloat()
    }

    /** How many gusts have blown along the wind streams by this frame; null when at rest. */
    fun flow(frame: Int): Float? =
        if (frame <= 0 || frame >= FRAMES) null else frame * GUSTS / FRAMES.toFloat()
}
