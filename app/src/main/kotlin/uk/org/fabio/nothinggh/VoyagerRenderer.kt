package uk.org.fabio.nothinggh

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders the Nothing OS Voyager widget: a 3D voxel mini-galleon with billowing square sails,
 * Nothing-red pennant flag, wind streamlines in perspective, and a North Star beacon.
 *
 * Auto-adapts by widget size:
 * - Compact (2x2): tight tile with North Star, mini-galleon, wind curls, and bold HDG readout.
 * - Full (2x3+): dotted Nothing Compass Ring + bearing tick + 4 corner telemetry readouts.
 */
class VoyagerRenderer(context: Context) {
    private val style = NothingStyle(context)

    private enum class Mat {
        HULL_DARK, HULL, RAIL, DECK, MAST, SAIL, SAIL_SHADE, SAIL_DOT, FLAG, WINDOW, FIGUREHEAD
    }

    private data class Voxel(val x: Float, val y: Float, val z: Float, val mat: Mat)
    private data class Projected(val sx: Float, val sy: Float, val depth: Float, val mat: Mat)

    fun render(
        widthDp: Float,
        heightDp: Float,
        status: VoyagerStatus?,
        fetchStatus: NothingStyle.FetchStatus,
        bob: Float = 0f,
        flow: Float? = null,
    ): NothingStyle.Layers {
        val (layers, canvases) = style.newLayers(widthDp, heightDp)
        val (mono, red) = canvases
        val pad = style.px(PAD_DP)
        val wPx = style.px(widthDp)
        val hPx = style.px(heightDp)
        val x0 = pad
        val x1 = wPx - pad

        if (status == null) {
            val y = style.drawHeader(mono, red, x0, x1, pad, "VOYAGER", if (fetchStatus.failing) "ERR" else "SETUP", fetchStatus.failing)
            val body = style.textPaint(style.mono, style.px(9.5f), 0.6f)
            val msg = if (fetchStatus.failing) fetchStatus.error ?: "FETCH FAILED" else "TAP TO LINK NORTH STAR"
            mono.drawText(style.clip(msg.uppercase(Locale.US), x1 - x0, body), x0, y + style.px(18f), body)
            return layers
        }

        val compact = heightDp < 195f || widthDp < 140f
        val project = status.repo.substringAfter('/', status.repo)
        val topY = style.drawHeader(
            mono, red, x0, x1, pad,
            title = project,
            rightText = if (compact) "${status.planDone}/${status.planTotal}" else status.statusLabel,
            rightHot = !compact && status.isAlert,
            scale = if (compact) 0.9f else 1f,
        )

        val stageTop = topY + style.px(2f)
        val stageBottom = hPx - pad
        val stageH = max(style.px(70f), stageBottom - stageTop)
        val stageW = x1 - x0

        // Corner telemetry
        val hdgStr = "%03d°".format(Locale.US, status.headingDeg)
        val kPaint = style.textPaint(style.mono, style.px(8f), 0.52f)
        val vPaint = style.textPaint(style.monoMedium, style.px(10.5f), 0.96f)
        val vRedPaint = style.textPaint(style.monoMedium, style.px(10.5f), 1f)
        val hdgPaint = style.textPaint(style.ndot, style.px(if (compact) 15f else 17f), 1f)

        // Top-left: HDG
        val tlKeyBase = stageTop - kPaint.ascent()
        mono.drawText("HDG", x0, tlKeyBase, kPaint)
        (if (status.isAlert) red else mono).drawText(hdgStr, x0, tlKeyBase + style.px(15f), hdgPaint)

        if (!compact) {
            // Top-right: WIND
            val windTxt = when (status.wind) {
                VoyagerWind.TAILWIND -> "TAIL ↑"
                VoyagerWind.CALM -> "CALM ·"
                VoyagerWind.HEADWIND -> "HEAD ↓"
            }
            val wHot = status.wind == VoyagerWind.HEADWIND
            val trKw = kPaint.measureText("WIND")
            mono.drawText("WIND", x1 - trKw, tlKeyBase, kPaint)
            val wp = if (wHot) vRedPaint else vPaint
            (if (wHot) red else mono).drawText(windTxt, x1 - wp.measureText(windTxt), tlKeyBase + style.px(12f), wp)

            // Bottom-left: waypoints reached
            val blValY = stageBottom - style.px(2f)
            val blKeyY = blValY - style.px(12f)
            mono.drawText("WAYPOINTS", x0, blKeyY, kPaint)
            mono.drawText("${status.planDone}/${status.planTotal} DONE", x0, blValY, vPaint)

            // Bottom-right: reefs hit (PRs that crossed a non-goal)
            val reefTxt = "${status.reefsHit} HIT"
            val hit = status.reefsHit > 0
            mono.drawText("REEFS", x1 - kPaint.measureText("REEFS"), blKeyY, kPaint)
            val dp = if (hit) vRedPaint else vPaint
            (if (hit) red else mono).drawText(reefTxt, x1 - dp.measureText(reefTxt), blValY, dp)
        }

        // Virtual pixel stage centered in the widget
        val stageSize = min(stageW, stageH)
        val pixelUnit = max(1f, stageSize / 106f)
        val cx = wPx / 2f
        val cy = stageTop + stageH * (if (compact) 0.56f else 0.57f)

        drawSeaScene(mono, red, cx, cy, pixelUnit, status, compact, bob, flow)

        // A failed refresh is the only thing allowed along the bottom edge.
        if (fetchStatus.failing) {
            val bang = style.textPaint(style.ndot, style.px(12f), 1f)
            red.drawText("!", cx - bang.measureText("!") / 2f, stageBottom - style.px(2f), bang)
        }

        return layers
    }

