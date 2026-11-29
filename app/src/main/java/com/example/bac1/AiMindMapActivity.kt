package com.example.bac1

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONArray
import org.json.JSONObject

class AiMindMapActivity : AppCompatActivity() {

    companion object {
        private const val MAX_IMAGES = 5

        private const val SYSTEM =
            "أنت مساعد لمدرس مصري لطلاب أولى ثانوي. هتحوّل نص درس لخريطة ذهنية. " +
            "اعتمد على المعلومات الموجودة في النص فقط ولا تضف معلومات من برّه. " +
            "title هو الفكرة الرئيسية في كلمات قليلة. " +
            "branches من 4 لـ 7 فروع رئيسية، اسم كل فرع كلمتين أو تلاتة. " +
            "وتحت كل فرع children من 2 لـ 5 نقاط، كل نقطة قصيرة (أقل من 8 كلمات). " +
            "اكتب بنفس لغة النص (عربي أو إنجليزي). " +
            "ارجع JSON فقط بالشكل ده: " +
            "{\"title\": \"..\", \"branches\": [{\"name\": \"..\", \"children\": [\"..\", \"..\"]}]}"
    }

    private val db = FirebaseFirestore.getInstance()
    private val uris = mutableListOf<Uri>()
    private var busy = false
    private var code = ""
    private var teacherName = ""
    private var bitmap: Bitmap? = null

    private lateinit var etText: EditText
    private lateinit var tvImages: TextView
    private lateinit var tvQuota: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnGenerate: Button
    private lateinit var resultBox: LinearLayout
    private lateinit var etTitle: EditText
    private lateinit var etTree: EditText
    private lateinit var ivMap: ImageView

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

        container.addView(label("🧠 خريطة ذهنية بالذكاء الاصطناعي", 22f, true))
        container.addView(label("ألصق نص الدرس أو اختار صور منه، وهرسملك خريطة ذهنية تقدر تعدّلها وتشاركها أو تنشرها.", 13f))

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

