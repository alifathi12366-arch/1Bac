package com.example.bac1

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputType
import android.util.Base64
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
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class SortCreateActivity : AppCompatActivity() {

    private data class CatDraft(val name: String, val items: List<String>)

    private val nameFields = mutableListOf<EditText>()
    private val itemFields = mutableListOf<EditText>()
    private lateinit var catsBox: LinearLayout
    private lateinit var etCount: EditText
    private lateinit var etTitle: EditText

    private val pdfPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importCategoriesFromPdf(uri)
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
        return e
    }

    private fun buildCats(count: Int) {
        val oldNames = nameFields.map { it.text.toString() }
        val oldItems = itemFields.map { it.text.toString() }
        catsBox.removeAllViews()
        nameFields.clear()
        itemFields.clear()
        for (n in 1..count) {
            catsBox.addView(label("التصنيف $n", 18f))
            val name = edit("اسم التصنيف (مثال: جملة اسمية)")
            name.setText(oldNames.getOrNull(n - 1) ?: "")
            val items = edit("اكتب كل عنصر في سطر منفصل")
            items.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            items.minLines = 4
            items.gravity = Gravity.TOP
            items.setText(oldItems.getOrNull(n - 1) ?: "")
            catsBox.addView(name)
            catsBox.addView(items)
            nameFields.add(name)
            itemFields.add(items)
        }
    }

    private fun applyImportedCats(drafts: List<CatDraft>) {
        val seenItems = HashSet<String>()
        val valid = drafts.mapNotNull { cat ->
            val cleanName = cat.name.trim()
            if (cleanName.isEmpty()) return@mapNotNull null
            val cleanItems = cat.items
                .map { it.trim().take(60) }
                .filter { it.isNotEmpty() && seenItems.add(it.lowercase()) }
            if (cleanItems.isEmpty()) null else CatDraft(cleanName, cleanItems)
        }.distinctBy { it.name.lowercase() }.take(5)

        if (valid.size < 2) {
            Toast.makeText(this, "محتاج تصنيفين صحيحين على الأقل (لقينا ${valid.size})", Toast.LENGTH_LONG).show()
            return
        }

        etCount.setText(valid.size.toString())
        buildCats(valid.size)
        valid.forEachIndexed { idx, cat ->
            nameFields[idx].setText(cat.name)
            itemFields[idx].setText(cat.items.joinToString("\n"))
        }
        val total = valid.sumOf { it.items.size }
        Toast.makeText(this, "تم تحميل ${valid.size} تصنيفات ($total عنصر) — راجعهم ثم اضغط حفظ ✅", Toast.LENGTH_LONG).show()
    }

    private fun pasteCatsDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val guide = TextView(this).apply {
            text = "اكتب كل تصنيف في سطر متبوع بـ ( : ) ثم عناصره مفصولة بفاصلة:\nمثال:\nجملة اسمية: العلم نور، السماء صافية، الطالب مجتهد\nجملة فعلية: يذاكر الطالب، أشرقت الشمس، نجح المجتهد"
            textSize = 12f
            setTextColor(0xFF6B7280.toInt())
        }
        val et = EditText(this).apply {
            hint = "ألصق التصنيفات والعناصر هنا..."
            minLines = 7
            gravity = Gravity.TOP or Gravity.START
            setTextColor(0xFF000000.toInt())
        }
        box.addView(guide)
        box.addView(et)

        AlertDialog.Builder(this)
            .setTitle("📋 لصق تصنيفات المعلومات")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("إضافة") { _, _ ->
                val parsed = et.text.toString().lines().mapNotNull { rawLine ->
                    val line = rawLine.trim()
                    if (!line.contains(":")) return@mapNotNull null
                    val parts = line.split(":", limit = 2)
                    val name = parts[0].trim()
                    val items = parts[1].split("،", ",", "|", "-")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    if (name.isNotEmpty() && items.isNotEmpty()) CatDraft(name, items) else null
                }
                applyImportedCats(parsed)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun importCategoriesFromPdf(uri: Uri) {
        val apiKey = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
            .getString("gemini_api_key", "")?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "أضف مفتاح gemini_api_key في إعدادات التطبيق أولاً", Toast.LENGTH_LONG).show()
            return
        }

        Toast.makeText(this, "⏳ جاري قراءة ملف PDF واستخراج التصنيفات...", Toast.LENGTH_SHORT).show()

        Thread {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var tempFile: File? = null
            try {
                tempFile = File(cacheDir, "import_sort_${System.currentTimeMillis()}.pdf")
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
                    imagesBase64.add(Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP))
                }

                val topic = etTitle.text.toString().trim()
                val prompt = """
                    استخرج من صفحات ملف الـ PDF المرفقة من 2 إلى 5 تصنيفات (مجموعات) مناسبة للعبة تصنيف المعلومات${if (topic.isNotEmpty()) " حول ($topic)" else ""}، بحيث يحتوي كل تصنيف على عناصر قصيرة (كل عنصر أقل من 60 حرفاً) بدون تكرار أي عنصر بين تصنيفين.
                    أعد النتيجة بصيغة JSON فقط بدون أي نص إضافي أو علامات ``` بالشكل التالي:
                    [
                      {"name": "اسم التصنيف", "items": ["عنصر 1", "عنصر 2", "عنصر 3"]}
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
                val drafts = mutableListOf<CatDraft>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val cName = obj.optString("name").trim()
                    val itemsJson = obj.optJSONArray("items") ?: continue
                    val items = (0 until itemsJson.length()).map { idx -> itemsJson.optString(idx).trim() }
                    if (cName.isNotEmpty() && items.isNotEmpty()) drafts.add(CatDraft(cName, items))
                }

                runOnUiThread { applyImportedCats(drafts) }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "تعذّر استخراج التصنيفات من PDF: ${e.message}", Toast.LENGTH_LONG).show()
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

        container.addView(label("🗂️ صنّف المعلومات", 22f))
        container.addView(
            label(
                "أمثلة: (أنواع الجمل)، (فروع العلوم)، (حروف الجر وحروف العطف). " +
                        "اكتب أسماء التصنيفات، وتحت كل تصنيف عناصره، كل عنصر في سطر. " +
                        "ومينفعش نفس العنصر يتكرر في تصنيفين.", 13f
            )
        )

        container.addView(label("عنوان اللعبة"))
        etTitle = edit("مثال: أنواع الجمل")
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
            text = "📋 لصق تصنيفات"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
            setOnClickListener { pasteCatsDialog() }
        }
        importRow.addView(btnPdf)
        importRow.addView(btnPaste)
        container.addView(importRow)

        container.addView(label("عدد التصنيفات (من 2 إلى 5)"))
        val countRow = LinearLayout(this)
        countRow.orientation = LinearLayout.HORIZONTAL
        etCount = EditText(this)
        etCount.setTextColor(0xFF000000.toInt())
        etCount.inputType = InputType.TYPE_CLASS_NUMBER
        etCount.setText("3")
        etCount.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        countRow.addView(etCount)
        val apply = Button(this)
        apply.text = "تطبيق"
        apply.setOnClickListener {
            val c = etCount.text.toString().trim().toIntOrNull() ?: 3
            if (c !in 2..5) Toast.makeText(this, "العدد من 2 إلى 5", Toast.LENGTH_SHORT).show()
            else buildCats(c)
        }
        countRow.addView(apply)
        container.addView(countRow)

        catsBox = LinearLayout(this)
        catsBox.orientation = LinearLayout.VERTICAL
        container.addView(catsBox)
        buildCats(3)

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
            if (title.isEmpty()) {
                Toast.makeText(this, "اكتب عنوان اللعبة", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val cats = mutableListOf<HashMap<String, Any>>()
            val seenCat = HashSet<String>()
            val seenItem = HashSet<String>()
            var total = 0
            for (i in nameFields.indices) {
                val name = nameFields[i].text.toString().trim()
                val lines = itemFields[i].text.toString().split("\n")
                    .map { it.trim() }.filter { it.isNotEmpty() }
                if (name.isEmpty()) {
                    Toast.makeText(this, "اسم التصنيف ${i + 1} فاضي", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (!seenCat.add(name.lowercase())) {
                    Toast.makeText(this, "اسم التصنيف \"$name\" مكرر", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (lines.isEmpty()) {
                    Toast.makeText(this, "التصنيف ${i + 1} ملوش عناصر", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                for (l in lines) {
                    if (l.length > 60) {
                        Toast.makeText(this, "العنصر \"${l.take(15)}...\" طويل (حد 60 حرف)", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    if (!seenItem.add(l.lowercase())) {
                        Toast.makeText(this, "العنصر \"$l\" مكرر في أكتر من مكان", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                }
                total += lines.size
                cats.add(hashMapOf<String, Any>("name" to name, "items" to lines))
            }
            if (total < 4) {
                Toast.makeText(this, "ضيف 4 عناصر على الأقل", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (total > 40) {
                Toast.makeText(this, "الحد الأقصى 40 عنصر", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val id = UUID.randomUUID().toString()
            save.isEnabled = false
            FirebaseFirestore.getInstance().collection("sortGames").document(id)
                .set(
                    hashMapOf<String, Any>(
                        "gameId" to id,
                        "teacherCode" to (prefs.getString("teacher_code", "") ?: ""),
                        "teacherName" to (prefs.getString("teacher_name", "") ?: ""),
                        "title" to title,
                        "categories" to cats,
                        "createdAt" to System.currentTimeMillis()
                    )
                )
                .addOnSuccessListener {
                    TeacherActivityLog.post(this, "نزّل لعبة تصنيف جديدة 🗂️ ادخل الألعاب")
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
