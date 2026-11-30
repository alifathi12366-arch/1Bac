package com.example.bac1

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore

class GroupStatsActivity : AppCompatActivity() {

    private class Sess(val key: String, val ts: Long, val date: String)
    private class ExamRow(val title: String, val score: Int, val total: Int, val pending: Boolean, val ts: Long)
    private class ChalRow(val title: String, val score: Int, val total: Int)
    private class Metric(val present: Int, val total: Int, val examAvg: Int?, val examCount: Int, val rank: Double?)

    private val db = FirebaseFirestore.getInstance()
    private lateinit var container: LinearLayout
    private var code = ""
    private var groupId = ""
    private var groupName = ""
    private var names: List<String> = emptyList()
    private var query = ""

    // بيانات بتتحمّل مرة وتفضل في الذاكرة (عشان ما نستهلكش قراءات زيادة)
    private var sessions: List<Sess> = emptyList()
    private val attendedBy = HashMap<String, HashSet<String>>()
    private var attLoaded = false
    private val examCache = HashMap<String, MutableList<ExamRow>>()
    private val examLoaded = HashSet<String>()
    private var titles: Map<String, String>? = null
    private val chalCache = HashMap<String, List<ChalRow>>()

    private var summaryReady = false
    private var order: List<String> = emptyList()
    private val rankPos = HashMap<String, Int>()
    private var opening = false

    private var listBox: LinearLayout? = null
    private var summaryBox: LinearLayout? = null
    private var btnSummary: Button? = null
    private var tvStatus: TextView? = null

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

