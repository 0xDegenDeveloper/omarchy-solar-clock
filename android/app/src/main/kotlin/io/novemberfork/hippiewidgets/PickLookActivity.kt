package io.novemberfork.hippiewidgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.novemberfork.hippiewidgets.core.Look
import kotlin.concurrent.thread

/**
 * Chooses the look for one widget. The launcher opens it when a widget is
 * placed, and from the widget's edit button where it has one; the app opens
 * it too. Leaving without choosing changes nothing, and on placing, adds
 * nothing.
 */
class PickLookActivity : Activity() {
    @Volatile private var closed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val answer = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        setResult(RESULT_CANCELED, answer)
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val pad = dp(24)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        column.addView(TextView(this).apply {
            text = "Choose a look"
            textSize = 22f
            typeface = Typeface.MONOSPACE
        })
        val rows = lookBook(this).looks().map { look ->
            val name = "${look.name}  ·  ${look.place?.name?.takeIf { it.isNotBlank() } ?: "No place yet"}"
            val picture = ImageView(this)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                contentDescription = name
                addView(picture, LinearLayout.LayoutParams(-1, dp(160)))
                addView(TextView(context).apply {
                    text = name
                    textSize = 16f
                }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                setOnClickListener { choose(widget, look, answer) }
            }
            column.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
            look to picture
        }
        column.addView(TextView(this).apply {
            text = "Make and edit looks in the Hippie Widgets app."
            alpha = 0.85f
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(28) })

        val page = ScrollView(this).apply { addView(column) }
        setContentView(page)
        keepClearOfBars(page)
        draw(rows)
    }

    override fun onDestroy() {
        closed = true
        super.onDestroy()
    }

    /** One at a time: the engine only draws one at a time anyway. */
    private fun draw(rows: List<Pair<Look, ImageView>>) {
        val width = resources.displayMetrics.widthPixels - dp(48)
        thread(name = "hippie-widgets-looks") {
            for ((look, picture) in rows) {
                if (closed) return@thread
                val drawn = drawShowing(this, look.opening(), width, dp(160), noPlace = "Choose a place in the app")
                val backdrop = backdrop(look)
                runOnUiThread {
                    picture.setImageBitmap(drawn.pictures.first())
                    (picture.parent as View).contentDescription = "${look.name}. ${drawn.words}"
                    picture.background = backdrop
                }
            }
        }
    }

    private fun choose(widget: Int, look: Look, answer: Intent) {
        lookBook(this).assign(widget, look.id)
        // Android leaves a new widget's first drawing to this screen.
        SolarWidget.refresh(this, widget)
        SolarWidget.scheduleTicks(this)
        setResult(RESULT_OK, answer)
        finish()
    }
}
