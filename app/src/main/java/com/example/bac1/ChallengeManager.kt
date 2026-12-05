package com.example.bac1

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Transaction

object ChallengeManager {

    const val START_POINTS = 3
    const val MAX_PLAYERS = 10
    const val TIMER_SECONDS = 25
    const val SPEED_60_SECONDS = 60
    private const val ROOM_MILLIS = 24L * 60 * 60 * 1000

    val FIRST_SEC_SUBJECTS = listOf(
        "اللغة العربية",
        "اللغة الإنجليزية",
        "الرياضيات",
        "التاريخ",
        "الفلسفة والمنطق",
        "العلوم المتكاملة",
        "عشوائي"
    )

    private fun db() = FirebaseFirestore.getInstance()

    private fun randomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..5).map { chars.random() }.joinToString("")
    }

    private fun fail(msg: String): Nothing =
        throw FirebaseFirestoreException(msg, FirebaseFirestoreException.Code.ABORTED)

    fun availableBankCount(ctx: Context, subject: String): Int {
        val grouped = QBankStore.groupedBySubject(ctx)
        if (grouped.isEmpty()) return 0
        return if (subject == "عشوائي" || subject.isBlank()) {
            grouped.values.sumOf { it.size }
        } else {
            val matched = grouped.entries.firstOrNull { it.key.equals(subject.trim(), ignoreCase = true) }
            matched?.value?.size ?: 0
        }
    }

    fun pickBankQuestions(
        ctx: Context,
        subject: String,
        requestedCount: Int
    ): List<HashMap<String, Any>> {
        val grouped = QBankStore.groupedBySubject(ctx)
        if (grouped.isEmpty()) return emptyList()

        val pool: List<QBankStore.BankEntry> = if (subject == "عشوائي" || subject.isBlank()) {
            grouped.values.flatten()
        } else {
            val matched = grouped.entries.firstOrNull { it.key.equals(subject.trim(), ignoreCase = true) }
            matched?.value ?: emptyList()
        }

        val valid = pool.filter { it.text.isNotBlank() && it.options.size >= 2 && it.correctIndex in it.options.indices }
        if (valid.isEmpty()) return emptyList()

        val limit = requestedCount.coerceIn(1, valid.size)
        return valid.shuffled().take(limit).map { entry ->
            hashMapOf<String, Any>(
                "text" to entry.text,
                "options" to entry.options,
                "correctIndex" to entry.correctIndex,
                "explanation" to entry.explanation,
                "subject" to entry.subject
            )
        }
    }

    fun getBalance(studentId: String, onResult: (Int) -> Unit) {
        val ref = db().collection("challengeWallets").document(studentId)
        ref.get().addOnSuccessListener { d ->
            if (d.exists()) {
                onResult((d.getLong("points") ?: 0L).toInt())
            } else {
                ref.set(hashMapOf("points" to START_POINTS))
                onResult(START_POINTS)
            }
        }.addOnFailureListener { onResult(-1) }
    }

    // إنشاء غرفة مجانية بدون خصم نقاط، مع اختيار المادة وعدد الأسئلة للعبة تحدي الـ 60 ثانية
    fun createSpeed60Room(
        ctx: Context,
        studentId: String,
        studentName: String,
        subject: String,
        count: Int,
        onResult: (code: String?, error: String?) -> Unit
    ) {
        val qs = pickBankQuestions(ctx, subject, count)
        if (qs.isEmpty()) {
            onResult(null, "لا توجد أسئلة كافية في بنك الأسئلة للمادة ($subject)")
            return
        }

        fun attempt(left: Int) {
            val code = randomCode()
            val roomRef = db().collection("rooms").document(code)
            db().runTransaction(Transaction.Function<String> { tx ->
                val room = tx.get(roomRef)
                if (room.exists()) fail("collision")
                val now = System.currentTimeMillis()
                tx.set(
                    roomRef,
                    hashMapOf(
                        "code" to code,
                        "ownerId" to studentId,
                        "ownerName" to studentName,
                        "gameType" to "speed_60",
                        "subject" to subject,
                        "createdAt" to now,
                        "expiresAt" to now + ROOM_MILLIS,
                        "maxPlayers" to MAX_PLAYERS,
                        "timerSeconds" to SPEED_60_SECONDS,
                        "questionCount" to qs.size,
                        "questions" to qs,
                        "players" to listOf(hashMapOf("id" to studentId, "name" to studentName)),
                        "playerIds" to listOf(studentId)
                    )
                )
                code
            }).addOnSuccessListener { onResult(code, null) }
                .addOnFailureListener { e ->
                    val m = e.message ?: ""
                    if (m.contains("collision") && left > 0) attempt(left - 1)
                    else onResult(null, "تعذّر إنشاء الغرفة، تحقق من الإنترنت")
                }
        }
        attempt(3)
    }
        fun createGeniusRoom(
        ctx: Context,
        studentId: String,
        studentName: String,
        subject: String,
        count: Int,
        onResult: (code: String?, error: String?) -> Unit
    ) {
        val qs = pickBankQuestions(ctx, subject, count)
        if (qs.isEmpty()) {
            onResult(null, "لا توجد أسئلة كافية في بنك الأسئلة للمادة ($subject)")
            return
        }

        fun attempt(left: Int) {
            val code = randomCode()
            val roomRef = db().collection("rooms").document(code)
            db().runTransaction(Transaction.Function<String> { tx ->
                val room = tx.get(roomRef)
                if (room.exists()) fail("collision")
                val now = System.currentTimeMillis()
                tx.set(
                    roomRef,
                    hashMapOf(
                        "code" to code,
                        "ownerId" to studentId,
                        "ownerName" to studentName,
                        "gameType" to "genius",
                        "subject" to subject,
                        "createdAt" to now,
                        "expiresAt" to now + ROOM_MILLIS,
                        "maxPlayers" to MAX_PLAYERS,
                        "timerSeconds" to 3,
                        "questionCount" to qs.size,
                        "questions" to qs,
                        "players" to listOf(hashMapOf("id" to studentId, "name" to studentName)),
                        "playerIds" to listOf(studentId),
                        "geniusIndex" to 0,
                        "buzzerId" to "",
                        "buzzerName" to "",
                        "buzzerAtMs" to 0L,
                        "triedIds" to emptyList<String>(),
                        "revealColor" to "",
                        "revealOptIndex" to -1,
                        "geniusFinished" to false
                    )
                )
                code
            }).addOnSuccessListener { onResult(code, null) }
                .addOnFailureListener { e ->
                    val m = e.message ?: ""
                    if (m.contains("collision") && left > 0) attempt(left - 1)
                    else onResult(null, "تعذّر إنشاء الغرفة، تحقق من الإنترنت")
                }
        }
        attempt(3)
        }
        

    fun joinRoom(
        code: String, studentId: String, studentName: String,
        onResult: (ok: Boolean, message: String) -> Unit
    ) {
        val roomRef = db().collection("rooms").document(code)
        db().runTransaction(Transaction.Function<Unit> { tx ->
            val r = tx.get(roomRef)
            if (!r.exists()) fail("not_found")
            val expires = r.getLong("expiresAt") ?: 0L
            if (System.currentTimeMillis() > expires) fail("expired")
            val ids = (r.get("playerIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            if (ids.contains(studentId)) return@Function
            val max = (r.getLong("maxPlayers") ?: MAX_PLAYERS.toLong()).toInt()
            if (ids.size >= max) fail("full")
            tx.update(
                roomRef,
                "players", FieldValue.arrayUnion(hashMapOf("id" to studentId, "name" to studentName)),
                "playerIds", FieldValue.arrayUnion(studentId)
            )
        }).addOnSuccessListener { onResult(true, "تم الدخول إلى الغرفة ✅") }
            .addOnFailureListener { e ->
                val m = e.message ?: ""
                onResult(false, when {
                    m.contains("not_found") -> "الكود غير صحيح"
                    m.contains("expired") -> "انتهت صلاحية هذه الغرفة"
                    m.contains("full") -> "الغرفة ممتلئة"
                    else -> "تعذّر الدخول، تحقق من الإنترنت"
                })
            }
    }

    fun myRooms(studentId: String, onResult: (List<DocumentSnapshot>) -> Unit) {
        db().collection("rooms").whereArrayContains("playerIds", studentId).get()
            .addOnSuccessListener { res ->
                val now = System.currentTimeMillis()
                onResult(
                    res.documents
                        .filter { (it.getLong("expiresAt") ?: 0L) > now }
                        .sortedByDescending { it.getLong("createdAt") ?: 0L }
                )
            }
            .addOnFailureListener { onResult(emptyList()) }
    }
}
