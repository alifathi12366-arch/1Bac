package com.example.bac1

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputType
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

class MillionCreateActivity : AppCompatActivity() {

    private data class MillionDraft(
        val text: String,
        val options: List<String>,
        val correctIndex: Int
    )

    private val fields = mutableListOf<List<EditText>>()
    private val rgs = mutableListOf<RadioGroup>()
    private lateinit var questionsBox: LinearLayout
    private lateinit var etCount: EditText
    private lateinit var etTitle: EditText

    private val full = listOf(
        100L, 200L, 300L, 500L, 1000L, 2000L, 4000L, 8000L,
        16000L, 32000L, 64000L, 125000L, 250000L, 500000L, 1000000L
    )

    private val pdfPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importQuestionsFromPdf(uri)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fmt(v: Long): String = NumberFormat.getInstance(Locale.US).format(v)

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
        rgs.clear()
        val prizes = full.takeLast(count)
        for (n in 1..count) {
            val safe = n % 5 == 0 && n < count
            questionsBox.addView(
                label("السؤال $n  ·  💰 ${fmt(prizes[n - 1])} نقطة" + if (safe) "  ·  🛡️ نقطة أمان" else "", 17f)
            )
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
            fields.add(listOf(q) + o)
            rgs.add(rg)
        }
    }

    private fun applyImportedQuestions(drafts: List<MillionDraft>, noAnswerCount: Int = 0) {
        val valid = drafts
            .filter { it.text.isNotBlank() && it.options.count { opt -> opt.isNotBlank() } >= 2 }
            .take(15)

        if (valid.size < 3) {
            Toast.makeText(this, "محتاج 3 أسئلة مكتملة على الأقل (لقينا ${valid.size})", Toast.LENGTH_LONG).show()
            return
        }

        etCount.setText(valid.size.toString())
        buildQuestions(valid.size)
        valid.forEachIndexed { i, d ->
            fields[i][0].setText(d.text.trim())
            for (k in 0 until 4) {
                fields[i][k + 1].setText(d.options.getOrElse(k) { "" }.trim())
            }
            rgs[i].clearCheck()
            if (d.correctIndex in 0 until rgs[i].childCount) {
                (rgs[i].getChildAt(d.correctIndex) as RadioButton).isChecked = true
            }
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
        val et = EditText(this).apply {
            hint = "ألصق الأسئلة هنا..."
            minLines = 8
            gravity = Gravity.TOP or Gravity.START
            setTextColor(0xFF000000.toInt())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        box.addView(ex)
        box.addView(et)

        AlertDialog.Builder(this)
            .setTitle("📋 لصق أسئلة التحدي")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("إضافة") { _, _ ->
                val parsed = HomeworkUtil.parsePasted(et.text.toString())
                if (parsed.list.isEmpty()) {
                    Toast.makeText(this, "ما قدرتش أفهم أي سؤال، راجع الشكل المقبول", Toast.LENGTH_LONG).show()
                } else {
                    val drafts = parsed.list.map { q ->
                        MillionDraft(
                            text = q.text,
                            options = q.options,
                            correctIndex = q.correct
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
                tempFile = File(cacheDir, "import_million_${System.currentTimeMillis()}.pdf")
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
                    imagesBase64.add(android.util.Base64.encodeToString(stream.toByteArray(), android.util.Base64.NO_WRAP))
                }

                val topic = etTitle.text.toString().trim()
                val prompt = """
                    استخرج من صفحات ملف الـ PDF المرفقة من 3 إلى 15 سؤال اختيار من متعدد (4 اختيارات لكل سؤال) ومرتبة من الأسهل للأصعب${if (topic.isNotEmpty()) " حول ($topic)" else ""}.
                    أعد النتيجة بصيغة JSON فقط بدون أي نص إضافي أو علامات ``` بالشكل التالي:
                    [
                      {
                        "text": "نص السؤال",
                        "options": ["اختيار 1", "اختيار 2", "اختيار 3", "اختيار 4"],
                        "correctIndex": 0
                      }
                    ]
                """.trimIndent()

                val partsArr = org.json.JSONArray().apply {
                    put(org.json.JSONObject().put("text", prompt))
                    imagesBase64.forEach { b64 ->
                        put(
                            org.json.JSONObject().put(
                                "inline_data",
                                org.json.JSONObject()
                                    .put("mime_type", "image/jpeg")
                                    .put("data", b64)
                            )
                        )
                    }
                }

                val body = org.json.JSONObject().apply {
                    put("contents", org.json.JSONArray().put(org.json.JSONObject().put("parts", partsArr)))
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
                val textOut = org.json.JSONObject(rawResp)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                    ?.optString("text").orEmpty()
                    .replace("```json", "").replace("```", "").trim()

                val arr = JSONArray(textOut)
                val drafts = mutableListOf<MillionDraft>()
                var noAns = 0
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qText = obj.optString("text").trim()
                    val optsJson = obj.optJSONArray("options") ?: continue
                    val opts = (0 until 4).map { idx -> optsJson.optString(idx).trim() }
                    if (qText.isEmpty() || opts.count { it.isNotBlank() } < 2) continue
                    val rawIdx = if (obj.has("correctIndex") && !obj.isNull("correctIndex")) obj.optInt("correctIndex", -1) else -1
                    if (rawIdx !in 0..3) noAns++
                    drafts.add(MillionDraft(qText, opts, rawIdx))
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
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)

        container.addView(label("💰 من سيربح التحدي", 22f))
        container.addView(label("رتّب الأسئلة من الأسهل للأصعب، وسلم الجوائز بيتحسب لوحده (آخر سؤال = 1,000,000 نقطة).", 13f))

        container.addView(label("عنوان اللعبة"))
        etTitle = edit("مثال: تحدي الوحدة الأولى")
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

        container.addView(label("وقت كل سؤال بالثواني (من 10 إلى 120)"))
        val etSeconds = edit("30")
        etSeconds.inputType = InputType.TYPE_CLASS_NUMBER
        etSeconds.setText("30")
        container.addView(etSeconds)

        container.addView(label("عدد الأسئلة (من 3 إلى 15)"))
        val countRow = LinearLayout(this)
        countRow.orientation = LinearLayout.HORIZONTAL
        etCount = edit("10")
        etCount.inputType = InputType.TYPE_CLASS_NUMBER
        etCount.setText("10")
        etCount.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        countRow.addView(etCount)
        val apply = Button(this)
        apply.text = "تطبيق"
        apply.setOnClickListener {
            val c = etCount.text.toString().trim().toIntOrNull() ?: 10
            if (c !in 3..15) Toast.makeText(this, "العدد من 3 إلى 15", Toast.LENGTH_SHORT).show()
            else buildQuestions(c)
        }
        countRow.addView(apply)
        container.addView(countRow)

        questionsBox = LinearLayout(this)
        questionsBox.orientation = LinearLayout.VERTICAL
        container.addView(questionsBox)
        buildQuestions(10)

        val save = Button(this)
        save.text = "🚀 حفظ ونشر اللعبة"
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
                Toast.makeText(this, "اكتب عنوان اللعبة", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (seconds !in 10..120) {
                Toast.makeText(this, "الوقت من 10 إلى 120 ثانية", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val questions = mutableListOf<HashMap<String, Any>>()
            for (i in 0 until fields.size) {
                val f = fields[i]
                val text = f[0].text.toString().trim()
                val opts = f.drop(1).map { it.text.toString().trim() }
                val g = rgs[i]
                if (text.isEmpty() || opts.any { it.isEmpty() } || g.checkedRadioButtonId == -1) {
                    Toast.makeText(this, "السؤال ${i + 1} غير مكتمل", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val correct = g.indexOfChild(g.findViewById(g.checkedRadioButtonId))
                questions.add(
                    hashMapOf<String, Any>("text" to text, "options" to opts, "correctIndex" to correct)
                )
            }

            val n = questions.size
            val prizes = full.takeLast(n)
            val checkpoints = (1 until n).filter { it % 5 == 0 }.map { it - 1 }

            val id = UUID.randomUUID().toString()
            save.isEnabled = false
            FirebaseFirestore.getInstance().collection("millionGames").document(id)
                .set(
                    hashMapOf<String, Any>(
                        "gameId" to id,
                        "teacherCode" to (prefs.getString("teacher_code", "") ?: ""),
                        "teacherName" to (prefs.getString("teacher_name", "") ?: ""),
                        "title" to title,
                        "seconds" to seconds,
                        "questions" to questions,
                        "prizes" to prizes,
                        "checkpoints" to checkpoints,
                        "createdAt" to System.currentTimeMillis()
                    )
                )
                .addOnSuccessListener {
                    TeacherActivityLog.post(this, "فتح لعبة من سيربح التحدي 💰 ادخل الألعاب")
                    Toast.makeText(this, "تم نشر اللعبة ✅", Toast.LENGTH_LONG).show()
                    finish()
                }
                .addOnFailureListener {
                    save.isEnabled = true
                    Toast.makeText(this, "فشل الحفظ: ${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }
}
