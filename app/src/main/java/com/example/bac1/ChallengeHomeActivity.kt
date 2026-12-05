package com.example.bac1

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class ChallengeHomeActivity : AppCompatActivity() {

    private lateinit var container: LinearLayout
    private var studentId = ""
    private var studentName = ""
    private var creating = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float = 16f, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(0xFF222222.toInt())
        t.setPadding(0, dp(10), 0, dp(4))
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD)
        return t
    }

    private fun btn(text: String, color: Long, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.setTextColor(0xFFFFFFFF.toInt())
        b.backgroundTintList = android.content.res.ColorStateList.valueOf(color.toInt())
        b.setOnClickListener { onClick() }
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // إعلان الـ 5 ثواني أول ما الطالب يدخل تحدي الأصحاب مرة واحدة في الجلسة
        val adShownKey = "challenge_entry_ad_shown"
        if (!intent.getBooleanExtra(adShownKey, false)) {
            val adIntent = Intent(this, InterstitialActivity::class.java).apply {
                putExtra("TARGET_CLASS", ChallengeHomeActivity::class.java.name)
                putExtra(adShownKey, true)
            }
            startActivity(adIntent)
            finish()
            return
        }

        setContentView(R.layout.activity_admin_questions)
        container = findViewById(R.id.adminContainer)

        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        studentId = prefs.getString("student_id", "") ?: ""
        studentName = prefs.getString("student_name", "طالب") ?: "طالب"
    }

    override fun onResume() {
        super.onResume()
        if (::container.isInitialized) {
            render(-2)
            ChallengeManager.getBalance(studentId) { bal -> render(bal) }
        }
    }

    private fun render(balance: Int) {
        container.removeAllViews()
        container.addView(tv("⚔️ تحدي الأصحاب", 24f, true))

        val balText = when (balance) {
            -2 -> "جارٍ تحميل رصيدك..."
            -1 -> "تعذّر تحميل الرصيد"
            else -> "رصيد نقاط التحدي: $balance ⭐"
        }
        container.addView(tv(balText, 18f, true))
        container.addView(tv("إنشاء الغرفة والدخول بالكود مجاني بدون خصم نقاط. الأكثر إجابات صحيحة في 60 ثانية يفوز!", 13f))

        container.addView(btn("🎮 إنشاء غرفة — تحدي الـ 60 ثانية", 0xFFE65100) {
            showSpeed60SetupDialog()
        })

        container.addView(tv("الدخول بكود غرفة", 16f, true))
        val etCode = EditText(this)
        etCode.hint = "مثال: K7M2Q"
        etCode.setTextColor(0xFF000000.toInt())
        etCode.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        container.addView(etCode)
        container.addView(btn("دخول", 0xFF283593) {
            val code = etCode.text.toString().trim().uppercase()
            if (code.length != 5) {
                Toast.makeText(this, "الكود مكوّن من 5 خانات", Toast.LENGTH_SHORT).show()
                return@btn
            }
            ChallengeManager.joinRoom(code, studentId, studentName) { ok, msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                if (ok) openRoom(code)
            }
        })

        container.addView(tv("غرفي (آخر 24 ساعة)", 16f, true))
        if (balance != -2) {
            ChallengeManager.myRooms(studentId) { rooms ->
                if (rooms.isEmpty()) {
                    container.addView(tv("لا توجد غرف حاليًا.", 14f))
                } else {
                    rooms.forEach { r ->
                        val code = r.getString("code") ?: return@forEach
                        val owner = r.getString("ownerName") ?: ""
                        val subj = r.getString("subject") ?: "عشوائي"
                        val count = (r.get("playerIds") as? List<*>)?.size ?: 0
                        container.addView(btn("غرفة $code · $subj · $owner · $count لاعب", 0xFF00796B) {
                            openRoom(code)
                        })
                    }
                }
            }
        }
    }

    private fun showSpeed60SetupDialog() {
        val subjects = if (Grade.isPrep3(this)) {
            val bankSubjects = QBankStore.groupedBySubject(this).keys.toList()
            if (bankSubjects.isNotEmpty()) bankSubjects + "عشوائي"
            else listOf("اللغة العربية", "اللغة الإنجليزية", "الرياضيات", "العلوم", "الدراسات الاجتماعية", "عشوائي")
        } else {
            ChallengeManager.FIRST_SEC_SUBJECTS
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        box.addView(tv("اختر لعبة: تحدي الـ 60 ثانية ⏱️", 16f, true))
        box.addView(tv("اختر المادة:", 14f, true))

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, subjects)
        box.addView(spinner)

        val tvCountLabel = tv("عدد الأسئلة: 1", 15f, true)
        box.addView(tvCountLabel)

        val seekCount = SeekBar(this).apply {
            min = 1
            max = 1
            progress = 1
        }
        box.addView(seekCount)

        fun refreshCountRange(subj: String) {
            val avail = ChallengeManager.availableBankCount(this, subj)
            if (avail <= 0) {
                tvCountLabel.text = "لا توجد أسئلة في بنك الأسئلة لهذه المادة حالياً"
                seekCount.max = 1
                seekCount.progress = 1
                seekCount.isEnabled = false
            } else {
                seekCount.isEnabled = true
                seekCount.max = avail
                val next = seekCount.progress.coerceIn(1, avail)
                seekCount.progress = next
                tvCountLabel.text = "عدد الأسئلة: $next (المتاح في البنك: $avail)"
            }
        }

        refreshCountRange(subjects.first())

        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, pos: Int, id: Long) {
                refreshCountRange(subjects[pos])
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        seekCount.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val subj = subjects[spinner.selectedItemPosition]
                val avail = ChallengeManager.availableBankCount(this@ChallengeHomeActivity, subj)
                val valCount = progress.coerceAtLeast(1)
                tvCountLabel.text = "عدد الأسئلة: $valCount (المتاح في البنك: $avail)"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        AlertDialog.Builder(this)
            .setTitle("⚙️ إعدادات الغرفة — تحدي الـ 60 ثانية")
            .setView(box)
            .setPositiveButton("إنشاء الغرفة") { _, _ ->
                if (creating) return@setPositiveButton
                val subj = subjects[spinner.selectedItemPosition]
                val count = seekCount.progress.coerceAtLeast(1)
                creating = true
                ChallengeManager.createSpeed60Room(this, studentId, studentName, subj, count) { code, err ->
                    creating = false
                    if (code != null) openRoom(code)
                    else Toast.makeText(this, err ?: "تعذّر إنشاء الغرفة", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
        private fun showGamePickerDialog() {
        val games = arrayOf(
            "⏱️ تحدي الـ 60 ثانية",
            "🧠 العباقرة (زر الباز - 3 ثواني)"
        )
        AlertDialog.Builder(this)
            .setTitle("اختر لعبة التحدي")
            .setItems(games) { _, which ->
                val gameType = if (which == 0) "speed_60" else "genius"
                showRoomSetupDialog(gameType)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showRoomSetupDialog(gameType: String) {
        val subjects = if (Grade.isPrep3(this)) {
            val bankSubjects = QBankStore.groupedBySubject(this).keys.toList()
            if (bankSubjects.isNotEmpty()) bankSubjects + "عشوائي"
            else listOf("اللغة العربية", "اللغة الإنجليزية", "الرياضيات", "العلوم", "الدراسات الاجتماعية", "عشوائي")
        } else {
            ChallengeManager.FIRST_SEC_SUBJECTS
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }

        val gameTitle = if (gameType == "genius") "اللعبة: العباقرة 🧠 (3 ثواني بعد الباز)" else "اللعبة: تحدي الـ 60 ثانية ⏱️"
        box.addView(tv(gameTitle, 15f, true))
        box.addView(tv("اختر المادة:", 14f, true))

        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, subjects)
        box.addView(spinner)

        val tvCountLabel = tv("عدد الأسئلة: 1", 15f, true)
        box.addView(tvCountLabel)

        val seekCount = SeekBar(this).apply {
            min = 1
            max = 1
            progress = 1
        }
        box.addView(seekCount)

        fun refreshCountRange(subj: String) {
            val avail = ChallengeManager.availableBankCount(this, subj)
            if (avail <= 0) {
                tvCountLabel.text = "لا توجد أسئلة في بنك الأسئلة لهذه المادة حالياً"
                seekCount.max = 1
                seekCount.progress = 1
                seekCount.isEnabled = false
            } else {
                seekCount.isEnabled = true
                seekCount.max = avail
                val next = seekCount.progress.coerceIn(1, avail)
                seekCount.progress = next
                tvCountLabel.text = "عدد الأسئلة: $next (المتاح في البنك: $avail)"
            }
        }

        refreshCountRange(subjects.first())

        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, pos: Int, id: Long) {
                refreshCountRange(subjects[pos])
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        seekCount.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val subj = subjects[spinner.selectedItemPosition]
                val avail = ChallengeManager.availableBankCount(this@ChallengeHomeActivity, subj)
                val valCount = progress.coerceAtLeast(1)
                tvCountLabel.text = "عدد الأسئلة: $valCount (المتاح في البنك: $avail)"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        AlertDialog.Builder(this)
            .setTitle("⚙️ إعدادات الغرفة")
            .setView(box)
            .setPositiveButton("إنشاء الغرفة") { _, _ ->
                if (creating) return@setPositiveButton
                val subj = subjects[spinner.selectedItemPosition]
                val count = seekCount.progress.coerceAtLeast(1)
                creating = true
                val onCreated: (String?, String?) -> Unit = { code, err ->
                    creating = false
                    if (code != null) openRoom(code)
                    else Toast.makeText(this, err ?: "تعذّر إنشاء الغرفة", Toast.LENGTH_LONG).show()
                }
                if (gameType == "genius") {
                    ChallengeManager.createGeniusRoom(this, studentId, studentName, subj, count, onCreated)
                } else {
                    ChallengeManager.createSpeed60Room(this, studentId, studentName, subj, count, onCreated)
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
    

    private fun openRoom(code: String) {
        val i = Intent(this, RoomLobbyActivity::class.java)
        i.putExtra("code", code)
        startActivity(i)
    }
}
