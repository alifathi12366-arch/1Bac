package com.example.bac1

import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class PlatformScheduleActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var container: LinearLayout
    private lateinit var slotsBox: LinearLayout
    private lateinit var etDur: EditText
    private val slots = mutableListOf<Pair<Int, String>>()
    private var code = ""
    private val dayNames = arrayOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(10), 0, dp(4))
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

        container.addView(tv("📅 جدول وحضور: $platform", 22f, true))
        container.addView(tv("مواعيد حصص المنصة بتظهر للطالب زرار تسجيل الحضور وقت الحصة بس.", 12f))

        container.addView(tv("مدة الحصة بالدقائق"))
        etDur = EditText(this)
        etDur.inputType = InputType.TYPE_CLASS_NUMBER
        etDur.setText("90")
        etDur.setTextColor(0xFF000000.toInt())
        container.addView(etDur)

        container.addView(tv("🕐 مواعيد الحصص", 18f, true))
        slotsBox = LinearLayout(this)
        slotsBox.orientation = LinearLayout.VERTICAL
        container.addView(slotsBox)

        val addSlot = Button(this)
        addSlot.text = "➕ إضافة موعد حصة"
        addSlot.setOnClickListener { pickSlot() }
        container.addView(addSlot)

        val imp = Button(this)
        imp.isAllCaps = false
        imp.text = "📥 استيراد المواعيد من مجموعاتي القديمة"
        imp.setOnClickListener { importOld() }
        container.addView(imp)

        val save = Button(this)
        save.text = "💾 حفظ الجدول"
        save.setTextColor(0xFFFFFFFF.toInt())
        save.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4CAF50.toInt())
        save.setOnClickListener { save(save) }
        container.addView(save)

        container.addView(tv("📋 الحضور والإحصائيات", 18f, true))
        val att = Button(this)
        att.isAllCaps = false
        att.text = "📋 سجل الحضور والغياب"
        att.setOnClickListener { startActivity(Intent(this, GroupAttendanceActivity::class.java)) }
        container.addView(att)

        val st = Button(this)
        st.isAllCaps = false
        st.text = "📊 متابعة الطلاب (حضور ودرجات)"
        st.setOnClickListener { startActivity(Intent(this, GroupStatsActivity::class.java)) }
        container.addView(st)

        db.collection("teachers").document(code).get()
            .addOnSuccessListener { d ->
                etDur.setText((d.getLong("durationMin") ?: 90L).toString())
                (d.get("slots") as? List<*>)?.forEach { s ->
                    val m = s as? Map<*, *> ?: return@forEach
                    val day = (m["day"] as? Number)?.toInt() ?: return@forEach
                    val time = m["time"] as? String ?: return@forEach
                    slots.add(day to time)
                }
                renderSlots()
            }
            .addOnFailureListener { renderSlots() }
    }

    private fun pickSlot() {
        AlertDialog.Builder(this)
            .setTitle("اختر اليوم")
            .setItems(dayNames) { _, which ->
                TimePickerDialog(this, { _, h, m ->
                    val t = "%02d:%02d".format(h, m)
                    if (slots.none { it.first == which + 1 && it.second == t }) slots.add((which + 1) to t)
                    renderSlots()
                }, 17, 0, true).show()
            }
            .show()
    }

    private fun renderSlots() {
        slotsBox.removeAllViews()
        if (slots.isEmpty()) slotsBox.addView(tv("لا توجد مواعيد بعد.", 13f))
        slots.forEachIndexed { i, (day, time) ->
            val b = Button(this)
            b.isAllCaps = false
            b.text = "${dayNames[day - 1]} · $time  ✖ (اضغط للحذف)"
            b.setOnClickListener {
                slots.removeAt(i)
                renderSlots()
            }
            slotsBox.addView(b)
        }
    }

    private fun importOld() {
        db.collection("teacherGroups").whereEqualTo("teacherCode", code).get()
            .addOnSuccessListener { rs ->
                var added = 0
                for (g in rs.documents) {
                    val list = g.get("slots") as? List<*> ?: continue
                    for (s in list) {
                        val m = s as? Map<*, *> ?: continue
                        val day = (m["day"] as? Number)?.toInt() ?: continue
                        val time = m["time"] as? String ?: continue
                        if (slots.none { it.first == day && it.second == time }) {
                            slots.add(day to time)
                            added++
                        }
                    }
                }
                renderSlots()
                toast(if (added > 0) "اتضاف $added موعد، اضغط حفظ" else "مفيش مواعيد قديمة")
            }
            .addOnFailureListener { toast("تعذّر التحميل") }
    }

    private fun save(btn: Button) {
        val dur = (etDur.text.toString().trim().toLongOrNull() ?: 90L).coerceIn(10L, 600L)
        btn.isEnabled = false
        val sorted = slots.sortedWith(compareBy({ it.first }, { it.second }))
        db.collection("teachers").document(code).set(
            hashMapOf<String, Any>(
                "slots" to sorted.map { hashMapOf("day" to it.first, "time" to it.second) },
                "durationMin" to dur
            ),
            SetOptions.merge()
        ).addOnSuccessListener {
            btn.isEnabled = true
            toast("تم الحفظ ✅")
        }.addOnFailureListener {
            btn.isEnabled = true
            toast("فشل الحفظ")
        }
    }
}
