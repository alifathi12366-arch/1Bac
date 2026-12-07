package com.example.bac1

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore

class PlatformsHomeActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var container: LinearLayout
    private var root = ""
    private var teacherName = ""
    private var platforms: List<TeacherPlatforms.Platform> = emptyList()
    private var ownerOk = false
    private var token = 0

    private val palette = listOf(
        "#E3D8FE" to "#D0BCFC", "#D3E8FF" to "#BEDDFD", "#CDF2E5" to "#BDEBE3",
        "#FFD9EE" to "#FDC4E6", "#FCE9C8" to "#FDDA96", "#D2F6DE" to "#B9EFCD"
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false, color: Int = 0xFF222222.toInt()): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        t.setPadding(0, dp(6), 0, dp(3))
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)
        teacherName = getSharedPreferences("bac1_prefs", MODE_PRIVATE).getString("teacher_name", "") ?: ""
        root = TeacherPlatforms.rootCode(this)
        if (root.isEmpty()) {
            toast("مفيش كود مدرس مسجّل")
            finish()
            return
        }
        container.addView(tv("🏫 منصاتي", 22f, true))
        container.addView(tv("جارٍ التحميل...", 14f))
        TeacherGuideActivity.openAutoIfFirstTime(this)
        secure()
    }

    override fun onResume() {
        super.onResume()
        if (root.isNotEmpty()) load()
    }

    // ربط حساب المدرس بالجهاز (لازم قبل إنشاء أي منصة)
    private fun secure() {
        AuthGate.ensure { ok ->
            if (!ok) {
                Toast.makeText(this, "تعذّر تسجيل الدخول الآمن:\n" + AuthGate.lastError, Toast.LENGTH_LONG).show()
                return@ensure
            }
            TeacherAuth.claim(db, root) { r ->
                ownerOk = r == "ok"
                if (r == "other") {
                    AlertDialog.Builder(this)
                        .setTitle("⚠️ حسابك مربوط بجهاز تاني")
                        .setMessage("الحساب ده اتربط بجهاز تاني، فمش هتقدر تشوف بيانات طلابك من هنا. كلّم الإدارة عشان تفك الربط.")
                        .setPositiveButton("حسنًا", null)
                        .show()
                }
            }
        }
    }

    private fun load() {
        token += 1
        val my = token
        TeacherPlatforms.loadAll(this, db, root) { list, err ->
            if (my != token || isFinishing || isDestroyed) return@loadAll
            if (list.isEmpty()) {
                showError(err)
                return@loadAll
            }
            platforms = list
            render()
            if (err != null) toast("⚠️ $err")
        }
    }

    private fun showError(err: String?) {
        container.removeAllViews()
        container.addView(tv("🏫 منصاتي", 22f, true))
        container.addView(tv("تعذّر التحميل" + (if (err != null) ": $err" else ""), 14f))
        val retry = Button(this)
        retry.text = "🔄 حاول تاني"
        retry.setOnClickListener { load() }
        container.addView(retry)
    }

    // ---------- العرض ----------
    private fun render() {
        container.removeAllViews()
        container.addView(tv("🏫 منصاتي", 22f, true))
        container.addView(tv("مرحباً أستاذ $teacherName 👋 اختار المنصة اللي عايز تشتغل عليها.", 13f))

        platforms.forEachIndexed { i, p -> container.addView(card(p, i)) }

        val add = Button(this)
        add.isAllCaps = false
        add.text = "➕ منصة جديدة"
        add.setOnClickListener { platformDialog(null) }
        container.addView(add)
        container.addView(tv("كل منصة ليها كود وطلاب ومحتوى (امتحانات وواجبات وغيره) منفصل عن باقي منصاتك.", 12f))

        container.addView(tv("🛠️ أدواتي العامة", 18f, true))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        listOf<Pair<String, () -> Unit>>(
            "🖊️ السبورة الذكية" to { startActivity(Intent(this, WhiteboardActivity::class.java)) },
            "🗂️ ملفاتي" to { startActivity(Intent(this, TeacherLibraryActivity::class.java)) },
            "📘 تعليمات التطبيق" to { TeacherGuideActivity.openManual(this) }
        ).forEach { (label, action) ->
            val b = Button(this)
            b.isAllCaps = false
            b.text = label
            b.textSize = 12f
            b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            b.setOnClickListener { action() }
            row.addView(b)
        }
        container.addView(row)
    }

    private fun card(p: TeacherPlatforms.Platform, i: Int): View {
        val c = palette[i % palette.size]
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(c.first), Color.parseColor(c.second))
        )
        bg.cornerRadius = dp(20).toFloat()
        box.background = bg
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(dp(4), dp(6), dp(4), dp(6))
        box.layoutParams = lp

        val dark = 0xFF241B4E.toInt()
        box.addView(tv((if (p.isRoot) "⭐ " else "🏫 ") + p.title, 18f, true, dark))
        val info = (if (p.grade.isNotEmpty()) "🎓 ${p.grade}   ·   " else "") + "👥 ${p.students} طالب"
        box.addView(tv(info, 13f, false, 0xFF5E5A7E.toInt()))
        box.addView(
            tv(
                if (p.joinCode.isNotEmpty()) "🔑 كود الطلاب: ${p.joinCode}" else "🔑 لسه ما حدّدتش كود لطلاب المنصة دي",
                13f, false, 0xFF5E5A7E.toInt()
            )
        )
        box.addView(
            tv(
                if (p.isRoot) "اضغط مطولاً لتغيير السنة الدراسية" else "اضغط مطولاً لتعديل الاسم والسنة",
                11f, false, 0xFF7A7699.toInt()
            )
        )

        box.setOnClickListener { open(p) }
        box.setOnLongClickListener {
            if (p.isRoot) rootGradeDialog(p) else platformDialog(p)
            true
        }
        return box
    }

    private fun open(p: TeacherPlatforms.Platform) {
        TeacherPlatforms.activate(this, p)
        startActivity(Intent(this, TeacherDashboardActivity::class.java))
    }

    private fun rootGradeDialog(p: TeacherPlatforms.Platform) {
        val names = TeacherPlatforms.grades.toTypedArray()
        val cur = names.indexOf(p.grade.ifEmpty { TeacherPlatforms.FIRST })
        AlertDialog.Builder(this)
            .setTitle("🎓 السنة الدراسية للمنصة الرئيسية")
            .setSingleChoiceItems(names, cur) { d, which ->
                d.dismiss()
                TeacherPlatforms.setGrade(db, p.code, names[which]) { ok ->
                    if (ok) load() else toast("فشل الحفظ")
                }
            }
            .show()
    }

    // ---------- إنشاء وتعديل منصة ----------
    private fun platformDialog(existing: TeacherPlatforms.Platform?) {
        if (existing == null) {
            if (!ownerOk) {
                toast("لسه بتأكد من حسابك، جرّب بعد ثواني. لو الرسالة اتكررت كلّم الإدارة")
                return
            }
            if (platforms.size >= 10) {
                toast("الحد الأقصى 10 منصات")
                return
            }
        }
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)

        val et = EditText(this)
        et.hint = "اسم المنصة (مثال: تالتة إعدادي)"
        et.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(40))
        et.setTextColor(0xFF000000.toInt())
        et.setText(existing?.title ?: "")
        box.addView(et)

        box.addView(tv("السنة الدراسية", 14f, true))
        val rg = RadioGroup(this)
        TeacherPlatforms.grades.forEach { g ->
            val rb = RadioButton(this)
            rb.id = View.generateViewId()
            rb.text = g
            rg.addView(rb)
            if (existing?.grade == g) rg.check(rb.id)
        }
        box.addView(rg)

        val sv = ScrollView(this)
        sv.addView(box)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "➕ منصة جديدة" else "✏️ تعديل المنصة")
            .setView(sv)
            .setPositiveButton(if (existing == null) "إنشاء" else "حفظ", null)
            .setNegativeButton("إلغاء", null)
            .create().also { d ->
                d.show()
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val name = et.text.toString().trim()
                    val grade = rg.findViewById<RadioButton>(rg.checkedRadioButtonId)?.text?.toString()
                    when {
                        name.length < 2 -> toast("اكتب اسم المنصة")
                        grade == null -> toast("اختار السنة الدراسية")
                        else -> {
                            d.dismiss()
                            if (existing == null) {
                                TeacherPlatforms.create(this, db, root, teacherName, name, grade) { ok, _ ->
                                    if (ok) {
                                        toast("اتعملت المنصة ✅ افتحها وحدد كود لطلابها")
                                        load()
                                    } else {
                                        Toast.makeText(this, "تعذّر إنشاء المنصة. لو اشتراكك منتهي جدده الأول", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } else {
                                TeacherPlatforms.update(db, existing.code, teacherName, name, grade) { ok ->
                                    if (ok) load() else toast("فشل الحفظ")
                                }
                            }
                        }
                    }
                }
            }
    }
}
