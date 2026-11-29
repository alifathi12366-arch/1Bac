package com.example.bac1

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

class AddExamActivity : AppCompatActivity() {

    private lateinit var questionsContainer: LinearLayout
    private val questionBlocks = mutableListOf<View>()
    private var deadlineMs = 0L

    private val photo = QuestionPhoto(this) { list, failed, err -> onPhoto(list, failed, err) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val pickLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            removeBlankBlocks()
            r.data?.getStringArrayListExtra("picked")?.forEach { line ->
                val p = line.split("\u0001")
                if (p.size >= 6) addPickedQuestion(p)
            }
        }
    }

    private fun addPickedQuestion(p: List<String>) {
        addQuestionBlock()
        val block = questionBlocks.last()
        block.findViewById<RadioGroup>(R.id.rgQuestionType).check(R.id.rbTypeMcq)
        block.findViewById<LinearLayout>(R.id.mcqFieldsContainer).visibility = View.VISIBLE
        block.findViewById<EditText>(R.id.etQuestionText).setText(p[0])
        block.findViewById<EditText>(R.id.etOption1).setText(p[1])
        block.findViewById<EditText>(R.id.etOption2).setText(p[2])
        block.findViewById<EditText>(R.id.etOption3).setText(p[3])
        block.findViewById<EditText>(R.id.etOption4).setText(p[4])
        block.findViewById<EditText>(R.id.etCorrectAnswer).setText(p[5])
        block.findViewById<EditText>(R.id.etQuestionScore).setText("1")
    }

    // يشيل الأسئلة الفاضية (زي السؤال اللي بيتفتح أول الشاشة) قبل إضافة أسئلة جديدة
    private fun removeBlankBlocks() {
        val blanks = questionBlocks.filter {
            it.findViewById<EditText>(R.id.etQuestionText).text.toString().trim().isEmpty() &&
                it.findViewById<EditText>(R.id.etOption1).text.toString().trim().isEmpty()
        }
        blanks.forEach {
            questionsContainer.removeView(it)
            questionBlocks.remove(it)
        }
        renumberQuestions()
    }

    // نتيجة التصوير
    private fun onPhoto(list: List<HomeworkUtil.Draft>, failed: Int, err: String?) {
        if (list.isNotEmpty()) {
            addPastedQuestions(list, 0, 1)
            if (failed > 0) {
                Toast.makeText(this, "⚠️ $failed صورة ما اتقرتش: ${err ?: ""}", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, err ?: "ما قدرتش أقرا أسئلة من الصورة", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- لصق الأسئلة ----------
    private fun pasteDialog() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(18), dp(8), dp(18), 0)

        val ex = TextView(this)
        ex.text = "الشكل المقبول:\n1) عاصمة مصر؟\nأ) القاهرة\nب) أسوان\nج) الأقصر\nد) طنطا\nالإجابة: أ\n\n" +
            "أو علّم الإجابة الصحيحة بـ ✓ جنب الاختيار."
        ex.textSize = 12f
        ex.setTextColor(0xFF6B7280.toInt())
        box.addView(ex)

        val etScore = EditText(this)
        etScore.hint = "درجة كل سؤال (الافتراضي 1)"
        etScore.inputType = InputType.TYPE_CLASS_NUMBER
        etScore.setTextColor(0xFF000000.toInt())
        box.addView(etScore)

        val et = EditText(this)
        et.hint = "ألصق الأسئلة هنا"
        et.minLines = 8
        et.gravity = Gravity.TOP or Gravity.START
        et.setTextColor(0xFF000000.toInt())
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        box.addView(et)

        val sv = ScrollView(this)
        sv.addView(box)

        AlertDialog.Builder(this)
            .setTitle("📋 ألصق أسئلتك")
            .setView(sv)
            .setPositiveButton("إضافة") { _, _ ->
                val score = (etScore.text.toString().trim().toIntOrNull() ?: 1).coerceAtLeast(1)
                val p = HomeworkUtil.parsePasted(et.text.toString())
                if (p.list.isEmpty()) {
                    Toast.makeText(this, "ما قدرتش أفهم أي سؤال، راجع الشكل المقبول", Toast.LENGTH_LONG).show()
                } else {
                    addPastedQuestions(p.list, p.skipped, score)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun addPastedQuestions(list: List<HomeworkUtil.Draft>, skipped: Int, score: Int) {
        removeBlankBlocks()
        var noAnswer = 0
        for (q in list) {
            addQuestionBlock()
            val block = questionBlocks.last()
            block.findViewById<RadioGroup>(R.id.rgQuestionType).check(R.id.rbTypeMcq)
            block.findViewById<LinearLayout>(R.id.mcqFieldsContainer).visibility = View.VISIBLE
            block.findViewById<EditText>(R.id.etQuestionText).setText(q.text)
            block.findViewById<EditText>(R.id.etOption1).setText(q.options.getOrElse(0) { "" })
            block.findViewById<EditText>(R.id.etOption2).setText(q.options.getOrElse(1) { "" })
            block.findViewById<EditText>(R.id.etOption3).setText(q.options.getOrElse(2) { "" })
            block.findViewById<EditText>(R.id.etOption4).setText(q.options.getOrElse(3) { "" })
            if (q.correct >= 0) {
                block.findViewById<EditText>(R.id.etCorrectAnswer).setText((q.correct + 1).toString())
            } else {
                noAnswer++
            }
            block.findViewById<EditText>(R.id.etQuestionScore).setText(score.toString())
        }
        var msg = "✅ اتضاف ${list.size} سؤال"
        if (skipped > 0) msg += " · $skipped اتسابوا (ناقصين)"
        if (noAnswer > 0) msg += " · ⚠️ $noAnswer محتاجين تحدد إجابتهم"
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_exam)

        val etExamTitle = findViewById<EditText>(R.id.etExamTitle)
        val etDuration = findViewById<EditText>(R.id.etDuration)
        val tvDeadline = findViewById<TextView>(R.id.tvDeadline)
        questionsContainer = findViewById(R.id.questionsContainer)
        val btnAddQuestion = findViewById<Button>(R.id.btnAddQuestion)
        val btnSaveExam = findViewById<Button>(R.id.btnSaveExam)

        addQuestionBlock()

        btnAddQuestion.setOnClickListener {
            addQuestionBlock()
        }

        val bankBtn = Button(this)
        bankBtn.text = "🏦 سحب من البنك"
        bankBtn.setOnClickListener {
            pickLauncher.launch(Intent(this, QuestionBankActivity::class.java).putExtra("pick", true))
        }
        val pasteBtn = Button(this)
        pasteBtn.text = "📋 ألصق أسئلتك"
        pasteBtn.isAllCaps = false
        pasteBtn.setOnClickListener { pasteDialog() }
        val photoBtn = Button(this)
        photoBtn.text = "📷 صوّر ورقة الأسئلة"
        photoBtn.isAllCaps = false
        photoBtn.setOnClickListener { photo.start() }

        val parent = btnAddQuestion.parent as LinearLayout
        val idx = parent.indexOfChild(btnAddQuestion) + 1
        parent.addView(photoBtn, idx)
        parent.addView(pasteBtn, idx)
        parent.addView(bankBtn, idx)

        tvDeadline.setOnClickListener { pickDeadline(tvDeadline) }
        tvDeadline.setOnLongClickListener {
            deadlineMs = 0L
            tvDeadline.text = "📅 آخر موعد للحل: غير محدد (اضغط للتحديد)"
            true
        }

        btnSaveExam.setOnClickListener {
            val duration = etDuration.text.toString().trim().toLongOrNull() ?: 0L
            saveExam(etExamTitle.text.toString().trim(), duration)
        }
    }

    private fun pickDeadline(label: TextView) {
        val cal = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, h, min ->
                val c = Calendar.getInstance()
                c.set(y, m, d, h, min, 0)
                c.set(Calendar.MILLISECOND, 0)
                deadlineMs = c.timeInMillis
                val fmt = SimpleDateFormat("yyyy-MM-dd  HH:mm", Locale.US)
                label.text = "📅 آخر موعد للحل: ${fmt.format(Date(deadlineMs))}\n(اضغط مطولاً للإلغاء)"
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun addQuestionBlock() {
        val block = LayoutInflater.from(this).inflate(R.layout.item_add_question, questionsContainer, false)
        val index = questionBlocks.size + 1

        block.findViewById<TextView>(R.id.tvQuestionNumber).text = "السؤال رقم $index"

        val rgType = block.findViewById<RadioGroup>(R.id.rgQuestionType)
        val mcqFields = block.findViewById<LinearLayout>(R.id.mcqFieldsContainer)

        rgType.setOnCheckedChangeListener { _, checkedId ->
            mcqFields.visibility = if (checkedId == R.id.rbTypeMcq) View.VISIBLE else View.GONE
        }

        block.findViewById<Button>(R.id.btnRemoveQuestion).setOnClickListener {
            questionsContainer.removeView(block)
            questionBlocks.remove(block)
            renumberQuestions()
        }

        questionsContainer.addView(block)
        questionBlocks.add(block)
    }

    private fun renumberQuestions() {
        questionBlocks.forEachIndexed { i, block ->
            block.findViewById<TextView>(R.id.tvQuestionNumber).text = "السؤال رقم ${i + 1}"
        }
    }

    private fun saveExam(title: String, durationMin: Long) {
        if (title.isEmpty()) {
            Toast.makeText(this, "اكتب عنوان الامتحان الأول", Toast.LENGTH_SHORT).show()
            return
        }
        if (questionBlocks.isEmpty()) {
            Toast.makeText(this, "لازم تضيف سؤال واحد على الأقل", Toast.LENGTH_SHORT).show()
            return
        }
        if (deadlineMs > 0L && deadlineMs <= System.currentTimeMillis()) {
            Toast.makeText(this, "آخر موعد لازم يكون في المستقبل", Toast.LENGTH_LONG).show()
            return
        }

        val questionsData = mutableListOf<HashMap<String, Any>>()

        for (block in questionBlocks) {
            val rgType = block.findViewById<RadioGroup>(R.id.rgQuestionType)
            val isMcq = rgType.checkedRadioButtonId == R.id.rbTypeMcq

            val questionText = block.findViewById<EditText>(R.id.etQuestionText).text.toString().trim()
            val scoreText = block.findViewById<EditText>(R.id.etQuestionScore).text.toString().trim()
            val score = scoreText.toIntOrNull() ?: 0

            if (questionText.isEmpty() || score <= 0) {
                Toast.makeText(this, "لازم كل سؤال يكون له نص ودرجة أكبر من صفر", Toast.LENGTH_LONG).show()
                return
            }

            val questionMap = HashMap<String, Any>()
            questionMap["qId"] = UUID.randomUUID().toString()
            questionMap["text"] = questionText
            questionMap["score"] = score

            if (isMcq) {
                val op1 = block.findViewById<EditText>(R.id.etOption1).text.toString().trim()
                val op2 = block.findViewById<EditText>(R.id.etOption2).text.toString().trim()
                val op3 = block.findViewById<EditText>(R.id.etOption3).text.toString().trim()
                val op4 = block.findViewById<EditText>(R.id.etOption4).text.toString().trim()
                val correctStr = block.findViewById<EditText>(R.id.etCorrectAnswer).text.toString().trim()

                if (op1.isEmpty() || op2.isEmpty() || correctStr.isEmpty()) {
                    Toast.makeText(this, "لازم كل سؤال اختياري يكون له خيارات وإجابة صحيحة", Toast.LENGTH_LONG).show()
                    return
                }

                questionMap["type"] = "mcq"
                questionMap["options"] = listOf(op1, op2, op3, op4)
                questionMap["correctIndex"] = (correctStr.toIntOrNull() ?: 1) - 1
            } else {
                questionMap["type"] = "essay"
                questionMap["options"] = emptyList<String>()
                questionMap["correctIndex"] = -1
            }

            questionsData.add(questionMap)
        }

        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val teacherCode = prefs.getString("teacher_code", "") ?: ""
        val examId = UUID.randomUUID().toString()
        val totalScore = questionsData.sumOf { (it["score"] as? Int) ?: 0 }

        val examData = hashMapOf<String, Any>(
            "examId" to examId,
            "teacherCode" to teacherCode,
            "title" to title,
            "questions" to questionsData,
            "totalScore" to totalScore,
            "createdAt" to System.currentTimeMillis()
        )
        if (durationMin > 0L) examData["durationMinutes"] = durationMin
        if (deadlineMs > 0L) examData["deadline"] = deadlineMs

        FirebaseFirestore.getInstance()
            .collection("exams")
            .document(examId)
            .set(examData)
            .addOnSuccessListener {
                TeacherActivityLog.post(this, "نزّل امتحانًا جديدًا 📝")
                Toast.makeText(this, "تم نشر الامتحان بنجاح! 📝✅", Toast.LENGTH_SHORT).show()
                finish()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "فشل حفظ الامتحان: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }
}
