package com.example.bac1

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

object AiUi {
    val BG = 0xFF0D0D0F.toInt()
    val CARD = 0xFF151517.toInt()
    val TILE = 0xFF232325.toInt()
    val STROKE = 0xFF2E2E33.toInt()
    val PURPLE = 0xFF7C4DDB.toInt()
    val TEXT = 0xFFFFFFFF.toInt()
    val MUTED = 0xFFA0A0A8.toInt()
    val GREEN = 0xFF22C55E.toInt()
    val RED = 0xFFEF4444.toInt()

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun bg(ctx: Context, color: Int, radius: Int, stroke: Int? = null): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(ctx, radius).toFloat()
        if (stroke != null) g.setStroke(dp(ctx, 1), stroke)
        return g
    }

    fun tv(ctx: Context, text: String, size: Float, color: Int = TEXT, bold: Boolean = false): TextView {
        val t = TextView(ctx)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    fun edit(ctx: Context, hint: String, lines: Int = 1): EditText {
        val e = EditText(ctx)
        e.hint = hint
        e.setHintTextColor(MUTED)
        e.setTextColor(TEXT)
        e.textSize = 15f
        if (lines > 1) {
            e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            e.minLines = lines
            e.gravity = Gravity.TOP or Gravity.START
        } else {
            e.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        }
        e.background = bg(ctx, TILE, 14, STROKE)
        val p = dp(ctx, 12)
        e.setPadding(p, p, p, p)
        return e
    }

    fun button(ctx: Context, text: String, color: Int = PURPLE): Button {
        val b = Button(ctx)
        b.text = text
        b.isAllCaps = false
        b.setTextColor(TEXT)
        b.textSize = 15f
        b.setTypeface(null, Typeface.BOLD)
        b.background = bg(ctx, color, 14)
        return b
    }

    // بيسيب مساحة لشريط الحالة والأزرار (وللكيبورد لو ime = true)
    fun insets(root: View, ime: Boolean = false) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val types = if (ime) WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            else WindowInsetsCompat.Type.systemBars()
            val b = insets.getInsets(types)
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
    }
}
