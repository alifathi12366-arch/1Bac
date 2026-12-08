package com.example.bac1

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class AiChatActivity : AppCompatActivity() {

    companion object {
        private const val MAX_HISTORY = 10

        private const val SYSTEM =
            "أنت مساعد ذكي ودود لمدرس مصري. ساعده في أي حاجة تخص التدريس: شرح مفاهيم وأمثلة، " +
            "أفكار أنشطة وأسئلة، تبسيط الدروس، صياغة رسائل لأولياء الأمور أو للطلاب، وأي استفسار تاني. " +
            "ردّ بالعربية بأسلوب واضح ومختصر، وبالعامية المصرية البسيطة لو المدرس بيكلمك بالعامية. " +
            "لو مش متأكد من معلومة قول كده ومتألّفش. ما تطوّلش من غير فايدة."
    }

    private class Msg(val mine: Boolean, val text: String)

    private val msgs = ArrayList<Msg>()
    private var busy = false
    private var typing: View? = null

    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var btnSend: Button
    private lateinit var tvQuota: TextView

    private fun dp(v: Int) = AiUi.dp(this, v)

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun refreshQuota() {
        tvQuota.text = "رسائلك المتبقية النهاردة: ${AiHelper.quotaLeft(this)} من ${AiHelper.DAILY_LIMIT}"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setBackgroundColor(AiUi.BG)
        AiUi.insets(root, true)
        setContentView(root)

        // الهيدر
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(16), dp(12), dp(16), dp(6))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(AiUi.tv(this, "💬 شات المساعد الذكي", 20f, bold = true))
        tvQuota = AiUi.tv(this, "", 12f, AiUi.MUTED)
        col.addView(tvQuota)
        head.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val clear = AiUi.button(this, "🗑️ محادثة جديدة", AiUi.TILE)
        clear.textSize = 12f
        clear.setOnClickListener { if (!busy) newChat() }
        head.addView(clear, LinearLayout.LayoutParams(-2, dp(40)))
        root.addView(head, LinearLayout.LayoutParams(-1, -2))

        // الرسايل
        scroll = ScrollView(this)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(12), dp(6), dp(12), dp(10))
        scroll.addView(list, android.view.ViewGroup.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // الإدخال
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(10), dp(8), dp(10), dp(10))
        input = AiUi.edit(this, "اكتب رسالتك...")
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 4
        bar.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        btnSend = AiUi.button(this, "إرسال")
        btnSend.setOnClickListener { sendMessage() }
        val slp = LinearLayout.LayoutParams(-2, dp(48))
        slp.marginStart = dp(8)
        bar.addView(btnSend, slp)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        refreshQuota()
        welcome()
    }

    private fun welcome() {
        add(bubble(Msg(false, "أهلًا أستاذ 👋 أنا معاك. اسألني عن أي حاجة تخص الشرح أو الأنشطة أو الأسئلة أو رسايل أولياء الأمور.")))
    }

    private fun newChat() {
        msgs.clear()
        list.removeAllViews()
        welcome()
    }

    // ---------- الرسايل ----------
    private fun clean(s: String): String = s.replace("**", "")
        .replace(Regex("(?m)^\\s*#{1,6}\\s*"), "")
        .replace(Regex("(?m)^\\s*[*-]\\s+"), "• ")
        .trim()

    private fun add(v: View) {
        list.addView(v)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun bubble(m: Msg): View {
        val t = AiUi.tv(this, clean(m.text), 15f)
        t.setPadding(dp(14), dp(10), dp(14), dp(10))
        t.background = AiUi.bg(this, if (m.mine) AiUi.PURPLE else AiUi.TILE, 18, if (m.mine) null else AiUi.STROKE)
        t.maxWidth = (resources.displayMetrics.widthPixels * 0.85f).toInt()
        if (!m.mine) {
            t.setOnLongClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("chat", clean(m.text)))
                toast("اتنسخ ✅")
                true
            }
        }
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.gravity = if (m.mine) Gravity.START else Gravity.END
        lp.topMargin = dp(6)
        t.layoutParams = lp
        return t
    }

    private fun noteBubble(text: String, color: Int): View {
        val t = AiUi.tv(this, text, 14f, color)
        t.setPadding(dp(14), dp(10), dp(14), dp(10))
        t.background = AiUi.bg(this, AiUi.TILE, 18, AiUi.STROKE)
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.gravity = Gravity.END
        lp.topMargin = dp(6)
        t.layoutParams = lp
        return t
    }

    private fun sendMessage() {
        if (busy) return
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        if (AiHelper.quotaLeft(this) <= 0) {
            toast("خلص حدك اليومي (${AiHelper.DAILY_LIMIT} طلب)، جرّب بكرة")
            return
        }
        busy = true
        btnSend.isEnabled = false
        input.setText("")

        val history = msgs.takeLast(MAX_HISTORY)
        val mine = Msg(true, text)
        msgs.add(mine)
        add(bubble(mine))
        val dots = noteBubble("⏳ بكتب...", AiUi.MUTED)
        typing = dots
        add(dots)

        val sb = StringBuilder()
        if (history.isNotEmpty()) {
            sb.append("سجل المحادثة السابق:\n")
            history.forEach {
                sb.append(if (it.mine) "المدرس: " else "المساعد: ").append(it.text.take(1200)).append("\n")
            }
            sb.append("\n")
        }
        sb.append("رسالة المدرس الجديدة:\n").append(text)
        val prompt = sb.toString()

        Thread {
            val r = GeminiClient.ask(SYSTEM, prompt, false)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                typing?.let { list.removeView(it) }
                typing = null
                busy = false
                btnSend.isEnabled = true
                if (r.text != null) {
                    AiHelper.useQuota(this)
                    refreshQuota()
                    val ai = Msg(false, r.text)
                    msgs.add(ai)
                    add(bubble(ai))
                } else {
                    add(noteBubble("⚠️ " + (r.error ?: "حصل خطأ، جرّب تاني"), AiUi.RED))
                }
            }
        }.start()
    }
}