    // ---------- البحث (نفس البحث المتسامح بتاع طلابي) ----------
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)
        code = getSharedPreferences("bac1_prefs", MODE_PRIVATE).getString("teacher_code", "") ?: ""
        groupId = intent.getStringExtra("groupId") ?: ""
        if (groupId.isEmpty() || code.isEmpty()) {
            finish()
            return
        }
        container.addView(tv("📊 متابعة المجموعة", 22f, true))
        container.addView(tv("جارٍ التحميل...", 14f))
        loadGroup()
    }

    private fun loadGroup() {
        db.collection("teacherGroups").document(groupId).get()
            .addOnSuccessListener { d ->
                if (!d.exists() || d.getString("teacherCode") != code) {
                    toast("المجموعة مش موجودة")
                    finish()
                    return@addOnSuccessListener
                }
                groupName = d.getString("name") ?: "مجموعة"
                names = (d.get("studentNames") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    ?.sorted() ?: emptyList()
                render()
            }
            .addOnFailureListener {
                container.removeAllViews()
                container.addView(tv("تعذّر التحميل، تحقق من الإنترنت", 14f))
            }
    }

    // ---------- العرض ----------
    private fun render() {
        container.removeAllViews()
        container.addView(tv("📊 متابعة: $groupName", 22f, true))
        container.addView(tv("${names.size} طالب", 14f))
        if (names.isEmpty()) {
            container.addView(tv("المجموعة دي مفيهاش طلاب لسه.", 14f))
            return
        }

        val search = EditText(this)
        search.hint = "🔍 ابحث باسم الطالب"
        search.setTextColor(0xFF000000.toInt())
        search.setText(query)
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                renderList()
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        container.addView(search)

        val b = Button(this)
        b.isAllCaps = false
        b.text = if (summaryReady) "🔄 حدّث الملخص" else "📈 حمّل ملخص المجموعة وترتيب الطلاب"
        b.setOnClickListener { loadSummary() }
        btnSummary = b
        container.addView(b)
        container.addView(tv("الملخص بيقرا حضور ونتايج المجموعة كلها، فاضغطه لما تحتاجه بس. وبطاقة أي طالب بتفتح من غيره.", 12f))

        val st = tv("", 13f)
        tvStatus = st
        container.addView(st)

        val sb = LinearLayout(this)
        sb.orientation = LinearLayout.VERTICAL
        summaryBox = sb
        container.addView(sb)

        container.addView(tv("👥 الطلاب", 18f, true))
        val lb = LinearLayout(this)
        lb.orientation = LinearLayout.VERTICAL
        listBox = lb
        container.addView(lb)

        renderSummary()
        renderList()
    }

    private fun renderList() {
        val box = listBox ?: return
        box.removeAllViews()
        val toks = norm(query).split(" ").filter { it.isNotEmpty() }
        val base = if (summaryReady) order else names
        val shown = base.filter { n ->
            if (toks.isEmpty()) true else {
                val h = norm(n)
                toks.all { h.contains(it) }
            }
        }
        if (shown.isEmpty()) {
            box.addView(tv("مفيش نتيجة للبحث.", 14f))
            return
        }
        shown.forEach { n ->
            val b = Button(this)
            b.isAllCaps = false
            if (summaryReady) {
                val m = metric(n)
                val medal = if (m.rank == null) "" else when (rankPos[n]) {
                    0 -> "🥇 "
                    1 -> "🥈 "
                    2 -> "🥉 "
                    else -> ""
                }
                val att = if (m.total > 0) "${m.present}/${m.total}" else "—"
                val ex = if (m.examAvg != null) "${m.examAvg}%" else "—"
                b.text = "$medal$n\n🗓 حضور $att  ·  📝 متوسط $ex" + if (needsFollow(m)) "  ⚠️" else ""
            } else {
                b.text = n
            }
            b.setOnClickListener { openStudent(n) }
            box.addView(b)
        }
    }

    // ---------- الحسابات ----------
    private fun metric(name: String): Metric {
        val ids = attendedBy[name]
        var present = 0
        for (s in sessions) if (ids != null && s.key in ids) present++
        val total = sessions.size
        val rows = examCache[name] ?: emptyList<ExamRow>()
        val graded = rows.filter { !it.pending && it.total > 0 }
        val avg: Int? = if (graded.isEmpty()) null else graded.sumOf { it.score * 100 / it.total } / graded.size
        val parts = ArrayList<Double>()
        if (total > 0) parts.add(present * 100.0 / total)
        if (avg != null) parts.add(avg.toDouble())
        val rank: Double? = if (parts.isEmpty()) null else parts.average()
        return Metric(present, total, avg, rows.size, rank)
    }

    private fun needsFollow(m: Metric): Boolean =
        (m.total >= 3 && m.present * 100 / m.total < 60) || (m.examAvg != null && m.examAvg < 50)

    // ---------- تحميل البيانات ----------
    private fun ensureAttendance(cb: (String?) -> Unit) {
        if (attLoaded) {
            cb(null)
            return
        }
        db.collection("attendanceSessions").whereEqualTo("groupId", groupId).get()
            .addOnSuccessListener { r ->
                val sess = HashMap<String, Sess>()
                attendedBy.clear()
                for (x in r.documents) {
                    val date = x.getString("date") ?: ""
                    val key = "$date|${x.getString("slot") ?: ""}"
                    val ts = x.getLong("createdAt") ?: 0L
                    val old = sess[key]
                    if (old == null || ts < old.ts) sess[key] = Sess(key, ts, date)
                    val n = (x.getString("studentName") ?: "").trim()
                    if (n.isNotEmpty()) attendedBy.getOrPut(n) { HashSet() }.add(key)
                }
                sessions = sess.values.sortedBy { it.ts }
                attLoaded = true
                cb(null)
            }
            .addOnFailureListener { cb(it.message ?: "تعذّر تحميل الحضور") }
    }

    private fun examRow(doc: DocumentSnapshot): ExamRow {
        val ts = doc.getLong("timestamp") ?: 0L
        val total = (doc.getLong("totalScore") ?: 0L).toInt()
        val auto = (doc.getLong("autoScore") ?: 0L).toInt()
        val es = (doc.get("essayAnswers") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val awarded = es.map { (it["awardedScore"] as? Number)?.toInt() ?: -1 }
        val pendingEssay = awarded.any { it < 0 }
        val essaySum = awarded.sumOf { maxOf(0, it) }
        return ExamRow(doc.getString("examTitle") ?: "امتحان", auto + essaySum, total, pendingEssay, ts)
    }

    private fun loadExamsFor(list: List<String>, cb: (String?) -> Unit) {
        val todo = list.filter { it !in examLoaded }
        if (todo.isEmpty()) {
            cb(null)
            return
        }
        val chunks = todo.chunked(30)
        var left = chunks.size
        var err: String? = null
        for (c in chunks) {
            db.collection("results").whereEqualTo("teacherCode", code).whereIn("studentName", c).get()
                .addOnSuccessListener { rs ->
                    for (n in c) examCache[n] = ArrayList()
                    for (doc in rs.documents) {
                        val n = (doc.getString("studentName") ?: "").trim()
                        if (n.isEmpty()) continue
                        examCache.getOrPut(n) { ArrayList() }.add(examRow(doc))
                    }
                    examLoaded.addAll(c)
                    left -= 1
                    if (left == 0) cb(err)
                }
                .addOnFailureListener {
                    err = it.message ?: "تعذّر تحميل الامتحانات"
                    left -= 1
                    if (left == 0) cb(err)
                }
        }
    }

    private fun ensureTitles(cb: (Map<String, String>) -> Unit) {
        val t = titles
        if (t != null) {
            cb(t)
            return
        }
        db.collection("teacherChallenges").whereEqualTo("teacherCode", code).get()
            .addOnSuccessListener { r ->
                val m = HashMap<String, String>()
                r.documents.forEach { m[it.id] = it.getString("title") ?: "تحدي" }
                titles = m
                cb(m)
            }
            .addOnFailureListener { cb(HashMap()) }
    }

    private fun ensureChallenges(name: String, cb: (String?) -> Unit) {
        if (chalCache.containsKey(name)) {
            cb(null)
            return
        }
        ensureTitles { t ->
            db.collection("teacherChallengeResults").whereEqualTo("teacherCode", code)
                .whereEqualTo("studentName", name).get()
                .addOnSuccessListener { rs ->
                    val rows = ArrayList<ChalRow>()
                    for (doc in rs.documents) {
                        if (doc.getBoolean("finished") != true) continue
                        rows.add(
                            ChalRow(
                                t[doc.getString("challengeId") ?: ""] ?: "تحدي",
                                (doc.getLong("score") ?: 0L).toInt(),
                                (doc.getLong("total") ?: 0L).toInt()
                            )
                        )
                    }
                    chalCache[name] = rows
                    cb(null)
                }
                .addOnFailureListener { cb(it.message ?: "تعذّر تحميل التحديات") }
        }
    }

    // ---------- الملخص ----------
    private fun loadSummary() {
        val b = btnSummary ?: return
        b.isEnabled = false
        tvStatus?.text = "⏳ بقرا حضور المجموعة..."
        attLoaded = false
        attendedBy.clear()
        sessions = emptyList()
        examCache.clear()
        examLoaded.clear()

        ensureAttendance { e1 ->
            tvStatus?.text = "⏳ بقرا نتايج الامتحانات..."
            loadExamsFor(names) { e2 -> finishSummary(e1 ?: e2) }
        }
    }

    private fun finishSummary(err: String?) {
        if (isFinishing || isDestroyed) return
        btnSummary?.isEnabled = true
        if (err != null && !attLoaded && examLoaded.isEmpty()) {
            tvStatus?.text = "⚠️ تعذّر التحميل: $err"
            return
        }
        order = names.sortedByDescending { metric(it).rank ?: -1.0 }
        rankPos.clear()
        order.forEachIndexed { i, n -> rankPos[n] = i }
        summaryReady = true
        btnSummary?.text = "🔄 حدّث الملخص"
        tvStatus?.text = if (err != null) "⚠️ بعض البيانات ما اتحملتش: $err" else "✅ الطلاب مترتبين من الأعلى حضورًا ودرجات"
        renderSummary()
        renderList()
    }

    private fun renderSummary() {
        val box = summaryBox ?: return
        box.removeAllViews()
        if (!summaryReady) return
        val ms = names.map { Pair(it, metric(it)) }
        val att = ms.filter { it.second.total > 0 }.map { it.second.present * 100.0 / it.second.total }
        val ex = ms.mapNotNull { it.second.examAvg }

        box.addView(tv("📈 ملخص المجموعة", 18f, true))
        box.addView(tv("🗓 متوسط الحضور: " + (if (att.isEmpty()) "—" else "${att.average().toInt()}%") +
            " (من ${sessions.size} حصة)", 14f))
        box.addView(tv("📝 متوسط الدرجات: " + (if (ex.isEmpty()) "—" else "${ex.average().toInt()}%"), 14f))

        val top = order.filter { metric(it).rank != null }.take(3)
        if (top.isNotEmpty()) box.addView(tv("🏆 الأوائل: " + top.joinToString("، "), 14f))

        val follow = names.filter { needsFollow(metric(it)) }
        if (follow.isNotEmpty()) {
            box.addView(tv("⚠️ محتاجين متابعة (${follow.size}): " + follow.take(5).joinToString("، ") +
                (if (follow.size > 5) " ..." else ""), 14f))
        }

        val absent = ms.filter { it.second.total - it.second.present > 0 }
            .sortedByDescending { it.second.total - it.second.present }.take(3)
        if (absent.isNotEmpty()) {
            box.addView(tv("😴 أكتر غيابًا: " +
                absent.joinToString("، ") { "${it.first} (${it.second.total - it.second.present})" }, 14f))
        }
    }

    // ---------- بطاقة الطالب ----------
    private fun openStudent(name: String) {
        if (opening) return
        opening = true
        toast("⏳ بجمّع بيانات $name...")
        var left = 3
        var err: String? = null
        val done: () -> Unit = {
            left -= 1
            if (left == 0) {
                opening = false
                if (!isFinishing && !isDestroyed) showCard(name, err)
            }
        }
        ensureAttendance { e -> if (e != null) err = e; done() }
        loadExamsFor(listOf(name)) { e -> if (e != null) err = e; done() }
        ensureChallenges(name) { e -> if (e != null) err = e; done() }
    }

    private fun showCard(name: String, err: String?) {
        val m = metric(name)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), dp(8))

        // الحضور
        box.addView(tv("🗓 الحضور", 16f, true))
        if (!attLoaded) {
            box.addView(tv("تعذّر تحميل الحضور", 14f))
        } else if (m.total == 0) {
            box.addView(tv("لسه مفيش حصص متسجّلة للمجموعة", 14f))
        } else {
            box.addView(tv("حضر ${m.present} من ${m.total} حصة (${m.present * 100 / m.total}%)", 14f))
            val ids = attendedBy[name]
            val lastAbs = sessions.lastOrNull { ids == null || it.key !in ids }
            box.addView(
                tv(if (lastAbs == null) "ما غابش ولا حصة 👏"
                else "آخر غياب: " + (if (lastAbs.date.isBlank()) "—" else lastAbs.date), 13f)
            )
        }

        // الامتحانات
        box.addView(tv("📝 الامتحانات", 16f, true))
        val exams = (examCache[name] ?: emptyList<ExamRow>()).sortedByDescending { it.ts }
        if (exams.isEmpty()) {
            box.addView(tv("لسه ما حلش أي امتحان", 14f))
        } else {
            exams.take(8).forEach { e ->
                val txt = when {
                    e.pending -> "• ${e.title}: بانتظار تصحيح المقالي"
                    e.total > 0 -> "• ${e.title}: ${e.score}/${e.total} (${e.score * 100 / e.total}%)"
                    else -> "• ${e.title}: ${e.score}"
                }
                box.addView(tv(txt, 14f))
            }
            if (exams.size > 8) box.addView(tv("... و${exams.size - 8} امتحان أقدم", 12f))
            if (m.examAvg != null) box.addView(tv("المتوسط: ${m.examAvg}%", 14f, true))
        }

        // التحديات
        box.addView(tv("🎯 التحديات", 16f, true))
        val chals = chalCache[name]
        if (chals == null) {
            box.addView(tv("تعذّر تحميل التحديات", 14f))
        } else if (chals.isEmpty()) {
            box.addView(tv("لسه ما شاركش في أي تحدي", 14f))
        } else {
            val ok = chals.filter { it.total > 0 }
            val avg = if (ok.isEmpty()) "" else " · المتوسط ${ok.sumOf { it.score * 100 / it.total } / ok.size}%"
            val of = titles?.size?.let { " من $it" } ?: ""
            box.addView(tv("شارك في ${chals.size}$of تحدي$avg", 14f))
        }

        // المتابعة
        if (needsFollow(m)) {
            val why = ArrayList<String>()
            if (m.total >= 3 && m.present * 100 / m.total < 60) why.add("حضوره أقل من 60%")
            if (m.examAvg != null && m.examAvg < 50) why.add("متوسط امتحاناته أقل من 50%")
            box.addView(tv("⚠️ محتاج متابعة: " + why.joinToString(" و"), 14f, true))
        }
        if (err != null) toast("⚠️ بعض البيانات ما اتحملتش: $err")

        val sv = ScrollView(this)
        sv.addView(box)
        AlertDialog.Builder(this)
            .setTitle(name + if (needsFollow(m)) "  ⚠️" else "")
            .setView(sv)
            .setPositiveButton("تمام", null)
            .show()
    }
}
