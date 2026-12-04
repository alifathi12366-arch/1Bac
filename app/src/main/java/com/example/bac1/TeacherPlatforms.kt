package com.example.bac1

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

object TeacherPlatforms {

    class Platform(
        val code: String, val title: String, val display: String, val grade: String,
        val joinCode: String, val students: Long, val isRoot: Boolean
    )
        const val FIRST = "أولى ثانوي"

    val grades = listOf(
        "أولى ثانوي", "تانية ثانوي", "تالتة ثانوي",
        "أولى إعدادي", "تانية إعدادي", "تالتة إعدادي", "أخرى"
    )

    // كود المدرس الأصلي (اللي عليه الاشتراك). بيتحدد مرة وبيفضل ثابت
    fun rootCode(ctx: Context): String {
        val p = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        val r = p.getString("root_teacher_code", "") ?: ""
        if (r.isNotEmpty()) return r
        val c = p.getString("teacher_code", "") ?: ""
        if (c.isNotEmpty() && !c.startsWith("plat_")) {
            p.edit().putString("root_teacher_code", c).apply()
            return c
        }
        return ""
    }

    // بيخلي كل شاشات المدرس تشتغل على المنصة دي
    fun activate(ctx: Context, p: Platform) {
        ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE).edit()
            .putString("teacher_code", p.code)
            .putString("teacher_join_code", p.joinCode)
            .putString("platform_name", if (p.isRoot) "" else p.title)
            .putString("platform_display", p.display)
            .apply()
    }

    fun loadAll(ctx: Context, db: FirebaseFirestore, root: String, cb: (List<Platform>, String?) -> Unit) {
        val prefs = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        val rootRef = db.collection("teachers").document(root)
        rootRef.get()
            .addOnSuccessListener { rd ->
                var jc = rd.getString("joinCode") ?: ""
                if (jc.isEmpty() && (prefs.getString("teacher_code", "") ?: "") == root) {
                    val pj = prefs.getString("teacher_join_code", "") ?: ""
                    if (pj.isNotEmpty()) {
                        jc = pj
                        rootRef.set(hashMapOf<String, Any>("joinCode" to pj), SetOptions.merge())
                    }
                }
                val rootP = Platform(
                    root, "المنصة الرئيسية",
                    rd.getString("name") ?: (prefs.getString("teacher_name", "") ?: ""),
                    (rd.getString("grade") ?: "").ifEmpty { FIRST }, jc, rd.getLong("studentsCount") ?: 0L, true
                )
                db.collection("teachers").whereEqualTo("parentCode", root).get()
                    .addOnSuccessListener { rs ->
                        val list = rs.documents.sortedBy { it.getLong("createdAt") ?: 0L }.map { d ->
                            Platform(
                                d.id, d.getString("platformName") ?: "منصة", d.getString("name") ?: "",
                                d.getString("grade") ?: "", d.getString("joinCode") ?: "",
                                d.getLong("studentsCount") ?: 0L, false
                            )
                        }
                        cb(listOf(rootP) + list, null)
                    }
                    .addOnFailureListener { cb(listOf(rootP), it.message ?: "تعذّر تحميل المنصات") }
            }
            .addOnFailureListener { cb(emptyList(), it.message ?: "تعذّر التحميل، تحقق من الإنترنت") }
    }

    fun create(
        ctx: Context, db: FirebaseFirestore, root: String, teacherName: String,
        platformName: String, grade: String, cb: (Boolean, String?) -> Unit
    ) {
        val prefs = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        val uid = AuthGate.uid()
        if (uid.isEmpty()) {
            cb(false, "مفيش تسجيل دخول")
            return
        }
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val code = "plat_" + (1..6).map { chars.random() }.joinToString("")
        val ref = db.collection("teachers").document(code)
        ref.get()
            .addOnSuccessListener { ex ->
                if (ex.exists()) {
                    cb(false, "حصل تعارض في الكود، جرّب تاني")
                    return@addOnSuccessListener
                }
                ref.set(
                    hashMapOf<String, Any>(
                        "id" to code,
                        "name" to "$teacherName · $platformName",
                        "platformName" to platformName,
                        "subject" to (prefs.getString("teacher_subject", "") ?: ""),
                        "phone" to (prefs.getString("teacher_phone", "") ?: ""),
                        "grade" to grade,
                        "isPlatform" to true,
                        "parentCode" to root,
                        "ownerUid" to uid,
                        "studentsCount" to 0L,
                        "createdAt" to System.currentTimeMillis()
                    )
                )
                    .addOnSuccessListener { cb(true, null) }
                    .addOnFailureListener { cb(false, it.message) }
            }
            .addOnFailureListener { cb(false, it.message) }
    }

    fun update(
        db: FirebaseFirestore, code: String, teacherName: String,
        platformName: String, grade: String, cb: (Boolean) -> Unit
    ) {
        db.collection("teachers").document(code).update(
            mapOf<String, Any>(
                "platformName" to platformName,
                "name" to "$teacherName · $platformName",
                "grade" to grade
            )
        )
            .addOnSuccessListener { cb(true) }
            .addOnFailureListener { cb(false) }
                fun setGrade(db: FirebaseFirestore, code: String, grade: String, cb: (Boolean) -> Unit) {
        db.collection("teachers").document(code).update("grade", grade)
            .addOnSuccessListener { cb(true) }
            .addOnFailureListener { cb(false) }
                }
    }
}
