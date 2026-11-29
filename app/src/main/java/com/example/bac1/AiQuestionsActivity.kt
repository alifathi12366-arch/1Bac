package com.example.bac1

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AiQuestionsActivity : AppCompatActivity() {

    companion object {
        private const val DAILY_LIMIT = 20
        private const val MAX_IMAGES = 5
        private const val MAX_QUESTIONS = 100

        private const val SYSTEM =
            "أنت مساعد لمدرس مصري لطلاب أولى ثانوي. هتاخد نص درس وتولّد منه أسئلة اختيار من متعدد. " +
            "اعتمد على المعلومات الموجودة في النص فقط ولا تضف معلومات من برّه. " +
            "كل سؤال له 4 اختيارات بالظبط وإجابة صحيحة واحدة واضحة، والاختيارات الغلط تكون مقنعة وقريبة من الصح. " +
            "نوّع مكان الإجابة الصحيحة بين الاختيارات الأربعة. " +
            "ما تستخدمش 'كل ما سبق' ولا 'لا شيء مما سبق'. " +
            "اكتب الأسئلة بنفس لغة النص (عربي أو إنجليزي). " +
            "ارجع JSON فقط، مصفوفة وكل عنصر بالشكل ده: " +
            "{\"text\": \"السؤال\", \"options\": [\"..\", \"..\", \"..\", \"..\"], \"correct_index\": رقم من 0 لـ 3}"

        private const val EXTRACT_PROMPT =
            "اكتب كل النص الموجود في الصورة (درس من كتاب أو ملخص) زي ما هو من غير تعديل أو شرح. " +
            "لو فيه جداول أو معادلات اكتبها بشكل نصي مفهوم. لو مفيش نص اكتب كلمة: فارغ"
    }

    private val db = FirebaseFirestore.getInstance()
    private val drafts = mutableListOf<HomeworkUtil.Draft>()
    private val uris = mutableListOf<Uri>()
    private var busy = false
    private var code = ""

    private lateinit var etText: EditText
    private lateinit var etCount: EditText
    private lateinit var etTag: EditText
    private lateinit var rgLevel: RadioGroup
    private lateinit var tvImages: TextView
    private lateinit var tvQuota: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvCount: TextView
    private lateinit var previewBox: LinearLayout
    private lateinit var saveBox: LinearLayout
    private lateinit var cbReviewed: CheckBox
    private lateinit var btnGenerate: Button
    private lateinit var btnSave: Button

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { list ->
            if (list.isNullOrEmpty()) return@registerForActivityResult
            uris.clear()
            uris.addAll(list.take(MAX_IMAGES))
            if (list.size > MAX_IMAGES) toast("الحد الأقصى $MAX_IMAGES صور، اخترت أول $MAX_IMAGES")
            refreshImages()
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun label(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(12), 0, dp(4))
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    // ---------- الحد اليومي (على الجهاز) ----------
    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun quotaLeft(): Int {
        val p = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        if (p.getString("ai_day", "") != today()) return DAILY_LIMIT
        return (DAILY_LIMIT - p.getInt("ai_count", 0)).coerceAtLeast(0)
    }

    private fun useQuota() {
        val p = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val same = p.getString("ai_day", "") == today()
        p.edit()
            .putString("ai_day", today())
            .putInt("ai_count", (if (same) p.getInt("ai_count", 0) else 0) + 1)
            .apply()
    }

    private fun refreshQuota() {
        tvQuota.text = "المتبقي لك النهاردة: ${quotaLeft()} من $DAILY_LIMIT"
    }

    private fun refreshImages() {
        tvImages.text = if (uris.isEmpty()) "" else "🖼️ ${uris.size} صورة مختارة (اضغط هنا لمسحها)"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        val container = findViewById<LinearLayout>(R.id.adminContainer)
        code = getSharedPreferences("bac1_prefs", MODE_PRIVATE).getString("teacher_code", "") ?: ""

        container.addView(label("🤖 توليد أسئلة بالذكاء الاصطناعي", 22f, true))
        container.addView(label("ألصق نص الدرس أو اختار صور منه، وهطلع منه أسئلة اختيار من متعدد.", 13f))

        etText = EditText(this)
        etText.hint = "ألصق نص الدرس هنا"
        etText.minLines = 6
        etText.gravity = Gravity.TOP or Gravity.START
        etText.setTextColor(0xFF000000.toInt())
        etText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        container.addView(etText)

        val btnImages = Button(this)
        btnImages.isAllCaps = false
        btnImages.text = "🖼️ اختار صور الدرس (لحد $MAX_IMAGES)"
        btnImages.setOnClickListener { if (!busy) imagePicker.launch("image/*") }
        container.addView(btnImages)

        tvImages = label("", 13f)
        tvImages.setOnClickListener {
            if (!busy) {
                uris.clear()
                refreshImages()
            }
        }
        container.addView(tvImages)

        container.addView(label("عدد الأسئلة (من 1 إلى 30)", 14f))
        etCount = EditText(this)
        etCount.inputType = InputType.TYPE_CLASS_NUMBER
        etCount.setText("10")
        etCount.setTextColor(0xFF000000.toInt())
        container.addView(etCount)

        container.addView(label("المستوى", 14f))
        rgLevel = RadioGroup(this)
        rgLevel.orientation = RadioGroup.HORIZONTAL
        var midId = 0
        listOf("سهل", "متوسط", "صعب").forEach { name ->
            val rb = RadioButton(this)
            rb.id = View.generateViewId()
            rb.text = name
            rb.setTextColor(0xFF000000.toInt())
            rgLevel.addView(rb)
            if (name == "متوسط") midId = rb.id
        }
        rgLevel.check(midId)
        container.addView(rgLevel)

        btnGenerate = Button(this)
        btnGenerate.isAllCaps = false
        btnGenerate.text = "✨ ولّد الأسئلة"
        btnGenerate.setTextColor(0xFFFFFFFF.toInt())
        btnGenerate.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF0D9488.toInt())
        btnGenerate.setOnClickListener { generate() }
        container.addView(btnGenerate)

        tvQuota = label("", 12f)
        container.addView(tvQuota)
        refreshQuota()

        tvStatus = label("", 14f)
        container.addView(tvStatus)

        tvCount = label("", 16f, true)
        container.addView(tvCount)

        previewBox = LinearLayout(this)
        previewBox.orientation = LinearLayout.VERTICAL
        container.addView(previewBox)

        // ---------- قسم الحفظ ----------
        saveBox = LinearLayout(this)
        saveBox.orientation = LinearLayout.VERTICAL
        saveBox.visibility = View.GONE

        saveBox.addView(label("وسم الأسئلة في البنك (اختياري)", 14f))
        etTag = EditText(this)
        etTag.hint = "مثال: الوحدة الأولى"
        etTag.setTextColor(0xFF000000.toInt())
        saveBox.addView(etTag)

        cbReviewed = CheckBox(this)
        cbReviewed.text = "راجعت الأسئلة وإجاباتها الصحيحة"
        cbReviewed.setTextColor(0xFF000000.toInt())
        cbReviewed.setOnCheckedChangeListener { _, on -> btnSave.isEnabled = on && !busy }
        saveBox.addView(cbReviewed)

        btnSave = Button(this)
        btnSave.isAllCaps = false
        btnSave.text = "💾 احفظ في بنك أسئلتي"
        btnSave.isEnabled = false
        btnSave.setOnClickListener { save() }
        saveBox.addView(btnSave)

        val clear = Button(this)
        clear.isAllCaps = false
        clear.text = "🗑️ امسح كل الأسئلة"
        clear.setOnClickListener {
            drafts.clear()
            tvStatus.text = ""
            renderPreview()
        }
        saveBox.addView(clear)

        container.addView(saveBox)
    }

    // ---------- التوليد ----------
    private fun generate() {
        if (busy) return
        val text = etText.text.toString().trim()
        if (text.length < 40 && uris.isEmpty()) {
            toast("ألصق نص الدرس (على الأقل جملتين) أو اختار صور")
            return
        }
        if (drafts.size >= MAX_QUESTIONS) {
            toast("وصلت للحد الأقصى ($MAX_QUESTIONS سؤال)، احفظهم أو امسحهم الأول")
            return
        }
        if (quotaLeft() <= 0) {
            toast("خلص حدك اليومي ($DAILY_LIMIT طلب)، جرّب بكرة")
            return
        }
        val count = (etCount.text.toString().trim().toIntOrNull() ?: 10).coerceIn(1, 30)
        val level = rgLevel.findViewById<RadioButton>(rgLevel.checkedRadioButtonId)?.text?.toString() ?: "متوسط"
        val pics = uris.toList()

        busy = true
        btnGenerate.isEnabled = false
        tvStatus.text = "⏳ بجهّز الدرس..."

        Thread {
            val sb = StringBuilder(text)
            var failedImgs = 0
            var err: String? = null

            for ((i, u) in pics.withIndex()) {
                runOnUiThread { tvStatus.text = "⏳ بقرا الصورة ${i + 1} من ${pics.size}..." }
                val b64 = ImageUtil.toBase64Jpeg(this, u)
                if (b64 == null) {
                    failedImgs++
                    continue
                }
                val r = GeminiClient.askImage(EXTRACT_PROMPT, b64, "image/jpeg", false)
                if (r.text == null) {
                    failedImgs++
                    err = r.error
                    continue
                }
                sb.append("\n\n").append(r.text)
            }

            val lesson = sb.toString().trim().take(14000)
            if (lesson.length < 40) {
                runOnUiThread { finishGenerate(emptyList(), 0, failedImgs, err ?: "ما لقيتش نص كفاية في الصور") }
                return@Thread
            }

            runOnUiThread { tvStatus.text = "⏳ بولّد الأسئلة..." }
            val r = GeminiClient.ask(
                SYSTEM,
                "عدد الأسئلة: $count\nالمستوى: $level\n\nنص الدرس:\n$lesson",
                true
            )
            val parsed = if (r.text != null) HomeworkUtil.parseAi(r.text) else emptyList()
            val valid = parsed.filter { it.options.size == 4 && it.correct in 0..3 }.take(count)
            val dropped = parsed.size - valid.size
            runOnUiThread { finishGenerate(valid, dropped, failedImgs, if (r.text == null) r.error else err) }
        }.start()
    }

    private fun finishGenerate(valid: List<HomeworkUtil.Draft>, dropped: Int, failedImgs: Int, err: String?) {
        if (isFinishing || isDestroyed) return
        busy = false
        btnGenerate.isEnabled = true
        if (valid.isEmpty()) {
            tvStatus.text = "⚠️ " + (err ?: "ما قدرتش أولّد أسئلة من النص ده، جرّب نص أوضح أو أطول")
            return
        }
        useQuota()
        refreshQuota()
        drafts.addAll(valid)
        cbReviewed.isChecked = false
        var msg = "✅ اتولّد ${valid.size} سؤال"
        if (dropped > 0) msg += " · $dropped اتسابوا (مش مكتملين)"
        if (failedImgs > 0) msg += " · $failedImgs صورة ما اتقرتش"
        msg += "\n⚠️ الذكاء الاصطناعي ممكن يغلط، راجع كل سؤال وإجابته. اضغط على الاختيار الصح لو عايز تغيّره."
        tvStatus.text = msg
        renderPreview()
    }

    // ---------- المراجعة ----------
    private fun renderPreview() {
        tvCount.text = if (drafts.isEmpty()) "" else "عدد الأسئلة: ${drafts.size}"
        saveBox.visibility = if (drafts.isEmpty()) View.GONE else View.VISIBLE
        previewBox.removeAllViews()
        drafts.forEachIndexed { i, q ->
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(12), dp(10), dp(12), dp(10))
            val bg = GradientDrawable()
            bg.setColor(Color.WHITE)
            bg.cornerRadius = dp(12).toFloat()
            bg.setStroke(dp(1), 0xFFDDDDDD.toInt())
            card.background = bg
            val clp = LinearLayout.LayoutParams(-1, -2)
            clp.topMargin = dp(8)
            card.layoutParams = clp

            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            val h = TextView(this)
            h.text = "السؤال ${i + 1}"
            h.textSize = 13f
            h.setTextColor(0xFF6B7280.toInt())
            head.addView(h, LinearLayout.LayoutParams(0, -2, 1f))
            val x = TextView(this)
            x.text = "✖"
            x.textSize = 18f
            x.setPadding(dp(10), 0, dp(10), 0)
            x.setOnClickListener {
                drafts.remove(q)
                renderPreview()
            }
            head.addView(x)
            card.addView(head)

            val t = TextView(this)
            t.text = q.text
            t.textSize = 16f
            t.setTypeface(null, Typeface.BOLD)
            t.setTextColor(0xFF1F2A44.toInt())
            card.addView(t)

            q.options.forEachIndexed { k, opt ->
                val o = TextView(this)
                val ok = k == q.correct
                o.text = (if (ok) "✅  " else "○  ") + opt + (if (ok) "  (مقترحة)" else "")
                o.textSize = 15f
                o.setTextColor(if (ok) 0xFF1B5E20.toInt() else 0xFF333333.toInt())
                o.setPadding(dp(10), dp(8), dp(10), dp(8))
                val og = GradientDrawable()
                og.setColor(if (ok) 0xFFE8F5E9.toInt() else 0xFFF5F6F8.toInt())
                og.cornerRadius = dp(8).toFloat()
                o.background = og
                val olp = LinearLayout.LayoutParams(-1, -2)
                olp.topMargin = dp(4)
                o.layoutParams = olp
                o.setOnClickListener {
                    q.correct = k
                    renderPreview()
                }
                card.addView(o)
            }
            previewBox.addView(card)
        }
    }

    // ---------- الحفظ في البنك ----------
    private fun save() {
        if (busy || drafts.isEmpty() || code.isEmpty()) return
        val extra = etTag.text.toString().trim()
        val tag = "🤖" + (if (extra.isEmpty()) "" else " $extra")
        val col = db.collection("teacherBank")
        val batch = db.batch()
        val now = System.currentTimeMillis()
        drafts.forEachIndexed { i, q ->
            batch.set(
                col.document(),
                hashMapOf<String, Any>(
                    "teacherCode" to code,
                    "text" to q.text,
                    "options" to q.options.toList(),
                    "correctIndex" to q.correct,
                    "tag" to tag,
                    "createdAt" to (now - i)
                )
            )
        }
        btnSave.isEnabled = false
        batch.commit()
            .addOnSuccessListener {
                Toast.makeText(this, "✅ اتحفظ ${drafts.size} سؤال في بنك أسئلتي", Toast.LENGTH_LONG).show()
                drafts.clear()
                tvStatus.text = ""
                renderPreview()
            }
            .addOnFailureListener {
                btnSave.isEnabled = cbReviewed.isChecked
                Toast.makeText(this, "فشل الحفظ: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }
}