    private fun drawSeaScene(
        mono: Canvas,
        red: Canvas,
        cx: Float,
        cy: Float,
        u: Float,
        status: VoyagerStatus,
        compact: Boolean,
        bob: Float,
        flow: Float?,
    ) {
        fun pxRect(canvas: Canvas, gx: Float, gy: Float, gw: Float, gh: Float, paint: Paint) {
            val l = cx + gx * u
            val t = cy + gy * u
            canvas.drawRect(l, t, l + gw * u, t + gh * u, paint)
        }

        val ringSoft = style.fillPaint(0.18f)
        val ringStrong = style.fillPaint(0.48f)
        val redFull = style.fillPaint(1f)
        val waterPaint = style.fillPaint(0.22f)

        // 1. Compass ring (full) or subtle sea halo (compact)
        if (!compact) {
            val r = 41f
            val steps = 40
            for (i in 0 until steps) {
                val a = (i.toDouble() / steps) * 2.0 * PI - PI / 2.0
                val rx = (cos(a) * r).roundToInt().toFloat()
                val ry = (-3f + sin(a) * r * 0.88).roundToInt().toFloat()
                val cardinal = i % 10 == 0
                val sz = if (cardinal) 1.8f else 1.1f
                if (i == 0) pxRect(red, rx, ry, sz, sz, redFull)
                else pxRect(mono, rx, ry, sz, sz, if (cardinal) ringStrong else ringSoft)
            }
            val hRad = Math.toRadians(status.headingDeg.toDouble()) - PI / 2.0
            val tx = (cos(hRad) * r).roundToInt().toFloat()
            val ty = (-3f + sin(hRad) * r * 0.88).roundToInt().toFloat()
            pxRect(red, tx - 1f, ty - 1f, 3f, 3f, redFull)
        } else {
            for (i in 0 until 18) {
                val a = (i.toDouble() / 18.0) * 2.0 * PI
                pxRect(mono, (cos(a) * 30f).roundToInt().toFloat(), (13f + sin(a) * 9f).roundToInt().toFloat(), 1.2f, 1.2f, ringSoft)
            }
        }

        // 2. North Star at top center
        val starCanvas = if (status.isAlert) red else mono
        val starPaint = style.fillPaint(1f)
        val starY = if (compact) -42f else -48f
        val arm = 4
        pxRect(starCanvas, -1f, starY, 2f, 2f, starPaint)
        for (d in 1..arm) {
            pxRect(starCanvas, -1f, starY - d, 2f, 1f, starPaint)
            pxRect(starCanvas, -1f, starY + 1 + d, 2f, 1f, starPaint)
            pxRect(starCanvas, -1f - d, starY, 1f, 2f, starPaint)
            pxRect(starCanvas, 1f + d, starY, 1f, 2f, starPaint)
        }
        pxRect(starCanvas, -3f, starY - 2f, 1f, 1f, starPaint)
        pxRect(starCanvas, 2f, starY - 2f, 1f, 1f, starPaint)
        pxRect(starCanvas, -3f, starY + 3f, 1f, 1f, starPaint)
        pxRect(starCanvas, 2f, starY + 3f, 1f, 1f, starPaint)

        // 3. Water ripples
        for (i in -3..3) {
            val wx = i * 9f
            val wy = 19f + (sin(i.toDouble()) * 1.2).toFloat()
            pxRect(mono, wx, wy, 4f, 1.1f, waterPaint)
        }

        // 4. Wind streamlines in perspective: far points converge towards the North Star and
        // shrink; those beyond the ship are drawn before it and nearer ones after.
        val wind = if (status.wind == VoyagerWind.CALM) emptyList() else windPoints(status.wind, flow)
        val windCanvas = if (status.isAlert) red else mono
        fun drawWind(points: List<WindPoint>) {
            for (p in points) pxRect(windCanvas, p.sx - p.size / 2f, p.sy - p.size / 2f, p.size, p.size, style.fillPaint(p.alpha))
        }
        drawWind(wind.filter { it.z > 0f })

        // 5. 3D Voxel Mini-Galleon
        val headingRad = Math.toRadians(status.headingDeg.toDouble())
        val charmYaw = 0.42 * cos(headingRad * 2.0)
        val yaw = headingRad + charmYaw
        val cosY = cos(yaw).toFloat()
        val sinY = sin(yaw).toFloat()
        val pitch = CAMERA_PITCH + bob * 0.012f // a slight rock with each swell
        val cosP = cos(pitch.toDouble()).toFloat()
        val sinP = sin(pitch.toDouble()).toFloat()

        val scale = if (compact) 2.05f else 2.28f
        val voxels = buildGalleonVoxels(status.wind)
        val projected = voxels.map { pt ->
            val rx = pt.x * cosY + pt.z * sinY
            val rz = -pt.x * sinY + pt.z * cosY
            val ry = pt.y
            val sx = rx * scale
            val sy = DECK_Y + bob - (ry * cosP + rz * sinP) * scale
            val depth = -rz * cosP + ry * sinP
            Projected(sx, sy, depth, pt.mat)
        }.sortedBy { it.depth }

        val vSize = if (compact) 2.2f else 2.5f
        fun voxelPaint(alpha: Float): Paint = style.fillPaint(alpha).apply {
            isAntiAlias = false
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
        val clearPaint = Paint().apply {
            isAntiAlias = false
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        val paints = mapOf(
            Mat.HULL_DARK to voxelPaint(0.28f),
            Mat.HULL to voxelPaint(0.48f),
            Mat.RAIL to voxelPaint(0.76f),
            Mat.DECK to voxelPaint(0.36f),
            Mat.MAST to voxelPaint(0.68f),
            Mat.SAIL to voxelPaint(1.0f),
            Mat.SAIL_SHADE to voxelPaint(0.72f),
            Mat.SAIL_DOT to voxelPaint(if (status.isAlert) 1.0f else 0.12f),
            Mat.FLAG to voxelPaint(1.0f),
            Mat.WINDOW to voxelPaint(0.96f),
            Mat.FIGUREHEAD to voxelPaint(1.0f),
        )

        for (p in projected) {
            val isRed = p.mat == Mat.FLAG || (p.mat == Mat.SAIL_DOT && status.isAlert)
            val gx = floor(p.sx)
            val gy = floor(p.sy)
            if (isRed) {
                pxRect(mono, gx, gy, vSize, vSize, clearPaint)
                pxRect(red, gx, gy, vSize, vSize, paints.getValue(p.mat))
            } else {
                pxRect(red, gx, gy, vSize, vSize, clearPaint) // hide red wind behind the ship
                pxRect(mono, gx, gy, vSize, vSize, paints.getValue(p.mat))
            }
        }

        drawWind(wind.filter { it.z <= 0f })
    }

    private class WindPoint(val sx: Float, val sy: Float, val z: Float, val size: Float, val alpha: Float)

    /**
     * Streams running along the north-south axis beside the ship, each ending in a curl at its
     * leading end: away from the viewer (towards the star) for a tailwind, towards the viewer for
     * a headwind. World units match the voxels; +z is north, i.e. further from the camera.
     * A non-null [flow] sends bright gusts along each stream in the direction of the wind.
     */
    private fun windPoints(wind: VoyagerWind, flow: Float?): List<WindPoint> {
        val tail = wind == VoyagerWind.TAILWIND
        val out = ArrayList<WindPoint>(400)
        /** [along] is the distance down the stream: 0 at its tail, 1 where the curl starts. */
        fun add(x: Float, y: Float, z: Float, strength: Float, along: Float) {
            val gust = flow?.let {
                val phase = along * GUSTS_PER_STREAM - it
                val behindCrest = 1f - (phase - floor(phase))
                (1f - behindCrest * 1.6f).coerceAtLeast(0f)
            }
            val near = WIND_FOCAL / (WIND_FOCAL + z) // > 1 in front of the mast, < 1 beyond it
            val sx = x * near * WIND_SCALE
            val ground = HORIZON_Y + (DECK_Y - HORIZON_Y) * near
            val sy = ground - y * cos(CAMERA_PITCH.toDouble()).toFloat() * near * WIND_SCALE
            val depthFade = (0.35f + 0.65f * (near - 0.6f) / 0.8f).coerceIn(0.35f, 1f)
            val size = 1.5f * near * (if (gust == null) 1f else 0.8f + 0.6f * gust)
            val alpha = if (gust == null) strength else strength * 0.3f + gust * 0.8f
            out += WindPoint(sx, sy, z, size, (alpha * depthFade).coerceIn(0.08f, 1f))
        }
        // x beside the ship, height above the water, tail z, head z (given for a tailwind).
        val streams = listOf(
            Stream(-12f, 1f, -10f, 9f),
            Stream(12.5f, 4f, -7f, 15f),
            Stream(-11f, 11f, -2f, 19f),
            Stream(11f, 13f, -10f, 5f),
        )
        for ((x, height, south, north) in streams) {
            val from = if (tail) south else north
            val to = if (tail) north else south
            val side = if (x < 0f) -1f else 1f
            val steps = 22
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                add(x + side * sin(t * PI).toFloat() * 1.2f, height, from + (to - from) * t, 0.12f + 0.78f * t, along = t)
            }
            // The curl lifts off the head and winds outwards, shrinking.
            for (i in 1..20) {
                val t = i / 20f
                val a = t * 1.7f * PI.toFloat()
                val r = 2.8f * (1f - 0.55f * t)
                val ahead = if (tail) 1f else -1f
                add(x + side * r * sin(a), height + 2.8f - r * cos(a), to + ahead * 1.5f * sin(a), 0.9f - 0.35f * t, along = 1f + 0.5f * t)
            }
        }
        return out
    }

    private data class Stream(val x: Float, val height: Float, val south: Float, val north: Float)

    private fun buildGalleonVoxels(wind: VoyagerWind): List<Voxel> {
        val v = ArrayList<Voxel>(420)

        // Plump rounded galleon hull
        for (z in -7..8) {
            val halfW = when {
                z <= -6 -> 2.6f
                z <= 3 -> 3.8f
                z == 4 -> 3.3f
                z == 5 -> 2.6f
                z == 6 -> 1.8f
                z == 7 -> 1.0f
                else -> 0.3f
            }
            for (y in 0..3) {
                val yScale = when (y) {
                    0 -> 0.62f
                    1 -> 0.85f
                    else -> 1.0f
                }
                val w = max(0, (halfW * yScale).roundToInt())
                for (x in -w..w) {
                    val isEdge = abs(x) == w || z == -7 || z == 8
                    when {
                        y == 0 -> v += Voxel(x.toFloat(), 0f, z.toFloat(), Mat.HULL_DARK)
                        y == 3 -> v += Voxel(x.toFloat(), 3f, z.toFloat(), if (isEdge) Mat.RAIL else Mat.DECK)
                        isEdge -> {
                            val porthole = y == 2 && (z == -2 || z == 1 || z == 4) && abs(x) == w
                            val mat = if (porthole) Mat.WINDOW else if (y == 1) Mat.HULL_DARK else Mat.HULL
                            v += Voxel(x.toFloat(), y.toFloat(), z.toFloat(), mat)
                        }
                    }
                }
            }
        }

        // Raised stern castle / captain's cabin
        for (z in -7..-4) {
            val w = if (z == -7) 2 else 3
            for (y in 4..5) {
                for (x in -w..w) {
                    val isEdge = abs(x) == w || z == -7 || z == -4
                    if (y == 5) {
                        v += Voxel(x.toFloat(), 5f, z.toFloat(), if (isEdge) Mat.RAIL else Mat.DECK)
                    } else if (isEdge) {
                        val backWin = z == -7 && (x == -1 || x == 1)
                        v += Voxel(x.toFloat(), 4f, z.toFloat(), if (backWin) Mat.WINDOW else Mat.HULL)
                    }
                }
            }
        }
        v += Voxel(0f, 6f, -7f, Mat.WINDOW)

        // Bowsprit + cute figurehead
        v += Voxel(0f, 4f, 8f, Mat.MAST)
        v += Voxel(0f, 5f, 9.5f, Mat.MAST)
        v += Voxel(0f, 6f, 11f, Mat.FIGUREHEAD)
        v += Voxel(-0.6f, 5.5f, 10.6f, Mat.FIGUREHEAD)
        v += Voxel(0.6f, 5.5f, 10.6f, Mat.FIGUREHEAD)

        // Main mast + crow's nest
        for (y in 4..17) v += Voxel(0f, y.toFloat(), 0.8f, Mat.MAST)
        for (x in -1..1) for (z in 0..1) v += Voxel(x.toFloat(), 15f, z + 0.3f, Mat.RAIL)

        // Billowing square mainsail & topsail
        val puffBase = when (wind) {
            VoyagerWind.TAILWIND -> 2.6f
            VoyagerWind.CALM -> 1.2f
            VoyagerWind.HEADWIND -> 0.4f
        }
        for (x in -7..7) {
            v += Voxel(x.toFloat(), 11.4f, 1.3f, Mat.MAST)
            v += Voxel(x.toFloat(), 5.8f, 1.3f, Mat.MAST)
        }
        for (x in -5..5) v += Voxel(x.toFloat(), 15.2f, 1.3f, Mat.MAST)

        for (y in 6..11) {
            val vCurve = sin(((y - 5.6) / 5.8) * PI).toFloat()
            for (x in -6..6) {
                val hCurve = cos((x / 6.8) * (PI / 2.0)).toFloat()
                val zSail = 1.4f + puffBase * vCurve * hCurve
                val emblem = ((y == 8 || y == 9) && x == 0) || (y == 8 && abs(x) == 1)
                val shade = abs(x) == 6 || y == 6
                val mat = when {
                    emblem -> Mat.SAIL_DOT
                    shade -> Mat.SAIL_SHADE
                    else -> Mat.SAIL
                }
                v += Voxel(x.toFloat(), y.toFloat(), zSail, mat)
            }
        }

        val topYs = floatArrayOf(13f, 13.75f, 14.5f)
        for (y in topYs) {
            val vCurve = (0.75 + 0.25 * sin(((y - 12.8) / 2.2) * PI)).toFloat()
            for (x in -4..4) {
                val hCurve = cos((x / 4.8) * (PI / 2.0)).toFloat()
                val zSail = 1.4f + puffBase * 0.75f * vCurve * hCurve
                v += Voxel(x.toFloat(), y, zSail, if (abs(x) == 4) Mat.SAIL_SHADE else Mat.SAIL)
            }
        }

        // Nothing-red pennant flag
        val flagDir = if (wind == VoyagerWind.HEADWIND) -1f else 1f
        val wave1 = 0.45f
        val wave2 = -0.6f
        v += Voxel(0f, 18f, 0.8f, Mat.FLAG)
        v += Voxel(wave1 * 0.4f, 18f, 0.8f + flagDir * 1.2f, Mat.FLAG)
        v += Voxel(wave1 * 0.8f, 18f, 0.8f + flagDir * 2.4f, Mat.FLAG)
        v += Voxel(wave2, 17.6f, 0.8f + flagDir * 3.6f, Mat.FLAG)
        v += Voxel(wave1 * 0.3f, 17.2f, 0.8f + flagDir * 1.4f, Mat.FLAG)

        return v
    }

    fun composite(layers: NothingStyle.Layers, foreground: Int = 0xFFFFFFFF.toInt(), background: Int = 0xFF1B1B1D.toInt()) =
        style.composite(layers, foreground = foreground, background = background)

    companion object {
        private const val PAD_DP = 14f
        private const val CAMERA_PITCH = 0.42f
        /** Screen row (virtual pixels) of the water under the mast, and of the wind's vanishing line. */
        private const val DECK_Y = 14f
        private const val HORIZON_Y = -34f
        private const val WIND_FOCAL = 34f
        private const val WIND_SCALE = 2.28f
        private const val GUSTS_PER_STREAM = 1.5f
    }
}
