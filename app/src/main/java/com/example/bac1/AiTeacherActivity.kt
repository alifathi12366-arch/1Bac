package com.example.bac1

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class AiTeacherActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var selectedMode = AiTeacherManager.Mode.EXPLAIN
    private var lastQuestion = ""
    private var lastAnswer = ""
    private var lastSubject = ""

    private lateinit var spinnerSubject: Spinner
    private lateinit var etQuestion: EditText
    private lateinit var btnAsk: Button
    private lateinit var progress: ProgressBar
    private lateinit var tvError: TextView
    private lateinit var answerCard: LinearLayout
    private lateinit var tvAnswer: TextView
    private lateinit var notesContainer: LinearLayout
    private lateinit var modeButtons: Map<AiTeacherManager.Mode, Button>

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        buildUi()
        renderSavedNotes()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val arRes = tts?.setLanguage(Locale("ar"))
            if (arRes == TextToSpeech.LANG_MISSING_DATA || arRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                val usRes = tts?.setLanguage(Locale.US)
                ttsReady = usRes != TextToSpeech.LANG_MISSING_DATA && usRes != TextToSpeech.LANG_NOT_SUPPORTED
            } else {
                ttsReady = true
            }
            tts?.setSpeechRate(1.0f)
        }
    }

    private fun speakAnswer(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!ttsReady) {
            Toast.makeText(this, "النطق غير متاح على الجهاز حالياً", Toast.LENGTH_SHORT).show()
            return
        }
        tts?.speak(clean.take(1200), TextToSpeech.QUEUE_FLUSH, null, "ai_teacher_speech")
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F4F6FB"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(28))
        }
        scroll.addView(root)

        val stageLabel = if (Grade.isPrep3(this)) "تالتة إعدادي" else "أولى ثانوي"
        root.addView(
            TextView(this).apply {
                text = "🤖 مدرس AI · $stageLabel"
                textSize = 23f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1A237E"))
            }
        )

        root.addView(
            TextView(this).apply {
                text = "اسألني عن أي درس، مسألة، قاعدة، أو فكرة في دماغك وهأشرحها لك ببساطة."
                textSize = 14f
                setTextColor(Color.parseColor("#4B5563"))
                setPadding(0, dp(4), 0, dp(12))
            }
        )

        // اختيار المادة / المجال
        root.addView(
            TextView(this).apply {
                text = "اختر المادة أو المجال:"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1F2937"))
                setPadding(0, 0, 0, dp(4))
            }
        )

        val subjects = AiTeacherManager.subjectsForStage(this)
        spinnerSubject = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AiTeacherActivity,
                android.R.layout.simple_spinner_dropdown_item,
                subjects
            )
            setBackgroundColor(Color.WHITE)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        root.addView(spinnerSubject)

        // اختيار نمط الشرح
        root.addView(
            TextView(this).apply {
                text = "طريقة الشرح:"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1F2937"))
                setPadding(0, dp(10), 0, dp(6))
            }
        )

        val modesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val buttonsMap = mutableMapOf<AiTeacherManager.Mode, Button>()
        AiTeacherManager.Mode.entries.forEach { mode ->
            val b = Button(this).apply {
                text = mode.label
                textSize = 12f
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    selectedMode = mode
                    refreshModeButtons()
                }
            }
            buttonsMap[mode] = b
            modesRow.addView(b)
        }
        modeButtons = buttonsMap
        refreshModeButtons()
        root.addView(modesRow)

        // اقتراحات سريعة لصياغة السؤال
        root.addView(
            TextView(this).apply {
                text = "أوامر سريعة:"
                textSize = 13f
                setTextColor(Color.parseColor("#4B5563"))
                setPadding(0, dp(10), 0, dp(4))
            }
        )

        val quickChips = listOf(
            "اشرح لي الفكرة دي ببساطة: ",
            "حل لي المسألة دي خطوة بخطوة: ",
            "لخّص لي النقط المهمة في: ",
            "اعمل لي جدول مذاكرة سريع لـ: "
        )
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        quickChips.forEach { prefix ->
            val chip = Button(this).apply {
                text = prefix.removeSuffix(": ")
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.parseColor("#1E3A8A"))
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#DBEAFE"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    val cur = etQuestion.text.toString()
                    if (!cur.startsWith(prefix)) {
                        etQuestion.setText(prefix + cur)
                        etQuestion.setSelection(etQuestion.text.length)
                    }
                }
            }
            chipRow.addView(chip)
        }
        chipScroll.addView(chipRow)
        root.addView(chipScroll)

        // صندوق السؤال
        etQuestion = EditText(this).apply {
            hint = "اكتب سؤالك هنا بالتفصيل..."
            textSize = 15f
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(Color.parseColor("#111827"))
            setHintTextColor(Color.parseColor("#9CA3AF"))
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }
        root.addView(etQuestion)

        btnAsk = Button(this).apply {
            text = "✨ اسأل المدرس الآن"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1565C0"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
            setOnClickListener { askTeacher() }
        }
        root.addView(btnAsk)

        progress = ProgressBar(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(12)
            }
        }
        root.addView(progress)

        tvError = TextView(this).apply {
            visibility = View.GONE
            textSize = 14f
            setTextColor(Color.parseColor("#B91C1C"))
            setBackgroundColor(Color.parseColor("#FEE2E2"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }
        root.addView(tvError)

        // كارت الإجابة
        answerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.WHITE)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(14)
            }
        }

        answerCard.addView(
            TextView(this).apply {
                text = "📘 رد المدرس:"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F766E"))
            }
        )

        tvAnswer = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.parseColor("#111827"))
            setLineSpacing(dp(4).toFloat(), 1.15f)
            setPadding(0, dp(8), 0, dp(12))
        }
        answerCard.addView(tvAnswer)

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        actionsRow.addView(
            Button(this).apply {
                text = "⭐ حفظ"
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#00796B"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    if (lastAnswer.isNotBlank()) {
                        AiTeacherManager.saveNote(this@AiTeacherActivity, lastSubject, lastQuestion, lastAnswer)
                        renderSavedNotes()
                        Toast.makeText(this@AiTeacherActivity, "تم حفظ الشرح في ملاحظاتي ⭐", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        actionsRow.addView(
            Button(this).apply {
                text = "📋 نسخ"
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#374151"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    if (lastAnswer.isNotBlank()) {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("ai_teacher_answer", lastAnswer))
                        Toast.makeText(this@AiTeacherActivity, "تم نسخ الإجابة", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        actionsRow.addView(
            Button(this).apply {
                text = "🔊 نطق"
                textSize = 12f
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#4F46E5"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { speakAnswer(lastAnswer) }
            }
        )

        answerCard.addView(actionsRow)
        root.addView(answerCard)

        // ملاحظاتي المحفوظة
        root.addView(
            TextView(this).apply {
                text = "📌 ملاحظاتي المحفوظة من المدرس"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1F2937"))
                setPadding(0, dp(20), 0, dp(6))
            }
        )

        notesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(notesContainer)

        setContentView(scroll)
    }

    private fun refreshModeButtons() {
        modeButtons.forEach { (mode, btn) ->
            val active = mode == selectedMode
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#1F2937"))
            btn.backgroundTintList = ColorStateList.valueOf(
                if (active) Color.parseColor("#0D9488") else Color.parseColor("#E5E7EB")
            )
        }
    }

    private fun askTeacher() {
        val question = etQuestion.text.toString().trim()
        val subject = spinnerSubject.selectedItem?.toString() ?: "عام / أي سؤال"

        if (question.isEmpty()) {
            Toast.makeText(this, "اكتب سؤالك الأول", Toast.LENGTH_SHORT).show()
            return
        }

        tvError.visibility = View.GONE
        answerCard.visibility = View.GONE
        progress.visibility = View.VISIBLE
        btnAsk.isEnabled = false

        AiTeacherManager.ask(this, subject, selectedMode, question) { answer, error ->
            progress.visibility = View.GONE
            btnAsk.isEnabled = true

            if (answer != null) {
                lastQuestion = question
                lastAnswer = answer
                lastSubject = subject
                tvAnswer.text = answer
                answerCard.visibility = View.VISIBLE
            } else {
                tvError.text = error ?: "تعذّر الحصول على إجابة"
                tvError.visibility = View.VISIBLE
            }
        }
    }

    private fun renderSavedNotes() {
        notesContainer.removeAllViews()
        val notes = AiTeacherManager.getNotes(this)
        if (notes.isEmpty()) {
            notesContainer.addView(
                TextView(this).apply {
                    text = "لا توجد ملاحظات محفوظة بعد. اضغط ⭐ حفظ على أي شرح يعجبك."
                    textSize = 13f
                    setTextColor(Color.parseColor("#6B7280"))
                    setPadding(0, dp(6), 0, dp(8))
                }
            )
            return
        }

        notes.forEach { note ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.WHITE)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(8)
                }
            }

            card.addView(
                TextView(this).apply {
                    text = "${note.subject} · ${note.question}"
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#1565C0"))
                    maxLines = 2
                }
            )

            card.addView(
                TextView(this).apply {
                    text = note.answer
                    textSize = 13f
                    setTextColor(Color.parseColor("#374151"))
                    maxLines = 4
                    setPadding(0, dp(4), 0, dp(8))
                }
            )

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            row.addView(
                Button(this).apply {
                    text = "عرض بالكامل"
                    textSize = 12f
                    isAllCaps = false
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(6)
                    }
                    setOnClickListener {
                        lastSubject = note.subject
                        lastQuestion = note.question
                        lastAnswer = note.answer
                        tvAnswer.text = note.answer
                        answerCard.visibility = View.VISIBLE
                        tvError.visibility = View.GONE
                    }
                }
            )

            row.addView(
                Button(this).apply {
                    text = "حذف"
                    textSize = 12f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    backgroundTintList = ColorStateList.valueOf(Color.parseColor("#C62828"))
                    setOnClickListener {
                        AiTeacherManager.deleteNote(this@AiTeacherActivity, note.id)
                        renderSavedNotes()
                    }
                }
            )

            card.addView(row)
            notesContainer.addView(card)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
