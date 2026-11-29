package com.example.bac1

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class StudentsManageActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var container: LinearLayout
    private var code = ""
    private var teacherName = ""
    private var auto = false
    private var paused = false
    private var pending: List<DocumentSnapshot> = emptyList()
    private var blocked: List<DocumentSnapshot> = emptyList()
    private var students: List<DocumentSnapshot> = emptyList()
    private val selected = HashSet<String>()
    private val pendingChecks = mutableListOf<CheckBox>()
    private var query = ""
    private var limit = 40

    private var pendingBox: LinearLayout? = null
    private var studentsBox: LinearLayout? = null
    private var blockedBox: LinearLayout? = null
    private var tvPendingHead: TextView? = null
    private var tvStudentsHead: TextView? = null
    private var btnAcceptSel: Button? = null
    private var btnRejectSel: Button? = null
    private var btnBlockSel: Button? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(8), 0, dp(4))
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    private fun nameOf(d: DocumentSnapshot): String {
        val f = d.getString("fullName") ?: ""
        if (f.isNotBlank()) return f
        val n = d.getString("name") ?: d.getString("studentName") ?: ""
        return if (n.isNotBlank()) n else "طالب"
    }

    private fun infoLine(d: DocumentSnapshot): String {
        val p = d.getString("phone") ?: ""
        val g = d.getString("parentPhone") ?: ""
        val ps = if (p.isEmpty()) "—" else JoinUtil.localPhone(p)
        val gs = if (g.isEmpty()) "—" else JoinUtil.localPhone(g)
        return "📱 $ps  ·  👨‍👩‍👦 $gs"
    }

    // ---------- البحث ----------
    private fun norm(s: String): String {
        val digits = "٠١٢٣٤٥٦٧٨٩"
        val sb = StringBuilder()
        for (c0 in s.lowercase()) {
            if (c0 in '\u064B'..'\u065F' || c0 == '\u0640' || c0 == '\u0670') continue
            var c = when (c0) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ى', 'ئ' -> 'ي'
                'ة' -> 'ه'
                'ؤ' -> 'و'
                else -> c0
            }
            val i = digits.indexOf(c)
            if (i >= 0) c = '0' + i
            sb.append(c)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun tokens(): List<String> = norm(query).split(" ").filter { it.isNotEmpty() }

    private fun localOrEmpty(p: String): String = if (p.isEmpty()) "" else JoinUtil.localPhone(p)

    private fun matches(d: DocumentSnapshot, toks: List<String>): Boolean {
        if (toks.isEmpty()) return true
        val phone = d.getString("phone") ?: ""
        val parent = d.getString("parentPhone") ?: ""
        val hay = norm(
            listOf(
                nameOf(d),
                d.getString("name") ?: "",
                d.getString("studentName") ?: "",
                d.getString("fullName") ?: "",
                phone, localOrEmpty(phone), parent, localOrEmpty(parent)
            ).joinToString(" ")
        )
        return toks.all { hay.contains(it) }
    }

    private fun countText(shown: Int, total: Int): String =
        if (shown == total) "$total" else "$shown من $total"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        code = prefs.getString("teacher_code", "") ?: ""
        teacherName = prefs.getString("teacher_name", "") ?: ""
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    // ---------- التحميل ----------
    private fun load() {
        container.removeAllViews()
        container.addView(tv("👥 طلابي", 22f, true))
        container.addView(tv("جارٍ التحميل...", 14f))
        if (code.isEmpty()) return
        db.collection("teachers").document(code).get()
            .addOnSuccessListener { t ->
                auto = t.getBoolean("autoAccept") ?: false
                paused = t.getBoolean("joinPaused") ?: false
                loadLists()
            }
            .addOnFailureListener { loadLists() }
    }

    private fun loadError() {
        container.removeAllViews()
        container.addView(tv("👥 طلابي", 22f, true))
        container.addView(tv("تعذّر التحميل، تحقق من الإنترنت", 14f))
    }

    private fun loadLists() {
        db.collection("joinRequests").whereEqualTo("teacherCode", code).whereEqualTo("status", "pending").get()
            .addOnSuccessListener { p ->
                pending = p.documents.sortedBy { it.getLong("createdAt") ?: 0L }
                db.collection("joinRequests").whereEqualTo("teacherCode", code).whereEqualTo("status", "blocked").get()
                    .addOnSuccessListener { b ->
                        blocked = b.documents
                        db.collection("users").whereEqualTo("joined_teacher_code", code).get()
                            .addOnSuccessListener { u ->
                                students = u.documents.sortedBy { nameOf(it) }
                                selected.retainAll(pending.map { it.id }.toSet())
                                render()
                            }
                            .addOnFailureListener { loadError() }
                    }
                    .addOnFailureListener { loadError() }
            }
            .addOnFailureListener { loadError() }
    }

    // ---------- العرض ----------
    private fun render() {
        container.removeAllViews()
        container.addView(tv("👥 طلابي", 22f, true))

        // الإعدادات
        val autoBtn = Button(this)
        autoBtn.isAllCaps = false
        autoBtn.text = if (auto) "⚡ قبول الطلبات تلقائيًا: شغّال ✅" else "⚡ قبول الطلبات تلقائيًا: مقفول"
        autoBtn.setOnClickListener { setFlag("autoAccept", !auto) { auto = !auto } }
        container.addView(autoBtn)
        container.addView(tv("لو شغّال: أي طالب يكتب كودك يتقبل فورًا. لو مقفول: بتراجع الطلبات بنفسك.", 12f))

        val pauseBtn = Button(this)
        pauseBtn.isAllCaps = false
        pauseBtn.text = if (paused) "⏸ استقبال الطلبات: موقّف 🔴" else "▶ استقبال الطلبات: شغّال 🟢"
        pauseBtn.setOnClickListener { setFlag("joinPaused", !paused) { paused = !paused } }
        container.addView(pauseBtn)

        // خانة البحث (بتفلتر الطلبات والطلاب والمحظورين)
        val search = EditText(this)
        search.hint = "🔍 ابحث بالاسم أو الرقم"
        search.setTextColor(0xFF000000.toInt())
        search.setText(query)
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                limit = 40
                renderPending()
                renderStudents()
                renderBlocked()
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        container.addView(search)

        // الطلبات المعلّقة
        val ph = tv("", 18f, true)
        tvPendingHead = ph
        container.addView(ph)
        val pb = LinearLayout(this)
        pb.orientation = LinearLayout.VERTICAL
        pendingBox = pb
        container.addView(pb)

        // الطلاب
        val sh = tv("", 18f, true)
        tvStudentsHead = sh
        container.addView(sh)
        val sb = LinearLayout(this)
        sb.orientation = LinearLayout.VERTICAL
        studentsBox = sb
        container.addView(sb)

        // المحظورين
        val bb = LinearLayout(this)
        bb.orientation = LinearLayout.VERTICAL
        blockedBox = bb
        container.addView(bb)

        renderPending()
        renderStudents()
        renderBlocked()
    }

    private fun renderPending() {
        val box = pendingBox ?: return
        box.removeAllViews()
        pendingChecks.clear()
        btnAcceptSel = null
        btnRejectSel = null
        btnBlockSel = null

        val toks = tokens()
        val shown = pending.filter { matches(it, toks) }
        tvPendingHead?.text = "⏳ طلبات الانضمام (${countText(shown.size, pending.size)})"

        if (pending.isEmpty()) {
            box.addView(tv("مفيش طلبات دلوقتي.", 14f))
            return
        }
        if (shown.isEmpty()) {
            box.addView(tv("مفيش نتيجة للبحث.", 14f))
            return
        }

        val allCb = CheckBox(this)
        allCb.text = "تحديد الكل"
        allCb.setTextColor(0xFF000000.toInt())
        allCb.setOnCheckedChangeListener { _, on -> pendingChecks.forEach { it.isChecked = on } }
        box.addView(allCb)

        shown.forEach { d ->
            val cb = CheckBox(this)
            cb.text = "${nameOf(d)}\n${infoLine(d)}"
            cb.setTextColor(0xFF000000.toInt())
            cb.isChecked = d.id in selected
            cb.setOnCheckedChangeListener { _, on ->
                if (on) selected.add(d.id) else selected.remove(d.id)
                refreshSel()
            }
            pendingChecks.add(cb)
            box.addView(cb)
        }

        val accept = Button(this)
        accept.isAllCaps = false
        accept.setOnClickListener { confirm("تقبل الطلبات المحددة؟") { decide("accept") } }
        btnAcceptSel = accept
        box.addView(accept)

        val reject = Button(this)
        reject.isAllCaps = false
        reject.setOnClickListener { confirm("ترفض الطلبات المحددة؟") { decide("reject") } }
        btnRejectSel = reject
        box.addView(reject)

        val block = Button(this)
        block.isAllCaps = false
        block.setOnClickListener {
            confirm("تحظر الطلبات المحددة؟ مش هيقدروا يبعتوا طلب تاني.") { decide("block") }
        }
        btnBlockSel = block
        box.addView(block)

        // لو فيه بحث، "اقبل الكل" بيقبل نتايج البحث بس
        val acceptAll = Button(this)
        acceptAll.isAllCaps = false
        acceptAll.text = if (toks.isEmpty()) "✅ اقبل كل الطلبات (${shown.size})"
        else "✅ اقبل كل نتايج البحث (${shown.size})"
        acceptAll.setOnClickListener {
            confirm("تقبل ${shown.size} طلب؟") { run(shown, "accept") }
        }
        box.addView(acceptAll)

        refreshSel()
    }

    private fun refreshSel() {
        btnAcceptSel?.text = "✅ اقبل المحدد (${selected.size})"
        btnRejectSel?.text = "❌ ارفض المحدد (${selected.size})"
        btnBlockSel?.text = "🚫 احظر المحدد (${selected.size})"
    }

    private fun renderStudents() {
        val box = studentsBox ?: return
        box.removeAllViews()
        val toks = tokens()
        val filtered = students.filter { matches(it, toks) }
        tvStudentsHead?.text = "✅ طلابي المقبولين (${countText(filtered.size, students.size)})"

        if (filtered.isEmpty()) {
            box.addView(tv(if (students.isEmpty()) "لسه مفيش طلاب." else "مفيش نتيجة للبحث.", 14f))
            return
        }
        filtered.take(limit).forEach { d ->
            val b = Button(this)
            b.isAllCaps = false
            val noParent = (d.getString("parentPhone") ?: "").isEmpty()
            b.text = "${nameOf(d)}\n${infoLine(d)}" + if (noParent) "\n⚠️ بياناته ناقصة" else ""
            b.setOnClickListener { studentMenu(d) }
            box.addView(b)
        }
        if (filtered.size > limit) {
            val more = Button(this)
            more.text = "عرض المزيد (${filtered.size - limit})"
            more.setOnClickListener {
                limit += 40
                renderStudents()
            }
            box.addView(more)
        }
    }

    private fun renderBlocked() {
        val box = blockedBox ?: return
        box.removeAllViews()
        if (blocked.isEmpty()) return
        val toks = tokens()
        val shown = blocked.filter { matches(it, toks) }
        box.addView(tv("🚫 المحظورين (${countText(shown.size, blocked.size)})", 18f, true))
        if (shown.isEmpty()) {
            box.addView(tv("مفيش نتيجة للبحث.", 14f))
            return
        }
        shown.forEach { d ->
            val b = Button(this)
            b.isAllCaps = false
            b.text = "🚫 ${nameOf(d)}  (اضغط لإلغاء الحظر)"
            b.setOnClickListener {
                confirm("تلغي الحظر عن ${nameOf(d)}؟ هيقدر يبعت طلب انضمام تاني.") {
                    d.reference.delete()
                        .addOnSuccessListener { load() }
                        .addOnFailureListener {
                            Toast.makeText(this, "فشل إلغاء الحظر", Toast.LENGTH_SHORT).show()
                        }
                }
            }
            box.addView(b)
        }
    }

    // ---------- الإجراءات ----------
    private fun confirm(msg: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setPositiveButton("تأكيد") { _, _ -> onYes() }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun setFlag(field: String, value: Boolean, onOk: () -> Unit) {
        db.collection("teachers").document(code).set(hashMapOf<String, Any>(field to value), SetOptions.merge())
            .addOnSuccessListener {
                onOk()
                render()
            }
            .addOnFailureListener {
                Toast.makeText(this, "فشل الحفظ", Toast.LENGTH_SHORT).show()
            }
    }

    private fun decide(kind: String) {
        run(pending.filter { it.id in selected }, kind)
    }

    private fun run(docs: List<DocumentSnapshot>, kind: String) {
        if (docs.isEmpty()) {
            Toast.makeText(this, "اختار طلب واحد على الأقل", Toast.LENGTH_SHORT).show()
            return
        }
        var left = docs.size
        val after: (Boolean) -> Unit = { _ ->
            left -= 1
            if (left == 0) {
                val what = when (kind) {
                    "accept" -> "تم قبول ${docs.size} ✅"
                    "reject" -> "تم رفض ${docs.size}"
                    else -> "تم حظر ${docs.size}"
                }
                Toast.makeText(this, what, Toast.LENGTH_SHORT).show()
                selected.clear()
                load()
            }
        }
        docs.forEach { d ->
            when (kind) {
                "accept" -> JoinUtil.approve(
                    db, code, d.getString("identifier") ?: "", d.getString("studentName") ?: "",
                    d.getString("fullName") ?: "", d.getString("phone") ?: "",
                    d.getString("parentPhone") ?: "", d.getString("uid") ?: "", after
                )
                "reject" -> JoinUtil.reject(d.reference, after)
                else -> JoinUtil.block(d.reference, after)
            }
        }
    }

    private fun studentMenu(d: DocumentSnapshot) {
        val phone = d.getString("phone") ?: ""
        val parent = d.getString("parentPhone") ?: ""
        AlertDialog.Builder(this)
            .setTitle(nameOf(d))
            .setItems(
                arrayOf(
                    "📊 تقرير ولي الأمر", "📞 اتصل بالطالب", "📞 اتصل بولي الأمر",
                    "💬 واتساب لولي الأمر", "🚫 إخراج الطالب"
                )
            ) { _, which ->
                when (which) {
                    0 -> startActivity(
                        Intent(this, ParentReportActivity::class.java).putExtra("userId", d.id)
                    )
                    1 -> dial(phone)
                    2 -> dial(parent)
                    3 -> whatsapp(parent)
                    4 -> confirm("تخرّج ${nameOf(d)}؟ هيتشال من قايمتك ومجموعاتك ومش هيقدر يدخل بالكود تاني.") {
                        JoinUtil.removeStudent(db, code, teacherName, d) { ok ->
                            Toast.makeText(this, if (ok) "تم إخراج الطالب" else "فشل الإخراج", Toast.LENGTH_SHORT).show()
                            if (ok) load()
                        }
                    }
                    else -> {}
                }
            }
            .show()
    }

    private fun dial(number: String) {
        if (number.isEmpty()) {
            Toast.makeText(this, "مفيش رقم متسجّل", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    }

    private fun whatsapp(number: String) {
        val digits = number.filter { it.isDigit() }
        if (digits.isEmpty()) {
            Toast.makeText(this, "مفيش رقم متسجّل", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")))
    }
}
