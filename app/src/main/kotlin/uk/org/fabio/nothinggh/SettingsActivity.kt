package uk.org.fabio.nothinggh

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Minimal Nothing-styled configuration and diagnostics screen. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = AppStore(this)
        val style = NothingStyle(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0E0E10.toInt())
            val pad = style.px(20f).toInt()
            setPadding(pad, style.px(44f).toInt(), pad, pad)
        }

        fun label(text: String, sizeSp: Float = 11f, color: Int = 0xFF9E9EA8.toInt(), tf: Typeface = style.mono, topDp: Float = 14f) =
            TextView(this).apply {
                this.text = text
                textSize = sizeSp
                setTextColor(color)
                typeface = tf
                setPadding(0, style.px(topDp).toInt(), 0, style.px(4f).toInt())
            }

        fun input(hintText: String, value: String, password: Boolean = false) = EditText(this).apply {
            hint = hintText
            setText(value)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF686872.toInt())
            setBackgroundColor(0xFF1B1B1D.toInt())
            typeface = style.mono
            textSize = 12f
            val p = style.px(12f).toInt()
            setPadding(p, p, p, p)
            if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        root.addView(label("NOTHING GITHUB WIDGETS", 20f, Color.WHITE, style.ndotCaps, topDp = 0f))
        root.addView(label("Heatmap · Issues/PRs/Discussions · Voyager", 11f, 0xFF9E9EA8.toInt(), topDp = 4f))

        root.addView(label("GITHUB PERSONAL ACCESS TOKEN"))
        val tokenInput = input("ghp_... or github_pat_...", store.githubToken, password = true)
        root.addView(tokenInput)

        root.addView(label("VOYAGER REPO (OWNER/REPO) OR STATUS.JSON URL"))
        val voyagerInput = input("Fabio-RibeiroB/ablift or https://.../status.json", store.voyagerSource)
        root.addView(voyagerInput)

        root.addView(label("GITHUB FEED FILTER"))
        val filterGroup = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val filters = listOf("ALL", "PR", "ISSUE", "DISCUSSION")
        val radioIds = filters.associateWith { android.view.View.generateViewId() }
        for (f in filters) {
            filterGroup.addView(RadioButton(this).apply {
                id = radioIds.getValue(f)
                text = f
                setTextColor(Color.WHITE)
                typeface = style.mono
                textSize = 11f
                isChecked = store.feedFilter == f
            })
        }
        root.addView(filterGroup)

        val redPeaksBox = CheckBox(this).apply {
            text = "Highlight peak heatmap days in Nothing Red"
            isChecked = store.heatmapRedPeaks
            setTextColor(Color.WHITE)
            typeface = style.mono
            textSize = 12f
        }
        val bobbingBox = CheckBox(this).apply {
            text = "Gentle bobbing animation on Voyager galleon"
            isChecked = store.voyagerBobbing
            setTextColor(Color.WHITE)
            typeface = style.mono
            textSize = 12f
        }
        root.addView(redPeaksBox)
        root.addView(bobbingBox)

        val saveBtn = Button(this).apply {
            text = "SAVE & REFRESH WIDGETS"
            typeface = style.monoMedium
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFFD71921.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = style.px(18f).toInt() }
            setOnClickListener {
                store.githubToken = tokenInput.text.toString()
                store.voyagerSource = voyagerInput.text.toString()
                store.heatmapRedPeaks = redPeaksBox.isChecked
                store.voyagerBobbing = bobbingBox.isChecked
                val selected = radioIds.entries.firstOrNull { it.value == filterGroup.checkedRadioButtonId }?.key ?: "ALL"
                store.feedFilter = selected
                RefreshJob.ensurePeriodic(this@SettingsActivity)
                RefreshJob.ensureThemeWatcher(this@SettingsActivity)
                RefreshJob.fetchNow(this@SettingsActivity)
                Toast.makeText(this@SettingsActivity, "Saved — refreshing widgets", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(saveBtn)

        root.addView(label("DIAGNOSTICS", topDp = 22f))
        val lastFetch = if (store.fetchedAt > 0L) style.clock(store.fetchedAt) else "never"
        val lastErr = store.lastError ?: "none"
        root.addView(label(
            "Theme: ${NothingTheme.diagnostics(this)}\nLast fetch: $lastFetch\nLast error: $lastErr",
            11f, 0xFFB0B0BA.toInt(), topDp = 4f,
        ))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0E0E10.toInt())
            addView(root)
        })
    }
}
