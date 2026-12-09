package com.example.bac1

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore

class AccountActivity : AppCompatActivity() {

    private var activeAssistantPerms: Set<String>? = null
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account)

        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val isPrep3 = Grade.isPrep3(this)

        val nameInput = findViewById<EditText>(R.id.nameInput)
        val saveNameButton = findViewById<Button>(R.id.saveNameButton)
        val welcomeText = findViewById<TextView>(R.id.welcomeText)
        val pointsText = findViewById<TextView>(R.id.pointsText)
        val lastLoginText = findViewById<TextView>(R.id.lastLoginText)
        val facebookButton = findViewById<Button>(R.id.facebookButton)
        val inviteBtn = findViewById<Button>(R.id.leaderboardButton)

        inviteBtn.visibility = View.GONE

        var studentId = prefs.getString("student_id", "") ?: ""
        if (studentId.isEmpty()) {
            studentId = (1000..9999).random().toString()
            prefs.edit().putString("student_id", studentId).apply()
        }

        val savedName = prefs.getString("student_name", "") ?: ""
        if (savedName.isNotEmpty()) {
            nameInput.setText(savedName)
            nameInput.isEnabled = false
            saveNameButton.isEnabled = false
            saveNameButton.text = "الاسم محفوظ"
            welcomeText.text = "أهلاً بيك يا $savedName (كودك: #$studentId) 👋"
        }

        val points = PointsManager.getMonthPoints(prefs)
        pointsText.text = "نقاطك هذا الشهر: $points (الإجمالي: ${prefs.getInt("student_points", 0)})"

        val lastLogin = prefs.getString("last_login_date", "")
        if (!lastLogin.isNullOrEmpty()) {
            lastLoginText.text = "آخر دخول ليك: $lastLogin"
        }

        if (savedName.isNotEmpty()) {
            LeaderboardManager.submitScore(studentId, savedName, points, isPrep3)
        }

        saveNameButton.setOnClickListener {
            val name = nameInput.text.toString().trim()
            if (name.isNotEmpty()) {
                prefs.edit().putString("student_name", name).apply()
                welcomeText.text = "أهلاً بيك يا $name (كودك: #$studentId) 👋"
                nameInput.isEnabled = false
                saveNameButton.isEnabled = false
                saveNameButton.text = "الاسم محفوظ"
                LeaderboardManager.submitScore(studentId, name, points, isPrep3)
            }
        }

        welcomeText.setOnLongClickListener {
            if (studentId == "1089") {
                val pinInput = EditText(this)
                pinInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                android.app.AlertDialog.Builder(this)
                    .setTitle("الرقم السري")
                    .setView(pinInput)
                    .setPositiveButton("دخول") { _, _ ->
                        if (pinInput.text.toString() == "7391") {
                            activeAssistantPerms = null
                            showAdminStagePicker(isOwner = true)
                        }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            } else {
                checkAssistantAccessAndOpen(studentId)
            }
            true
        }

        facebookButton.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.facebook.com/share/1F8T5LvFYz/"))
            startActivity(intent)
        }
    }

    private fun checkAssistantAccessAndOpen(studentId: String) {
        AuthGate.ensure { _ ->
            db.collection("config")
                .document("assistant_access")
                .get()
                .addOnSuccessListener { doc ->
                    val allowedIds = (doc.get("allowedStudentIds") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim() }
                        ?.toSet()
                        ?: emptySet()

                    val allowedByDoc = doc.getBoolean("enabledFor_$studentId") == true
                    if (studentId in allowedIds || allowedByDoc) {
                        showAssistantLoginDialog()
                    }
                }
                .addOnFailureListener {
                    // لا نفتح نافذة المساعد لأي شخص غير مصرح له
                }
        }
    }

    private fun showAssistantLoginDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p / 2)
        }
        val etName = EditText(this).apply { hint = "اسم المساعد" }
        val etCode = EditText(this).apply {
            hint = "كود المساعد"
            inputType = android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        box.addView(etName)
        box.addView(etCode)

        android.app.AlertDialog.Builder(this)
            .setTitle("دخول مساعد الأدمن")
            .setView(box)
            .setPositiveButton("دخول") { _, _ ->
                AdminAssistantManager.signInAssistant(
                    this,
                    etName.text.toString(),
                    etCode.text.toString()
                ) { ok: Boolean, msg: String, acc: AdminAssistantManager.AssistantAccount? ->
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    if (ok && acc != null) {
                        AdminAssistantManager.refreshCurrentSession(this) { allowed: Boolean, perms: Set<String> ->
                            if (!allowed) {
                                Toast.makeText(this, "تم إخراجك من صفحة الأدمن", Toast.LENGTH_SHORT).show()
                            } else {
                                activeAssistantPerms = perms
                                showAdminStagePicker(isOwner = false)
                            }
                        }
                    }
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun hasPerm(isOwner: Boolean, perm: String): Boolean {
        if (isOwner) return true
        return activeAssistantPerms?.contains(perm) == true
    }

    private fun showAdminStagePicker(isOwner: Boolean) {
        val options = mutableListOf(
            "📚 أولى ثانوي",
            "🎓 تالتة إعدادي"
        )
        if (isOwner) {
            options.add("👥 إدارة المساعدين")
        }

        android.app.AlertDialog.Builder(this)
            .setTitle(if (isOwner) "لوحة الأدمن — اختر المرحلة" else "لوحة المساعد — اختر المرحلة")
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> showFirstSecAdminMenu(isOwner)
                    1 -> showPrep3AdminMenu(isOwner)
                    2 -> if (isOwner) AdminAssistantsDialog.showManageAssistantsDialog(this)
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun showFirstSecAdminMenu(isOwner: Boolean) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()

        if (hasPerm(isOwner, AdminAssistantManager.PERM_QBANK)) {
            actions.add("➕ أسئلة اليوم" to {
                startActivity(
                    Intent(this, AdminQuestionsActivity::class.java)
                        .putExtra("collection", "dailyChallenges")
                )
            })
            actions.add("⚔️ أسئلة تحدي الأصحاب" to {
                startActivity(
                    Intent(this, AdminQuestionsActivity::class.java)
                        .putExtra("collection", "friendChallenges")
                )
            })
        }

        if (hasPerm(isOwner, AdminAssistantManager.PERM_LOGS)) {
            actions.add("📢 التقييمات الأسبوعية" to {
                startActivity(
                    Intent(this, AdminWeeklyActivity::class.java)
                        .putExtra("collection", "weeklyUpdates")
                )
            })
            actions.add("💡 الاقتراحات" to {
                startActivity(
                    Intent(this, AdminSuggestionsActivity::class.java)
                )
            })
        }

        if (isOwner) {
            actions.add("🆔 معرّف حسابي (للقواعد)" to { showMyUid() })
            actions.add("🧹 تنضيف أرقام الطلاب القديمة" to { cleanOldPhones() })
            actions.add("📚 إدارة قاموس تعليمنا" to {
                startActivity(Intent(this, DictionaryAdminActivity::class.java))
            })
            actions.add("👥 إدارة المساعدين" to {
                AdminAssistantsDialog.showManageAssistantsDialog(this)
            })
        }

        if (actions.isEmpty()) {
            Toast.makeText(this, "لا توجد صلاحيات مفعّلة لك في هذه المرحلة", Toast.LENGTH_SHORT).show()
            return
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("لوحة الأدمن — أولى ثانوي")
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                if (isOwner) {
                    actions[which].second.invoke()
                } else {
                    AdminAssistantManager.refreshCurrentSession(this) { allowed: Boolean, perms: Set<String> ->
                        if (!allowed) {
                            Toast.makeText(this, "تم إخراجك من صفحة الأدمن", Toast.LENGTH_SHORT).show()
                        } else {
                            activeAssistantPerms = perms
                            actions[which].second.invoke()
                        }
                    }
                }
            }
            .show()
    }

    private fun showPrep3AdminMenu(isOwner: Boolean) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()

        if (hasPerm(isOwner, AdminAssistantManager.PERM_QBANK)) {
            actions.add("🤖 تحدي اليوم (توليد AI ومراجعة)" to {
                startActivity(
                    Intent(this, AdminQuestionsActivity::class.java)
                        .putExtra("collection", "dailyChallenges_prep3")
                )
            })
            actions.add("⚔️ أسئلة تحدي الأصحاب" to {
                startActivity(
                    Intent(this, AdminQuestionsActivity::class.java)
                        .putExtra("collection", "friendChallenges_prep3")
                )
            })
        }

        if (hasPerm(isOwner, AdminAssistantManager.PERM_LOGS)) {
            actions.add("📝 إضافة المراجعات" to {
                startActivity(
                    Intent(this, AdminWeeklyActivity::class.java)
                        .putExtra("collection", "weeklyUpdates_prep3")
                        .putExtra("isReviews", true)
                )
            })
        }

        if (isOwner) {
            actions.add("👥 إدارة المساعدين" to {
                AdminAssistantsDialog.showManageAssistantsDialog(this)
            })
        }

        if (actions.isEmpty()) {
            Toast.makeText(this, "لا توجد صلاحيات مفعّلة لك في هذه المرحلة", Toast.LENGTH_SHORT).show()
            return
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("لوحة الأدمن — تالتة إعدادي")
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                if (isOwner) {
                    actions[which].second.invoke()
                } else {
                    AdminAssistantManager.refreshCurrentSession(this) { allowed: Boolean, perms: Set<String> ->
                        if (!allowed) {
                            Toast.makeText(this, "تم إخراجك من صفحة الأدمن", Toast.LENGTH_SHORT).show()
                        } else {
                            activeAssistantPerms = perms
                            actions[which].second.invoke()
                        }
                    }
                }
            }
            .show()
    }

    private fun showMyUid() {
        AuthGate.ensure { ok ->
            val uid = AuthGate.uid()
            if (!ok || uid.isEmpty()) {
                Toast.makeText(this, "تعذّر تسجيل الدخول: " + AuthGate.lastError, Toast.LENGTH_LONG).show()
                return@ensure
            }
            android.app.AlertDialog.Builder(this)
                .setTitle("معرّف حسابك")
                .setMessage(uid + "\n\nانسخه وحطه في Firestore: config ← admins ← uids")
                .setPositiveButton("نسخ") { _, _ ->
                    val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("uid", uid))
                    Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("إغلاق", null)
                .show()
        }
    }

    private fun cleanOldPhones() {
        val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        Toast.makeText(this, "جارٍ التنضيف...", Toast.LENGTH_SHORT).show()
        var total = 0
        fun step() {
            db.collection("students").whereGreaterThan("phone", "").limit(400).get()
                .addOnSuccessListener { snap ->
                    if (snap.isEmpty) {
                        Toast.makeText(this, "تم تنضيف $total طالب ✅", Toast.LENGTH_LONG).show()
                        return@addOnSuccessListener
                    }
                    val batch = db.batch()
                    snap.documents.forEach {
                        batch.update(it.reference, "phone", com.google.firebase.firestore.FieldValue.delete())
                    }
                    batch.commit()
                        .addOnSuccessListener {
                            total += snap.size()
                            step()
                        }
                        .addOnFailureListener {
                            Toast.makeText(this, "فشل: " + it.message, Toast.LENGTH_LONG).show()
                        }
                }
                .addOnFailureListener {
                    Toast.makeText(this, "فشل: " + it.message, Toast.LENGTH_LONG).show()
                }
        }
        step()
    }
}
