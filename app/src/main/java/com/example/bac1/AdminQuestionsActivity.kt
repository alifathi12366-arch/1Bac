package com.example.bac1

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class AdminQuestionsActivity : AppCompatActivity() {

    private data class DraftQuestion(
        val text: String,
        val options: List<String>,
        val correctIndex: Int,
        val explanation: String
    )

    private val fields = mutableListOf<List<EditText>>()
    private val notes = mutableListOf<EditText>()
    private val groups = mutableListOf<RadioGroup>()
    private lateinit var etDate: EditText
    private lateinit var etSubject: EditText
    private lateinit var etTimer: EditText
    private lateinit var etCount: EditText
    private lateinit var questionsBox: LinearLayout
    private val col by lazy { intent.getStringExtra("collection") ?: "dailyChallenges" }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float = 16f): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(12), 0, dp(4))
        return t
    }

    private fun edit(hint: String, multiline: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setTextColor(0xFF000000.toInt())
        if (multiline) e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        return e
    }

    private fun dateString(plusDays: Int): String {
        val tz = TimeZone.getTimeZone("Africa/Cairo")
        val cal = Calendar.getInstance(tz)
        cal.add(Calendar.DAY_OF_YEAR, plusDays)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = tz
        return fmt.format(cal.time)
    }

    private fun buildQuestions(count: Int) {
        questionsBox.removeAllViews()
        fields.clear()
        notes.clear()
        groups.clear()
        for (n in 1..count) {
            questionsBox.addView(label("السؤال $n", 18f))
            val q = edit("نص السؤال", true)
            val o = listOf(edit("الاختيار أ"), edit("الاختيار ب"), edit("الاختيار ج"), edit("الاختيار د"))
            questionsBox.addView(q)
            o.forEach { questionsBox.addView(it) }
            questionsBox.addView(label("الإجابة الصحيحة:", 14f))
            val rg = RadioGroup(this)
            rg.orientation = RadioGroup.HORIZONTAL
            listOf("أ", "ب", "ج", "د").forEach { name ->
                val rb = RadioButton(this)
                rb.id = View.generateViewId()
                rb.text = name
                rb.setTextColor(0xFF000000.toInt())
                rg.addView(rb)
            }
            questionsBox.addView(rg)
            val note = edit("💡 ملاحظة توضيحية بعد الإجابة (اختياري)", true)
            questionsBox.addView(note)
            fields.add(listOf(q) + o)
            notes.add(note)
            groups.add(rg)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        val container = findViewById<LinearLayout>(R.id.adminContainer)

        val title = when (col) {
            "dailyChallenges" -> "➕ إضافة / تعديل أسئلة تحدي اليوم"
            "dailyChallenges_prep3" -> "➕ تحدي اليوم (تالتة إعدادي)"
            else -> "➕ إضافة / تعديل أسئلة ($col)"
        }
        container.addView(label(title, 20f))
        container.addView(label("التاريخ (yyyy-MM-dd)"))
        etDate = edit("2026-10-17")
        etDate.setText(dateString(0))
        container.addView(etDate)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        fun smallBtn(text: String, onClick: () -> Unit): Button {
            val b = Button(this)
            b.text = text
            val p = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            p.marginEnd = dp(4)
            b.layoutParams = p
            b.setOnClickListener { onClick() }
            return b
        }
        row.addView(smallBtn("اليوم") { etDate.setText(dateString(0)) })
        row.addView(smallBtn("بكرة") { etDate.setText(dateString(1)) })
        row.addView(smallBtn("📥 تحميل الأسئلة") { loadExisting() })
        container.addView(row)

        container.addView(label("المادة / الدرس"))
        etSubject = edit("الرياضيات - جبر")
        container.addView(etSubject)

        val aiBtn = Button(this)
        aiBtn.text = "✨ توليد 5 أسئلة بالذكاء الاصطناعي (للمراجعة والتعديل)"
        aiBtn.setTextColor(0xFFFFFFFF.toInt())
        aiBtn.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF5B2BC9.toInt())
        val aiLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        aiLp.topMargin = dp(8)
        aiBtn.layoutParams = aiLp
        container.addView(aiBtn)

        aiBtn.setOnClickListener {
            val subj = etSubject.text.toString().trim()
            if (subj.isEmpty()) {
                Toast.makeText(this, "اكتب اسم المادة أو الدرس الأول", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            aiBtn.isEnabled = false
            aiBtn.text = "⏳ جاري توليد 5 أسئلة..."
            generateFiveQuestionsWithAi(subj) { drafts, err ->
                runOnUiThread {
                    aiBtn.isEnabled = true
                    aiBtn.text = "✨ توليد 5 أسئلة بالذكاء الاصطناعي (للمراجعة والتعديل)"
                    if (drafts == null || drafts.isEmpty()) {
                        Toast.makeText(this, err ?: "تعذّر التوليد، راجع إعدادات الذكاء الاصطناعي", Toast.LENGTH_LONG).show()
                    } else {
                        applyDraftsToForm(drafts)
                        Toast.makeText(this, "تم توليد ${drafts.size} أسئلة — راجعها وعدّلها ثم اضغط حفظ", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        container.addView(label("وقت كل سؤال بالثواني"))
        etTimer = edit("25")
        etTimer.inputType = InputType.TYPE_CLASS_NUMBER
        etTimer.setText("25")
        container.addView(etTimer)

        container.addView(label("عدد الأسئلة (من 1 إلى 20)"))
        val countRow = LinearLayout(this)
        countRow.orientation = LinearLayout.HORIZONTAL
        etCount = edit("5")
        etCount.inputType = InputType.TYPE_CLASS_NUMBER
        etCount.setText("5")
        etCount.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        countRow.addView(etCount)
        val applyBtn = Button(this)
        applyBtn.text = "تطبيق"
        applyBtn.setOnClickListener {
            val c = etCount.text.toString().trim().toIntOrNull() ?: 5
            if (c !in 1..20) {
                Toast.makeText(this, "العدد من 1 إلى 20", Toast.LENGTH_SHORT).show()
            } else {
                buildQuestions(c)
            }
        }
        countRow.addView(applyBtn)
        container.addView(countRow)

        questionsBox = LinearLayout(this)
        questionsBox.orientation = LinearLayout.VERTICAL
        container.addView(questionsBox)
        buildQuestions(5)

        val btn = Button(this)
        btn.text = "حفظ الأسئلة"
        btn.setTextColor(0xFFFFFFFF.toInt())
        btn.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFFE65100.toInt())
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(24)
        lp.bottomMargin = dp(40)
        btn.layoutParams = lp
        container.addView(btn)

        btn.setOnClickListener {
            val date = etDate.text.toString().trim()
            val subject = etSubject.text.toString().trim()
            val timer = etTimer.text.toString().trim().toLongOrNull() ?: 25L
            if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(date) || subject.isEmpty()) {
                Toast.makeText(this, "راجع التاريخ والمادة", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val questions = mutableListOf<HashMap<String, Any>>()
            for (i in 0 until fields.size) {
                val f = fields[i]
                val text = f[0].text.toString().trim()
                val opts = f.drop(1).map { it.text.toString().trim() }
                val g = groups[i]
                if (text.isEmpty() || opts.any { it.isEmpty() } || g.checkedRadioButtonId == -1) {
                    Toast.makeText(this, "السؤال ${i + 1} غير مكتمل", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val correct = g.indexOfChild(g.findViewById(g.checkedRadioButtonId))
                val q = hashMapOf<String, Any>("text" to text, "options" to opts, "correctIndex" to correct)
                val note = notes[i].text.toString().trim()
                if (note.isNotEmpty()) q["explanation"] = note
                questions.add(q)
            }

            btn.isEnabled = false
            FirebaseFirestore.getInstance().collection(col).document(date)
                .set(hashMapOf("subject" to subject, "timerSeconds" to timer, "questions" to questions))
                .addOnSuccessListener {
                    Toast.makeText(this, "تم الحفظ ✅ $date (${questions.size} أسئلة)", Toast.LENGTH_LONG).show()
                    finish()
                }
                .addOnFailureListener {
                    btn.isEnabled = true
                    Toast.makeText(this, "فشل الحفظ: ${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun applyDraftsToForm(drafts: List<DraftQuestion>) {
        val count = drafts.size.coerceIn(1, 20)
        etCount.setText(count.toString())
        buildQuestions(count)
        drafts.forEachIndexed { i, d ->
            if (i >= fields.size) return@forEachIndexed
            fields[i][0].setText(d.text)
            for (k in 0 until 4) {
                fields[i][k + 1].setText(d.options.getOrElse(k) { "" })
            }
            groups[i].clearCheck()
            val idx = d.correctIndex.coerceIn(0, 3)
            if (idx < groups[i].childCount) {
                (groups[i].getChildAt(idx) as RadioButton).isChecked = true
            }
            notes[i].setText(d.explanation)
        }
    }

    private fun generateFiveQuestionsWithAi(
        subject: String,
        onDone: (List<DraftQuestion>?, String?) -> Unit
    ) {
        val apiKey = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
            .getString("gemini_api_key", "")?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            onDone(null, "أضف مفتاح gemini_api_key في إعدادات التطبيق أولاً")
            return
        }

        val stageText = if (col == "dailyChallenges_prep3") "الصف الثالث الإعدادي (منهج مصر)" else "الصف الأول الثانوي"
        val prompt = """
            أنشئ 5 أسئلة اختيار من متعدد دقيقة لمادة "$subject" لطلاب $stageText.
            أعد النتيجة بصيغة JSON فقط بدون أي نص إضافي أو علامات ``` بالشكل التالي:
            [
              {
                "text": "نص السؤال",
                "options": ["اختيار 1", "اختيار 2", "اختيار 3", "اختيار 4"],
                "correctIndex": 0,
                "explanation": "سبب مختصر للإجابة الصحيحة"
              }
            ]
        """.trimIndent()

        Thread {
            try {
                val endpoint = "[https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey](https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey)"
                val url = URL(endpoint)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                    connectTimeout = 20000
                    readTimeout = 25000
                }
                val body = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    }))
                }.toString()

                OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(body) }
                if (conn.responseCode !in 200..299) {
                    onDone(null, "خطأ من خدمة الذكاء الاصطناعي (${conn.responseCode})")
                    return@Thread
                }
                val rawResp = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(rawResp)
                val textOut = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                    .replace("```json", "")
                    .replace("```", "")
                    .trim()

                val arr = JSONArray(textOut)
                val list = mutableListOf<DraftQuestion>()
                for (i in 0 until minOf(5, arr.length())) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qText = obj.optString("text").trim()
                    val optsJson = obj.optJSONArray("options") ?: continue
                    val opts = (0 until 4).map { idx -> optsJson.optString(idx).trim() }
                    if (qText.isEmpty() || opts.any { it.isEmpty() }) continue
                    val cIdx = obj.optInt("correctIndex", 0).coerceIn(0, 3)
                    val exp = obj.optString("explanation").trim()
                    list.add(DraftQuestion(qText, opts, cIdx, exp))
                }
                if (list.isEmpty()) onDone(null, "لم يتم استخراج أسئلة صالحة من الرد")
                else onDone(list, null)
            } catch (e: Exception) {
                onDone(null, e.message ?: "تعذّر الاتصال بخدمة الذكاء الاصطناعي")
            }
        }.start()
    }

    private fun loadExisting() {
        val date = etDate.text.toString().trim()
        if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(date)) {
            Toast.makeText(this, "اكتب التاريخ بشكل صحيح", Toast.LENGTH_SHORT).show()
            return
        }
        FirebaseFirestore.getInstance().collection(col).document(date).get()
            .addOnSuccessListener { d ->
                if (!d.exists()) {
                    Toast.makeText(this, "لا توجد أسئلة محفوظة بهذا التاريخ", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                etSubject.setText(d.getString("subject") ?: "")
                etTimer.setText((d.getLong("timerSeconds") ?: 25L).toString())
                val raw = d.get("questions") as? List<*> ?: emptyList<Any>()
                val count = raw.size.coerceIn(1, 20)
                etCount.setText(count.toString())
                buildQuestions(count)
                raw.forEachIndexed { i, item ->
                    if (i >= fields.size) return@forEachIndexed
                    val m = item as? Map<*, *> ?: return@forEachIndexed
                    fields[i][0].setText(m["text"] as? String ?: "")
                    val opts = (m["options"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    for (k in 0 until 4) fields[i][k + 1].setText(opts.getOrNull(k) ?: "")
                    val c = (m["correctIndex"] as? Number)?.toInt() ?: -1
                    groups[i].clearCheck()
                    if (c in 0 until groups[i].childCount) {
                        (groups[i].getChildAt(c) as RadioButton).isChecked = true
                    }
                    notes[i].setText(m["explanation"] as? String ?: "")
                }
                Toast.makeText(this, "تم التحميل ✏️ عدّل ثم اضغط حفظ", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener {
                Toast.makeText(this, "فشل التحميل: ${it.message}", Toast.LENGTH_SHORT).show()
            }
    }
}
