package com.example.bac1

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StudentLiveActivity : AppCompatActivity() {

    private class Sess(val title: String, val link: String, val start: Long, val end: Long)

    private val db = FirebaseFirestore.getInstance()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private var teacherCode = ""
    private var sessions: List<Sess> = emptyList()
    private var loaded = false
    private val fmt = SimpleDateFormat("EEEE d MMMM - h:mm a", Locale("ar"))

    private fun dp(v: Int) = LeagueUi.dp(this, v)

    private val ticker = object : Runnable {
        override fun run() {
            if (loaded) render()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        body = CourseUtil.page(this)
        teacherCode = intent.getStringExtra("teacherCode") ?: ""
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun message(msg: String) {
        body.removeAllViews()
        body.addView(LeagueUi.tv(this, "🎥 الحصص الأونلاين", 24f, LeagueUi.GOLD, true))
        body.addView(LeagueUi.note(this, msg))
    }

    private fun load() {
        if (teacherCode.isEmpty()) {
            message("تعذّر تحديد المدرس")
            return
        }
        message("جارٍ التحميل...")
        db.collection("liveSessions").whereEqualTo("teacherCode", teacherCode).get()
            .addOnSuccessListener { snap ->
                sessions = snap.documents.mapNotNull { d ->
                    val link = d.getString("link") ?: return@mapNotNull null
                    val st = d.getLong("startAt") ?: return@mapNotNull null
                    val en = d.getLong("endAt") ?: (st + 60 * 60_000L)
                    Sess(d.getString("title") ?: "حصة", link, st, en)
                }.sortedBy { it.start }
                loaded = true
                render()
                handler.removeCallbacks(ticker)
                handler.postDelayed(ticker, 30_000L)
            }
            .addOnFailureListener { message("تعذّر الاتصال، تحقق من الإنترنت وحاول تاني.") }
    }

    private fun render() {
        body.removeAllViews()
        body.addView(LeagueUi.tv(this, "🎥 الحصص الأونلاين", 24f, LeagueUi.GOLD, true))
        val now = System.currentTimeMillis()
        val list = sessions.filter { it.end > now }
        if (list.isEmpty()) {
            body.addView(LeagueUi.note(this, "مفيش حصص أونلاين قادمة دلوقتي 🙂\nأول ما المدرس يحدد حصة هتلاقيها هنا."))
            return
        }
        list.forEach { s ->
            val going = now >= s.start
            val open = now >= s.start - 15 * 60_000L
            val (status, color) = when {
                going -> Pair("🔴 جارية الآن", LeagueUi.GREEN)
                open -> Pair("🟡 بتبدأ بعد ${HomeworkUtil.remaining(s.start - now)}", LeagueUi.GOLD)
                else -> Pair("⏰ باقي ${HomeworkUtil.remaining(s.start - now)}", LeagueUi.MUTED)
            }

            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(16), dp(14), dp(16), dp(14))
            card.background = LeagueUi.bg(this, LeagueUi.CARD, 16, color)
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.topMargin = dp(10)
            card.layoutParams = lp

            card.addView(LeagueUi.tv(this, s.title, 19f, LeagueUi.TEXT, true))
            card.addView(LeagueUi.tv(this, "🕒 " + fmt.format(Date(s.start)), 13f, LeagueUi.MUTED))
            card.addView(LeagueUi.tv(this, status, 14f, color, true))

            val b = if (open) LeagueUi.button(this, "🎥 انضم للحصة", LeagueUi.GREEN)
            else LeagueUi.button(this, "🔒 الانضمام بيتفتح قبل الموعد بـ 15 دقيقة", "#475569")
            b.isEnabled = open
            if (open) b.setOnClickListener { join(s) }
            card.addView(b)
            body.addView(card)
        }
    }

    private fun join(s: Sess) {
        val link = TeacherLiveActivity.cleanLink(s.link)
        if (link == null) {
            Toast.makeText(this, "اللينك غير صالح، كلّم المدرس", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (e: Exception) {
            Toast.makeText(this, "تعذّر فتح اللينك", Toast.LENGTH_SHORT).show()
        }
    }
}
