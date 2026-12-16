package com.fire17.genie

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

                                                                                  
object Ui {
    const val BG = 0xFF0A1020.toInt()
    const val GOLD = 0xFFF5C542.toInt()
    const val INK = 0xFFFFFFFF.toInt()
    const val DIM = 0xFFB8C2D9.toInt()
    const val OK = 0xFF3DDC84.toInt()
    const val RED = 0xFFE5484D.toInt()

    fun Context.dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    fun column(ctx: Context) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setBackgroundColor(BG)
        gravity = Gravity.CENTER_HORIZONTAL
        with(ctx) { setPadding(dp(20), dp(28), dp(20), dp(28)) }
    }

    fun text(ctx: Context, s: String, sp: Float, color: Int = INK, bold: Boolean = false) = TextView(ctx).apply {
        text = s
        textDirection = View.TEXT_DIRECTION_RTL
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.15f)
    }

    fun button(ctx: Context, s: String, fill: Int, ink: Int = BG, onClick: () -> Unit) = Button(ctx).apply {
        text = s
        isAllCaps = false
        setTextColor(ink)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
        setTypeface(typeface, Typeface.BOLD)
        background = GradientDrawable().apply { setColor(fill); cornerRadius = ctx.dp(22).toFloat() }
        minHeight = ctx.dp(84)
        setOnClickListener { onClick() }
    }

    fun LinearLayout.add(v: View, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT, top: Int = 0, weight: Float = 0f) {
        addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h, weight).apply { topMargin = top })
    }

    fun disc(ctx: Context, color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(ctx.dp(6), Color.WHITE)
    }
}
