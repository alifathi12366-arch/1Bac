package com.example.bac1

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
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
import androidx.core.content.pm.PackageInfoCompat
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import org.json.JSONObject
import java.net.URL

class PlatformsHomeActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var container: LinearLayout
    private var root = ""
    private var teacherName = ""
    private var platforms: List<TeacherPlatforms.Platform> = emptyList()
    private var ownerOk = false
    private var status = "⏳ بتأكد من حسابك..."
    private var tvStatus: TextView? = null
    private var retryBtn: Button? = null
    private var token = 0

    // ضع هنا الرابط المباشر لملف version.json
    private val versionJsonUrl = "https://YOUR_VERSION_JSON_URL_HERE"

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
        secure()
        checkForUpdate(versionJsonUrl)
    }

    override fun onResume() {
        super.onResume()
        if (root.isNotEmpty()) load()
    }

    private fun currentVersionCode(): Long {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            PackageInfoCompat.getLongVersionCode(info)
        } catch (_: Exception) {
            1L
        }
    }

    private fun checkForUpdate(urlStr: String) {
        if (urlStr.isBlank() || urlStr.contains("YOUR_VERSION_JSON_URL_HERE")) return
        Thread {
            try {
                val raw = URL(urlStr).openStream().bufferedReader().use { it.readText() }
                val json = JSONObject(raw)
                val latestVersion = json.optLong("latestVersion", 0L)
                val downloadUrl = json.optString("downloadUrl", "").trim()

                if (latestVersion > currentVersionCode() && downloadUrl.isNotEmpty()) {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        AlertDialog.Builder(this)
                            .setTitle("🔄 تحديث جديد متاح")
                            .setMessage("يتوفر إصدار أحدث من التطبيق. قم بالتحديث للحصول على أحدث المزايا.")
                            .setCancelable(false)
                            .setPositiveButton("تحديث الآن") { _, _ ->
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)))
                            }
                            .setNegativeButton("لاحقًا", null)
                            .show()
                    }
                }
            } catch (_: Exception) {
                // تجاهل أخطاء الشبكة أثناء فحص التحديث
            }
        }.start()
    }

    // ---------- ربط الحساب بالجهاز (بيعرض السبب الحقيقي لو فشل) ----------
    private fun setStatus(s: String, ok: Boolean) {
        status = s
        ownerOk = ok
        tvStatus?.text = s
        tvStatus?.setTextColor(if (ok) 0xFF1B5E20.toInt() else 0xFFB71C1C.toInt())
        retryBtn?.visibility = if (ok) View.GONE else View.VISIBLE
    }

    private fun secure() {
        setStatus("⏳ بتأكد من حسابك...", false)
        AuthGate.ensure { ready ->
            val uid = AuthGate.uid()
            if (!ready || uid.isEmpty()) {
                setStatus(
                    "❌ تسجيل الدخول المجهول فشل: ${AuthGate.lastError}\n" +
                        "غالبًا App Check متفعّل (Enforced) على Authentication، أو الإنترنت ضعيف.",
                    false
                )
                return@ensure
            }
            val ref = db.collection("teachers").document(root)
            ref.get()
                .addOnSuccessListener { d ->
                    if (!d.exists()) {
                        createRoot(uid)
                        return@addOnSuccessListener
                    }
                    val owner = d.getString("ownerUid") ?: ""
                    when {
                        owner == uid -> {
                            setStatus("✅ حسابك مربوط بالجهاز", true)
                            load()
                        }
                        owner.isEmpty() -> ref.update("ownerUid", uid)
                            .addOnSuccessListener {
                                setStatus("✅ تم ربط حسابك بالجهاز", true)
                                load()
                            }
                            .addOnFailureListener { setStatus("❌ تعذّر الربط: ${it.message}", false) }
                        else -> setStatus(
                            "⚠️ حسابك مربوط بجهاز تاني.\nافتح Firestore ← teachers ← $root وامسح حقل ownerUid، وبعدها اضغط إعادة المحاولة.",
                            false
                        )
                    }
                }
                .addOnFailureListener { setStatus("❌ تعذّر قراءة بيانات المدرس: ${it.message}", false) }
        }
    }

    // ملف المدرس مش موجود: ننشئه ونربطه بحسابك
    private fun createRoot(uid: String) {
        val p = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val data = hashMapOf<String, Any>(
            "id" to root,
            "name" to teacherName,
            "subject" to (p.getString("teacher_subject", "") ?: ""),
            "phone" to (p.getString("teacher_phone", "") ?: ""),
            "ownerUid" to uid,
            "studentsCount" to 0L
        )
        db.collection("teachers").document(root).set(data, SetOptions.merge())
            .addOnSuccessListener {
                setStatus("✅ اتعمل ملف المدرس وربطنا حسابك", true)
                load()
            }
            .addOnFailureListener { setStatus("❌ تعذّر إنشاء ملف المدرس: ${it.message}", false) }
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
        retry.setOnClickListener {
            secure()
            load()
        }
        container.addView(retry)
    }

    // ---------- العرض ----------
    private fun render() {
        container.removeAllViews()
        container.addView(tv("🏫 منصاتي", 22f, true))
        container.addView(tv("مرحباً أستاذ $teacherName 👋 اختار المنصة اللي عايز تشتغل عليها.", 13f))

        val st = tv(status, 12f)
        st.setTextColor(if (ownerOk) 0xFF1B5E20.toInt() else 0xFFB71C1C.toInt())
        tvStatus = st
        container.addView(st)
        val rb = Button(this)
        rb.isAllCaps = false
        rb.text = "🔄 إعادة محاولة ربط الحساب"
        rb.visibility = if (ownerOk) View.GONE else View.VISIBLE
        rb.setOnClickListener { secure() }
        retryBtn = rb
        container.addView(rb)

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
        listOf<Triple<String, Class<*>?, (() -> Unit)?>>(
            Triple("🖊️ السبورة الذكية", WhiteboardActivity::class.java, null),
            Triple("🗂️ ملفاتي", TeacherLibraryActivity::class.java, null),
            Triple("📌 تعليمات", null) { TeacherGuideActivity.openManual(this) }

        ).forEach { (label, cls, action) ->
            val b = Button(this)
            b.isAllCaps = false
            b.text = label
            b.textSize = 13f
            b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            b.setOnClickListener {
                if (action != null) action()
                else if (cls != null) startActivity(Intent(this, cls))
            }
            row.addView(b)
        }
        container.addView(row)
    }

    private fun showTeacherInstructionsDialog() {
        val msg = """
            • كل منصة ليها كود طلاب خاص بيها؛ افتح المنصة وحدد كود طلابك من الأعلى عشان طلابك يقدروا ينضموا.
            • تقدر تنشئ أكتر من منصة (حتى 10 منصات) لكل مرحلة دراسية أو مجموعة منفصلة.
            • داخل كل منصة هتلاقي أدواتك كاملة: الامتحانات، الكورسات، الواجبات، الرسائل، التحديات، والمساعد الذكي.
            • اضغط مطولاً على أي منصة لتعديل اسمها أو السنة الدراسية.
            • تأكد من عدم تسجيل الدخول بحسابك على جهاز آخر لأن الحساب يرتبط بجهازك لحماية بيانات طلابك.
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("📌 تعليمات استخدام المنصة")
            .setMessage(msg)
            .setPositiveButton("فهمت", null)
            .show()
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
                AlertDialog.Builder(this)
                    .setTitle("حسابك لسه مش مربوط")
                    .setMessage(status)
                    .setPositiveButton("إعادة المحاولة") { _, _ -> secure() }
                    .setNegativeButton("إغلاق", null)
                    .show()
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
            val rbt = RadioButton(this)
            rbt.id = View.generateViewId()
            rbt.text = g
            rg.addView(rbt)
            if (existing?.grade == g) rg.check(rbt.id)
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
                                TeacherPlatforms.create(this, db, root, teacherName, name, grade) { ok, err ->
                                    if (ok) {
                                        toast("اتعملت المنصة ✅ افتحها وحدد كود لطلابها")
                                        load()
                                    } else {
                                        Toast.makeText(
                                            this,
                                            "تعذّر إنشاء المنصة: ${err ?: ""}\nلو اشتراكك منتهي جدده الأول",
                                            Toast.LENGTH_LONG
                                        ).show()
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
