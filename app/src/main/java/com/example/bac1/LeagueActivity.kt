package com.example.bac1

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar

class LeagueActivity : AppCompatActivity() {

    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private lateinit var rootContainer: LinearLayout

    private var studentId: String = ""
    private var studentName: String = ""
    private var studentGrade: String = ""

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val rawId = prefs.getString("student_id", "")?.trim().orEmpty()
        val rawPhone = prefs.getString("student_phone", "")?.trim().orEmpty()
        val androidId = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ANDROID_ID
        )?.trim().orEmpty()

        studentId = when {
            rawId.isNotEmpty() -> rawId
            rawPhone.isNotEmpty() -> "phone_$rawPhone"
            androidId.isNotEmpty() -> "dev_$androidId"
            else -> ""
        }

        studentName = prefs.getString("student_name", "طالب")?.trim()?.ifEmpty { "طالب" } ?: "طالب"
        studentGrade = prefs.getString("student_grade", "")?.trim()?.ifEmpty { TeacherPlatforms.FIRST } ?: TeacherPlatforms.FIRST

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#111827"))
            isFillViewport = true
        }

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        scroll.addView(rootContainer)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        loadLeagueScreen()
    }

    private fun isAfterSaturdayCutoff(): Boolean {
        val cal = Calendar.getInstance()
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        // في Calendar: الأحد = 1 ... السبت = 7
        // لو التسجيل متاح لحد نهاية يوم السبت، فأي يوم بعد السبت (الأحد حتى الجمعة) يُعد خارج نافذة الأسبوع المنتهي أو للأسبوع القادم
        return !LeagueTime.isRegistrationOpenForCurrentWeek() && dayOfWeek != Calendar.SATURDAY
    }

    private fun isWithinAllowedMatchHours(millis: Long): Boolean {
        if (millis <= 0L) return true
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        // من الساعة 8:00 صباحاً حتى الساعة 10:00 مساءً (22:00)
        return (hour in 8..21) || (hour == 22 && minute == 0)
    }

    private fun loadLeagueScreen() {
        rootContainer.removeAllViews()

        val weekKey = LeagueTime.currentWeekKey()
        val gradeLabel = if (studentGrade == TeacherPlatforms.FIRST) "أولى ثانوي" else "تالتة إعدادي"
        val regOpenCurrent = LeagueTime.isRegistrationOpenForCurrentWeek()

        val titleTv = TextView(this).apply {
            text = "🏆 دوري أبطال تعليمنا"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F9FAFB"))
            gravity = Gravity.CENTER
        }
        val subTv = TextView(this).apply {
            text = "المرحلة: $gradeLabel  •  الأسبوع: $weekKey"
            textSize = 14f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        }
        rootContainer.addView(titleTv)
        rootContainer.addView(subTv)

        val defaultBtnText = if (regOpenCurrent) {
            "⚡ الانضمام لدوري هذا الأسبوع (متاح حتى السبت)"
        } else {
            "📅 التسجيل في دوري الأسبوع القادم (يبدأ الأحد)"
        }

        val joinBtn = Button(this).apply {
            text = defaultBtnText
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor(if (regOpenCurrent) "#059669" else "#2563EB"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { btn ->
                // استجابة بصرية فورية عند الضغط
                btn.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).withEndAction {
                    btn.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                }.start()

                if (studentId.isBlank()) {
                    Toast.makeText(
                        this@LeagueActivity,
                        "تعذّر تحديد حساب الطالب، أعد فتح التطبيق أو سجل دخولك",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }

                val isForNextWeek = !LeagueTime.isRegistrationOpenForCurrentWeek()
                btn.isEnabled = false
                text = "⏳ جارٍ تسجيلك..."
                Toast.makeText(
                    this@LeagueActivity,
                    if (isForNextWeek) "جارٍ تسجيلك في دوري الأسبوع القادم..." else "جارٍ تسجيلك في الدوري...",
                    Toast.LENGTH_SHORT
                ).show()

                AuthGate.ensure { _ ->
                    LeagueManager.registerStudent(this@LeagueActivity, studentId, studentName, studentGrade) { ok, msg ->
                        btn.isEnabled = true
                        text = defaultBtnText

                        val finalMessage = if (ok && isForNextWeek) {
                            "تم تسجيلك في دوري الأسبوع القادم بنجاح 📅\nالدوري يبدأ يوم الأحد، وتُقام المباريات من 8:00 ص إلى 10:00 م."
                        } else {
                            msg
                        }

                        Toast.makeText(this@LeagueActivity, finalMessage, Toast.LENGTH_LONG).show()
                        if (ok) {
                            AlertDialog.Builder(this@LeagueActivity)
                                .setTitle(if (isForNextWeek) "📅 تم التسجيل للأسبوع القادم" else "✅ تم التسجيل بنجاح")
                                .setMessage(finalMessage)
                                .setPositiveButton("تمام", null)
                                .show()
                            loadLeagueScreen()
                        }
                    }
                }
            }
        }
        rootContainer.addView(joinBtn)

        val rulesTv = TextView(this).apply {
            text = "• التسجيل متاح حتى يوم السبت، ويبدأ الدوري يوم الأحد (أي تسجيل بعد السبت يكون للأسبوع القادم)\n" +
                "• مواعيد المباريات من الساعة 8:00 صباحًا حتى الساعة 10:00 مساءً\n" +
                "• الفوز = 3 نقط  • التعادل = نقطة  • الخسارة = 0\n" +
                "• المباراة: 10 أسئلة عشوائية في 15 دقيقة (بدون سكرين شوت أو خروج وعودة)\n" +
                "• التأخر عن الموعد بأكثر من 15 دقيقة لا يُحتسب لصاحبه"
            textSize = 12f
            setTextColor(Color.parseColor("#D1D5DB"))
            setBackgroundColor(Color.parseColor("#1F2937"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(14) }
            layoutParams = lp
        }
        rootContainer.addView(rulesTv)

        val matchesSectionTitle = sectionHeader("⚔️ جدول مبارياتي")
        val matchesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rootContainer.addView(matchesSectionTitle)
        rootContainer.addView(matchesBox)

        val standingsSectionTitle = sectionHeader("📊 ترتيب الدوري").apply {
            (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(18)
        }
        val standingsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rootContainer.addView(standingsSectionTitle)
        rootContainer.addView(standingsBox)

        // محاولة توليد الجدول لو لم يكن موجوداً
        LeagueManager.generateWeeklyScheduleIfNeeded(weekKey, studentGrade) { _, _ ->
            fetchMatches(weekKey, matchesBox)
            fetchStandings(weekKey, standingsBox)
        }
    }

    private fun sectionHeader(title: String): TextView = TextView(this).apply {
        text = title
        textSize = 18f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#FBBF24"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) }
    }

    private fun fetchMatches(weekKey: String, targetBox: LinearLayout) {
        db.collection("weekly_leagues")
            .document("${weekKey}_$studentGrade")
            .collection("matches")
            .get()
            .addOnSuccessListener { snap ->
                targetBox.removeAllViews()
                val myMatches = snap.documents
                    .mapNotNull { it.toObject(LeagueMatch::class.java) }
                    .filter { it.player1Id == studentId || it.player2Id == studentId }
                    .sortedBy { it.roundNumber }

                if (myMatches.isEmpty()) {
                    targetBox.addView(emptyHint("لا توجد مباريات مسجلة لك في هذا الأسبوع بعد."))
                    return@addOnSuccessListener
                }

                myMatches.forEach { m ->
                    targetBox.addView(buildMatchCard(m))
                }
            }
            .addOnFailureListener { e ->
                targetBox.removeAllViews()
                targetBox.addView(emptyHint("تعذّر تحميل جدول المباريات: ${e.message ?: "خطأ غير معروف"}"))
            }
    }

    private fun buildMatchCard(match: LeagueMatch): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1F2937"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val isP1 = match.player1Id == studentId
        val opponentName = if (match.isBye) "جولة راحة (+3 نقط)" else if (isP1) match.player2Name else match.player1Name
        val myScore = if (isP1) match.player1Score else match.player2Score
        val oppScore = if (isP1) match.player2Score else match.player1Score

        val header = TextView(this).apply {
            text = "الجولة ${match.roundNumber}  •  ضد: $opponentName"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        val hourNote = if (!match.isBye && !isWithinAllowedMatchHours(match.scheduledStartMillis)) {
            " (يُحدّث ضمن 8 ص - 10 م)"
        } else ""

        val timeTv = TextView(this).apply {
            text = "⏰ الموعد: ${LeagueTime.formatMatchTime(match.scheduledStartMillis)}$hourNote"
            textSize = 13f
            setTextColor(Color.parseColor("#D1D5DB"))
            setPadding(0, dp(4), 0, dp(4))
        }

        val statusText = when {
            match.isBye -> "الحالة: مكتملة (راحة تلقائية)"
            myScore != null && oppScore != null -> "النتيجة: أنت ($myScore) - المنافس ($oppScore)"
            myScore != null -> "نتيجتك: $myScore/10 — بانتظار لعب المنافس"
            else -> "الحالة: لم تُلعب بعد"
        }

        val statusTv = TextView(this).apply {
            text = statusText
            textSize = 13f
            setTextColor(Color.parseColor("#6EE7B7"))
        }

        card.addView(header)
        card.addView(timeTv)
        card.addView(statusTv)

        if (!match.isBye && myScore == null && match.status != "FINISHED") {
            val playBtn = Button(this).apply {
                text = "🎮 ابدأ المباراة (10 أسئلة / 15 دقيقة)"
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#2563EB"))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                layoutParams = lp
                setOnClickListener {
                    val intent = Intent(this@LeagueActivity, LeagueMatchActivity::class.java).apply {
                        putExtra("match_id", match.id)
                        putExtra("week_key", match.weekKey)
                        putExtra("grade", match.grade)
                        putExtra("player1_id", match.player1Id)
                        putExtra("player1_name", match.player1Name)
                        putExtra("player2_id", match.player2Id)
                        putExtra("player2_name", match.player2Name)
                        putExtra("scheduled_start", match.scheduledStartMillis)
                        putExtra("student_id", studentId)
                    }
                    startActivity(intent)
                }
            }
            card.addView(playBtn)
        }

        return card
    }

    private fun fetchStandings(weekKey: String, targetBox: LinearLayout) {
        db.collection("weekly_leagues")
            .document("${weekKey}_$studentGrade")
            .collection("participants")
            .get()
            .addOnSuccessListener { snap ->
                targetBox.removeAllViews()
                val list = snap.documents.mapNotNull { it.toObject(LeagueStanding::class.java) }
                    .sortedWith(
                        compareByDescending<LeagueStanding> { it.points }
                            .thenByDescending { it.totalCorrectAnswers }
                            .thenBy { if (it.totalDurationMs > 0L) it.totalDurationMs else Long.MAX_VALUE }
                    )

                if (list.isEmpty()) {
                    targetBox.addView(emptyHint("لا يوجد مشاركون في ترتيب هذا الأسبوع بعد."))
                    return@addOnSuccessListener
                }

                list.firstOrNull { it.odId == studentId }?.let { myStanding ->
                    if (LeagueManager.shouldShowFridayChampionCelebration(this, myStanding)) {
                        showFridayChampionDialog(myStanding)
                    }
                }

                list.forEachIndexed { idx, st ->
                    val crown = if (st.isChampion || idx == 0) " 👑" else ""
                    val meTag = if (st.odId == studentId) " (أنت)" else ""
                    val row = TextView(this).apply {
                        text = "${idx + 1}. ${st.studentName}$crown$meTag — ${st.points} نقطة (صح: ${st.totalCorrectAnswers})"
                        textSize = 14f
                        setTypeface(null, if (idx == 0 || st.odId == studentId) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (idx == 0) Color.parseColor("#FDE047") else Color.parseColor("#F3F4F6"))
                        setBackgroundColor(Color.parseColor(if (idx == 0) "#292524" else "#1F2937"))
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(6) }
                    }
                    targetBox.addView(row)
                }
            }
            .addOnFailureListener { e ->
                targetBox.removeAllViews()
                targetBox.addView(emptyHint("تعذّر تحميل ترتيب الدوري: ${e.message ?: "خطأ غير معروف"}"))
            }
    }

    private fun showFridayChampionDialog(standing: LeagueStanding) {
        LeagueManager.markFridayChampionCelebrated(this, standing.weekKey)
        AlertDialog.Builder(this)
            .setTitle("🎉 مبروك يا بطل الأسبوع!")
            .setMessage(
                "ألف مبروك يا ${standing.studentName} 👑\n" +
                    "تصدّرت دوري أبطال تعليمنا برصيد ${standing.points} نقطة (${standing.totalCorrectAnswers} إجابة صحيحة) وتم وضع رمز التاج بجانب اسمك!"
            )
            .setPositiveButton("تسلم يا بطل", null)
            .setCancelable(false)
            .show()
    }

    private fun emptyHint(msg: String): TextView = TextView(this).apply {
        text = msg
        textSize = 13f
        setTextColor(Color.parseColor("#9CA3AF"))
        setPadding(0, dp(4), 0, dp(8))
    }
}
