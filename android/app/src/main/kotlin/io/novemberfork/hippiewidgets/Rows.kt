package io.novemberfork.hippiewidgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import kotlin.math.abs

/** A cream card of settings, one to a row. Rows given an `item` can be
 *  dragged into another order by their handle. */
class Rows<T : Any>(context: Context, private val reordered: (List<T>) -> Unit = {}) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        clipToOutline = true
        background = GradientDrawable().apply {
            cornerRadius = context.dp(16).toFloat()
            setColor(context.getColor(R.color.van_cream))
        }
    }

    /** The second line of a row, to fill in when it's known. */
    class Row(val view: LinearLayout, private val under: TextView) {
        var detail: String
            get() = under.text.toString()
            set(value) {
                under.text = value
                under.visibility = if (value.isEmpty()) GONE else VISIBLE
            }
    }

    /**
     * `open` makes the row a way in to another screen, with an arrow, or with
     * `action` written on a button. `flip` gives it a
     * switch: it's told the new position, and answers whether that's allowed.
     */
    fun add(
        title: String, detail: String = "", item: T? = null, open: (() -> Unit)? = null, action: String? = null,
        on: Boolean = false, flip: ((Boolean) -> Boolean)? = null,
    ): Row {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(64)
            tag = item
        }
        if (item != null) row.addView(handle(row, title), LayoutParams(context.dp(48), context.dp(56)))
        val under = TextView(context)
        val words = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(64)
            setPadding(context.dp(if (item == null) 18 else 0), context.dp(8), context.dp(4), context.dp(8))
            addView(TextView(context).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(under)
        }
        row.addView(words, LayoutParams(0, -2, 1f))
        if (open != null) {
            words.setOnClickListener { open() }
            if (action != null) row.addView(TextView(context).apply {
                text = action
                textSize = 16f
                gravity = Gravity.CENTER
                contentDescription = "$action $title"
                setTextColor(context.getColor(R.color.van_cream))
                setPadding(context.dp(18), 0, context.dp(18), 0)
                background = GradientDrawable().apply {
                    cornerRadius = context.dp(10).toFloat()
                    setColor(context.getColor(R.color.van_ink))
                }
                setOnClickListener { open() }
            }, LayoutParams(-2, context.dp(44)).apply { marginEnd = context.dp(14) })
            else row.addView(TextView(context).apply {
                text = "›"
                textSize = 26f
                gravity = Gravity.CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                setOnClickListener { open() }
            }, LayoutParams(context.dp(36), context.dp(56)))
        }
        if (flip != null) row.addView(Switch(context).apply {
            isChecked = on
            contentDescription = title
            minimumHeight = context.dp(48)
            setPadding(context.dp(4), 0, context.dp(14), 0)
            setOnCheckedChangeListener { button, now -> if (!flip(now)) button.isChecked = !now }
        })
        addView(row, LayoutParams(-1, -2))
        return Row(row, under).also { it.detail = detail }
    }

    /** Three lines to drag the row by. Arrow keys and screen readers move it
     *  a place at a time. */
    @SuppressLint("ClickableViewAccessibility")
    private fun handle(row: LinearLayout, title: String) = TextView(context).apply {
        text = "≡"
        textSize = 26f
        gravity = Gravity.CENTER
        isFocusable = true
        contentDescription = "Move $title"
        var grabbedAt = 0f
        var moved = false
        setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    grabbedAt = e.rawY
                    moved = false
                    row.setBackgroundColor(context.getColor(R.color.van_held))
                    row.translationZ = context.dp(4).toFloat()
                }
                MotionEvent.ACTION_MOVE -> {
                    val by = e.rawY - grabbedAt
                    val way = if (by > 0) 1 else -1
                    val other = getChildAt(indexOfChild(row) + way)
                    if (other != null && abs(by) > other.height * 0.6f) {
                        // The row held keeps its place in the window, or the
                        // finger would lose it: its neighbour goes round it.
                        step(row, way)
                        grabbedAt += way * other.height
                        moved = true
                    }
                    row.translationY = if (getChildAt(indexOfChild(row) + way) == null) 0f else e.rawY - grabbedAt
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    row.animate().translationY(0f).setDuration(120)
                    row.translationZ = 0f
                    row.setBackgroundColor(Color.TRANSPARENT)
                    if (moved) tell()
                }
            }
            true
        }
        setOnKeyListener { _, code, e ->
            val way = when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> -1
                KeyEvent.KEYCODE_DPAD_DOWN -> 1
                else -> 0
            }
            // With shift, so that plain arrows still move between rows.
            if (way == 0 || !e.isShiftPressed) return@setOnKeyListener false
            if (e.action == KeyEvent.ACTION_DOWN && step(row, way)) tell()
            true
        }
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                val at = indexOfChild(row)
                if (at > 0) info.addAction(AccessibilityAction(R.id.move_up, "Move up"))
                if (at < childCount - 1) info.addAction(AccessibilityAction(R.id.move_down, "Move down"))
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val way = when (action) {
                    R.id.move_up -> -1
                    R.id.move_down -> 1
                    else -> return super.performAccessibilityAction(host, action, args)
                }
                return step(row, way).also { if (it) tell() }
            }
        }
    }

    /** Swaps a row with its neighbour, by moving the neighbour. */
    private fun step(row: View, way: Int): Boolean {
        val at = indexOfChild(row)
        val other = getChildAt(at + way) ?: return false
        removeView(other)
        addView(other, at)
        return true
    }

    @Suppress("UNCHECKED_CAST") // Only add() sets the tags.
    private fun tell() = reordered((0 until childCount).mapNotNull { getChildAt(it).tag as T? })
}
