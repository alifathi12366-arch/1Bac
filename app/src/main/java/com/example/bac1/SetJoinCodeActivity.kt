package com.example.bac1

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class SetJoinCodeActivity : AppCompatActivity() {

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_set_join_code)

        val codeInput = findViewById<EditText>(R.id.newJoinCodeInput)
        val saveButton = findViewById<Button>(R.id.saveJoinCodeButton)

        val prefs = getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        val teacherCode = prefs.getString("teacher_code", "") ?: ""
        val shownName = (prefs.getString("platform_display", "") ?: "")
            .ifEmpty { prefs.getString("teacher_name", "") ?: "" }
        val teacherSubject = prefs.getString("teacher_subject", "") ?: ""
        val oldCode = prefs.getString("teacher_join_code", "") ?: ""
        codeInput.setText(oldCode)

        saveButton.setOnClickListener {
            val newCode = codeInput.text.toString().trim()
            if (newCode.isEmpty()) {
                toast("اكتب كود الأول")
                return@setOnClickListener
            }
            if (newCode.length < 4) {
                toast("الكود لازم يكون 4 حروف أو أرقام على الأقل")
                return@setOnClickListener
            }
            if (newCode.contains('/') || newCode.any { it.isWhitespace() }) {
                toast("الكود من غير مسافات أو علامة /")
                return@setOnClickListener
            }
            if (newCode == oldCode) {
                toast("ده نفس الكود الحالي")
                return@setOnClickListener
            }

            saveButton.isEnabled = false
            val db = FirebaseFirestore.getInstance()
            AuthGate.ensure { ok ->
                if (!ok) {
                    saveButton.isEnabled = true
                    toast("تعذّر تسجيل الدخول، تحقق من الإنترنت")
                    return@ensure
                }
                // تأكد إن الكود مش مستخدم عند مدرس تاني
                db.collection("joinCodes").document(newCode).get()
                    .addOnSuccessListener { doc ->
                        if (doc.exists() && doc.getString("teacherCode") != teacherCode) {
                            saveButton.isEnabled = true
                            toast("الكود ده مأخوذ، اختار كود تاني")
                            return@addOnSuccessListener
                        }
                        val data = hashMapOf<String, Any>(
                            "teacherCode" to teacherCode,
                            "teacherName" to shownName,
                            "teacherSubject" to teacherSubject
                        )
                        db.collection("joinCodes").document(newCode).set(data)
                            .addOnSuccessListener {
                                if (oldCode.isNotEmpty()) {
                                    db.collection("joinCodes").document(oldCode).delete()
                                }
                                db.collection("teachers").document(teacherCode)
                                    .set(hashMapOf<String, Any>("joinCode" to newCode), SetOptions.merge())
                                prefs.edit().putString("teacher_join_code", newCode).apply()
                                toast("تم حفظ الكود ✅")
                                finish()
                            }
                            .addOnFailureListener {
                                saveButton.isEnabled = true
                                toast("حصل خطأ، حاول تاني")
                            }
                    }
                    .addOnFailureListener {
                        saveButton.isEnabled = true
                        toast("حصل خطأ، حاول تاني")
                    }
            }
        }
    }
}
