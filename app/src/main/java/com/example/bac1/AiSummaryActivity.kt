package com.example.bac1

import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import android.graphics.Typeface
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONObject

class AiSummaryActivity : AppCompatActivity() {

    companion object {
        private const val MAX_IMAGES = 5

        private const val SYSTEM =
            "أنت مساعد لمدرس مصري لطلاب أولى ثانوي. هتاخد نص درس وتلخّصه في نقاط مراجعة للطلاب. " +
            "اعتمد على المعلومات الموجودة في النص فقط ولا تضف معلومات من برّه. " +
            "كل نقطة جملة واضحة ومفيدة تبدأ بالمصطلح أو الفكرة الأساسية، ومن غير ترقيم ولا رموز في أولها. " +
            "رتّب النقاط بنفس ترتيب الدرس، واحتفظ بالتعريفات والقوانين والتواريخ المهمة زي ما هي. " +
            "اكتب بنفس لغة النص (عربي أو إنجليزي). " +
            "ارجع JSON فقط بالشكل ده: {\"title\": \"عنوان قصير للمراجعة\", \"points\": [\"نقطة\", \"نقطة\"]}"
    }

    private val db = FirebaseFirestore.getInstance()
    private val uris = mutableListOf<Uri>()
    private var busy = false
    private var code = ""
    private var teacherName = ""

    private lateinit var etText: EditText
    private lateinit var rgLen: RadioGroup
    private lateinit var tvImages: TextView
    private lateinit var tvQuota: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnGenerate: Button
    private lateinit var resultBox: LinearLayout
    private lateinit var etTitle: EditText
    private lateinit var etBody: EditText
    private lateinit var btnPublish: Button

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

    private fun refreshQuota() {
        tvQuota.text = "المتبقي لك النهاردة: ${AiHelper.quotaLeft(this)} من ${AiHelper.DAILY_LIMIT}"
    }

    private fun refreshImages() {
        tvImages.text = if (uris.isEmpty()) "" else "🖼️ ${uris.size} صورة مختارة (اضغط هنا لمسحها)"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        val container = findViewById<LinearLayout>(R.id.adminContainer)
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        code = prefs.getString("teacher_code", "") ?: ""
        teacherName = prefs.getString("teacher_name", "") ?: ""

        container.addView(label("📝 تلخيص الدرس بالذكاء الاصطناعي", 22f, true))
        container.addView(label("ألصق نص الدرس أو اختار صور منه، وهطلّعلك مراجعة بنقاط تقدر تعدّلها وتنشرها لطلابك.", 13f))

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

        container.addView(label("طول الملخص", 14f))
        rgLen = RadioGroup(this)
        rgLen.orientation = RadioGroup.HORIZONTAL
        var midId = 0
        listOf("قصير", "متوسط", "مفصّل").forEach { name ->
            val rb = RadioButton(this)
            rb.id = View.generateViewId()
            rb.text = name
            rb.setTextColor(0xFF000000.toInt())
            rgLen.addView(rb)
            if (name == "متوسط") midId = rb.id
        }
        rgLen.check(midId)
        container.addView(rgLen)

        btnGenerate = Button(this)
        btnGenerate.isAllCaps = false
        btnGenerate.text = "✨ لخّص الدرس"
        btnGenerate.setTextColor(0xFFFFFFFF.toInt())
        btnGenerate.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF0D9488.toInt())
        btnGenerate.setOnClickListener { generate() }
        container.addView(btnGenerate)

        tvQuota = label("", 12f)
        container.addView(tvQuota)
        refreshQuota()

        tvStatus = label("", 14f)
        container.addView(tvStatus)

        // ---------- النتيجة (قابلة للتعديل) ----------
        resultBox = LinearLayout(this)
        resultBox.orientation = LinearLayout.VERTICAL
        resultBox.visibility = View.GONE

        resultBox.addView(label("عنوان المراجعة", 14f))
        etTitle = EditText(this)
        etTitle.setTextColor(0xFF000000.toInt())
        resultBox.addView(etTitle)

        resultBox.addView(label("النقاط (كل نقطة في سطر، وتقدر تعدّل أو تمسح)", 14f))
        etBody = EditText(this)
        etBody.minLines = 8
        etBody.gravity = Gravity.TOP or Gravity.START
        etBody.setTextColor(0xFF000000.toInt())
        etBody.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        resultBox.addView(etBody)

        btnPublish = Button(this)
        btnPublish.isAllCaps = false
        btnPublish.text = "📘 انشر كمراجعة لطلابي"
        btnPublish.setTextColor(0xFFFFFFFF.toInt())
        btnPublish.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
        btnPublish.setOnClickListener { publish() }
        resultBox.addView(btnPublish)

