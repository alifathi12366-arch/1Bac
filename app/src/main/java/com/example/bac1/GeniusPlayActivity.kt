package com.example.bac1

import android.content.res.ColorStateList
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Transaction

class GeniusPlayActivity : AppCompatActivity() {

    private data class Q(
        val text: String,
        val options: List<String>,
        val correct: Int
    )

    private val db = FirebaseFirestore.getInstance()
    private val handler = Handler(Looper.getMainLooper())
    private var listener: ListenerRegistration? = null
    private var buzzTimer: CountDownTimer? = null
    private var advancing = false
    private var lastPlayedCorrectForQ = -1

    private var code = ""
    private var studentId = ""
    private var studentName = ""
    private var questions: List<Q> = emptyList()
    private var playerIds: List<String> = emptyList()
    private var myScore = 0

    private lateinit var tvStatus: TextView
    private lateinit var tvTimer: TextView
    private lateinit var tvQuestion: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnBuzz: Button
    private lateinit var optionButtons: List<Button>
    private lateinit var tvScoreBoard: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun playCorrectSound() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 260)
            handler.postDelayed({
                try { tg.release() } catch (_: Exception) {}
            }, 350)
        } catch (_: Exception) {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        code = intent.getStringExtra("code") ?: ""
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        studentId = prefs.getString("student_id", "") ?: ""
        studentName = prefs.getString("student_name", "طالب") ?: "طالب"

        buildUi()
        listenRoom()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(20))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        tvStatus = TextView(this).apply {
            text = "🧠 العباقرة · جاري التحميل..."
            textSize = 15f
            setTextColor(0xFF1A237E.toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        tvTimer = TextView(this).apply {
            text = "⏱ 3"
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFD32F2F.toInt())
        }

        topRow.addView(tvStatus)
        topRow.addView(tvTimer)
        root.addView(topRow)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10)).apply {
                topMargin = dp(8)
                bottomMargin = dp(12)
            }
        }
        root.addView(progressBar)

        tvQuestion = TextView(this).apply {
            text = ""
            textSize = 19f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF111827.toInt())
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(tvQuestion)

        btnBuzz = Button(this).apply {
            text = "🔔 اضغط الباز للإجابة (3 ثواني)"
            textSize = 17f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(0xFFE65100.toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply {
                topMargin = dp(14)
                bottomMargin = dp(12)
            }
            setOnClickListener { pressBuzz() }
        }
        root.addView(btnBuzz)

        optionButtons = (0..3).map {
            Button(this).apply {
                textSize = 15f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(0xFF3F51B5.toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }
            }
        }
        optionButtons.forEach { root.addView(it) }

        tvScoreBoard = TextView(this).apply {
            text = ""
            textSize = 14f
            setTextColor(0xFF374151.toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(16)
            }
        }
        root.addView(tvScoreBoard)

        val btnBack = Button(this).apply {
            text = "العودة للغرفة"
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
            setOnClickListener { finish() }
        }
        root.addView(btnBack)

        setContentView(root)
    }

    private fun listenRoom() {
        listener = db.collection("rooms").document(code).addSnapshotListener { snap, err ->
            if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
            renderRoom(snap)
        }
    }

    private fun renderRoom(d: DocumentSnapshot) {
        playerIds = (d.get("playerIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        if (questions.isEmpty()) {
            val raw = d.get("questions") as? List<*> ?: emptyList<Any>()
            questions = raw.mapNotNull { item ->
                val m = item as? Map<*, *> ?: return@mapNotNull null
                val text = m["text"] as? String ?: return@mapNotNull null
                val opts = (m["options"] as? List<*>)?.mapNotNull { it as? String } ?: return@mapNotNull null
                val c = (m["correctIndex"] as? Number)?.toInt() ?: return@mapNotNull null
                if (opts.size < 2 || c !in opts.indices) return@mapNotNull null
                Q(text, opts, c)
            }
        }

        val finished = d.getBoolean("geniusFinished") == true
        val qIdx = (d.getLong("geniusIndex") ?: 0L).toInt()
        if (finished || qIdx >= questions.size || questions.isEmpty()) {
            buzzTimer?.cancel()
            finishGeniusSession()
            return
        }

        val q = questions[qIdx]
        val buzzerId = d.getString("buzzerId") ?: ""
        val buzzerName = d.getString("buzzerName") ?: ""
        val buzzerAtMs = d.getLong("buzzerAtMs") ?: 0L
        val triedIds = (d.get("triedIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val revealColor = d.getString("revealColor") ?: ""
        val revealOptIndex = (d.getLong("revealOptIndex") ?: -1L).toInt()

        progressBar.max = questions.size
        progressBar.progress = qIdx + 1
        tvQuestion.text = q.text

        val iTried = triedIds.contains(studentId)
        val iHaveBuzz = buzzerId == studentId
        val someoneHasBuzz = buzzerId.isNotEmpty()

        buzzTimer?.cancel()
        if (someoneHasBuzz && revealColor.isEmpty() && buzzerAtMs > 0L) {
            val elapsed = System.currentTimeMillis() - buzzerAtMs
            val leftMs = (3000L - elapsed).coerceAtLeast(0L)
            if (leftMs == 0L) {
                onBuzzExpired(qIdx, buzzerId, q.correct, triedIds)
            } else {
                buzzTimer = object : CountDownTimer(leftMs, 100) {
                    override fun onTick(ms: Long) {
                        val sec = ((ms + 999) / 1000).coerceAtMost(3)
                        tvTimer.text = "⏱ $sec"
                    }

                    override fun onFinish() {
                        tvTimer.text = "⏱ 0"
                        onBuzzExpired(qIdx, buzzerId, q.correct, triedIds)
                    }
                }.start()
            }
        } else {
            tvTimer.text = "⏱ 3"
        }

        btnBuzz.isEnabled = !someoneHasBuzz && !iTried && revealColor.isEmpty()
        btnBuzz.text = when {
            revealColor == "green" -> "✅ تمت الإجابة الصحيحة"
            revealColor == "red" && triedIds.size >= playerIds.size.coerceAtLeast(1) -> "❌ انتهت محاولات الجميع"
            iHaveBuzz -> "⚡ دورك الآن! اختر الإجابة خلال 3 ثواني"
            someoneHasBuzz -> "🔔 $buzzerName ضغط الباز..."
            iTried -> "⛔ استهلكت محاولتك في هذا السؤال"
            else -> "🔔 اضغط الباز للإجابة (3 ثواني)"
        }

        val canChooseOption = iHaveBuzz && revealColor.isEmpty()

        optionButtons.forEachIndexed { idx, btn ->
            if (idx < q.options.size) {
                btn.visibility = android.view.View.VISIBLE
                btn.text = q.options[idx]

                val colorHex = when {
                    revealColor == "green" && idx == q.correct -> "#2E7D32"
                    revealColor == "red" && idx == revealOptIndex -> "#C62828"
                    else -> "#3F51B5"
                }
                btn.backgroundTintList = ColorStateList.valueOf(Color.parseColor(colorHex))
                btn.isEnabled = canChooseOption
                btn.setOnClickListener { submitAnswer(qIdx, idx, q.correct) }
            } else {
                btn.visibility = android.view.View.GONE
            }
        }

        if (revealColor == "green" && lastPlayedCorrectForQ != qIdx) {
            lastPlayedCorrectForQ = qIdx
            playCorrectSound()
            scheduleNextQuestion(qIdx)
        } else if (revealColor == "red" && triedIds.size >= playerIds.size.coerceAtLeast(1) && lastPlayedCorrectForQ != qIdx) {
            lastPlayedCorrectForQ = qIdx
            playCorrectSound()
            scheduleNextQuestion(qIdx)
        }

        tvStatus.text = "🧠 العباقرة · سؤال ${qIdx + 1}/${questions.size} · نقاطك: $myScore"
        tvScoreBoard.text = "من جربوا في السؤال: ${triedIds.size} من ${playerIds.size}"
    }

    private fun pressBuzz() {
        val roomRef = db.collection("rooms").document(code)
        db.runTransaction(Transaction.Function<Unit> { tx ->
            val d = tx.get(roomRef)
            val currentBuzzer = d.getString("buzzerId") ?: ""
            val reveal = d.getString("revealColor") ?: ""
            val tried = (d.get("triedIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            if (currentBuzzer.isNotEmpty() || reveal.isNotEmpty() || tried.contains(studentId)) {
                throw FirebaseFirestoreException("busy", FirebaseFirestoreException.Code.ABORTED)
            }
            tx.update(
                roomRef,
                mapOf(
                    "buzzerId" to studentId,
                    "buzzerName" to studentName,
                    "buzzerAtMs" to System.currentTimeMillis()
                )
            )
            Unit
        })
    }

    private fun onBuzzExpired(qIdx: Int, buzzerId: String, correctIdx: Int, currentTried: List<String>) {
        val roomRef = db.collection("rooms").document(code)
        roomRef.get().addOnSuccessListener { d ->
            if (!d.exists()) return@addOnSuccessListener
            val curIdx = (d.getLong("geniusIndex") ?: 0L).toInt()
            val curBuzzer = d.getString("buzzerId") ?: ""
            if (curIdx != qIdx || curBuzzer != buzzerId) return@addOnSuccessListener

            val updatedTried = (currentTried + buzzerId).distinct()
            val allExhausted = playerIds.isNotEmpty() && updatedTried.size >= playerIds.size
            val updates = mutableMapOf<String, Any>(
                "buzzerId" to "",
                "buzzerName" to "",
                "buzzerAtMs" to 0L,
                "triedIds" to updatedTried
            )
            if (allExhausted) {
                updates["revealColor"] = "green"
                updates["revealOptIndex"] = correctIdx
            }
            roomRef.update(updates)
        }
    }

    private fun submitAnswer(qIdx: Int, chosenIdx: Int, correctIdx: Int) {
        buzzTimer?.cancel()
        val roomRef = db.collection("rooms").document(code)
        val isCorrect = chosenIdx == correctIdx

        db.runTransaction(Transaction.Function<Boolean> { tx ->
            val d = tx.get(roomRef)
            val curIdx = (d.getLong("geniusIndex") ?: 0L).toInt()
            val curBuzzer = d.getString("buzzerId") ?: ""
            if (curIdx != qIdx || curBuzzer != studentId) {
                throw FirebaseFirestoreException("not_turn", FirebaseFirestoreException.Code.ABORTED)
            }
            val tried = ((d.get("triedIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList())
                .plus(studentId).distinct()

            if (isCorrect) {
                tx.update(
                    roomRef,
                    mapOf(
                        "buzzerId" to "",
                        "buzzerName" to "",
                        "buzzerAtMs" to 0L,
                        "triedIds" to tried,
                        "revealColor" to "green",
                        "revealOptIndex" to correctIdx
                    )
                )
                true
            } else {
                val allTried = playerIds.isNotEmpty() && tried.size >= playerIds.size
                val nextUpdates = mutableMapOf<String, Any>(
                    "buzzerId" to "",
                    "buzzerName" to "",
                    "buzzerAtMs" to 0L,
                    "triedIds" to tried,
                    "revealColor" to if (allTried) "green" else "red",
                    "revealOptIndex" to if (allTried) correctIdx else chosenIdx
                )
                tx.update(roomRef, nextUpdates)
                false
            }
        }).addOnSuccessListener { wonQuestion ->
            if (wonQuestion) {
                myScore++
                db.collection("roomResults").document("${code}_$studentId").set(
                    mapOf(
                        "code" to code,
                        "studentId" to studentId,
                        "studentName" to studentName,
                        "score" to myScore,
                        "total" to questions.size,
                        "finished" to false
                    ),
                    SetOptions.merge()
                )
            }
        }
    }

    private fun scheduleNextQuestion(finishedQIdx: Int) {
        if (advancing) return
        advancing = true
        handler.postDelayed({
            val nextIdx = finishedQIdx + 1
            val isLast = nextIdx >= questions.size
            val updates = if (isLast) {
                mapOf<String, Any>("geniusFinished" to true)
            } else {
                mapOf<String, Any>(
                    "geniusIndex" to nextIdx,
                    "buzzerId" to "",
                    "buzzerName" to "",
                    "buzzerAtMs" to 0L,
                    "triedIds" to emptyList<String>(),
                    "revealColor" to "",
                    "revealOptIndex" to -1
                )
            }
            db.collection("rooms").document(code).update(updates).addOnCompleteListener {
                advancing = false
            }
        }, 1600L)
    }

    private fun finishGeniusSession() {
        db.collection("roomResults").document("${code}_$studentId").set(
            mapOf(
                "code" to code,
                "studentId" to studentId,
                "studentName" to studentName,
                "score" to myScore,
                "total" to questions.size,
                "finished" to true,
                "finishedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        ).addOnCompleteListener {
            finish()
        }
    }

    override fun onDestroy() {
        listener?.remove()
        buzzTimer?.cancel()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
