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
    private val DATE_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")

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

    private fun normalizeSubject(raw: String): String {
        return raw.trim()
            .replace(Regex("\\s+"), " ")
            .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .lowercase()
    }

    private fun findSubjectEntries(
        grouped: Map<String, List<QBankStore.BankEntry>>,
        subject: String
    ): List<QBankStore.BankEntry> {
        val target = normalizeSubject(subject)
        if (target.isEmpty() || target == normalizeSubject("عشوائي")) {
            return grouped.values.flatten()
        }

        val exact = grouped.entries.firstOrNull { normalizeSubject(it.key) == target }
        if (exact != null && exact.value.isNotEmpty()) return exact.value

        val containsMatch = grouped.entries.firstOrNull {
            val k = normalizeSubject(it.key)
            k.isNotEmpty() && (k.contains(target) || target.contains(k))
        }
        return containsMatch?.value ?: emptyList()
    }

    fun availableBankCount(ctx: Context, subject: String): Int {
        val grouped = QBankStore.groupedBySubject(ctx)
        if (grouped.isEmpty()) return 0
        val pool = findSubjectEntries(grouped, subject)
        return pool.count { it.text.isNotBlank() && it.options.size >= 2 && it.correctIndex in it.options.indices }
    }

    fun pickBankQuestions(
        ctx: Context,
        subject: String,
        requestedCount: Int
    ): List<HashMap<String, Any>> {
        val grouped = QBankStore.groupedBySubject(ctx)
        if (grouped.isEmpty()) return emptyList()

        val pool = findSubjectEntries(grouped, subject)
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

    private fun fetchQuestionsFromFirestore(
        ctx: Context,
        subject: String,
        requestedCount: Int,
        onDone: (List<HashMap<String, Any>>) -> Unit
    ) {
        val isPrep3 = Grade.isPrep3(ctx)
        val collectionName = if (isPrep3) "dailyChallenges_prep3" else "dailyChallenges"
        val isRandom = subject.trim().isEmpty() || normalizeSubject(subject) == normalizeSubject("عشوائي")
        val targetNorm = normalizeSubject(subject)

        db().collection(collectionName).get()
            .addOnSuccessListener { snap ->
                val matched = mutableListOf<HashMap<String, Any>>()
                val fallbackAll = mutableListOf<HashMap<String, Any>>()

                for (d in snap.documents) {
                    val date = d.id
                    if (!DATE_REGEX.matches(date)) continue

                    val docSubject = (d.getString("subject") ?: "").trim().ifEmpty { "عام" }
                    val rawList = d.get("questions") as? List<*> ?: continue

                    for (item in rawList) {
                        val m = item as? Map<*, *> ?: continue
                        val qSubject = ((m["subject"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: docSubject)
                        val text = (m["text"] as? String)?.trim().orEmpty()
                        val opts = (m["options"] as? List<*>)
                            ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                            ?: emptyList()
                        val cIdx = (m["correctIndex"] as? Number)?.toInt() ?: -1
                        if (text.isBlank() || opts.size < 2 || cIdx !in opts.indices) continue
                        val exp = (m["explanation"] as? String)?.trim().orEmpty()

                        QBankStore.saveFullQuestion(
                            ctx = ctx,
                            date = date,
                            subject = qSubject,
                            text = text,
                            options = opts,
                            correctIndex = cIdx,
                            explanation = exp,
                            correct = false,
                            chosen = ""
                        )

                        val qMap = hashMapOf<String, Any>(
                            "text" to text,
                            "options" to opts,
                            "correctIndex" to cIdx,
                            "explanation" to exp,
                            "subject" to qSubject
                        )
                        fallbackAll.add(qMap)

                        val qNorm = normalizeSubject(qSubject)
                        val matchSubject = isRandom ||
                            qNorm == targetNorm ||
                            (qNorm.isNotEmpty() && targetNorm.isNotEmpty() && (qNorm.contains(targetNorm) || targetNorm.contains(qNorm)))
                        if (matchSubject) {
                            matched.add(qMap)
                        }
                    }
                }

                val combined = (matched.shuffled() + fallbackAll.shuffled())
                    .distinctBy { (it["text"] as? String)?.trim().orEmpty() }

                if (combined.isEmpty()) {
                    onDone(emptyList())
                } else {
                    val limit = requestedCount.coerceIn(1, combined.size)
                    onDone(combined.take(limit))
                }
            }
            .addOnFailureListener {
                onDone(emptyList())
            }
    }

    private fun resolveRoomQuestions(
        ctx: Context,
        subject: String,
        count: Int,
        onReady: (List<HashMap<String, Any>>) -> Unit
    ) {
        val local = pickBankQuestions(ctx, subject, count)
        if (local.size >= count || (local.isNotEmpty() && count == 1)) {
            onReady(local)
            return
        }
        fetchQuestionsFromFirestore(ctx, subject, count) { remote ->
            if (remote.isNotEmpty()) {
                val merged = (local + remote)
                    .distinctBy { (it["text"] as? String)?.trim().orEmpty() }
                onReady(merged.take(count.coerceAtLeast(1)))
            } else {
                val anyLocal = QBankStore.getAllEntries(ctx)
                    .filter { it.text.isNotBlank() && it.options.size >= 2 && it.correctIndex in it.options.indices }
                    .shuffled()
                    .take(count.coerceAtLeast(1))
                    .map { entry ->
                        hashMapOf<String, Any>(
                            "text" to entry.text,
                            "options" to entry.options,
                            "correctIndex" to entry.correctIndex,
                            "explanation" to entry.explanation,
                            "subject" to entry.subject
                        )
                    }
                onReady(anyLocal)
            }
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

    fun createSpeed60Room(
        ctx: Context,
        studentId: String,
        studentName: String,
        subject: String,
        count: Int,
        onResult: (code: String?, error: String?) -> Unit
    ) {
        resolveRoomQuestions(ctx, subject, count) { qs ->
            if (qs.isEmpty()) {
                onResult(null, "لا توجد أسئلة كافية في بنك الأسئلة للمادة ($subject)")
                return@resolveRoomQuestions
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
    }

    fun createGeniusRoom(
        ctx: Context,
        studentId: String,
        studentName: String,
        subject: String,
        count: Int,
        onResult: (code: String?, error: String?) -> Unit
    ) {
        resolveRoomQuestions(ctx, subject, count) { qs ->
            if (qs.isEmpty()) {
                onResult(null, "لا توجد أسئلة كافية في بنك الأسئلة للمادة ($subject)")
                return@resolveRoomQuestions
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
