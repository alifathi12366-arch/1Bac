package com.example.bac1

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

class LeagueMatchActivity : AppCompatActivity() {

    private lateinit var tvTimer: TextView
    private lateinit var tvProgress: TextView
    private lateinit var tvSubject: TextView
    private lateinit var tvQuestion: TextView
    private lateinit var radioGroup: RadioGroup
    private lateinit var btnPrev: Button
    private lateinit var btnNext: Button
    private lateinit var btnFinish: Button

    private var questions: List<LeagueQuestion> = emptyList()
    private var selectedAnswers: IntArray = IntArray(0)
    private var currentIndex: Int = 0

    private var matchId: String = ""
    private var weekKey: String = ""
    private var grade: String = ""
    private var player1Id: String = ""
    private var player1Name: String = ""
    private var player2Id: String = ""
    private var player2Name: String = ""
    private var scheduledStartMillis: Long = 0L
    private var studentId: String = ""

    private var startTimeMillis: Long = 0L
    private var elapsedDurationMs: Long = 0L
    private var countDownTimer: CountDownTimer? = null
    private var isSubmitting: Boolean = false
    private var isFinished: Boolean = false
    private var allowNavigation: Boolean = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // منع أخذ لقطة شاشة أو تسجيل شاشة أثناء المباراة
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        matchId = intent.getStringExtra("match_id") ?: ""
        weekKey = intent.getStringExtra("week_key") ?: LeagueTime.currentWeekKey()
        grade = intent.getStringExtra("grade") ?: TeacherPlatforms.FIRST
        player1Id = intent.getStringExtra("player1_id") ?: ""
        player1Name = intent.getStringExtra("player1_name") ?: ""
        player2Id = intent.getStringExtra("player2_id") ?: ""
        player2Name = intent.getStringExtra("player2_name") ?: ""
        scheduledStartMillis = intent.getLongExtra("scheduled_start", 0L)
        studentId = intent.getStringExtra("student_id") ?: ""