        val discard = Button(this)
        discard.isAllCaps = false
        discard.text = "🗑️ امسح النتيجة"
        discard.setOnClickListener {
            resultBox.visibility = View.GONE
            tvStatus.text = ""
        }
        resultBox.addView(discard)

        container.addView(resultBox)
    }

    // ---------- التلخيص ----------
    private fun generate() {
        if (busy) return
        val text = etText.text.toString().trim()
        if (text.length < 40 && uris.isEmpty()) {
            toast("ألصق نص الدرس (على الأقل جملتين) أو اختار صور")
            return
        }
        if (AiHelper.quotaLeft(this) <= 0) {
            toast("خلص حدك اليومي (${AiHelper.DAILY_LIMIT} طلب)، جرّب بكرة")
            return
        }
        val len = when (rgLen.findViewById<RadioButton>(rgLen.checkedRadioButtonId)?.text?.toString()) {
            "قصير" -> "حوالي 6 نقاط"
            "مفصّل" -> "حوالي 15 نقطة"
            else -> "حوالي 10 نقاط"
        }
        val pics = uris.toList()

        busy = true
        btnGenerate.isEnabled = false
        tvStatus.text = "⏳ بجهّز الدرس..."

        Thread {
            val lesson = AiHelper.lessonText(this, text, pics) { msg ->
                runOnUiThread { tvStatus.text = msg }
            }
            if (lesson.text.length < 40) {
                runOnUiThread {
                    onResult(null, lesson.failedImages, lesson.error ?: "ما لقيتش نص كفاية في الصور")
                }
                return@Thread
            }
            runOnUiThread { tvStatus.text = "⏳ بلخّص الدرس..." }
            val r = GeminiClient.ask(SYSTEM, "الطول المطلوب: $len\n\nنص الدرس:\n${lesson.text}", true)
            val parsed = if (r.text != null) parse(r.text) else null
            runOnUiThread { onResult(parsed, lesson.failedImages, r.error ?: lesson.error) }
        }.start()
    }

    private fun parse(raw: String): Pair<String, List<String>>? {
        val clean = raw.replace("```json", "").replace("```", "").trim()
        return try {
            val o = JSONObject(clean)
            val arr = o.optJSONArray("points") ?: return null
            val bullet = Regex("^\\s*(?:[•\\-–*]|\\d+[.)])\\s+")
            val pts = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val t = bullet.replace(arr.optString(i).trim(), "").trim()
                if (t.isNotEmpty()) pts.add(t)
            }
            if (pts.isEmpty()) null else Pair(o.optString("title").trim(), pts)
        } catch (e: Exception) {
            null
        }
    }

    private fun onResult(parsed: Pair<String, List<String>>?, failedImgs: Int, err: String?) {
        if (isFinishing || isDestroyed) return
        busy = false
        btnGenerate.isEnabled = true
        if (parsed == null) {
            tvStatus.text = "⚠️ " + (err ?: "ما قدرتش ألخّص النص ده، جرّب نص أوضح أو أطول")
            return
        }
        AiHelper.useQuota(this)
        refreshQuota()
        etTitle.setText(parsed.first)
        etBody.setText(parsed.second.joinToString("\n"))
        resultBox.visibility = View.VISIBLE
        var msg = "✅ اتلخّص الدرس في ${parsed.second.size} نقطة"
        if (failedImgs > 0) msg += " · $failedImgs صورة ما اتقرتش"
        msg += "\n⚠️ الذكاء الاصطناعي ممكن يغلط، راجع النقاط قبل النشر."
        tvStatus.text = msg
    }

    // ---------- النشر كمراجعة ----------
    private fun publish() {
        val title = etTitle.text.toString().trim()
        val body = etBody.text.toString().trim()
        if (title.isEmpty() || body.isEmpty() || code.isEmpty()) {
            toast("اكتب العنوان والنقاط")
            return
        }
        val data = hashMapOf<String, Any>(
            "teacherCode" to code, "teacherName" to teacherName,
            "title" to title, "body" to body,
            "phone" to "", "showPhone" to false,
            "createdAt" to System.currentTimeMillis()
        )
        btnPublish.isEnabled = false
        db.collection("teacherReviews").add(data)
            .addOnSuccessListener {
                btnPublish.isEnabled = true
                TeacherActivityLog.post(this, "نزّل مراجعة جديدة 📘")
                Toast.makeText(this, "تم نشر المراجعة ✅ هتلاقيها في مراجعاتي", Toast.LENGTH_LONG).show()
                resultBox.visibility = View.GONE
                tvStatus.text = ""
            }
            .addOnFailureListener {
                btnPublish.isEnabled = true
                Toast.makeText(this, "فشل النشر: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }
}
