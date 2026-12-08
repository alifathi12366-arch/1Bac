package com.example.bac1

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class AiLessonPlanActivity : AppCompatActivity() {

    companion object {
        private const val MAX_IMAGES = 5

        private const val SYSTEM =
            "أنت مساعد لمدرس مصري. هتحضّر خطة درس (تحضير) من نص الدرس اللي هتاخده. " +
            "اعتمد على المعلومات العلمية الموجودة في النص فقط ولا تضف معلومات علمية من برّه. " +
            "المطلوب: تمهيد جذاب (سؤال تشويقي أو موقف من الحياة في 2 إلى 3 جمل)، " +
            "أهداف سلوكية قابلة للقياس كل هدف يبدأ بفعل (يعرّف، يذكر، يقارن، يستنتج...)، " +
            "الوسائل التعليمية، أنشطة (تمهيدي، أثناء الشرح، ختامي) ولكل نشاط زمنه بالدقائق، " +
            "طريقة الشرح في خطوات مرتبة ومفصّلة (المدرس يقول ويعمل إيه في كل خطوة)، " +
            "أسئلة تقويم قصيرة، وواجب منزلي. وزّع الزمن على قد مدة الحصة. " +
            "اكتب بالعربية الفصحى المبسّطة. " +
            "ارجع JSON فقط بالشكل ده: " +
            "{\"title\": \"عنوان الدرس\", \"intro\": \"نص\", \"objectives\": [\"..\"], \"tools\": [\"..\"], " +
            "\"activities\": [{\"name\": \"..\", \"minutes\": رقم, \"desc\": \"..\"}], " +
            "\"steps\": [{\"title\": \"..\", \"desc\": \"..\"}], \"assessment\": [\"..\"], \"homework\": \"نص\"}"

        private val HEADINGS = listOf(
            "intro" to "🌟 التمهيد",
            "objectives" to "🎯 الأهداف",
            "tools" to "🧰 الوسائل التعليمية",
            "activities" to "🎲 الأنشطة",
            "steps" to "🗣️ طريقة الشرح",
            "assessment" to "📝 التقويم",
            "homework" to "🏠 الواجب"
        )
    }

    private class Plan(val title: String, val parts: Map<String, String>)

    private val uris = mutableListOf<Uri>()
    private val sections = LinkedHashMap<String, EditText>()
    private var planTitle = ""
    private var busy = false

    private lateinit var etText: EditText
    private lateinit var etGrade: EditText
    private lateinit var etDur: EditText
    private lateinit var tvImages: TextView
    private lateinit var tvQuota: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnGenerate: Button
    private lateinit var resultBox: LinearLayout

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { list ->
            if (list.isNullOrEmpty()) return@registerForActivityResult
            uris.clear()
            uris.addAll(list.take(MAX_IMAGES))
            if (list.size > MAX_IMAGES) toast("الحد الأقصى $MAX_IMAGES صور، اخترت أول $MAX_IMAGES")
            refreshImages()
        }

    private fun dp(v: Int) = AiUi.dp(this, v)

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun lp(top: Int = 10) = LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(top) }

    private fun refreshQuota() {
        tvQuota.text = "المتبقي لك النهاردة: ${AiHelper.quotaLeft(this)} من ${AiHelper.DAILY_LIMIT} طلب"
    }

    private fun refreshImages() {
        tvImages.text = if (uris.isEmpty()) "" else "🖼️ ${uris.size} صورة مختارة (اضغط هنا لمسحها)"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(AiUi.BG)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        AiUi.insets(scroll)
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(16), dp(16), dp(16), dp(32))
        scroll.addView(page, ViewGroup.LayoutParams(-1, -2))
        setContentView(scroll)

        page.addView(AiUi.tv(this, "📋 تحضير درس", 24f, bold = true))
        page.addView(
            AiUi.tv(this, "ألصق نص الدرس أو صوّره، وهجهّزلك التمهيد والأهداف والأنشطة وطريقة الشرح.", 13f, AiUi.MUTED),
            lp(4)
        )

        etText = AiUi.edit(this, "ألصق نص الدرس هنا", 6)
        page.addView(etText, lp(14))

        val btnImages = AiUi.button(this, "🖼️ اختار صور الدرس (لحد $MAX_IMAGES)", AiUi.TILE)
        btnImages.setOnClickListener { if (!busy) imagePicker.launch("image/*") }
        page.addView(btnImages, lp(10))

        tvImages = AiUi.tv(this, "", 13f, AiUi.MUTED)
        tvImages.setOnClickListener {
            if (!busy) {
                uris.clear()
                refreshImages()
            }
        }
        page.addView(tvImages)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        etGrade = AiUi.edit(this, "الصف (اختياري)")
        etDur = AiUi.edit(this, "مدة الحصة بالدقائق")
        etDur.inputType = InputType.TYPE_CLASS_NUMBER
        etDur.setText("45")
        val l1 = LinearLayout.LayoutParams(0, -2, 1f)
        l1.marginEnd = dp(6)
        val l2 = LinearLayout.LayoutParams(0, -2, 1f)
        l2.marginStart = dp(6)
        row.addView(etGrade, l1)
        row.addView(etDur, l2)
        page.addView(row, lp(10))

        btnGenerate = AiUi.button(this, "✨ جهّز التحضير")
        btnGenerate.setOnClickListener { generate() }
        page.addView(btnGenerate, lp(14))

        tvQuota = AiUi.tv(this, "", 12f, AiUi.MUTED)
        page.addView(tvQuota)
        refreshQuota()

        tvStatus = AiUi.tv(this, "", 14f, AiUi.MUTED)
        page.addView(tvStatus)

        resultBox = LinearLayout(this)
        resultBox.orientation = LinearLayout.VERTICAL
        resultBox.visibility = View.GONE
        page.addView(resultBox, lp(6))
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
        val dur = (etDur.text.toString().trim().toIntOrNull() ?: 45).coerceIn(10, 180)
        val grade = etGrade.text.toString().trim()
        val pics = uris.toList()

        busy = true
        btnGenerate.isEnabled = false
        tvStatus.setTextColor(AiUi.MUTED)
        tvStatus.text = "⏳ بجهّز الدرس..."

        Thread {
            val lesson = AiHelper.lessonText(this, text, pics) { msg ->
                runOnUiThread { tvStatus.text = msg }
            }
            if (lesson.text.length < 40) {
                runOnUiThread { onResult(null, lesson.failedImages, lesson.error ?: "ما لقيتش نص كفاية في الصور") }
                return@Thread
            }
            runOnUiThread { tvStatus.text = "⏳ بحضّر خطة الدرس..." }
            val prompt = "مدة الحصة: $dur دقيقة\n" +
                (if (grade.isNotEmpty()) "الصف: $grade\n" else "") +
                "\nنص الدرس:\n${lesson.text}"
            val r = GeminiClient.ask(SYSTEM, prompt, true)
            val plan = if (r.text != null) parse(r.text) else null
            runOnUiThread { onResult(plan, lesson.failedImages, r.error ?: lesson.error) }
        }.start()
    }

    private fun lines(a: JSONArray?, numbered: Boolean = false): String {
        if (a == null) return ""
        val out = ArrayList<String>()
        for (i in 0 until a.length()) {
            val v = a.opt(i)
            val s = if (v is JSONObject) {
                val name = v.optString("name").ifEmpty { v.optString("title") }.trim()
                val desc = v.optString("desc").trim()
                val min = v.optInt("minutes", 0)
                val sb = StringBuilder(name)
                if (min > 0) sb.append(" ($min د)")
                if (desc.isNotEmpty()) {
                    if (name.isNotEmpty()) sb.append(": ")
                    sb.append(desc)
                }
                sb.toString()
            } else {
                v?.toString()?.trim() ?: ""
            }
            if (s.isNotEmpty()) out.add((if (numbered) "${out.size + 1}. " else "• ") + s)
        }
        return out.joinToString("\n")
    }

    private fun parse(raw: String): Plan? {
        val clean = raw.replace("```json", "").replace("```", "").trim()
        return try {
            val o = JSONObject(clean)
            val m = LinkedHashMap<String, String>()
            m["intro"] = o.optString("intro").trim()
            m["objectives"] = lines(o.optJSONArray("objectives"))
            m["tools"] = lines(o.optJSONArray("tools"))
            m["activities"] = lines(o.optJSONArray("activities"))
            m["steps"] = lines(o.optJSONArray("steps"), true)
            m["assessment"] = lines(o.optJSONArray("assessment"), true)
            m["homework"] = o.optString("homework").trim()
            if (m.values.all { it.isEmpty() }) null else Plan(o.optString("title").trim(), m)
        } catch (e: Exception) {
            null
        }
    }

    private fun onResult(plan: Plan?, failedImgs: Int, err: String?) {
        if (isFinishing || isDestroyed) return
        busy = false
        btnGenerate.isEnabled = true
        if (plan == null) {
            tvStatus.setTextColor(AiUi.RED)
            tvStatus.text = "⚠️ " + (err ?: "ما قدرتش أجهّز التحضير من النص ده، جرّب نص أوضح أو أطول")
            return
        }
        AiHelper.useQuota(this)
        refreshQuota()
        showPlan(plan)
        var msg = "✅ التحضير جاهز، عدّل أي قسم زي ما تحب"
        if (failedImgs > 0) msg += " · $failedImgs صورة ما اتقرتش"
        tvStatus.setTextColor(AiUi.GREEN)
        tvStatus.text = msg + "\n⚠️ راجعه قبل ما تستخدمه."
    }

    // ---------- النتيجة (أقسام قابلة للتعديل) ----------
    private fun showPlan(plan: Plan) {
        planTitle = plan.title
        sections.clear()
        resultBox.removeAllViews()
        resultBox.visibility = View.VISIBLE
        resultBox.addView(AiUi.tv(this, "📘 " + plan.title.ifEmpty { "تحضير الدرس" }, 20f, bold = true))

        HEADINGS.forEach { (key, heading) ->
            val v = plan.parts[key] ?: ""
            if (v.isEmpty()) return@forEach
            resultBox.addView(AiUi.tv(this, heading, 16f, AiUi.PURPLE.let { 0xFFB79CFF.toInt() }, true), lp(16))
            val e = AiUi.edit(this, "", 3)
            e.setText(v)
            sections[key] = e
            resultBox.addView(e, lp(6))
        }

        val copy = AiUi.button(this, "📋 نسخ التحضير", AiUi.TILE)
        copy.setOnClickListener {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("lesson", composed()))
            toast("اتنسخ ✅")
        }
        resultBox.addView(copy, lp(18))

        val share = AiUi.button(this, "📤 مشاركة (واتساب وغيره)")
        share.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, composed())
            startActivity(Intent.createChooser(i, "مشاركة التحضير"))
        }
        resultBox.addView(share, lp(8))

        val clear = AiUi.button(this, "🗑️ امسح النتيجة", AiUi.TILE)
        clear.setOnClickListener {
            resultBox.visibility = View.GONE
            resultBox.removeAllViews()
            sections.clear()
            tvStatus.text = ""
        }
        resultBox.addView(clear, lp(8))
    }

    private fun composed(): String {
        val sb = StringBuilder()
        sb.append("📋 تحضير درس: ").append(planTitle)
        HEADINGS.forEach { (key, heading) ->
            val t = sections[key]?.text?.toString()?.trim() ?: ""
            if (t.isNotEmpty()) sb.append("\n\n").append(heading).append("\n").append(t)
        }
        sb.append("\n\n— تعليمنا")
        return sb.toString()
    }
}