        btnGenerate = Button(this)
        btnGenerate.isAllCaps = false
        btnGenerate.text = "✨ اعمل الخريطة"
        btnGenerate.setTextColor(0xFFFFFFFF.toInt())
        btnGenerate.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF0D9488.toInt())
        btnGenerate.setOnClickListener { generate() }
        container.addView(btnGenerate)

        tvQuota = label("", 12f)
        container.addView(tvQuota)
        refreshQuota()

        tvStatus = label("", 14f)
        container.addView(tvStatus)

        // ---------- النتيجة ----------
        resultBox = LinearLayout(this)
        resultBox.orientation = LinearLayout.VERTICAL
        resultBox.visibility = View.GONE

        ivMap = ImageView(this)
        ivMap.adjustViewBounds = true
        ivMap.scaleType = ImageView.ScaleType.FIT_CENTER
        resultBox.addView(ivMap, LinearLayout.LayoutParams(-1, -2))

        resultBox.addView(label("عنوان الخريطة", 14f))
        etTitle = EditText(this)
        etTitle.setTextColor(0xFF000000.toInt())
        resultBox.addView(etTitle)

        resultBox.addView(label("الفروع (سطر لكل فرع، وتحته نقاطه بشرطة -). عدّل وبعدين اضغط تحديث الرسم", 13f))
        etTree = EditText(this)
        etTree.minLines = 8
        etTree.gravity = Gravity.TOP or Gravity.START
        etTree.setTextColor(0xFF000000.toInt())
        etTree.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        resultBox.addView(etTree)

        val btnRedraw = Button(this)
        btnRedraw.isAllCaps = false
        btnRedraw.text = "🔄 حدّث الرسم"
        btnRedraw.setOnClickListener { redraw() }
        resultBox.addView(btnRedraw)

        val btnSave = Button(this)
        btnSave.isAllCaps = false
        btnSave.text = "💾 حفظ كصورة"
        btnSave.setOnClickListener { if (redraw()) saveImage(false) }
        resultBox.addView(btnSave)

        val btnShare = Button(this)
        btnShare.isAllCaps = false
        btnShare.text = "📤 مشاركة الصورة (واتساب وغيره)"
        btnShare.setOnClickListener { if (redraw()) saveImage(true) }
        resultBox.addView(btnShare)

        val btnPublish = Button(this)
        btnPublish.isAllCaps = false
        btnPublish.text = "📘 انشر كمراجعة لطلابي"
        btnPublish.setTextColor(0xFFFFFFFF.toInt())
        btnPublish.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
        btnPublish.setOnClickListener { publish(btnPublish) }
        resultBox.addView(btnPublish)

        container.addView(resultBox)
    }

    // ---------- التوليد ----------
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
        val pics = uris.toList()
        busy = true
        btnGenerate.isEnabled = false
        tvStatus.text = "⏳ بجهّز الدرس..."

        Thread {
            val lesson = AiHelper.lessonText(this, text, pics) { msg ->
                runOnUiThread { tvStatus.text = msg }
            }
            if (lesson.text.length < 40) {
                runOnUiThread { onResult(null, lesson.failedImages, lesson.error ?: "ما لقيتش نص كفاية في الصور") }
                return@Thread
            }
            runOnUiThread { tvStatus.text = "⏳ برسم الخريطة..." }
            val r = GeminiClient.ask(SYSTEM, "نص الدرس:\n${lesson.text}", true)
            val parsed = if (r.text != null) parse(r.text) else null
            runOnUiThread { onResult(parsed, lesson.failedImages, r.error ?: lesson.error) }
        }.start()
    }

    private fun parse(raw: String): Pair<String, List<MindMapRenderer.Branch>>? {
        val clean = raw.replace("```json", "").replace("```", "").trim()
        return try {
            val o = JSONObject(clean)
            val arr = o.optJSONArray("branches") ?: return null
            val out = ArrayList<MindMapRenderer.Branch>()
            for (i in 0 until arr.length()) {
                val b = arr.optJSONObject(i) ?: continue
                val name = b.optString("name").trim()
                if (name.isEmpty()) continue
                val ca = b.optJSONArray("children")
                val kids = ArrayList<String>()
                if (ca != null) {
                    for (k in 0 until ca.length()) {
                        val t = ca.optString(k).trim()
                        if (t.isNotEmpty()) kids.add(t)
                    }
                }
                out.add(MindMapRenderer.Branch(name, kids.take(6)))
            }
            if (out.isEmpty()) null else Pair(o.optString("title").trim(), out.take(8))
        } catch (e: Exception) {
            null
        }
    }

    private fun onResult(parsed: Pair<String, List<MindMapRenderer.Branch>>?, failedImgs: Int, err: String?) {
        if (isFinishing || isDestroyed) return
        busy = false
        btnGenerate.isEnabled = true
        if (parsed == null) {
            tvStatus.text = "⚠️ " + (err ?: "ما قدرتش أعمل خريطة من النص ده، جرّب نص أوضح أو أطول")
            return
        }
        AiHelper.useQuota(this)
        refreshQuota()
        etTitle.setText(parsed.first)
        etTree.setText(toTree(parsed.second))
        resultBox.visibility = View.VISIBLE
        if (!redraw()) return
        var msg = "✅ الخريطة جاهزة"
        if (failedImgs > 0) msg += " · $failedImgs صورة ما اتقرتش"
        msg += "\n⚠️ الذكاء الاصطناعي ممكن يغلط، راجع الفروع قبل المشاركة."
        tvStatus.text = msg
    }

    // ---------- الشجرة النصية ----------
    private fun toTree(branches: List<MindMapRenderer.Branch>): String {
        val sb = StringBuilder()
        for (b in branches) {
            sb.append(b.name).append('\n')
            for (c in b.children) sb.append("- ").append(c).append('\n')
        }
        return sb.toString().trim()
    }

    private fun parseTree(text: String): List<MindMapRenderer.Branch> {
        val out = ArrayList<MindMapRenderer.Branch>()
        var name: String? = null
        var kids = ArrayList<String>()
        fun flush() {
            val n = name
            if (n != null) out.add(MindMapRenderer.Branch(n, kids.take(6)))
            name = null
            kids = ArrayList()
        }
        for (raw in text.lines()) {
            val l = raw.trim()
            if (l.isEmpty()) continue
            if (l.startsWith("-") || l.startsWith("•") || l.startsWith("–")) {
                val c = l.trimStart('-', '•', '–', ' ').trim()
                if (c.isNotEmpty() && name != null) kids.add(c)
            } else {
                flush()
                name = l
            }
        }
        flush()
        return out.take(8)
    }

    private fun redraw(): Boolean {
        val branches = parseTree(etTree.text.toString())
        if (branches.isEmpty()) {
            toast("اكتب فرع واحد على الأقل")
            return false
        }
        val title = etTitle.text.toString().trim().ifEmpty { "الخريطة الذهنية" }
        return try {
            val bmp = MindMapRenderer.render(title, branches)
            bitmap = bmp
            ivMap.setImageBitmap(bmp)
            true
        } catch (e: Throwable) {
            toast("تعذّر رسم الخريطة، قلّل عدد الفروع")
            false
        }
    }

    // ---------- الحفظ والمشاركة ----------
    private fun saveImage(share: Boolean) {
        val bmp = bitmap ?: return
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "1Bac_mindmap_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/1Bac")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("no uri")
            contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (share) {
                val i = Intent(Intent.ACTION_SEND)
                i.type = "image/png"
                i.putExtra(Intent.EXTRA_STREAM, uri)
                i.putExtra(Intent.EXTRA_TEXT, "خريطة ذهنية من تطبيق أولى بكالوريا 🧠")
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(i, "مشاركة الخريطة"))
            } else {
                Toast.makeText(this, "تم الحفظ في معرض الصور ✅", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "تعذّر الحفظ", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- النشر كمراجعة ----------
    private fun publish(btn: Button) {
        val branches = parseTree(etTree.text.toString())
        if (branches.isEmpty() || code.isEmpty()) {
            toast("اكتب فرع واحد على الأقل")
            return
        }
        val title = etTitle.text.toString().trim().ifEmpty { "الخريطة الذهنية" }

        // النص اللي بيشوفه الطالب دلوقتي (شجرة نصية)
        val body = StringBuilder()
        val json = JSONArray()
        for (b in branches) {
            body.append("🔷 ").append(b.name).append('\n')
            for (c in b.children) body.append("◦ ").append(c).append('\n')
            json.put(JSONObject().put("name", b.name).put("children", JSONArray(b.children)))
        }
        val map = JSONObject().put("title", title).put("branches", json).toString()

        val data = hashMapOf<String, Any>(
            "teacherCode" to code, "teacherName" to teacherName,
            "title" to "🧠 $title", "body" to body.toString().trim(),
            "kind" to "mindmap", "mindMap" to map,
            "phone" to "", "showPhone" to false,
            "createdAt" to System.currentTimeMillis()
        )
        btn.isEnabled = false
        db.collection("teacherReviews").add(data)
            .addOnSuccessListener {
                btn.isEnabled = true
                TeacherActivityLog.post(this, "نزّل مراجعة جديدة 📘")
                Toast.makeText(this, "تم النشر ✅ هتلاقيها في مراجعاتي", Toast.LENGTH_LONG).show()
            }
            .addOnFailureListener {
                btn.isEnabled = true
                Toast.makeText(this, "فشل النشر: ${it.message}", Toast.LENGTH_LONG).show()
            }
    }
}
