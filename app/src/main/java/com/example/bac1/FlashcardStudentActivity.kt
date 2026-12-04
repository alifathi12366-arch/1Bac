package com.example.bac1

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

class FlashcardStudentActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var db: FirebaseFirestore
    private var teacherCode: String = ""
    private var studentGroups: Set<String> = emptySet()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeakText: String? = null
    private var pendingSpeakSlow: Boolean = false

    private lateinit var rootContainer: LinearLayout
    private lateinit var deckPickerContainer: LinearLayout
    private lateinit var gameContainer: LinearLayout

    private lateinit var scoreTv: TextView
    private lateinit var comboTv: TextView
    private lateinit var progressTv: TextView
    private lateinit var promptBox: LinearLayout
    private lateinit var promptTitleTv: TextView
    private lateinit var promptSubTv: TextView
    private lateinit var optionsContainer: LinearLayout
    private lateinit var feedbackTv: TextView
    private lateinit var nextBtn: Button

    private val availableDecks = mutableListOf<FlashcardUtil.Deck>()
    private var activeCards: List<FlashcardUtil.CardItem> = emptyList()
    private var currentIndex = 0
    private var score = 0
    private var combo = 0
    private var answeredCurrent = false
    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = FirebaseFirestore.getInstance()
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        teacherCode = intent.getStringExtra("teacherCode")?.trim().orEmpty()
            .ifEmpty { prefs.getString("teacher_code", "") ?: "" }

        val localGroup = prefs.getString("student_group", "")?.trim().orEmpty()
        if (localGroup.isNotEmpty()) {
            studentGroups = setOf(localGroup)
        }

        tts = TextToSpeech(this, this)
        buildUi()

        if (teacherCode.isEmpty()) {
            Toast.makeText(this, "تعذّر تحديد كود المدرس", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadStudentGroupsThenDecks()
    }

    private fun buildUi() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F4F6FB"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#15803D"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val titleTv = TextView(this).apply {
            text = "🃏 فلاش كارد ونطق"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        scoreTv = TextView(this).apply {
            text = "النقاط: 0"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(8), 0, dp(8), 0)
        }

        comboTv = TextView(this).apply {
            text = "🔥 0x"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FEF08A"))
        }

        header.addView(titleTv)
        header.addView(scoreTv)
        header.addView(comboTv)
        rootContainer.addView(header)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(24))
        }

        deckPickerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(deckPickerContainer)

        gameContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        progressTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#475569"))
            setPadding(0, 0, 0, dp(8))
        }
        gameContainer.addView(progressTv)

        promptBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#CBD5E1"))
            }
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }

        promptTitleTv = TextView(this).apply {
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            gravity = Gravity.CENTER
        }

        promptSubTv = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#475569"))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(12))
        }

        val audioControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnRepeat = Button(this).apply {
            text = "🔊 أعد النطق"
            setBackgroundColor(Color.parseColor("#16A34A"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                val card = activeCards.getOrNull(currentIndex) ?: return@setOnClickListener
                speakWord(card.wordEn, slow = false)
            }
        }

        val btnSlow = Button(this).apply {
            text = "🐢 نطق بطيء"
            setBackgroundColor(Color.parseColor("#2563EB"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener {
                val card = activeCards.getOrNull(currentIndex) ?: return@setOnClickListener
                speakWord(card.wordEn, slow = true)
            }
        }

        audioControls.addView(btnRepeat)
        audioControls.addView(btnSlow)

        promptBox.addView(promptTitleTv)
        promptBox.addView(promptSubTv)
        promptBox.addView(audioControls)
        gameContainer.addView(promptBox)

        optionsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(8))
        }
        gameContainer.addView(optionsContainer)

        feedbackTv = TextView(this).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            visibility = View.GONE
            setPadding(dp(4), dp(8), dp(4), dp(10))
        }
        gameContainer.addView(feedbackTv)

        nextBtn = Button(this).apply {
            text = "الكارت التالي ←"
            setBackgroundColor(Color.parseColor("#0F172A"))
            setTextColor(Color.WHITE)
            visibility = View.GONE
            setOnClickListener { moveToNextCard() }
        }
        gameContainer.addView(nextBtn)

        val backToDecksBtn = Button(this).apply {
            text = "اختيار حزمة أخرى"
            setBackgroundColor(Color.parseColor("#E2E8F0"))
            setTextColor(Color.parseColor("#1E293B"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener { showDeckPicker() }
        }
        gameContainer.addView(backToDecksBtn)

        content.addView(gameContainer)
        scroll.addView(content)
        rootContainer.addView(scroll)
        setContentView(rootContainer)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale.US)
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            val queued = pendingSpeakText
            if (ttsReady && !queued.isNullOrEmpty()) {
                val slow = pendingSpeakSlow
                pendingSpeakText = null
                speakWord(queued, slow)
            }
        }
    }

    private fun speakWord(word: String, slow: Boolean) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        if (!ttsReady) {
            pendingSpeakText = clean
            pendingSpeakSlow = slow
            return
        }
        tts?.setSpeechRate(if (slow) 0.65f else 1.0f)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "fc_student_${System.currentTimeMillis()}")
    }

    private fun loadStudentGroupsThenDecks() {
        deckPickerContainer.removeAllViews()
        deckPickerContainer.addView(TextView(this).apply {
            text = "جاري تحميل الحزم..."
            textSize = 15f
            setTextColor(Color.parseColor("#475569"))
        })

        val uid = AuthGate.uid()
        if (uid.isNotEmpty()) {
            db.collection("teachers").document(teacherCode)
                .collection("students").document(uid).get()
                .addOnSuccessListener { doc ->
                    val grp = doc.getString("groupName")?.trim().orEmpty()
                        .ifEmpty { doc.getString("group")?.trim().orEmpty() }
                    if (grp.isNotEmpty()) {
                        studentGroups = studentGroups + grp
                    }
                    loadDecks()
                }
                .addOnFailureListener { loadDecks() }
        } else {
            loadDecks()
        }
    }

    private fun loadDecks() {
        db.collection("teachers").document(teacherCode)
            .collection("flashcardDecks").get()
            .addOnSuccessListener { snap ->
                availableDecks.clear()
                for (doc in snap.documents) {
                    val groups = (doc.get("groups") as? List<*>)
                        ?.mapNotNull { (it as? String)?.trim() }
                        ?.filter { it.isNotEmpty() } ?: emptyList()
                    if (!FlashcardUtil.visibleForGroups(groups, studentGroups)) continue

                    val title = (doc.getString("title") ?: "حزمة").trim()
                    val cards = FlashcardUtil.parseCards(doc.get("cards"))
                        .filter { FlashcardUtil.visibleForGroups(it.groups, studentGroups) }
                    if (cards.isNotEmpty()) {
                        availableDecks.add(FlashcardUtil.Deck(doc.id, teacherCode, title, cards, groups))
                    }
                }
                showDeckPicker()
            }
            .addOnFailureListener {
                showDeckPicker()
            }
    }

    private fun showDeckPicker() {
        gameContainer.visibility = View.GONE
        deckPickerContainer.visibility = View.VISIBLE
        deckPickerContainer.removeAllViews()

        val mistakes = FlashcardUtil.getMistakes(this, teacherCode)
        if (mistakes.isNotEmpty()) {
            val mistakeCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FEF2F2"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.parseColor("#FCA5A5"))
                }
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            mistakeCard.addView(TextView(this).apply {
                text = "⚠️ راجع الكلمات اللي وقعت فيها (${mistakes.size})"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#991B1B"))
            })
            val startMistakesBtn = Button(this).apply {
                text = "ابدأ مراجعة الأخطاء"
                setBackgroundColor(Color.parseColor("#DC2626"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                setOnClickListener { startGame("مراجعة الأخطاء", mistakes.shuffled()) }
            }
            mistakeCard.addView(startMistakesBtn)
            deckPickerContainer.addView(mistakeCard)
        }

        if (availableDecks.isEmpty()) {
            deckPickerContainer.addView(TextView(this).apply {
                text = "لا توجد حزم فلاش كارد متاحة حالياً."
                textSize = 15f
                setTextColor(Color.parseColor("#64748B"))
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(28), dp(12), dp(28))
            })
            return
        }

        for (deck in availableDecks) {
            val itemBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.parseColor("#E2E8F0"))
                }
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }

            itemBox.addView(TextView(this).apply {
                text = "📚 ${deck.title}"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F172A"))
            })

            itemBox.addView(TextView(this).apply {
                text = "${deck.cards.size} كارت جاهز للنطق والاختبار"
                textSize = 13f
                setTextColor(Color.parseColor("#475569"))
                setPadding(0, dp(4), 0, dp(10))
            })

            itemBox.addView(Button(this).apply {
                text = "ابدأ اللعب"
                setBackgroundColor(Color.parseColor("#15803D"))
                setTextColor(Color.WHITE)
                setOnClickListener { startGame(deck.title, deck.cards.shuffled()) }
            })

            deckPickerContainer.addView(itemBox)
        }
    }

    private fun startGame(deckTitle: String, cards: List<FlashcardUtil.CardItem>) {
        activeCards = cards
        currentIndex = 0
        score = 0
        combo = 0
        updateHud()
        deckPickerContainer.visibility = View.GONE
        gameContainer.visibility = View.VISIBLE
        Toast.makeText(this, "بدأت حزمة: $deckTitle", Toast.LENGTH_SHORT).show()
        bindCurrentCard()
    }

    private fun bindCurrentCard() {
        val card = activeCards.getOrNull(currentIndex)
        if (card == null) {
            showFinishSummary()
            return
        }

        answeredCurrent = false
        feedbackTv.visibility = View.GONE
        nextBtn.visibility = View.GONE
        optionsContainer.removeAllViews()

        progressTv.text = "الكارت ${currentIndex + 1} من ${activeCards.size}"

        val isAudioOnly = card.mode == FlashcardUtil.MODE_AUDIO_TO_EN
        if (isAudioOnly) {
            promptTitleTv.text = "🎧 استمع جيداً واختر الكلمة الإنجليزية"
            promptSubTv.text = "الكلمة مخفية لتدريب السمع — اضغط «أعد النطق» أو «نطق بطيء»"
        } else {
            promptTitleTv.text = card.wordEn
            promptSubTv.text = "اسمع النطق واختر المعنى الصحيح بالعربي"
        }

        uiHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                speakWord(card.wordEn, slow = false)
            }
        }, 250)

        val correctOptionText = card.options.getOrElse(card.correctIndex) { "" }
        val shuffledOptions = card.options.shuffled()

        val optionButtons = mutableListOf<Button>()
        for (optText in shuffledOptions) {
            val btn = Button(this).apply {
                text = optText
                textSize = 15f
                setAllCaps(false)
                setBackgroundColor(Color.WHITE)
                setTextColor(Color.parseColor("#0F172A"))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener {
                    if (answeredCurrent) return@setOnClickListener
                    answeredCurrent = true
                    val isRight = optText == correctOptionText

                    optionButtons.forEach { b ->
                        b.isEnabled = false
                        when (b.text.toString()) {
                            correctOptionText -> {
                                b.setBackgroundColor(Color.parseColor("#DCFCE7"))
                                b.setTextColor(Color.parseColor("#14532D"))
                            }
                            optText -> if (!isRight) {
                                b.setBackgroundColor(Color.parseColor("#FEE2E2"))
                                b.setTextColor(Color.parseColor("#7F1D1D"))
                            }
                        }
                    }

                    feedbackTv.visibility = View.VISIBLE
                    nextBtn.visibility = View.VISIBLE
                    nextBtn.text = if (currentIndex + 1 >= activeCards.size) "عرض النتيجة" else "الكارت التالي ←"

                    if (isRight) {
                        combo += 1
                        val earned = 10 + ((combo - 1).coerceAtLeast(0) * 2)
                        score += earned
                        FlashcardUtil.clearMistake(this@FlashcardStudentActivity, teacherCode, card.wordEn)
                        val notePart = if (card.note.isNotEmpty()) "\n💡 ${card.note}" else ""
                        feedbackTv.text = "✅ إجابة صحيحة (+$earned نقطة)$notePart"
                        feedbackTv.setTextColor(Color.parseColor("#15803D"))
                    } else {
                        combo = 0
                        FlashcardUtil.addMistake(
                            this@FlashcardStudentActivity,
                            teacherCode,
                            card.wordEn,
                            card.mode,
                            correctOptionText
                        )
                        val revealWord = if (isAudioOnly) "\n🔤 الكلمة: ${card.wordEn}" else ""
                        val notePart = if (card.note.isNotEmpty()) "\n💡 ${card.note}" else ""
                        feedbackTv.text = "❌ الإجابة الصحيحة: $correctOptionText$revealWord$notePart"
                        feedbackTv.setTextColor(Color.parseColor("#DC2626"))
                    }
                    updateHud()
                }
            }
            optionButtons.add(btn)
            optionsContainer.addView(btn)
        }
    }

    private fun moveToNextCard() {
        currentIndex += 1
        bindCurrentCard()
    }

    private fun showFinishSummary() {
        optionsContainer.removeAllViews()
        nextBtn.visibility = View.GONE
        feedbackTv.visibility = View.GONE
        progressTv.text = "انتهت الجولة 🎉"
        promptTitleTv.text = "أحسنت! مجموع نقاطك: $score"
        promptSubTv.text = "أنهيت ${activeCards.size} كارت بنجاح. يمكنك اختيار حزمة أخرى أو إعادة المحاولة."
    }

    private fun updateHud() {
        scoreTv.text = "النقاط: $score"
        comboTv.text = "🔥 ${combo}x"
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
