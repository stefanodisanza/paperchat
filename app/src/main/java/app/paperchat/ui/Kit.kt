package app.paperchat.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.paperkit.Ink

/**
 * The look of the Kompakt's own Messages app, on top of PaperKit's Ink.
 * Candidates for PaperKit: [bar], [thickLine], [DashedLine], [tapIcon], [bubble].
 *
 * Sizes follow the Kompakt system apps (measured on its screenshots), a step larger than
 * PaperKit's defaults: 18sp for names and messages, 14sp for dates, 24sp for screen titles.
 */
object Kit {
    const val BODY = 18f
    const val SMALL = 14f
    const val NAME = 22f
    const val TITLE = 24f

    const val THICK_DP = 2.5f
    const val ROW_DP = 66
    const val BAR_DP = 56

    /** Black background when pressed, transparent otherwise: E Ink feedback without outlines. */
    fun pressable(context: Context, radiusDp: Number = 8) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply {
            setColor(Color.BLACK); cornerRadius = Ink.dp(context, radiusDp).toFloat()
        })
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
    }

    fun text(context: Context, s: CharSequence, size: Float = BODY, bold: Boolean = false, lines: Int = 1) =
        Ink.text(context, s, size, bold, lines)

    fun small(context: Context, s: CharSequence) = Ink.text(context, s, SMALL).apply { setTextColor(Ink.DARK) }

    /** Icon without outline, like the Kompakt's top bar; inverts when pressed. */
    fun tapIcon(context: Context, icon: Int, description: CharSequence, onClick: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = Ink.colors
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = pressable(context)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    /** The main action of a bar (the Kompakt's "+"): white icon in a black rounded square; inverts when pressed. */
    fun primaryIcon(context: Context, icon: Int, description: CharSequence, onClick: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
            intArrayOf(Color.BLACK, Color.WHITE))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), Ink.box(context, Color.WHITE, 2, 8))
            addState(intArrayOf(), Ink.box(context, Color.BLACK, 2, 8))
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun iconParams(context: Context) = LinearLayout.LayoutParams(Ink.dp(context, 48), Ink.dp(context, 48))

    /** The thick black line under every top bar and above the writing bar. */
    fun thickLine(context: Context) = View(context).apply { setBackgroundColor(Color.BLACK) }

    fun thickParams(context: Context) = LinearLayout.LayoutParams(-1, Ink.dp(context, THICK_DP))

    /**
     * Top bar: big bold title on the left, icons on the right, thick line below.
     * Returns the bar's row so callers can add icons with [iconParams].
     */
    fun bar(context: Context, root: LinearLayout, title: CharSequence): LinearLayout {
        val row = Ink.row(context).apply { setPadding(Ink.dp(context, 14), 0, Ink.dp(context, 6), 0) }
        row.addView(text(context, title, TITLE, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row, LinearLayout.LayoutParams(-1, Ink.dp(context, BAR_DP)))
        root.addView(thickLine(context), thickParams(context))
        return row
    }

    /** Top bar with "←" before the title, as in the Kompakt's conversation screen. */
    fun backBar(context: Context, root: LinearLayout, title: CharSequence, onBack: () -> Unit): LinearLayout {
        val row = Ink.row(context).apply { setPadding(Ink.dp(context, 4), 0, Ink.dp(context, 6), 0) }
        row.addView(tapIcon(context, app.paperchat.R.drawable.ic_back, context.getString(app.paperchat.R.string.back), onBack),
            iconParams(context))
        row.addView(text(context, title, TITLE, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = Ink.dp(context, 8) })
        root.addView(row, LinearLayout.LayoutParams(-1, Ink.dp(context, BAR_DP)))
        root.addView(thickLine(context), thickParams(context))
        return row
    }

    /** Received messages: thin outline. Sent: thick outline. No fills, no grays. */
    fun bubbleBackground(context: Context, outgoing: Boolean, pressed: Boolean = false) = GradientDrawable().apply {
        setColor(if (pressed) Color.BLACK else Color.WHITE)
        setStroke(Ink.dp(context, if (outgoing) 2.2f else 1f), Color.BLACK)
        cornerRadius = Ink.dp(context, 9).toFloat()
    }

    fun bubble(context: Context, s: CharSequence, outgoing: Boolean, maxLines: Int) = TextView(context).apply {
        text = s
        textSize = BODY
        setTextColor(Ink.colors)
        includeFontPadding = false
        setLineSpacing(0f, 1.08f)
        this.maxLines = maxLines
        ellipsize = TextUtils.TruncateAt.END
        val h = Ink.dp(context, 11)
        val v = Ink.dp(context, 9)
        setPadding(h, v, h, v)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), bubbleBackground(context, outgoing, pressed = true))
            addState(intArrayOf(), bubbleBackground(context, outgoing))
        }
    }

    /** "• 23 nov •" between days. */
    fun dateSeparator(context: Context, label: String) = text(context, "•  $label  •", 16f).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.BLACK)
    }
}

/** Thin dashed line between the rows of a list (as in the Kompakt's Messages app). */
class DashedLine(context: Context) : View(context) {
    private val paint = Paint().apply {
        color = Color.BLACK
        strokeWidth = Ink.dp(context, 1).toFloat()
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(Ink.dp(context, 2.5f).toFloat(), Ink.dp(context, 2f).toFloat()), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val y = height / 2f
        canvas.drawLine(0f, y, width.toFloat(), y, paint)
    }
}

/** Bold variant used for unread chats and names. */
fun TextView.bold(on: Boolean = true) = apply { typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
