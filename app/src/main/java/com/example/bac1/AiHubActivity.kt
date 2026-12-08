package com.example.bac1

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AiHubActivity : AppCompatActivity() {

    private class T(val icon: String, val title: String, val cls: Class<*>, val isNew: Boolean = false)

    private lateinit var tvQuota: TextView

    private fun dp(v: Int) = AiUi.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(AiUi.BG)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        AiUi.insets(scroll)
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(14), dp(14), dp(14), dp(24))
        scroll.addView(page, ViewGroup.LayoutParams(-1, -2))
        setContentView(scroll)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(14), dp(16), dp(14), dp(14))
        card.background = AiUi.bg(this, AiUi.CARD, 28, AiUi.STROKE)
        page.addView(card, LinearLayout.LayoutParams(-1, -2))

        // الهيدر
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val icon = TextView(this)
        icon.text = "✨"
        icon.textSize = 22f
        icon.gravity = Gravity.CENTER
        icon.background = AiUi.bg(this, AiUi.PURPLE, 16)
        head.addView(icon, LinearLayout.LayoutParams(dp(56), dp(56)))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(AiUi.tv(this, "مساعد تعليمنا الذكي", 20f, bold = true))
        col.addView(AiUi.tv(this, "مساعدك في إعداد المحتوى التعليمي", 13f, AiUi.MUTED))
        val clp = LinearLayout.LayoutParams(0, -2, 1f)
        clp.marginStart = dp(12)
        head.addView(col, clp)

        val badge = AiUi.tv(this, "AI", 14f, AiUi.GREEN, true)
        badge.setPadding(dp(12), dp(5), dp(12), dp(5))
        badge.background = AiUi.bg(this, 0xFF0F2A1A.toInt(), 14)
        head.addView(badge)
        val hlp = LinearLayout.LayoutParams(-1, -2)
        hlp.bottomMargin = dp(10)
        card.addView(head, hlp)

        fun row(vararg ts: T) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            ts.forEach { t ->
                val lp = LinearLayout.LayoutParams(0, -2, 1f)
                lp.setMargins(dp(5), dp(5), dp(5), dp(5))
                r.addView(tile(t), lp)
            }
            card.addView(r, LinearLayout.LayoutParams(-1, -2))
        }
        row(
            T("🧠", "خريطة ذهنية", AiMindMapActivity::class.java),
            T("📄", "تلخيص درس", AiSummaryActivity::class.java)
        )
        row(
            T("❓", "إنشاء أسئلة", AiQuestionsActivity::class.java),
            T("📋", "تحضير درس", AiLessonPlanActivity::class.java, true)
        )
        row(T("💬", "شات حر مع المساعد", AiChatActivity::class.java, true))

        tvQuota = AiUi.tv(this, "", 12f, AiUi.MUTED)
        tvQuota.gravity = Gravity.CENTER
        val qlp = LinearLayout.LayoutParams(-1, -2)
        qlp.topMargin = dp(12)
        page.addView(tvQuota, qlp)
        val warn = AiUi.tv(this, "الذكاء الاصطناعي ممكن يغلط، راجع أي ناتج قبل ما تنشره لطلابك.", 12f, AiUi.MUTED)
        warn.gravity = Gravity.CENTER
        page.addView(warn, LinearLayout.LayoutParams(-1, -2))
    }

    override fun onResume() {
        super.onResume()
        tvQuota.text = "المتبقي لك النهاردة: ${AiHelper.quotaLeft(this)} من ${AiHelper.DAILY_LIMIT} طلب"
    }

    private fun tile(t: T): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(16), dp(16), dp(16))
        box.minimumHeight = dp(96)
        box.background = AiUi.bg(this, AiUi.TILE, 20)
        box.isClickable = true

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(AiUi.tv(this, t.icon, 24f))
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        if (t.isNew) {
            val chip = AiUi.tv(this, "جديد", 11f, AiUi.GREEN, true)
            chip.setPadding(dp(8), dp(2), dp(8), dp(2))
            chip.background = AiUi.bg(this, 0xFF0F2A1A.toInt(), 10)
            top.addView(chip)
        }
        box.addView(top, LinearLayout.LayoutParams(-1, -2))

        val tlp = LinearLayout.LayoutParams(-2, -2)
        tlp.topMargin = dp(18)
        box.addView(AiUi.tv(this, t.title, 17f, bold = true), tlp)

        box.setOnClickListener { startActivity(Intent(this, t.cls)) }
        return box
    }
}
