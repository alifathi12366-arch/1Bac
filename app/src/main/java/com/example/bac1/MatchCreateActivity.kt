package com.example.bac1

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputFilter
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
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
import java.util.UUID

class MatchCreateActivity : AppCompatActivity() {

    private data class PairDraft(val a: String, val b: String)

    private val aFields = mutableListOf<EditText>()
    private val bFields = mutableListOf<EditText>()
    private lateinit var pairsBox: LinearLayout
    private lateinit var etLabelA: EditText
    private lateinit var etLabelB: EditText
    private lateinit var etCount: EditText

    private val pdfPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importPairsFromPdf(uri)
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

    private fun edit(hint: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setTextColor(0xFF000000.toInt())
        e.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(80))
        return e
    }

    private fun buildPairs(count: Int) {
        val oldA = aFields.map { it.text.toString() }
        val oldB = bFields.map { it.text.toString() }
        pairsBox.removeAllViews()
        aFields.clear()
        bFields.clear()
        for (n in 1..count) {
            pairsBox.addView(label("الزوج $n", 16f))
            val a = edit("العنصر الأول (مثال: الحدث)")
            val b = edit("العنصر المقابل (مثال: تاريخه)")
            a.setText(oldA.getOrNull(n - 1) ?: "")
            b.setText(oldB.getOrNull(n - 1) ?: "")
            pairsBox.addView(a)
            pairsBox.addView(b)
            aFields.add(a)
            bFields.add(b)
        }
    }

    private fun applyImportedPairs(drafts: List<PairDraft>) {
        val valid = drafts
            .map { PairDraft(it.a.trim().take(80), it.b.trim().take(80)) }
            .filter { it.a.isNotEmpty() && it.b.isNotEmpty() }
            .distinctBy { it.a.lowercase() }
            .take(12)

        if (valid.size < 3) {
            Toast.makeText(this, "محتاج 3 أزواج صحيحة على الأقل (لقينا ${valid.size})", Toast.LENGTH_LONG).show()
            return
        }

        etCount.setText(valid.size.toString())
        buildPairs(valid.size)
        valid.forEachIndexed { idx, p ->
            aFields[idx].setText(p.a)
            bFields[idx].setText(p.b)
        }
        Toast.makeText(this, "تم تحميل ${valid.size} أزواج — راجعهم ثم اضغط حفظ ✅", Toast.LENGTH_LONG).show()
    }

    private fun pastePairsDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val guide = TextView(this).apply {
            text = "اكتب كل زوج في سطر مفصول بـ ( - ) أو ( = ) أو ( : ) أو ( | ):\nمثال:\nالقاهرة - مصر\nالرياض - السعودية\nباريس - فرنسا"
            textSize = 12f
            setTextColor(0xFF6B7280.toInt())
        }
        val et = EditText(this).apply {
            hint = "ألصق الأزواج هنا..."
            minLines = 7
            gravity = Gravity.TOP or Gravity.START
            setTextColor(0xFF000000.toInt())
        }
        box.addView(guide)
        box.addView(et)

        AlertDialog.Builder(this)
            .setTitle("📋 لصق أزواج التوصيل")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("إضافة") { _, _ ->
                val seps = listOf(" - ", " – ", " — ", " = ", " : ", " | ", "-", "=")
                val parsed = et.text.toString().lines().mapNotNull { rawLine ->
                    val line = rawLine.trim().removePrefix("•").removePrefix("-").trim()
                    if (line.isEmpty()) return@mapNotNull null
                    val sep = seps.firstOrNull { line.contains(it) } ?: return@mapNotNull null
                    val parts = line.split(sep, limit = 2)
                    val a = parts.getOrElse(0) { "" }.trim()
                    val b = parts.getOrElse(1) { "" }.trim()
                    if (a.isNotEmpty() && b.isNotEmpty()) PairDraft(a, b) else null
                }
                applyImportedPairs(parsed)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun importPairsFromPdf(uri: Uri) {
        val apiKey = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
            .getString("gemini_api_key", "")?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "أضف مفتاح gemini_api_key في إعدادات التطبيق أولاً", Toast.LENGTH_LONG).show()
            return
        }

        Toast.makeText(this, "⏳ جاري قراءة ملف PDF واستخراج الأزواج...", Toast.LENGTH_SHORT).show()

        Thread {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var tempFile: File? = null
            try {
                tempFile = File(cacheDir, "import_match_${System.currentTimeMillis()}.pdf")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("تعذّر فتح ملف PDF")

                pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val pageCount = renderer.pageCount.coerceAtMost(3)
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

                val labelA = etLabelA.text.toString().trim().ifEmpty { "العنصر الأول" }
                val labelB = etLabelB.text.toString().trim().ifEmpty { "العنصر المقابل" }
                val prompt = """
                    استخرج من صفحات ملف الـ PDF المرفقة من 3 إلى 12 زوجاً مناسباً للعبة توصيل ($labelA مقابل $labelB).
                    أعد النتيجة بصيغة JSON فقط بدون أي نص إضافي أو علامات ``` بالشكل التالي:
                    [{"a": "العنصر الأول", "b": "العنصر المقابل"}]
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
                val drafts = mutableListOf<PairDraft>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val a = obj.optString("a").trim()
                    val b = obj.optString("b").trim()
                    if (a.isNotEmpty() && b.isNotEmpty()) drafts.add(PairDraft(a, b))
                }

                runOnUiThread { applyImportedPairs(drafts) }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "تعذّر استخراج الأزواج من PDF: ${e.message}", Toast.LENGTH_LONG).show()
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

        container.addView(label("🔗 وصّل الكلمة بمعناها", 22f))
        container.addView(
            label(
                "أمثلة: (حدث ← تاريخه)، (كلمة ← معناها)، (دولة ← عاصمتها). " +
                        "كل عنصر له مقابل واحد بس، ومينفعش تكرر نفس العنصر في نفس العمود.", 13f
            )
        )

        container.addView(label("عنوان اللعبة"))
        val etTitle = edit("مثال: أحداث الحرب العالمية الأولى")
        container.addView(etTitle)

        container.addView(label("اسم العمود الأول"))
        etLabelA = edit("مثال: الحدث")
        container.addView(etLabelA)

        container.addView(label("اسم العمود الثاني"))
        etLabelB = edit("مثال: التاريخ")
        container.addView(etLabelB)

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
            text = "📋 لصق أزواج"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
            setOnClickListener { pastePairsDialog() }
        }
        importRow.addView(btnPdf)
        importRow.addView(btnPaste)
        container.addView(importRow)

        container.addView(label("عدد الأزواج (من 3 إلى 12)"))
        val countRow = LinearLayout(this)
        countRow.orientation = LinearLayout.HORIZONTAL
        etCount = EditText(this)
        etCount.setTextColor(0xFF000000.toInt())
        etCount.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        etCount.setText("6")
        etCount.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        countRow.addView(etCount)
        val apply = Button(this)
        apply.text = "تطبيق"
        apply.setOnClickListener {
            val c = etCount.text.toString().trim().toIntOrNull() ?: 6
            if (c !in 3..12) Toast.makeText(this, "العدد من 3 إلى 12", Toast.LENGTH_SHORT).show()
            else buildPairs(c)
        }
        countRow.addView(apply)
        container.addView(countRow)

        pairsBox = LinearLayout(this)
        pairsBox.orientation = LinearLayout.VERTICAL
        container.addView(pairsBox)
        buildPairs(6)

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
            val labelA = etLabelA.text.toString().trim().ifEmpty { "العمود الأول" }
            val labelB = etLabelB.text.toString().trim().ifEmpty { "العمود الثاني" }
            if (title.isEmpty()) {
                Toast.makeText(this, "اكتب عنوان اللعبة", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val pairs = mutableListOf<HashMap<String, Any>>()
            val seenA = HashSet<String>()
            val seenB = HashSet<String>()
            for (i in aFields.indices) {
                val a = aFields[i].text.toString().trim()
                val b = bFields[i].text.toString().trim()
                if (a.isEmpty() || b.isEmpty()) {
                    Toast.makeText(this, "الزوج ${i + 1} غير مكتمل", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (!seenA.add(a.lowercase())) {
                    Toast.makeText(this, "العنصر الأول في الزوج ${i + 1} مكرر", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (!seenB.add(b.lowercase())) {
                    Toast.makeText(this, "العنصر المقابل في الزوج ${i + 1} مكرر", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                pairs.add(hashMapOf<String, Any>("a" to a, "b" to b))
            }

            val id = UUID.randomUUID().toString()
            save.isEnabled = false
            FirebaseFirestore.getInstance().collection("matchGames").document(id)
                .set(
                    hashMapOf<String, Any>(
                        "gameId" to id,
                        "teacherCode" to (prefs.getString("teacher_code", "") ?: ""),
                        "teacherName" to (prefs.getString("teacher_name", "") ?: ""),
                        "title" to title,
                        "labelA" to labelA,
                        "labelB" to labelB,
                        "pairs" to pairs,
                        "createdAt" to System.currentTimeMillis()
                    )
                )
                .addOnSuccessListener {
                    TeacherActivityLog.post(this, "نزّل لعبة توصيل جديدة 🔗 ادخل الألعاب")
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
