package com.pawboard.keyboard.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.pawboard.keyboard.config.ConfigValidator

object ColorPickerDialog {
    private val SWATCHES = listOf(
        "#FFFFFF", "#F7F8FA", "#E5E9EF", "#D9E0EA", "#B8C0CC", "#3B4252", "#1D222B", "#1C1C22",
        "#F25C78", "#FF9EB5", "#F48FB1", "#E06C9F", "#FF7A59", "#F08A24", "#E38B3A", "#DF9245",
        "#4C9BE8", "#DFECF8", "#66B36F", "#4F9A65", "#DCE9DC", "#7C513D", "#E9E0D9", "#F4EBD9"
    )

    fun show(
        context: Context,
        title: String,
        initialColor: Int,
        includeAlpha: Boolean = false,
        onPicked: (Int) -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        var currentColor = initialColor

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }

        val preview = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (42 * density).toInt()).apply {
                bottomMargin = (12 * density).toInt()
            }
        }
        val hexInput = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            hint = if (includeAlpha) "#AARRGGBB" else "#RRGGBB"
            setText(ConfigValidator.formatHexColor(currentColor, includeAlpha))
        }

        val rBar = buildChannelBar(context, "R", Color.red(currentColor))
        val gBar = buildChannelBar(context, "G", Color.green(currentColor))
        val bBar = buildChannelBar(context, "B", Color.blue(currentColor))
        val aBar = if (includeAlpha) buildChannelBar(context, "A", Color.alpha(currentColor)) else null

        var syncing = false
        fun refreshPreview(updateText: Boolean) {
            preview.background = GradientDrawable().apply {
                cornerRadius = 10 * density
                setColor(currentColor)
                setStroke((1 * density).toInt(), 0x33000000)
            }
            if (updateText) {
                syncing = true
                hexInput.setText(ConfigValidator.formatHexColor(currentColor, includeAlpha))
                syncing = false
            }
        }

        fun updateFromBars() {
            if (syncing) return
            currentColor = Color.argb(
                aBar?.second?.progress ?: 255,
                rBar.second.progress,
                gBar.second.progress,
                bBar.second.progress
            )
            refreshPreview(true)
        }

        val barListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) updateFromBars()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
        rBar.second.setOnSeekBarChangeListener(barListener)
        gBar.second.setOnSeekBarChangeListener(barListener)
        bBar.second.setOnSeekBarChangeListener(barListener)
        aBar?.second?.setOnSeekBarChangeListener(barListener)

        // Swatch grid
        val grid = GridLayout(context).apply {
            columnCount = 8
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (10 * density).toInt()
            }
        }
        val swatchSize = (30 * density).toInt()
        val margin = (4 * density).toInt()
        for (hex in SWATCHES) {
            val col = ConfigValidator.parseHexColor(hex) ?: continue
            val chip = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(col)
                    setStroke((1 * density).toInt(), 0x33000000)
                }
                layoutParams = GridLayout.LayoutParams().apply {
                    width = swatchSize
                    height = swatchSize
                    setMargins(margin, margin, margin, margin)
                }
                setOnClickListener {
                    syncing = true
                    currentColor = if (includeAlpha) Color.argb(aBar?.second?.progress ?: 255, Color.red(col), Color.green(col), Color.blue(col)) else col
                    rBar.second.progress = Color.red(currentColor)
                    gBar.second.progress = Color.green(currentColor)
                    bBar.second.progress = Color.blue(currentColor)
                    syncing = false
                    refreshPreview(true)
                }
            }
            grid.addView(chip)
        }

        root.addView(preview)
        root.addView(hexInput)
        root.addView(rBar.first)
        root.addView(gBar.first)
        root.addView(bBar.first)
        aBar?.let { root.addView(it.first) }
        root.addView(grid)
        refreshPreview(false)

        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(root)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Chọn") { _, _ ->
                val typed = ConfigValidator.parseHexColor(hexInput.text.toString())
                onPicked(typed ?: currentColor)
            }
            .show()
    }

    private fun buildChannelBar(context: Context, label: String, initial: Int): Pair<LinearLayout, SeekBar> {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tv = TextView(context).apply {
            text = label
            width = (24 * context.resources.displayMetrics.density).toInt()
        }
        val bar = SeekBar(context).apply {
            max = 255
            progress = initial
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(tv)
        row.addView(bar)
        return row to bar
    }
}
