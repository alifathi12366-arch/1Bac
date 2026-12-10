package com.example.bac1

import android.app.DatePickerDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class PaymentsActivity : AppCompatActivity() {

    private class Entry(val paidUntil: Long, val lastPaidAt: Long, val amount: Long, val note: String)
    private class Grp(val id: String, val name: String, val students: List<String>)

    private val db = FirebaseFirestore.getInstance()
    private lateinit var container: LinearLayout
    private var code = ""
    private var groups: List<Grp> = emptyList()
    private var cur: Grp? = null
    private var entries: Map<String, Entry> = emptyMap()
    private var filter = 0
    private var query = ""
    private var limit = 50
    private var busy = false
    // اسم الطالب -> معرّف مستنده في users (بيتستخدم في memberAccess)
    private val accessIds = HashMap<String, String>()

    private var summaryBox: LinearLayout? = null
    private var listBox: LinearLayout? = null
    private var bulkBtn: Button? = null
    private val filterBtns = mutableListOf<Button>()

    private val DAY = 86_400_000L
    private val dateFmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)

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

    // ---------- بحث متسامح مع الكتابة العربي ----------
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

    // ---------- التواريخ ----------
    private fun localDay(ms: Long): Long = Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), DAY)

    private fun endOfDay(base: Calendar): Long {
        val c = base.clone() as Calendar
        c.set(Calendar.HOUR_OF_DAY, 23)
        c.set(Calendar.MINUTE, 59)
        c.set(Calendar.SECOND, 59)
        c.set(Calendar.MILLISECOND, 999)
        return c.timeInMillis
    }

    // لو لسه ساري بنزوّد من تاريخ الانتهاء، ولو انتهى بنزوّد من النهاردة
    private fun plusMonth(e: Entry?): Long {
        val now = System.currentTimeMillis()
        val base = if (e != null && e.paidUntil > now) e.paidUntil else now
        val c = Calendar.getInstance()
        c.timeInMillis = base
        c.add(Calendar.MONTH, 1)
        return endOfDay(c)
    }

    // 0 لسه ما اتسجّلش، 1 ساري، 2 هينتهي خلال 5 أيام، 3 منتهي
    private fun statusOf(e: Entry?): Int {
        if (e == null || e.paidUntil <= 0L) return 0
        val now = System.currentTimeMillis()
        if (now > e.paidUntil) return 3
        return if (localDay(e.paidUntil) - localDay(now) <= 5) 2 else 1
    }

    private fun rank(st: Int): Int = when (st) {
        3 -> 0
        2 -> 1
        0 -> 2
        else -> 3
    }

    private fun icon(st: Int): String = when (st) {
        1 -> "🟢"
        2 -> "🟡"
        3 -> "🔴"
        else -> "⚪"
    }

    private fun lineOf(e: Entry?): String {
        val st = statusOf(e)
        val sb = StringBuilder()
        if (e == null || st == 0) {
            sb.append("لسه ما اتسجّلش دفع")
        } else {
            val date = dateFmt.format(e.paidUntil)
            val now = System.currentTimeMillis()
            if (st == 3) {
                val d = localDay(now) - localDay(e.paidUntil)
                sb.append("انتهى $date (من $d يوم)")
            } else {
                val d = localDay(e.paidUntil) - localDay(now)
                sb.append(if (d == 0L) "ينتهي النهاردة ($date)" else "ساري لحد $date (فاضل $d يوم)")
            }
        }
        if (e != null && e.amount > 0) sb.append("  ·  💵 ${e.amount}")
        if (e != null && e.note.isNotBlank()) sb.append("\n📝 ${e.note}")
        return sb.toString()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)
        code = getSharedPreferences("bac1_prefs", MODE_PRIVATE).getString("teacher_code", "") ?: ""
        container.addView(tv("💰 متابعة الدفع", 22f, true))
        container.addView(tv("جارٍ التحميل...", 14f))
        if (code.isEmpty()) {
            finish()
            return
        }
        loadGroups()
    }

    // ---------- التحميل ----------
    private fun loadGroups() {
        db.collection("users").whereEqualTo("joined_teacher_code", code).get()
            .addOnSuccessListener { r ->
                accessIds.clear()
                r.documents.forEach { d ->
                    val n = (d.getString("name") ?: "").trim()
                    if (n.isNotEmpty()) accessIds[n] = d.id
                }
                val names = accessIds.keys.sorted()
                val pn = getSharedPreferences("bac1_prefs", MODE_PRIVATE).getString("platform_name", "") ?: ""
                groups = listOf(Grp(code, if (pn.isEmpty()) "المنصة الرئيسية" else pn, names))
                selectGroup(groups[0])
            }
            .addOnFailureListener {
                container.removeAllViews()
                container.addView(tv("💰 متابعة الدفع", 22f, true))
                container.addView(tv("تعذّر التحميل، تحقق من الإنترنت", 14f))
            }
    }

    private fun docId(g: Grp) = "${code}_${g.id}"

    private fun selectGroup(g: Grp) {
        cur = g
        filter = 0
        query = ""
        limit = 50
        getSharedPreferences("bac1_prefs", MODE_PRIVATE).edit().putString("pay_last_group", g.id).apply()
        container.removeAllViews()
        container.addView(tv("💰 متابعة الدفع", 22f, true))
        container.addView(tv("جارٍ تحميل ${g.name}...", 14f))
        db.collection("paymentTracking").document(docId(g)).get()
            .addOnSuccessListener { d ->
                entries = parse(d)
                render()
            }
            .addOnFailureListener {
                container.removeAllViews()
                container.addView(tv("💰 متابعة الدفع", 22f, true))
                container.addView(tv("تعذّر التحميل، تحقق من الإنترنت", 14f))
                val retry = Button(this)
                retry.text = "🔄 حاول تاني"
                retry.setOnClickListener { selectGroup(g) }
                container.addView(retry)
            }
    }

    private fun parse(d: DocumentSnapshot): Map<String, Entry> {
        val out = HashMap<String, Entry>()
        val list = d.get("entries") as? List<*> ?: return out
        for (x in list) {
            val m = x as? Map<*, *> ?: continue
            val n = (m["name"] as? String)?.trim() ?: continue
            if (n.isEmpty()) continue
            out[n] = Entry(
                (m["paidUntil"] as? Number)?.toLong() ?: 0L,
                (m["lastPaidAt"] as? Number)?.toLong() ?: 0L,
                (m["amount"] as? Number)?.toLong() ?: 0L,
                (m["note"] as? String) ?: ""
            )
        }
        return out
    }

    // بيعدّل نسخة، يحفظها، وبعدين يعتمدها لو الحفظ نجح
    private fun mutate(okMsg: String?, change: (HashMap<String, Entry>) -> Unit) {
        val g = cur ?: return
        if (busy) return
        busy = true
        val next = HashMap(entries)
        change(next)
        val list = next.map { (n, e) ->
            hashMapOf<String, Any>(
                "name" to n, "paidUntil" to e.paidUntil, "lastPaidAt" to e.lastPaidAt,
                "amount" to e.amount, "note" to e.note
            )
        }
        db.collection("paymentTracking").document(docId(g)).set(
            hashMapOf<String, Any>(
                "teacherCode" to code, "groupId" to g.id, "groupName" to g.name,
                "entries" to list, "updatedAt" to System.currentTimeMillis()
            )
        ).addOnSuccessListener {
            busy = false
            val old = entries
            entries = next
            syncAccess(old, next)
            if (okMsg != null) toast(okMsg)
            renderBody()
        }.addOnFailureListener {
            busy = false
            Toast.makeText(this, "فشل الحفظ. لو اشتراكك منتهي جدده الأول", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- وصول الطلاب (القفل عند الطالب) ----------
    // بيكتب تاريخ انتهاء كل طالب في مكان الطالب يقدر يقراه
    private fun syncAccess(old: Map<String, Entry>, next: Map<String, Entry>, manual: Boolean = false) {
        val now = System.currentTimeMillis()
        val changes = ArrayList<Pair<String, Long>>()
        for (nm in (old.keys + next.keys).toSet()) {
            val o = old[nm]?.paidUntil ?: 0L
            val w = next[nm]?.paidUntil ?: 0L
            if (o != w && accessIds.containsKey(nm)) changes.add(Pair(nm, w))
        }
        if (changes.isEmpty()) {
            if (manual) toast("مفيش حاجة تتحدّث")
            return
        }
        val chunks = changes.chunked(400)
        var left = chunks.size
        var failed = false
        for (chunk in chunks) {
            val batch = db.batch()
            for ((nm, w) in chunk) {
                batch.set(
                    db.collection("memberAccess").document(accessIds[nm]!!),
                    hashMapOf<String, Any>(
                        "teacherCode" to code, "studentName" to nm,
                        "paidUntil" to w, "updatedAt" to now
                    )
                )
            }
            batch.commit()
                .addOnFailureListener { failed = true }
                .addOnCompleteListener {
                    left -= 1
                    if (left == 0) {
                        if (failed) {
                            Toast.makeText(
                                this, "⚠️ ما اتحدّثش وصول الطلاب، اتأكد من الـ Rules وجرّب تاني",
                                Toast.LENGTH_LONG
                            ).show()
                        } else if (manual) {
                            toast("اتحدّث وصول ${changes.size} طالب ✅")
                        }
                    }
                }
        }
    }

    // بيشيل الطلاب المنتهي اشتراكهم من المنصة (من غير حظر)
    private fun removeExpired() {
        val g = cur ?: return
        val list = g.students.filter { statusOf(entries[it]) == 3 && accessIds.containsKey(it) }
        if (list.isEmpty()) {
            toast("مفيش طلاب منتهي اشتراكهم")
            return
        }
        AlertDialog.Builder(this)
            .setMessage("تخرّج ${list.size} طالب انتهى اشتراكهم؟ هيتشالوا من المنصة، ومش محظورين، وتقدر تقبلهم تاني بعد التجديد.")
            .setPositiveButton("إخراج") { _, _ ->
                val now = System.currentTimeMillis()
                val chunks = list.chunked(200)
                var left = chunks.size
                var done = 0
                for (chunk in chunks) {
                    val batch = db.batch()
                    for (nm in chunk) {
                        val id = accessIds[nm]!!
                        batch.delete(db.collection("users").document(id))
                        batch.set(
                            db.collection("joinRequests").document(id),
                            hashMapOf<String, Any>(
                                "teacherCode" to code, "studentName" to nm,
                                "identifier" to id.removePrefix("${code}_"),
                                "status" to "rejected", "decidedAt" to now
                            ),
                            SetOptions.merge()
                        )
                    }
                    batch.commit()
                        .addOnSuccessListener { done += chunk.size }
                        .addOnCompleteListener {
                            left -= 1
                            if (left == 0) {
                                if (done > 0) {
                                    db.collection("teachers").document(code)
                                        .update("studentsCount", FieldValue.increment(-done.toLong()))
                                }
                                toast(if (done == list.size) "اتخرّج $done طالب ✅" else "اتخرّج $done من ${list.size}")
                                loadGroups()
                            }
                        }
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    // ---------- العرض ----------
    private fun render() {
        val g = cur ?: return
        container.removeAllViews()
        filterBtns.clear()
        container.addView(tv("💰 متابعة الدفع", 22f, true))

        val gb = Button(this)
        gb.isAllCaps = false
        gb.text = "👥 ${g.name}  (${g.students.size} طالب)  ▾"
        gb.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("اختر المجموعة")
                .setItems(groups.map { it.name }.toTypedArray()) { _, which -> selectGroup(groups[which]) }
                .show()
        }
        container.addView(gb)

        if (g.students.isEmpty()) {
            container.addView(tv("المنصة دي مفيهاش طلاب لسه.", 14f))
            return
        }

        val sb = LinearLayout(this)
        sb.orientation = LinearLayout.VERTICAL
        summaryBox = sb
        container.addView(sb)

        val search = EditText(this)
        search.hint = "🔍 ابحث باسم الطالب"
        search.setTextColor(0xFF000000.toInt())
        search.setText(query)
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                limit = 50
                renderList()
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        container.addView(search)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        listOf("الكل", "⚠️ محتاج متابعة", "⚪ لسه ما اتسجّلش").forEachIndexed { i, label ->
            val b = Button(this)
            b.isAllCaps = false
            b.textSize = 12f
            b.text = label
            b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            b.setOnClickListener {
                filter = i
                limit = 50
                refreshFilterBtns()
                renderList()
            }
            filterBtns.add(b)
            row.addView(b)
        }
        container.addView(row)
        refreshFilterBtns()

        val bulk = Button(this)
        bulk.isAllCaps = false
        bulk.setOnClickListener { bulkRenew() }
        bulkBtn = bulk
        container.addView(bulk)
        container.addView(tv("زرار التجديد الجماعي بيجدد الطلاب الظاهرين حاليًا بس (حسب البحث والفلتر).", 12f))

        val sync = Button(this)
        sync.isAllCaps = false
        sync.text = "🔄 تحديث وصول الطلاب (للتواريخ اللي اتسجّلت قبل كده)"
        sync.setOnClickListener { syncAccess(emptyMap(), entries, true) }
        container.addView(sync)

        val kick = Button(this)
        kick.isAllCaps = false
        kick.text = "🚪 إخراج المنتهي اشتراكهم من المنصة"
        kick.setOnClickListener { removeExpired() }
        container.addView(kick)

        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        listBox = lb
        container.addView(lb)

        renderBody()
    }

    private fun refreshFilterBtns() {
        val labels = listOf("الكل", "⚠️ محتاج متابعة", "⚪ لسه ما اتسجّلش")
        filterBtns.forEachIndexed { i, b -> b.text = (if (i == filter) "✔ " else "") + labels[i] }
    }

    private fun renderBody() {
        renderSummary()
        renderList()
    }

    private fun renderSummary() {
        val box = summaryBox ?: return
        box.removeAllViews()
        val g = cur ?: return
        val counts = IntArray(4)
        g.students.forEach { counts[statusOf(entries[it])]++ }
        box.addView(
            tv(
                "🟢 ساري ${counts[1]}  ·  🟡 قرب ينتهي ${counts[2]}  ·  🔴 منتهي ${counts[3]}  ·  ⚪ لسه ${counts[0]}",
                14f, true
            )
        )
    }

    private fun shown(): List<String> {
        val g = cur ?: return emptyList()
        val toks = norm(query).split(" ").filter { it.isNotEmpty() }
        return g.students.filter { n ->
            val st = statusOf(entries[n])
            val okFilter = when (filter) {
                1 -> st == 2 || st == 3
                2 -> st == 0
                else -> true
            }
            val h = norm(n)
            okFilter && (toks.isEmpty() || toks.all { h.contains(it) })
        }.sortedWith(
            compareBy<String>({ rank(statusOf(entries[it])) }, { entries[it]?.paidUntil ?: 0L }, { it })
        )
    }

    private fun renderList() {
        val box = listBox ?: return
        box.removeAllViews()
        val list = shown()
        bulkBtn?.text = "✅ تجديد شهر لكل الظاهر (${list.size})"
        bulkBtn?.isEnabled = list.isNotEmpty()
        if (list.isEmpty()) {
            box.addView(tv("مفيش نتيجة.", 14f))
            return
        }
        list.take(limit).forEach { n ->
            val e = entries[n]
            val b = Button(this)
            b.isAllCaps = false
            b.text = "${icon(statusOf(e))} $n\n${lineOf(e)}"
            b.setOnClickListener { studentMenu(n) }
            box.addView(b)
        }
        if (list.size > limit) {
            val more = Button(this)
            more.text = "عرض المزيد (${list.size - limit})"
            more.setOnClickListener {
                limit += 50
                renderList()
            }
            box.addView(more)
        }
    }

    // ---------- الإجراءات ----------
    private fun studentMenu(name: String) {
        val e = entries[name]
        val items = ArrayList<String>()
        items.add("✅ تسجيل دفع: تجديد شهر")
        items.add("📅 تحديد تاريخ الانتهاء")
        items.add("💵 المبلغ والملاحظة")
        if (e != null) items.add("🗑️ مسح بيانات الدفع")
        AlertDialog.Builder(this)
            .setTitle("$name\n${lineOf(e).lines().first()}")
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> renewOne(name)
                    1 -> pickDate(name)
                    2 -> amountDialog(name)
                    3 -> AlertDialog.Builder(this)
                        .setMessage("تمسح بيانات دفع $name؟")
                        .setPositiveButton("مسح") { _, _ -> mutate("اتمسحت") { it.remove(name) } }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }
            }
            .show()
    }

    private fun renewOne(name: String) {
        val old = entries[name]
        val until = plusMonth(old)
        mutate("اتجدّد لحد ${dateFmt.format(until)} ✅") {
            it[name] = Entry(until, System.currentTimeMillis(), old?.amount ?: 0L, old?.note ?: "")
        }
    }

    private fun pickDate(name: String) {
        val old = entries[name]
        val c = Calendar.getInstance()
        if (old != null && old.paidUntil > 0L) c.timeInMillis = old.paidUntil
        DatePickerDialog(this, { _, y, m, d ->
            val pick = Calendar.getInstance()
            pick.set(y, m, d)
            val until = endOfDay(pick)
            mutate("اتحدد: ${dateFmt.format(until)}") {
                it[name] = Entry(until, old?.lastPaidAt ?: 0L, old?.amount ?: 0L, old?.note ?: "")
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun amountDialog(name: String) {
        val old = entries[name]
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)

        val etAmount = EditText(this)
        etAmount.hint = "المبلغ (اختياري)"
        etAmount.inputType = InputType.TYPE_CLASS_NUMBER
        etAmount.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(7))
        etAmount.setTextColor(0xFF000000.toInt())
        if (old != null && old.amount > 0) etAmount.setText(old.amount.toString())
        box.addView(etAmount)

        val etNote = EditText(this)
        etNote.hint = "ملاحظة (مثال: دفع نص الشهر)"
        etNote.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(100))
        etNote.setTextColor(0xFF000000.toInt())
        etNote.setText(old?.note ?: "")
        box.addView(etNote)

        AlertDialog.Builder(this)
            .setTitle("💵 $name")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val amount = etAmount.text.toString().trim().toLongOrNull() ?: 0L
                val note = etNote.text.toString().trim()
                mutate("اتحفظ ✅") {
                    it[name] = Entry(old?.paidUntil ?: 0L, old?.lastPaidAt ?: 0L, amount, note)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun bulkRenew() {
        val list = shown()
        if (list.isEmpty()) return
        AlertDialog.Builder(this)
            .setMessage("تجدد شهر لـ ${list.size} طالب؟ كل واحد بيتجدد من تاريخ انتهائه لو لسه ساري، ومن النهاردة لو انتهى.")
            .setPositiveButton("تجديد") { _, _ ->
                val now = System.currentTimeMillis()
                mutate("اتجدّد ${list.size} طالب ✅") { map ->
                    list.forEach { n ->
                        val old = map[n]
                        map[n] = Entry(plusMonth(old), now, old?.amount ?: 0L, old?.note ?: "")
                    }
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