        buildUi()
        setupBackProtection()
        loadQuestionsAndStart()
    }

    private fun buildUi() {
                val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#111827"))
            isFillViewport = true
                }
                
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        tvTimer = TextView(this).apply {
            text = "⏱️ 15:00"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FBBF24"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        tvProgress = TextView(this).apply {
            text = "سؤال 1 من 10"
            textSize = 14f
            setTextColor(Color.parseColor("#9CA3AF"))
        }

        topBar.addView(tvTimer)
        topBar.addView(tvProgress)
        root.addView(topBar)

        tvSubject = TextView(this).apply {
            text = "جاري تجهيز الأسئلة..."
            textSize = 12f
            setTextColor(Color.parseColor("#34D399"))
            setPadding(0, dp(10), 0, dp(4))
        }
        root.addView(tvSubject)

        val qCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1F2937"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6); bottomMargin = dp(14) }
        }

        tvQuestion = TextView(this).apply {
            text = ""
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setOnCheckedChangeListener { _, checkedId ->
                if (checkedId != -1 && currentIndex in selectedAnswers.indices) {
                    val idx = radioGroup.indexOfChild(findViewById(checkedId))
                    if (idx >= 0) {
                        selectedAnswers[currentIndex] = idx
                    }
                }
            }
        }

        qCard.addView(tvQuestion)
        qCard.addView(radioGroup)
        root.addView(qCard)

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }

        btnPrev = Button(this).apply {
            text = "⬅️ السؤال السابق"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#374151"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                if (currentIndex > 0) {
                    currentIndex--
                    renderCurrentQuestion()
                }
            }
        }

        btnNext = Button(this).apply {
            text = "السؤال التالي ➡️"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2563EB"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener {
                if (currentIndex < questions.lastIndex) {
                    currentIndex++
                    renderCurrentQuestion()
                }
            }
        }

        navRow.addView(btnPrev)
        navRow.addView(btnNext)
        root.addView(navRow)

        btnFinish = Button(this).apply {
            text = "✅ إنهاء المباراة وتسليم النتيجة"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#059669"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
            setOnClickListener {
                confirmFinishMatch()
            }
        }
        root.addView(btnFinish)

        val warnTv = TextView(this).apply {
            text = "⚠️ تنبيه: الخروج من شاشة المباراة أو إغلاقها يُنهي محاولتك فوراً ولا يُسمح بالعودة لنفس المباراة."
            textSize = 12f
            setTextColor(Color.parseColor("#FCA5A5"))
            setPadding(0, dp(12), 0, 0)
        }
        root.addView(warnTv)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun setupBackProtection() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isFinished || isSubmitting) return
                AlertDialog.Builder(this@LeagueMatchActivity)
                    .setTitle("إنهاء المباراة؟")
                    .setMessage("لو خرجت دلوقتي هتتسلم نتيجتك الحالية ومش هتقدر ترجع للمباراة دي تاني. متأكد؟")
                    .setPositiveButton("إنهاء وتسليم") { _, _ ->
                        finalizeMatch(autoByExit = true)
                    }
                    .setNegativeButton("استمرار في اللعب", null)
                    .show()
            }
        })
    }

    private fun loadQuestionsAndStart() {
        btnPrev.isEnabled = false
        btnNext.isEnabled = false
        btnFinish.isEnabled = false

        LeagueManager.fetchMatchQuestions(this, count = 10) { list, err ->
            if (isFinishing || isDestroyed) return@fetchMatchQuestions
            if (err != null || list.isEmpty()) {
                allowNavigation = true
                Toast.makeText(this, err ?: "تعذّر تحميل أسئلة المباراة", Toast.LENGTH_LONG).show()
                finish()
                return@fetchMatchQuestions
            }

            questions = list
            selectedAnswers = IntArray(questions.size) { -1 }
            currentIndex = 0
            startTimeMillis = System.currentTimeMillis()

            btnFinish.isEnabled = true
            renderCurrentQuestion()
            startMatchTimer()
        }
    }

    private fun startMatchTimer() {
        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(LeagueTime.MATCH_DURATION_MS, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val totalSec = (millisUntilFinished / 1000L).coerceAtLeast(0L)
                val mins = totalSec / 60L
                val secs = totalSec % 60L
                tvTimer.text = String.format("⏱️ %02d:%02d", mins, secs)
                if (millisUntilFinished <= 60_000L) {
                    tvTimer.setTextColor(Color.parseColor("#F87171"))
                }
            }

            override fun onFinish() {
                tvTimer.text = "⏱️ 00:00"
                if (!isFinished && !isSubmitting) {
                    Toast.makeText(this@LeagueMatchActivity, "انتهى وقت المباراة (15 دقيقة)!", Toast.LENGTH_SHORT).show()
                    finalizeMatch(autoByExit = false)
                }
            }
        }.start()
    }

    private fun renderCurrentQuestion() {
        if (questions.isEmpty()) return
        val q = questions[currentIndex]

        tvProgress.text = "سؤال ${currentIndex + 1} من ${questions.size}"
        tvSubject.text = "المادة / الوسم: ${q.subjectOrTag}"
        tvQuestion.text = q.text

        radioGroup.setOnCheckedChangeListener(null)
        radioGroup.removeAllViews()

        q.options.forEachIndexed { idx, optText ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = optText
                textSize = 15f
                setTextColor(Color.WHITE)
                setPadding(dp(8), dp(10), dp(8), dp(10))
                isChecked = (selectedAnswers[currentIndex] == idx)
            }
            radioGroup.addView(rb)
        }

        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId != -1 && currentIndex in selectedAnswers.indices) {
                val idx = radioGroup.indexOfChild(findViewById(checkedId))
                if (idx >= 0) {
                    selectedAnswers[currentIndex] = idx
                }
            }
        }

        btnPrev.isEnabled = currentIndex > 0
        btnNext.isEnabled = currentIndex < questions.lastIndex
        btnNext.visibility = if (currentIndex < questions.lastIndex) View.VISIBLE else View.GONE
    }

    private fun confirmFinishMatch() {
        val unanswered = selectedAnswers.count { it == -1 }
        val msg = if (unanswered > 0) {
            "لسه في $unanswered سؤال بدون إجابة. هل تريد إنهاء المباراة وتسليم النتيجة الآن؟"
        } else {
            "هل أنت متأكد من إنهاء المباراة وتسليم إجاباتك؟"
        }

        AlertDialog.Builder(this)
            .setTitle("إنهاء المباراة")
            .setMessage(msg)
            .setPositiveButton("تأكيد الإنهاء") { _, _ ->
                finalizeMatch(autoByExit = false)
            }
            .setNegativeButton("مراجعة", null)
            .show()
    }

    private fun finalizeMatch(autoByExit: Boolean) {
        if (isFinished || isSubmitting) return
        isSubmitting = true
        countDownTimer?.cancel()

        elapsedDurationMs = if (startTimeMillis > 0L) {
            (System.currentTimeMillis() - startTimeMillis).coerceIn(0L, LeagueTime.MATCH_DURATION_MS)
        } else {
            0L
        }

        var correctCount = 0
        for (i in questions.indices) {
            if (selectedAnswers.getOrNull(i) == questions[i].correctIndex) {
                correctCount++
            }
        }

        val match = LeagueMatch(
            id = matchId,
            weekKey = weekKey,
            grade = grade,
            player1Id = player1Id,
            player1Name = player1Name,
            player2Id = player2Id,
            player2Name = player2Name,
            scheduledStartMillis = scheduledStartMillis
        )

        if (matchId.isBlank() || studentId.isBlank()) {
            isFinished = true
            isSubmitting = false
            allowNavigation = true
            Toast.makeText(this, "إجاباتك الصحيحة: $correctCount من ${questions.size}", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        LeagueManager.submitMatchResult(
            match = match,
            studentId = studentId,
            correctAnswers = correctCount,
            durationMs = elapsedDurationMs
        ) { _, msg ->
            isFinished = true
            isSubmitting = false
            allowNavigation = true
            if (!isFinishing && !isDestroyed) {
                val exitNote = if (autoByExit) " (تم إنهاء المحاولة للخروج من الشاشة)" else ""
                Toast.makeText(this, "$msg$exitNote · نتيجتك: $correctCount/${questions.size}", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // منع الخروج والعودة لنفس المباراة: لو خرج الطالب أثناء اللعب تُغلق وتُسلَّم محاولته
        if (!allowNavigation && !isFinished && !isSubmitting && questions.isNotEmpty()) {
            finalizeMatch(autoByExit = true)
        }
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        super.onDestroy()
    }
}
