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
 * fluttering Nothing-red pennant flag, breezy wind streamlines & curls, and a North Star beacon.
 *
 * Auto-adapts by widget size:
 * - Compact (2x2): tight tile with North Star, mini-galleon, wind curls, and bold HDG readout.
 * - Full (2x3+): dotted Nothing Compass Ring + bearing tick + 4 corner telemetry readouts.
 *
 * Supports 4 animation frames (frame = 0..3) for gentle bobbing inside Android's ViewFlipper.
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
        frame: Int = 0,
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
        val topY = style.drawHeader(
            mono, red, x0, x1, pad,
            title = "VOYAGER",
            rightText = if (compact) "${status.planDone}/${status.planTotal}" else status.statusLabel,
            rightHot = !compact && status.isAlert,
            scale = if (compact) 0.9f else 1f,
        )

        val footerH = style.px(16f)
        val stageTop = topY + style.px(2f)
        val stageBottom = hPx - pad - footerH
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

            // Bottom-left: PLAN
            val blValY = stageBottom - style.px(2f)
            val blKeyY = blValY - style.px(12f)
            mono.drawText("PLAN", x0, blKeyY, kPaint)
            mono.drawText("${status.planDone}/${status.planTotal}", x0, blValY, vPaint)

            // Bottom-right: DRIFT
            val driftTxt = "${status.driftPrs} PRS"
            val dHot = status.driftPrs > 0
            mono.drawText("DRIFT", x1 - kPaint.measureText("DRIFT"), blKeyY, kPaint)
            val dp = if (dHot) vRedPaint else vPaint
            (if (dHot) red else mono).drawText(driftTxt, x1 - dp.measureText(driftTxt), blValY, dp)
        }

        // Virtual pixel stage centered in the widget
        val stageSize = min(stageW, stageH)
        val pixelUnit = max(1f, stageSize / 106f)
        val cx = wPx / 2f
        val cy = stageTop + stageH * (if (compact) 0.56f else 0.57f)

        drawSeaScene(mono, red, cx, cy, pixelUnit, status, compact, frame)

        // Footer
        val footPaint = style.textPaint(style.mono, style.px(8.5f), 0.56f)
        val footY = hPx - pad - footPaint.descent()
        val shortRepo = status.repo.substringAfter('/', status.repo).uppercase(Locale.US)
        val leftFoot = if (compact) shortRepo else "$shortRepo · NORTH STAR"
        mono.drawText(style.clip(leftFoot, stageW * 0.68f, footPaint), x0, footY, footPaint)

        var rightX = x1
        if (fetchStatus.failing) {
            val bang = style.textPaint(style.ndot, style.px(12f), 1f)
            val bw = bang.measureText("!")
            red.drawText("!", rightX - bw, footY, bang)
            rightX -= bw + style.px(4f)
        }
        val tapHint = if (compact) {
            when {
                status.headingDeg < 25 -> "ON COURSE"
                status.headingDeg < 65 -> "DRIFT"
                status.headingDeg < 140 -> "SLOP!"
                else -> "OFF!"
            }
        } else "TAP LOG"
        mono.drawText(tapHint, rightX - footPaint.measureText(tapHint), footY, footPaint)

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
        frame: Int,
    ) {
        val phase = (frame % 4) * (PI / 2.0)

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
        val arm = if (frame % 2 == 0) 4 else 3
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
        val bobY = (sin(phase) * 1.8).toFloat()
        val rock = (sin(phase + 0.6) * 0.05).toFloat()
        for (i in -3..3) {
            val wx = i * 9f + if (i % 2 == 0) (frame % 3).toFloat() else -(frame % 3).toFloat()
            val wy = 19f + (sin(phase + i) * 1.2).toFloat()
            pxRect(mono, wx, wy, 4f, 1.1f, waterPaint)
        }

        // 4. Breezy wind streamlines + curls
        if (status.wind != VoyagerWind.CALM) {
            val dirY = if (status.wind == VoyagerWind.TAILWIND) 1f else -1f
            val windCanvas = if (status.isAlert) red else mono
            val windBright = style.fillPaint(if (status.isAlert) 0.85f else 0.52f)
            val windSoft = style.fillPaint(if (status.isAlert) 0.35f else 0.22f)
            val streams = listOf(
                Triple(-31f, -1f, 4f),
                Triple(31f, 1f, 18f),
                Triple(-21f, -1f, 32f),
                Triple(21f, 1f, 44f),
            )
            val shift = frame * 10f
            val tailPts = listOf(0f to 5f, 0f to 8f, 1f to 11f, 1f to 14f, 0f to 16f)
            val headPts = listOf(0f to 0f, 0f to -2f, 1f to -4f, 2f to -5f, 4f to -5f, 5f to -4f, 5f to -2f, 4f to -1f, 3f to -2f)
            for ((sx, flip, off) in streams) {
                val travel = (shift + off) % 52f
                val sy = if (dirY > 0f) 18f - travel else -24f + travel
                if (sy > -26f && sy < 19f) {
                    for ((tx, ty) in tailPts) {
                        pxRect(windCanvas, sx + tx * flip, sy + ty * dirY, 1.1f, 1.8f, windSoft)
                    }
                    for ((hx, hy) in headPts) {
                        pxRect(windCanvas, sx + hx * flip, sy + hy * dirY, 1.2f, 1.2f, windBright)
                    }
                }
            }
        }

        // 5. 3D Voxel Mini-Galleon
        val headingRad = Math.toRadians(status.headingDeg.toDouble())
        val charmYaw = 0.42 * cos(headingRad * 2.0)
        val yaw = headingRad + charmYaw
        val cosY = cos(yaw).toFloat()
        val sinY = sin(yaw).toFloat()
        val pitch = 0.42f + rock
        val cosP = cos(pitch.toDouble()).toFloat()
        val sinP = sin(pitch.toDouble()).toFloat()

        val scale = if (compact) 2.05f else 2.28f
        val voxels = buildGalleonVoxels(status.wind, phase)
        val projected = voxels.map { pt ->
            val rx = pt.x * cosY + pt.z * sinY
            val rz = -pt.x * sinY + pt.z * cosY
            val ry = pt.y
            val sx = rx * scale
            val sy = (14f + bobY) - (ry * cosP + rz * sinP) * scale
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
                pxRect(mono, gx, gy, vSize, vSize, paints.getValue(p.mat))
            }
        }
    }

    private fun buildGalleonVoxels(wind: VoyagerWind, phase: Double): List<Voxel> {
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
        val flutter = (sin(phase) * if (wind == VoyagerWind.HEADWIND) 0.35 else 0.16).toFloat()

        for (x in -7..7) {
            v += Voxel(x.toFloat(), 11.4f, 1.3f, Mat.MAST)
            v += Voxel(x.toFloat(), 5.8f, 1.3f, Mat.MAST)
        }
        for (x in -5..5) v += Voxel(x.toFloat(), 15.2f, 1.3f, Mat.MAST)

        for (y in 6..11) {
            val vCurve = sin(((y - 5.6) / 5.8) * PI).toFloat()
            for (x in -6..6) {
                val hCurve = cos((x / 6.8) * (PI / 2.0)).toFloat()
                val zSail = 1.4f + (puffBase + flutter) * vCurve * hCurve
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
                val zSail = 1.4f + (puffBase * 0.75f + flutter * 0.7f) * vCurve * hCurve
                v += Voxel(x.toFloat(), y, zSail, if (abs(x) == 4) Mat.SAIL_SHADE else Mat.SAIL)
            }
        }

        // Fluttering Nothing-red pennant flag
        val flagDir = if (wind == VoyagerWind.HEADWIND) -1f else 1f
        val wave1 = (sin(phase) * 0.65).toFloat()
        val wave2 = (sin(phase - 1.2) * 0.95).toFloat()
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
    }
}
