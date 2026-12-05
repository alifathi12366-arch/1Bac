package com.example.bac1

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class LeagueCreateActivity : AppCompatActivity() {

    private data class LeagueDraft(
        val text: String,
        val options: List<String>,
        val correctIndex: Int,
        val points: Int
    )

    private val fields = mutableListOf<List<EditText>>()
    private val groups = mutableListOf<RadioGroup>()
    private val pts = mutableListOf<EditText>()
    private lateinit var questionsBox: LinearLayout
    private lateinit var etCount: EditText
    private lateinit var etTitle: EditText

    private val pdfPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importQuestionsFromPdf(uri)
    }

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

    private fun buildQuestions(count: Int) {
        questionsBox.removeAllViews()
        fields.clear()
        groups.clear()
        pts.clear()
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
            questionsBox.addView(label("🏅 نقاط السؤال ده:", 14f))
            val p = edit("10")
            p.inputType = InputType.TYPE_CLASS_NUMBER
            p.setText("10")
            questionsBox.addView(p)
            fields.add(listOf(q) + o)
            groups.add(rg)
            pts.add(p)
        }
    }

    private fun applyImportedQuestions(drafts: List<LeagueDraft>, noAnswerCount: Int = 0) {
        val valid = drafts
            .filter { it.text.isNotBlank() && it.options.count { opt -> opt.isNotBlank() } >= 2 }
            .take(20)

        if (valid.isEmpty()) {
            Toast.makeText(this, "ما قدرتش أطلع أسئلة صالحة من الملف أو النص", Toast.LENGTH_LONG).show()
            return
        }

        etCount.setText(valid.size.toString())
        buildQuestions(valid.size)
        valid.forEachIndexed { i, d ->
            fields[i][0].setText(d.text.trim())
            for (k in 0 until 4) {
                fields[i][k + 1].setText(d.options.getOrElse(k) { "" }.trim())
            }
            groups[i].clearCheck()
            if (d.correctIndex in 0 until groups[i].childCount) {
                (groups[i].getChildAt(d.correctIndex) as RadioButton).isChecked = true
            }
            pts[i].setText(d.points.coerceIn(1, 1000).toString())
        }

        val msg = if (noAnswerCount > 0) {
            "تم تحميل ${valid.size} سؤال ✅ (⚠️ $noAnswerCount محتاجين تحدد إجابتهم)"
        } else {
            "تم تحميل ${valid.size} سؤال ✅ راجعهم ثم اضغط حفظ"
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun pasteQuestionsDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val ex = TextView(this).apply {
            text = "الشكل المقبول:\n1) عاصمة مصر؟\nأ) القاهرة\nب) أسوان\nج) الأقصر\nد) طنطا\nالإجابة: أ"
            textSize = 12f
            setTextColor(0xFF6B7280.toInt())
        }
        val etScore = EditText(this).apply {
            hint = "نقاط كل سؤال (الافتراضي 10)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(0xFF000000.toInt())
        }
        val et = EditText(this).apply {
            hint = "ألصق الأسئلة هنا..."
            minLines = 8
            gravity = Gravity.TOP or Gravity.START
            setTextColor(0xFF000000.toInt())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        box.addView(ex)
        box.addView(etScore)
        box.addView(et)

        AlertDialog.Builder(this)
            .setTitle("📋 لصق أسئلة الدوري")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("إضافة") { _, _ ->
                val defaultPts = (etScore.text.toString().trim().toIntOrNull() ?: 10).coerceIn(1, 1000)
                val parsed = HomeworkUtil.parsePasted(et.text.toString())
                if (parsed.list.isEmpty()) {
                    Toast.makeText(this, "ما قدرتش أفهم أي سؤال، راجع الشكل المقبول", Toast.LENGTH_LONG).show()
                } else {
                    val drafts = parsed.list.map { q ->
                        LeagueDraft(
                            text = q.text,
                            options = q.options,
                            correctIndex = q.correct,
                            points = defaultPts
                        )
                    }
                    val noAns = parsed.list.count { it.correct !in 0..3 }
                    applyImportedQuestions(drafts, noAns)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun importQuestionsFromPdf(uri: Uri) {
        val apiKey = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
            .getString("gemini_api_key", "")?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "أضف مفتاح gemini_api_key في إعدادات التطبيق أولاً", Toast.LENGTH_LONG).show()
            return
        }

        Toast.makeText(this, "⏳ جاري قراءة ملف PDF واستخراج الأسئلة...", Toast.LENGTH_SHORT).show()

        Thread {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var tempFile: File? = null
            try {
                tempFile = File(cacheDir, "import_league_${System.currentTimeMillis()}.pdf")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("تعذّر فتح ملف PDF")

                pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val pageCount = renderer.pageCount.coerceAtMost(4)
                if (pageCount == 0) throw IllegalStateException("ملف PDF فارغ")

                val imagesBase64 = mutableListOf<String>()
                for (i in 0 until pageCount) {
                    val page = renderer.openPage(i)
                    val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    val stream = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 80, stream)
                    bmp.recycle()
                    imagesBase64.add(Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP))
                }

                val topic = etTitle.text.toString().trim()
                val prompt = """
                    استخرج من صفحات ملف الـ PDF المرفقة حتى 20 سؤال اختيار من متعدد (4 اختيارات لكل سؤال)${if (topic.isNotEmpty()) " حول ($topic)" else ""}.
                    أعد النتيجة بصيغة JSON فقط بدون أي نص إضافي أو علامات ``` بالشكل التالي:
                    [
                      {
                        "text": "نص السؤال",
                        "options": ["اختيار 1", "اختيار 2", "اختيار 3", "اختيار 4"],
                        "correctIndex": 0,
                        "points": 10
                      }
                    ]
                """.trimIndent()

                val partsArr = JSONArray().apply {
                    put(JSONObject().put("text", prompt))
                    imagesBase64.forEach { b64 ->
                        put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", "image/jpeg")
                                    .put("data", b64)
                            )
                        )
                    }
                }

                val body = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().put("parts", partsArr)))
                }.toString()

                val url = URL("[https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey](https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey)")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                    connectTimeout = 25000
                    readTimeout = 30000
                }
                OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(body) }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("خطأ من خدمة الذكاء الاصطناعي (${conn.responseCode})")
                }

                val rawResp = conn.inputStream.bufferedReader().use { it.readText() }
                val textOut = JSONObject(rawResp)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                    ?.optString("text").orEmpty()
                    .replace("```json", "").replace("```", "").trim()

                val arr = JSONArray(textOut)
                val drafts = mutableListOf<LeagueDraft>()
                var noAns = 0
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qText = obj.optString("text").trim()
                    val optsJson = obj.optJSONArray("options") ?: continue
                    val opts = (0 until 4).map { idx -> optsJson.optString(idx).trim() }
                    if (qText.isEmpty() || opts.count { it.isNotBlank() } < 2) continue
                    val rawIdx = if (obj.has("correctIndex") && !obj.isNull("correctIndex")) obj.optInt("correctIndex", -1) else -1
                    if (rawIdx !in 0..3) noAns++
                    val qPts = obj.optInt("points", 10).coerceIn(1, 1000)
                    drafts.add(LeagueDraft(qText, opts, rawIdx, qPts))
                }

                runOnUiThread { applyImportedQuestions(drafts, noAns) }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "تعذّر استخراج الأسئلة من PDF: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
                try { tempFile?.delete() } catch (_: Exception) {}
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        val container = findViewById<LinearLayout>(R.id.adminContainer)

        container.addView(label("🏆 دوري أبطال جديد", 22f))

        container.addView(label("عنوان الدوري"))
        etTitle = edit("مثال: دوري الوحدة الأولى")
        container.addView(etTitle)

        val importRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(4))
        }
        val btnPdf = Button(this).apply {
            text = "📄 استيراد من PDF"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
            setOnClickListener { pdfPicker.launch(arrayOf("application/pdf")) }
        }
        val btnPaste = Button(this).apply {
            text = "📋 لصق أسئلة"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
            setOnClickListener { pasteQuestionsDialog() }
        }
        importRow.addView(btnPdf)
        importRow.addView(btnPaste)
        container.addView(importRow)

        container.addView(label("وقت كل سؤال بالثواني (من 5 إلى 120)"))
        val etSeconds = edit("20")
        etSeconds.inputType = InputType.TYPE_CLASS_NUMBER
        etSeconds.setText("20")
        container.addView(etSeconds)

        container.addView(label("عدد الأسئلة (من 1 إلى 20)"))
        val countRow = LinearLayout(this)
        countRow.orientation = LinearLayout.HORIZONTAL
        etCount = edit("5")
        etCount.inputType = InputType.TYPE_CLASS_NUMBER
        etCount.setText("5")
        etCount.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        countRow.addView(etCount)
        val apply = Button(this)
        apply.text = "تطبيق"
        apply.setOnClickListener {
            val c = etCount.text.toString().trim().toIntOrNull() ?: 5
            if (c !in 1..20) Toast.makeText(this, "العدد من 1 إلى 20", Toast.LENGTH_SHORT).show()
            else buildQuestions(c)
        }
        countRow.addView(apply)
        container.addView(countRow)

        questionsBox = LinearLayout(this)
        questionsBox.orientation = LinearLayout.VERTICAL
        container.addView(questionsBox)
        buildQuestions(5)

        val save = Button(this)
        save.text = "🚀 حفظ وفتح الدوري"
        save.setTextColor(0xFFFFFFFF.toInt())
        save.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(24)
        lp.bottomMargin = dp(40)
        save.layoutParams = lp
        container.addView(save)

        save.setOnClickListener {
            val title = etTitle.text.toString().trim()
            val seconds = etSeconds.text.toString().trim().toIntOrNull() ?: 0
            if (title.isEmpty()) {
                Toast.makeText(this, "اكتب عنوان الدوري", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (seconds !in 5..120) {
                Toast.makeText(this, "الوقت من 5 إلى 120 ثانية", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val questions = mutableListOf<HashMap<String, Any>>()
            for (i in 0 until fields.size) {
                val f = fields[i]
                val text = f[0].text.toString().trim()
                val opts = f.drop(1).map { it.text.toString().trim() }
                val g = groups[i]
                val points = pts[i].text.toString().trim().toIntOrNull() ?: 0
                if (text.isEmpty() || opts.any { it.isEmpty() } || g.checkedRadioButtonId == -1) {
                    Toast.makeText(this, "السؤال ${i + 1} غير مكتمل", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (points !in 1..1000) {
                    Toast.makeText(this, "نقاط السؤال ${i + 1} من 1 إلى 1000", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val correct = g.indexOfChild(g.findViewById(g.checkedRadioButtonId))
                questions.add(
                    hashMapOf<String, Any>(
                        "text" to text, "options" to opts, "correctIndex" to correct,
                        "points" to points, "seconds" to seconds
                    )
                )
            }

            val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
            val id = UUID.randomUUID().toString()
            save.isEnabled = false
            FirebaseFirestore.getInstance().collection("leagues").document(id)
                .set(
                    hashMapOf<String, Any>(
                        "leagueId" to id,
                        "teacherCode" to (prefs.getString("teacher_code", "") ?: ""),
                        "teacherName" to (prefs.getString("teacher_name", "") ?: ""),
                        "title" to title,
                        "questions" to questions,
                        "status" to "waiting",
                        "currentIndex" to -1,
                        "standings" to emptyList<Any>(),
                        "createdAt" to System.currentTimeMillis()
                    )
                )
                .addOnSuccessListener {
                    TeacherActivityLog.post(this, "فتح دوري أبطال جديد 🏆 ادخل الألعاب وانضم")
                    Toast.makeText(this, "تم فتح الدوري ✅", Toast.LENGTH_LONG).show()
                    startActivity(Intent(this, LeagueControlActivity::class.java).putExtra("leagueId", id))
                    finish()
                }
                .addOnFailureListener {
                    save.isEnabled = true
                    Toast.makeText(this, "فشل الحفظ: ${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }
}
