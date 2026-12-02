package uk.org.fabio.nothinggh

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Captain's Log: shows the exact PR receipts pulling the Voyager galleon on/off course. */
class VoyagerLogActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RefreshJob.fetchNow(this) // tapping the widget also refreshes it
        val store = AppStore(this)
        val voyager = store.voyager()
        val style = NothingStyle(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0E0E10.toInt())
            val pad = style.px(20f).toInt()
            setPadding(pad, style.px(44f).toInt(), pad, pad)
        }

        fun label(text: String, sizeSp: Float, color: Int, tf: Typeface = style.mono, topDp: Float = 0f): TextView =
            TextView(this).apply {
                this.text = text
                textSize = sizeSp
                setTextColor(color)
                typeface = tf
                setPadding(0, style.px(topDp).toInt(), 0, 0)
            }

        if (voyager == null) {
            root.addView(label("CAPTAIN'S LOG", 20f, Color.WHITE, style.ndotCaps))
            root.addView(label("No Voyager status loaded yet. Configure a repo or URL in Settings.", 13f, 0xFFA0A0A8.toInt(), topDp = 12f))
        } else {
            val hdgColor = if (voyager.isAlert) 0xFFD71921.toInt() else Color.WHITE
            root.addView(label("CAPTAIN'S LOG · ${voyager.repo.uppercase(Locale.US)}", 16f, Color.WHITE, style.ndotCaps))
            root.addView(label(
                "HDG %03d° · %s · %s".format(Locale.US, voyager.headingDeg, voyager.statusLabel, voyager.wind.name),
                13f, hdgColor, style.monoMedium, topDp = 8f,
            ))
            root.addView(label("NORTH STAR: ${voyager.northStar}", 12f, 0xFFD0D0D6.toInt(), topDp = 10f))
            root.addView(label(
                "WAYPOINTS: ${voyager.planDone}/${voyager.planTotal} · DRIFT PRS: ${voyager.driftPrs}",
                11f, 0xFF9A9AA4.toInt(), topDp = 4f,
            ))
            root.addView(label("RECENT RECEIPTS", 11f, 0xFF8E8E96.toInt(), topDp = 18f))

            for (r in voyager.receipts) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundColor(0xFF1B1B1D.toInt())
                    val p = style.px(12f).toInt()
                    setPadding(p, p, p, p)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = style.px(8f).toInt() }
                    if (r.url.startsWith("http")) {
                        setOnClickListener {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url)))
                        }
                    }
                }
                val tagColor = if (r.bucket.isDrift) 0xFFD71921.toInt() else 0xFFFFFFFF.toInt()
                card.addView(label("#${r.number}  [${r.bucket.label}]  ${r.title}", 12f, tagColor, style.monoMedium))
                val wp = r.waypoint?.let { "$it · " }.orEmpty()
                card.addView(label("$wp${r.reason} (+${r.additions} -${r.deletions})", 11f, 0xFFA0A0AA.toInt(), topDp = 4f))
                root.addView(card)
            }
        }

        val btn = Button(this).apply {
            text = "OPEN SETTINGS"
            typeface = style.monoMedium
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFFD71921.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = style.px(20f).toInt() }
            setOnClickListener { startActivity(Intent(this@VoyagerLogActivity, SettingsActivity::class.java)) }
        }
        root.addView(btn)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0E0E10.toInt())
            addView(root)
        })
    }
}
