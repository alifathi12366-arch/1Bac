package com.example.bac1

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TeacherLiveActivity : AppCompatActivity() {

    companion object {
        // بيرجّع اللينك منضّف لو كان زووم أو جوجل ميت، وإلا null
        fun cleanLink(raw: String): String? {
            var l = raw.trim()
            if (l.isEmpty() || l.any { it.isWhitespace() }) return null
            l = when {
                l.startsWith("https://") -> l
                l.startsWith("http://") -> "https://" + l.substring(7)
                else -> "https://$l"
            }
            val u = Uri.parse(l)
            val host = u.host?.lowercase() ?: return null
            val okHost = host == "zoom.us" || host.endsWith(".zoom.us") ||
                host == "zoom.com" || host.endsWith(".zoom.com") ||
                host == "meet.google.com"
            if (!okHost) return null
            if ((u.path ?: "").length <= 1) return null
            return l
        }
    }

    private val db = FirebaseFirestore.getInstance()
    private var code = ""
    private var startAt = 0L
    private var busy = false

    private lateinit var container: LinearLayout
    private lateinit var etTitle: EditText
    private lateinit var etLink: EditText
    private lateinit var etDur: EditText
    private lateinit var btnPick: Button
    private lateinit var btnSave: Button
    private lateinit var listBox: LinearLayout

    private val fmt = SimpleDateFormat("EEEE d MMMM - h:mm a", Locale("ar"))

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(8), 0, dp(4))
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        code = prefs.getString("teacher_code", "") ?: ""
        val platform = (prefs.getString("platform_name", "") ?: "").ifEmpty { "المنصة الرئيسية" }
        if (code.isEmpty()) {
            finish()
            return
        }

        container.addView(tv("🎥 حصة أونلاين: $platform", 22f, true))
        container.addView(tv("اعمل الحصة على زووم أو جوجل ميت، وحط اللينك هنا. الطلاب هيشوفوها ويدخلوا بضغطة.", 13f))

        etTitle = EditText(this)
        etTitle.hint = "عنوان الحصة (مثال: مراجعة الباب الأول)"
        etTitle.setSingleLine()
        etTitle.setTextColor(0xFF000000.toInt())
        container.addView(etTitle)

        etLink = EditText(this)
        etLink.hint = "لينك زووم أو جوجل ميت"
        etLink.setSingleLine()
        etLink.textDirection = android.view.View.TEXT_DIRECTION_LTR
        etLink.setTextColor(0xFF000000.toInt())
        container.addView(etLink)

        btnPick = Button(this)
        btnPick.isAllCaps = false
        btnPick.text = "📅 اختار اليوم والميعاد"
        btnPick.setOnClickListener { pickDateTime() }
        container.addView(btnPick)

        container.addView(tv("مدة الحصة بالدقائق", 14f))
        etDur = EditText(this)
        etDur.inputType = InputType.TYPE_CLASS_NUMBER
        etDur.setText("60")
        etDur.setTextColor(0xFF000000.toInt())
        container.addView(etDur)

        btnSave = Button(this)
        btnSave.isAllCaps = false
        btnSave.text = "🚀 نشر الحصة للطلاب"
        btnSave.setTextColor(0xFFFFFFFF.toInt())
        btnSave.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
        btnSave.setOnClickListener { save() }
        container.addView(btnSave)

        container.addView(tv("📋 حصصي", 18f, true))
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        container.addView(listBox)

        loadSessions()
    }

    private fun pickDateTime() {
        val cal = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, h, min ->
                val c = Calendar.getInstance()
                c.set(y, m, d, h, min, 0)
                c.set(Calendar.MILLISECOND, 0)
                startAt = c.timeInMillis
                btnPick.text = "📅 " + fmt.format(Date(startAt))
            }, 18, 0, false).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun save() {
        if (busy) return
        val title = etTitle.text.toString().trim()
        val link = cleanLink(etLink.text.toString())
        val dur = etDur.text.toString().trim().toLongOrNull() ?: 0L
        if (title.isEmpty()) {
            toast("اكتب عنوان الحصة")
            return
        }
        if (link == null) {
            toast("اللينك لازم يكون زووم أو جوجل ميت")
            return
        }
        if (startAt == 0L) {
            toast("اختار اليوم والميعاد")
            return
        }
        if (dur !in 10L..600L) {
            toast("مدة الحصة من 10 إلى 600 دقيقة")
            return
        }
        if (startAt + dur * 60_000L <= System.currentTimeMillis()) {
            toast("ميعاد الحصة فات، اختار ميعاد جديد")
            return
        }

        busy = true
        btnSave.isEnabled = false
        AuthGate.ensure { ok ->
            if (!ok) {
                busy = false
                btnSave.isEnabled = true
                toast("تعذّر تسجيل الدخول، تأكد من النت")
                return@ensure
            }
            val data = hashMapOf<String, Any>(
                "teacherCode" to code,
                "title" to title,
                "link" to link,
                "startAt" to startAt,
                "durationMin" to dur,
                "endAt" to startAt + dur * 60_000L,
                "createdAt" to System.currentTimeMillis()
            )
            db.collection("liveSessions").add(data)
                .addOnSuccessListener {
                    busy = false
                    btnSave.isEnabled = true
                    TeacherActivityLog.post(this, "حدد حصة أونلاين جديدة 🎥")
                    toast("تم نشر الحصة ✅")
                    etTitle.setText("")
                    etLink.setText("")
                    startAt = 0L
                    btnPick.text = "📅 اختار اليوم والميعاد"
                    loadSessions()
                }
                .addOnFailureListener {
                    busy = false
                    btnSave.isEnabled = true
                    Toast.makeText(this, "تعذّر النشر. لو اشتراكك منتهي جدده الأول", Toast.LENGTH_LONG).show()
                }
        }
    }

    // ---------- القايمة ----------
    private fun loadSessions() {
        listBox.removeAllViews()
        listBox.addView(tv("جارٍ التحميل...", 13f))
        AuthGate.ensure { ok ->
            if (!ok) {
                listBox.removeAllViews()
                listBox.addView(tv("تعذّر التحميل، تأكد من النت", 13f))
                return@ensure
            }
            db.collection("liveSessions").whereEqualTo("teacherCode", code).get()
                .addOnSuccessListener { snap ->
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    val now = System.currentTimeMillis()
                    // تنضيف: الحصص اللي فات عليها أكتر من 7 أيام
                    val old = snap.documents.filter { (it.getLong("endAt") ?: 0L) < now - 7L * 86_400_000L }
                    if (old.isNotEmpty()) {
                        val batch = db.batch()
                        old.take(400).forEach { batch.delete(it.reference) }
                        batch.commit()
                    }
                    val oldIds = old.map { it.id }.toSet()
                    val docs = snap.documents.filter { it.id !in oldIds }
                        .sortedByDescending { it.getLong("startAt") ?: 0L }
                    renderList(docs, now)
                }
                .addOnFailureListener {
                    listBox.removeAllViews()
                    listBox.addView(tv("تعذّر التحميل، تأكد من النت", 13f))
                }
        }
    }

    private fun renderList(docs: List<DocumentSnapshot>, now: Long) {
        listBox.removeAllViews()
        if (docs.isEmpty()) {
            listBox.addView(tv("لسه مفيش حصص.", 13f))
            return
        }
        docs.forEach { d ->
            val title = d.getString("title") ?: ""
            val link = d.getString("link") ?: ""
            val start = d.getLong("startAt") ?: 0L
            val end = d.getLong("endAt") ?: start
            val dur = d.getLong("durationMin") ?: 60L
            val status = when {
                now > end -> "⚪ انتهت"
                now >= start -> "🔴 جارية الآن"
                else -> "⏰ قادمة"
            }

            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(12), dp(10), dp(12), dp(10))
            card.setBackgroundColor(if (now > end) 0xFFECEAF4.toInt() else 0xFFFFFFFF.toInt())
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.topMargin = dp(8)
            card.layoutParams = lp

            card.addView(tv("$status  ·  $title", 15f, true))
            card.addView(tv("🕒 ${fmt.format(Date(start))}  ·  $dur دقيقة", 13f))

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            fun btn(label: String, onClick: () -> Unit) {
                val b = Button(this)
                b.isAllCaps = false
                b.textSize = 12f
                b.text = label
                b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                b.setOnClickListener { onClick() }
                row.addView(b)
            }
            btn("فتح") { openLink(link) }
            btn("📤 مشاركة") {
                val text = "🎥 حصة أونلاين: $title\n🕒 ${fmt.format(Date(start))}\n🔗 $link"
                val i = Intent(Intent.ACTION_SEND)
                i.type = "text/plain"
                i.putExtra(Intent.EXTRA_TEXT, text)
                startActivity(Intent.createChooser(i, "مشاركة الحصة"))
            }
            btn("🗑️ حذف") {
                AlertDialog.Builder(this)
                    .setMessage("تحذف الحصة دي؟")
                    .setPositiveButton("حذف") { _, _ ->
                        d.reference.delete()
                            .addOnSuccessListener { loadSessions() }
                            .addOnFailureListener { toast("فشل الحذف") }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
            card.addView(row)
            listBox.addView(card)
        }
    }

    private fun openLink(link: String) {
        val l = cleanLink(link)
        if (l == null) {
            toast("اللينك غير صالح")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l)))
        } catch (e: Exception) {
            toast("تعذّر فتح اللينك")
        }
    }
}
