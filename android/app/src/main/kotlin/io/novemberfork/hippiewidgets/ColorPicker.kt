package io.novemberfork.hippiewidgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import io.novemberfork.hippiewidgets.core.Custom
import kotlin.math.roundToInt

/** Sliders for a colour, each showing what it would do, and its code to type.
 *  `picked` hears every step of a drag, and then once more, with `done`. */
@SuppressLint("ViewConstructor")
class ColorPicker(context: Context, private val picked: (color: Int, done: Boolean) -> Unit) : LinearLayout(context) {
    /** Between the sliders and the code: near what it's about, without moving
     *  the sliders from under a finger. */
    val under = LinearLayout(context).apply { orientation = VERTICAL }

    /** Hue, strength and brightness. Kept, since grey has no hue of its own. */
    private val hsv = floatArrayOf(0f, 0f, 0f)
    private var filling = false

    private inner class Slider(name: String, val part: Int, val most: Int) {
        val track = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0, 0)).apply {
            cornerRadius = context.dp(7).toFloat()
            setStroke(context.dp(1), context.getColor(R.color.ink))
        }
        val bar = SeekBar(context).apply {
            max = most
            contentDescription = name
            progressDrawable = ColorDrawable(Color.TRANSPARENT)
            background = InsetDrawable(track, context.dp(8), context.dp(17), context.dp(8), context.dp(17))
            // The background brings padding of its own, so after it.
            setPadding(context.dp(16), 0, context.dp(16), 0)
            splitTrack = false
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setSize(context.dp(26), context.dp(26))
                setColor(Color.WHITE)
                setStroke(context.dp(3), context.getColor(R.color.ink))
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, byHand: Boolean) {
                    if (!byHand) return
                    hsv[part] = if (part == 0) value.toFloat() else value / 100f
                    paint()
                    // Keys and screen readers move it without a drag.
                    picked(Color.HSVToColor(hsv), !dragging)
                }
                override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    dragging = false
                    picked(Color.HSVToColor(hsv), true)
                }
            })
        }

        fun paint() {
            bar.progress = (if (part == 0) hsv[0] else hsv[part] * 100).roundToInt()
            track.colors = when (part) {
                0 -> IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f % 360, 1f, 1f)) }
                1 -> intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])), Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2])))
                else -> intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
            }
        }
    }

    private var dragging = false
    private val sliders = listOf(Slider("Color", 0, 359), Slider("Strength", 1, 100), Slider("Brightness", 2, 100))
    private val code = EditText(context).apply {
        setSingleLine()
        hint = "17595C"
        contentDescription = "Color code"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        filters = arrayOf(InputFilter.LengthFilter(7))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (filling) return
                val typed = Custom.parse(s?.toString()) ?: return
                Color.colorToHSV(typed, hsv)
                sliders.forEach { it.paint() }
                picked(typed, true)
            }
        })
    }

    init {
        orientation = VERTICAL
        fun row(name: String) = LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = name; alpha = 0.85f }, LayoutParams(context.dp(84), -2))
            this@ColorPicker.addView(this, LayoutParams(-1, -2))
        }
        for (s in sliders) row(s.bar.contentDescription.toString()).addView(s.bar, LayoutParams(0, context.dp(48), 1f))
        addView(under, LayoutParams(-1, -2))
        row("Code").addView(code, LayoutParams(context.dp(130), context.dp(48)))
    }

    private fun paint() {
        sliders.forEach { it.paint() }
        write(Color.HSVToColor(hsv))
    }

    private fun write(color: Int) {
        filling = true
        code.setText(Custom.hex(color))
        filling = false
    }

    fun show(color: Int) {
        // Unless it's the one it has: working it out again could shift them.
        if (Color.HSVToColor(hsv) != color) Color.colorToHSV(color, hsv)
        sliders.forEach { it.paint() }
        if (Custom.parse(code.text.toString()) != color) write(color)
    }
}
