package com.example.bac1

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

class FlashcardTeacherHomeActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var db: FirebaseFirestore
    private lateinit var teacherCode: String
    private lateinit var decksContainer: LinearLayout
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var groupNames: List<String> = emptyList()
    private val decks = mutableListOf<FlashcardUtil.Deck>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = FirebaseFirestore.getInstance()
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        teacherCode = prefs.getString("teacher_code", "") ?: ""

        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F4F6FB"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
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
            text = "🃏 إدارة الفلاش كارد"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val addDeckBtn = Button(this).apply {
            text = "+ حزمة جديدة"
            setTextColor(Color.parseColor("#15803D"))
            setBackgroundColor(Color.WHITE)
            setOnClickListener { showCreateDeckDialog() }
        }

        header.addView(titleTv)
        header.addView(addDeckBtn)
        root.addView(header)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        decksContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(24))
        }

        scroll.addView(decksContainer)
        root.addView(scroll)
        setContentView(root)

        if (teacherCode.isEmpty()) {
            Toast.makeText(this, "تعذّر تحديد كود المنصة", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadGroups()
        loadDecks()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale.US)
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    private fun speakEnglish(text: String, slow: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            Toast.makeText(this, "اكتب الكلمة الإنجليزية الأول", Toast.LENGTH_SHORT).show()
            return
        }
        if (!ttsReady) {
            Toast.makeText(this, "النطق الصوتي قيد التجهيز...", Toast.LENGTH_SHORT).show()
            return
        }
        tts?.setSpeechRate(if (slow) 0.65f else 1.0f)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "fc_teacher_${System.currentTimeMillis()}")
    }

    private fun loadGroups() {
        db.collection("teachers").document(teacherCode).collection("groups").get()
            .addOnSuccessListener { snap ->
                groupNames = snap.documents.mapNotNull {
                    (it.getString("name") ?: it.getString("title"))?.trim()
                }.filter { it.isNotEmpty() }.distinct()
            }
    }

    private fun decksCollection() =
        db.collection("teachers").document(teacherCode).collection("flashcardDecks")

    private fun loadDecks() {
        decksContainer.removeAllViews()
        decksContainer.addView(TextView(this).apply {
            text = "جاري تحميل الحزم..."
            setTextColor(Color.parseColor("#475569"))
            textSize = 15f
            setPadding(dp(8), dp(12), dp(8), dp(12))
        })

        decksCollection().get()
            .addOnSuccessListener { snap ->
                decks.clear()
                for (doc in snap.documents) {
                    val title = (doc.getString("title") ?: "حزمة بدون عنوان").trim()
                    val cards = FlashcardUtil.parseCards(doc.get("cards"))
                    val groups = (doc.get("groups") as? List<*>)
                        ?.mapNotNull { (it as? String)?.trim() }
                        ?.filter { it.isNotEmpty() } ?: emptyList()
                    decks.add(FlashcardUtil.Deck(doc.id, teacherCode, title, cards, groups))
                }
                renderDecks()
            }
            .addOnFailureListener { e ->
                decksContainer.removeAllViews()
                decksContainer.addView(TextView(this).apply {
                    text = "خطأ في التحميل: ${e.message ?: ""}"
                    setTextColor(Color.parseColor("#DC2626"))
                    textSize = 14f
                })
            }
    }

    private fun renderDecks() {
        decksContainer.removeAllViews()
        if (decks.isEmpty()) {
            decksContainer.addView(TextView(this).apply {
                text = "لا توجد حزم فلاش كارد بعد. اضغط «+ حزمة جديدة» للبدء."
                setTextColor(Color.parseColor("#64748B"))
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(36), dp(16), dp(36))
            })
            return
        }

        for (deck in decks) {
            val cardBox = LinearLayout(this).apply {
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

            val titleTv = TextView(this).apply {
                text = "📚 ${deck.title}"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F172A"))
            }

            val groupsLabel = if (deck.groups.isEmpty()) "كل المجموعات" else deck.groups.joinToString(" • ")
            val metaTv = TextView(this).apply {
                text = "عدد الكروت: ${deck.cards.size}  |  $groupsLabel"
                textSize = 13f
                setTextColor(Color.parseColor("#475569"))
                setPadding(0, dp(4), 0, dp(10))
            }

            val actionsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val addCardBtn = Button(this).apply {
                text = "+ إضافة كارت"
                setBackgroundColor(Color.parseColor("#16A34A"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { showAddCardDialog(deck) }
            }

            val viewCardsBtn = Button(this).apply {
                text = "الكروت (${deck.cards.size})"
                setBackgroundColor(Color.parseColor("#2563EB"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
                setOnClickListener { showDeckCardsDialog(deck) }
            }

            val delDeckBtn = Button(this).apply {
                text = "حذف"
                setBackgroundColor(Color.parseColor("#FEE2E2"))
                setTextColor(Color.parseColor("#DC2626"))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(6)
                }
                setOnClickListener { confirmDeleteDeck(deck) }
            }

            actionsRow.addView(addCardBtn)
            actionsRow.addView(viewCardsBtn)
            actionsRow.addView(delDeckBtn)

            cardBox.addView(titleTv)
            cardBox.addView(metaTv)
            cardBox.addView(actionsRow)
            decksContainer.addView(cardBox)
        }
    }

    private fun showCreateDeckDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }

        val titleInput = EditText(this).apply {
            hint = "اسم الحزمة (مثال: Unit 1 Vocabulary)"
        }
        box.addView(titleInput)

        val selectedGroups = mutableSetOf<String>()
        if (groupNames.isNotEmpty()) {
            box.addView(TextView(this).apply {
                text = "تخصيص لمجموعات (اتركه فارغاً لظهوره لكل الطلاب):"
                textSize = 13f
                setTextColor(Color.parseColor("#334155"))
                setPadding(0, dp(12), 0, dp(6))
            })
            for (g in groupNames) {
                val cb = CheckBox(this).apply {
                    text = g
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedGroups.add(g) else selectedGroups.remove(g)
                    }
                }
                box.addView(cb)
            }
        }

        AlertDialog.Builder(this)
            .setTitle("حزمة فلاش كارد جديدة")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val title = titleInput.text.toString().trim()
                if (title.isEmpty()) {
                    Toast.makeText(this, "اكتب اسم الحزمة الأول", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val id = FlashcardUtil.newId()
                val data = hashMapOf<String, Any>(
                    "id" to id,
                    "title" to title,
                    "cards" to emptyList<Any>(),
                    "groups" to selectedGroups.toList(),
                    "createdAt" to System.currentTimeMillis()
                )
                decksCollection().document(id).set(data)
                    .addOnSuccessListener {
                        Toast.makeText(this, "تم إنشاء الحزمة", Toast.LENGTH_SHORT).show()
                        loadDecks()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "فشل الحفظ: ${e.message ?: ""}", Toast.LENGTH_SHORT).show()
                    }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showAddCardDialog(deck: FlashcardUtil.Deck) {
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }

        val modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val rbEnToAr = RadioButton(this).apply {
            id = View.generateViewId()
            text = "1) كلمة إنجليزي + نطق ← اختيارات عربي"
            isChecked = true
        }
        val rbAudioToEn = RadioButton(this).apply {
            id = View.generateViewId()
            text = "2) نطق فقط للطالب ← اختيارات إنجليزي"
        }
        modeGroup.addView(rbEnToAr)
        modeGroup.addView(rbAudioToEn)
        box.addView(modeGroup)

        val wordInput = EditText(this).apply {
            hint = "الكلمة أو العبارة الإنجليزية (تُستخدم للنطق)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        box.addView(wordInput)

        val listenRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(8))
        }
        val btnListenNormal = Button(this).apply {
            text = "🔊 استمع"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
            setOnClickListener { speakEnglish(wordInput.text.toString(), slow = false) }
        }
        val btnListenSlow = Button(this).apply {
            text = "🐢 بطيء"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
            setOnClickListener { speakEnglish(wordInput.text.toString(), slow = true) }
        }
        listenRow.addView(btnListenNormal)
        listenRow.addView(btnListenSlow)
        box.addView(listenRow)

        val optionInputs = mutableListOf<EditText>()
        val correctRadioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val correctRadios = mutableListOf<RadioButton>()

        for (i in 0 until 4) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                if (i == 0) isChecked = true
            }
            val et = EditText(this).apply {
                hint = if (i < 2) "اختيار ${i + 1} (مطلوب)" else "اختيار ${i + 1} (اختياري)"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            rb.setOnClickListener {
                correctRadios.forEachIndexed { idx, r -> r.isChecked = (idx == i) }
            }
            correctRadios.add(rb)
            optionInputs.add(et)
            row.addView(rb)
            row.addView(et)
            box.addView(row)
        }

        val btnAutoFill = Button(this).apply {
            text = "✨ إكمال مشتتات تلقائية من الكروت السابقة"
            setOnClickListener {
                val mode = if (rbAudioToEn.isChecked) FlashcardUtil.MODE_AUDIO_TO_EN else FlashcardUtil.MODE_EN_TO_AR
                val selectedIdx = correctRadios.indexOfFirst { it.isChecked }.coerceAtLeast(0)
                val correctAns = optionInputs[selectedIdx].text.toString().trim()
                if (correctAns.isEmpty()) {
                    Toast.makeText(this@FlashcardTeacherHomeActivity, "اكتب الإجابة الصحيحة أولاً وحددها", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val emptyInputs = optionInputs.filterIndexed { idx, et ->
                    idx != selectedIdx && et.text.toString().trim().isEmpty()
                }
                if (emptyInputs.isEmpty()) {
                    Toast.makeText(this@FlashcardTeacherHomeActivity, "كل الاختيارات مكتوبة بالفعل", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val suggestions = FlashcardUtil.suggestDistractors(
                    allCards = deck.cards,
                    mode = mode,
                    correctAnswer = correctAns,
                    currentWordEn = wordInput.text.toString(),
                    neededCount = emptyInputs.size
                )
                if (suggestions.isEmpty()) {
                    Toast.makeText(this@FlashcardTeacherHomeActivity, "لا توجد كروت سابقة كافية للتوليد", Toast.LENGTH_SHORT).show()
                } else {
                    suggestions.forEachIndexed { i, s ->
                        emptyInputs.getOrNull(i)?.setText(s)
                    }
                    Toast.makeText(this@FlashcardTeacherHomeActivity, "تمت إضافة مشتتات مقترحة", Toast.LENGTH_SHORT).show()
                }
            }
        }
        box.addView(btnAutoFill)

        val noteInput = EditText(this).apply {
            hint = "ملاحظة أو مثال توضيحي (اختياري)"
        }
        box.addView(noteInput)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle("إضافة كارت إلى «${deck.title}»")
            .setView(scroll)
            .setPositiveButton("إضافة الكارت") { _, _ ->
                val wordEn = wordInput.text.toString().trim()
                if (wordEn.isEmpty()) {
                    Toast.makeText(this, "أدخل الكلمة الإنجليزية", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val mode = if (rbAudioToEn.isChecked) FlashcardUtil.MODE_AUDIO_TO_EN else FlashcardUtil.MODE_EN_TO_AR
                val checkedPos = correctRadios.indexOfFirst { it.isChecked }.coerceAtLeast(0)
                val rawOptions = optionInputs.map { it.text.toString().trim() }
                val correctText = rawOptions.getOrElse(checkedPos) { "" }

                if (correctText.isEmpty()) {
                    Toast.makeText(this, "الاختيار المحدد كإجابة صحيحة فارغ!", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val validOptions = rawOptions.filter { it.isNotEmpty() }.distinct()
                if (validOptions.size < 2) {
                    Toast.makeText(this, "أدخل اختيارين مختلفين على الأقل", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                val newCorrectIndex = validOptions.indexOf(correctText).coerceAtLeast(0)
                val newCard = FlashcardUtil.CardItem(
                    id = FlashcardUtil.newId(),
                    mode = mode,
                    wordEn = wordEn,
                    options = validOptions,
                    correctIndex = newCorrectIndex,
                    note = noteInput.text.toString().trim(),
                    groups = deck.groups
                )

                val updatedCards = (deck.cards + newCard).map { FlashcardUtil.cardToMap(it) }
                decksCollection().document(deck.id).update("cards", updatedCards)
                    .addOnSuccessListener {
                        Toast.makeText(this, "تمت إضافة الكارت بنجاح", Toast.LENGTH_SHORT).show()
                        loadDecks()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "تعذّر حفظ الكارت: ${e.message ?: ""}", Toast.LENGTH_SHORT).show()
                    }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showDeckCardsDialog(deck: FlashcardUtil.Deck) {
        if (deck.cards.isEmpty()) {
            Toast.makeText(this, "هذه الحزمة لا تحتوي على كروت بعد", Toast.LENGTH_SHORT).show()
            return
        }
        val items = deck.cards.mapIndexed { idx, c ->
            val modeTag = if (c.mode == FlashcardUtil.MODE_AUDIO_TO_EN) "[نطق ← إنجليزي]" else "[إنجليزي ← عربي]"
            val ans = c.options.getOrElse(c.correctIndex) { "" }
            "${idx + 1}. $modeTag ${c.wordEn}  ←  $ans"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("كروت «${deck.title}» (اضغط لحذف كارت)")
            .setItems(items) { _, which ->
                val target = deck.cards.getOrNull(which) ?: return@setItems
                AlertDialog.Builder(this)
                    .setTitle("حذف الكارت")
                    .setMessage("هل تريد حذف الكارت «${target.wordEn}»؟")
                    .setPositiveButton("حذف") { _, _ ->
                        val remaining = deck.cards.filterNot { it.id == target.id }
                            .map { FlashcardUtil.cardToMap(it) }
                        decksCollection().document(deck.id).update("cards", remaining)
                            .addOnSuccessListener {
                                Toast.makeText(this, "تم حذف الكارت", Toast.LENGTH_SHORT).show()
                                loadDecks()
                            }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
            .setPositiveButton("إغلاق", null)
            .show()
    }

    private fun confirmDeleteDeck(deck: FlashcardUtil.Deck) {
        AlertDialog.Builder(this)
            .setTitle("حذف الحزمة")
            .setMessage("هل تريد حذف حزمة «${deck.title}» بكل كروتها؟")
            .setPositiveButton("حذف") { _, _ ->
                decksCollection().document(deck.id).delete()
                    .addOnSuccessListener {
                        Toast.makeText(this, "تم حذف الحزمة", Toast.LENGTH_SHORT).show()
                        loadDecks()
                    }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
