package com.example.bac1

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

object LeagueManager {

    private const val PREFS_LEAGUE = "bac1_league_prefs"
    private const val KEY_SEEN_QUESTIONS = "seen_league_questions"
    private const val KEY_CELEBRATED_WEEK = "celebrated_champion_week"
    private val DATE_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")

    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    private fun leagueDoc(weekKey: String, grade: String) =
        db.collection("weekly_leagues").document("${weekKey}_$grade")

    private fun participantsCol(weekKey: String, grade: String) =
        leagueDoc(weekKey, grade).collection("participants")

    private fun matchesCol(weekKey: String, grade: String) =
        leagueDoc(weekKey, grade).collection("matches")

    // ---------------- تسجيل الطالب في الدوري ----------------

    fun registerStudent(
        ctx: Context,
        studentId: String,
        studentName: String,
        grade: String,
        onResult: (ok: Boolean, message: String) -> Unit
    ) {
        if (studentId.isBlank()) {
            onResult(false, "تعذّر تحديد حساب الطالب")
            return
        }

        val now = System.currentTimeMillis()
        val targetWeek = if (LeagueTime.isRegistrationOpenForCurrentWeek(now)) {
            LeagueTime.currentWeekKey(now)
        } else {
            LeagueTime.nextWeekKey(now)
        }

        val standing = LeagueStanding(
            odId = studentId,
            studentName = studentName.ifBlank { "طالب" },
            grade = grade,
            weekKey = targetWeek
        )

        participantsCol(targetWeek, grade).document(studentId)
            .set(standing)
            .addOnSuccessListener {
                val msg = if (targetWeek == LeagueTime.currentWeekKey(now)) {
                    "تم انضمامك لدوري أبطال تعليمنا لهذا الأسبوع ✅"
                } else {
                    "باب الانضمام لدوري هذا الأسبوع مغلق؛ تم تسجيلك تلقائياً في دوري الأسبوع القادم ✅"
                }
                onResult(true, msg)
            }
            .addOnFailureListener { e ->
                onResult(false, "تعذّر التسجيل: ${e.message}")
            }
    }

    // ---------------- توليد جدول مباريات الأسبوع ----------------

    fun generateWeeklyScheduleIfNeeded(
        weekKey: String,
        grade: String,
        onDone: (generated: Boolean, error: String?) -> Unit
    ) {
        val matchesRef = matchesCol(weekKey, grade)
        matchesRef.limit(1).get()
            .addOnSuccessListener { existing ->
                if (!existing.isEmpty) {
                    onDone(false, null)
                    return@addOnSuccessListener
                }

                participantsCol(weekKey, grade).get()
                    .addOnSuccessListener { snap ->
                        val players = snap.documents.mapNotNull { it.toObject(LeagueStanding::class.java) }
                            .shuffled()

                        if (players.size < 2) {
                            onDone(false, "عدد المشاركين أقل من طالبين لتكوين مباريات")
                            return@addOnSuccessListener
                        }

                        val batch = db.batch()
                        val startBase = CalendarBaseHelper.nextSundayMorningMillis(weekKey)
                        val matchSpacingMs = 2 * 60 * 60 * 1000L // ساعتان بين كل جولة

                        val mutable = players.toMutableList()
                        var byePlayer: LeagueStanding? = null
                        if (mutable.size % 2 != 0) {
                            byePlayer = mutable.removeAt(mutable.lastIndex)
                        }

                        var slotIndex = 0
                        for (i in 0 until mutable.size step 2) {
                            val p1 = mutable[i]
                            val p2 = mutable[i + 1]
                            val rawStart = startBase + (slotIndex / 2) * matchSpacingMs
                            val startAt = CalendarBaseHelper.clampToAllowedWindow(rawStart)
                            val deadlineAt = startAt + LeagueTime.MATCH_DURATION_MS + LeagueTime.LATE_GRACE_MS
                            val docRef = matchesRef.document()

                            val match = LeagueMatch(
                                id = docRef.id,
                                weekKey = weekKey,
                                grade = grade,
                                roundNumber = (slotIndex / 2) + 1,
                                player1Id = p1.odId,
                                player1Name = p1.studentName,
                                player2Id = p2.odId,
                                player2Name = p2.studentName,
                                isBye = false,
                                scheduledStartMillis = startAt,
                                deadlineMillis = deadlineAt,
                                status = "PENDING"
                            )
                            batch.set(docRef, match)
                            slotIndex++
                        }

                        byePlayer?.let { bp ->
                            val docRef = matchesRef.document()
                            val byeMatch = LeagueMatch(
                                id = docRef.id,
                                weekKey = weekKey,
                                grade = grade,
                                roundNumber = 1,
                                player1Id = bp.odId,
                                player1Name = bp.studentName,
                                player2Id = "",
                                player2Name = "راحة (Bye)",
                                isBye = true,
                                scheduledStartMillis = startBase,
                                deadlineMillis = startBase + 7L * 24 * 60 * 60 * 1000L,
                                player1Score = 10,
                                player1DurationMs = 0L,
                                status = "FINISHED"
                            )
                            batch.set(docRef, byeMatch)
                        }

                        batch.commit()
                            .addOnSuccessListener { onDone(true, null) }
                            .addOnFailureListener { e -> onDone(false, e.message) }
                    }
                    .addOnFailureListener { e -> onDone(false, e.message) }
            }
            .addOnFailureListener { e -> onDone(false, e.message) }
    }

    // ---------------- سحب أسئلة الدوري من البنك المحلي و Firestore مع تعويض تلقائي ----------------

    fun fetchMatchQuestions(
        ctx: Context,
        count: Int = 10,
        onResult: (questions: List<LeagueQuestion>, error: String?) -> Unit
    ) {
        val prefs = ctx.getSharedPreferences(PREFS_LEAGUE, Context.MODE_PRIVATE)
        val seenSet = (prefs.getStringSet(KEY_SEEN_QUESTIONS, emptySet()) ?: emptySet()).toMutableSet()

        val studentEntries = QBankStore.getAllEntries(ctx)
        val studentQuestions = studentEntries.mapNotNull { entry ->
            val cleanText = entry.text.trim()
            val cleanOpts = entry.options.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanText.isEmpty() || cleanOpts.size < 2 || entry.correctIndex !in cleanOpts.indices) {
                null
            } else {
                LeagueQuestion(
                    id = entry.id.ifBlank { QBankStore.key(cleanText) },
                    text = cleanText,
                    options = cleanOpts.take(4),
                    correctIndex = entry.correctIndex,
                    subjectOrTag = entry.subject.ifBlank { "عام" }
                )
            }
        }

        fun finalizeSelection(pool: List<LeagueQuestion>) {
            val distinctPool = pool.distinctBy { it.text.trim().lowercase() }
            if (distinctPool.isEmpty()) {
                onResult(emptyList(), "لا توجد أسئلة كافية في بنك الأسئلة حالياً")
                return
            }

            var unseen = distinctPool.filterNot { seenSet.contains(it.id) }
            val targetSize = min(count, distinctPool.size)
            if (unseen.size < targetSize) {
                seenSet.clear()
                unseen = distinctPool
            }

            val picked = unseen.shuffled().take(targetSize)
            picked.forEach { seenSet.add(it.id) }
            prefs.edit().putStringSet(KEY_SEEN_QUESTIONS, seenSet.toList().takeLast(150).toSet()).apply()
            onResult(picked, null)
        }

        fun fetchDailyFallback(currentPool: List<LeagueQuestion>) {
            val collectionName = if (Grade.isPrep3(ctx)) "dailyChallenges_prep3" else "dailyChallenges"
            db.collection(collectionName).get()
                .addOnSuccessListener { snap ->
                    val dailyQs = mutableListOf<LeagueQuestion>()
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
                                options = opts.take(4),
                                correctIndex = cIdx,
                                explanation = exp,
                                correct = false,
                                chosen = ""
                            )

                            dailyQs.add(
                                LeagueQuestion(
                                    id = "${date}_${QBankStore.key(text)}",
                                    text = text,
                                    options = opts.take(4),
                                    correctIndex = cIdx,
                                    subjectOrTag = qSubject
                                )
                            )
                        }
                    }
                    finalizeSelection(currentPool + dailyQs)
                }
                .addOnFailureListener {
                    finalizeSelection(currentPool)
                }
        }

        if (studentQuestions.size >= count) {
            finalizeSelection(studentQuestions)
            return
        }

        db.collection("teacherBank")
            .limit(200)
            .get()
            .addOnSuccessListener { snap ->
                val bankQuestions = snap.documents.mapNotNull { doc ->
                    val text = (doc.getString("text") ?: "").trim()
                    val opts = (doc.get("options") as? List<*>)
                        ?.mapNotNull { (it as? String)?.trim() }
                        ?.filter { it.isNotEmpty() }
                        ?: emptyList()
                    val correct = (doc.getLong("correctIndex") ?: -1L).toInt()
                    if (text.isEmpty() || opts.size < 2 || correct !in opts.indices) {
                        null
                    } else {
                        LeagueQuestion(
                            id = "tb_${doc.id}",
                            text = text,
                            options = opts.take(4),
                            correctIndex = correct,
                            subjectOrTag = doc.getString("tag") ?: "عام"
                        )
                    }
                }

                val combined = studentQuestions + bankQuestions
                if (combined.size >= count) {
                    finalizeSelection(combined)
                } else {
                    fetchDailyFallback(combined)
                }
            }
            .addOnFailureListener {
                fetchDailyFallback(studentQuestions)
            }
    }

    // ---------------- تسجيل نتيجة المباراة وتطبيق قواعد التأخير والنقاط ----------------

    fun submitMatchResult(
        match: LeagueMatch,
        studentId: String,
        correctAnswers: Int,
        durationMs: Long,
        onDone: (ok: Boolean, message: String) -> Unit
    ) {
        val now = System.currentTimeMillis()
        val isLate = match.scheduledStartMillis > 0L &&
            (now - match.scheduledStartMillis) > (LeagueTime.MATCH_DURATION_MS + LeagueTime.LATE_GRACE_MS)

        val safeScore = if (isLate) 0 else correctAnswers.coerceIn(0, 10)
        val safeDuration = durationMs.coerceAtLeast(0L)

        val isP1 = studentId == match.player1Id
        val isP2 = studentId == match.player2Id
        if (!isP1 && !isP2) {
            onDone(false, "أنت لست طرفاً في هذه المباراة")
            return
        }

        val matchRef = matchesCol(match.weekKey, match.grade).document(match.id)

        db.runTransaction { tx ->
            val current = tx.get(matchRef).toObject(LeagueMatch::class.java) ?: match

            val p1Score = if (isP1) safeScore else current.player1Score
            val p2Score = if (isP2) safeScore else current.player2Score
            val p1Dur = if (isP1) safeDuration else current.player1DurationMs
            val p2Dur = if (isP2) safeDuration else current.player2DurationMs
            val p1Late = if (isP1) isLate else current.player1Late
            val p2Late = if (isP2) isLate else current.player2Late

            val newStatus = if (p1Score != null && p2Score != null) "FINISHED" else "IN_PROGRESS"

            tx.update(
                matchRef,
                mapOf(
                    "player1Score" to p1Score,
                    "player2Score" to p2Score,
                    "player1DurationMs" to p1Dur,
                    "player2DurationMs" to p2Dur,
                    "player1Late" to p1Late,
                    "player2Late" to p2Late,
                    "status" to newStatus
                )
            )
            newStatus
        }.addOnSuccessListener { status ->
            if (status == "FINISHED") {
                recalculateWeekStandings(match.weekKey, match.grade) {
                    val note = if (isLate) " (تم تسجيلك متأخراً بعد المهلة فلم تُحتسب نقاط للمتأخر)" else ""
                    onDone(true, "تم إنهاء المباراة بنجاح$note")
                }
            } else {
                val note = if (isLate) " (تم تسجيلك متأخراً بعد المهلة فلم تُحتسب نقاط للمتأخر)" else ""
                onDone(true, "تم حفظ نتيجتك؛ بانتظار لعب المنافس$note")
            }
        }.addOnFailureListener { e ->
            onDone(false, "تعذّر حفظ النتيجة: ${e.message}")
        }
    }

    // ---------------- حساب النقاط والترتيب وحسم التعادل ----------------

    fun recalculateWeekStandings(
        weekKey: String,
        grade: String,
        onComplete: () -> Unit = {}
    ) {
        participantsCol(weekKey, grade).get().addOnSuccessListener { pSnap ->
            val standingsMap = mutableMapOf<String, LeagueStanding>()
            for (doc in pSnap.documents) {
                doc.toObject(LeagueStanding::class.java)?.let {
                    standingsMap[it.odId] = it.copy(
                        points = 0,
                        wins = 0,
                        draws = 0,
                        losses = 0,
                        totalCorrectAnswers = 0,
                        totalDurationMs = 0L,
                        isChampion = false
                    )
                }
            }

            matchesCol(weekKey, grade).get().addOnSuccessListener { mSnap ->
                for (doc in mSnap.documents) {
                    val m = doc.toObject(LeagueMatch::class.java) ?: continue
                    if (m.status != "FINISHED") continue

                    val p1 = standingsMap[m.player1Id]
                    val p2 = standingsMap[m.player2Id]

                    if (m.isBye && p1 != null) {
                        standingsMap[m.player1Id] = p1.copy(
                            points = p1.points + 3,
                            wins = p1.wins + 1,
                            totalCorrectAnswers = p1.totalCorrectAnswers + 10
                        )
                        continue
                    }

                    val s1 = m.player1Score ?: 0
                    val s2 = m.player2Score ?: 0
                    val d1 = m.player1DurationMs ?: 0L
                    val d2 = m.player2DurationMs ?: 0L

                    val (pts1, w1, dr1, l1) = when {
                        s1 > s2 -> Quad(3, 1, 0, 0)
                        s1 < s2 -> Quad(0, 0, 0, 1)
                        else -> Quad(1, 0, 1, 0)
                    }
                    val (pts2, w2, dr2, l2) = when {
                        s2 > s1 -> Quad(3, 1, 0, 0)
                        s2 < s1 -> Quad(0, 0, 0, 1)
                        else -> Quad(1, 0, 1, 0)
                    }

                    if (p1 != null) {
                        standingsMap[m.player1Id] = p1.copy(
                            points = p1.points + pts1,
                            wins = p1.wins + w1,
                            draws = p1.draws + dr1,
                            losses = p1.losses + l1,
                            totalCorrectAnswers = p1.totalCorrectAnswers + s1,
                            totalDurationMs = p1.totalDurationMs + d1
                        )
                    }
                    if (p2 != null) {
                        standingsMap[m.player2Id] = p2.copy(
                            points = p2.points + pts2,
                            wins = p2.wins + w2,
                            draws = p2.draws + dr2,
                            losses = p2.losses + l2,
                            totalCorrectAnswers = p2.totalCorrectAnswers + s2,
                            totalDurationMs = p2.totalDurationMs + d2
                        )
                    }
                }

                val sorted = standingsMap.values.sortedWith(
                    compareByDescending<LeagueStanding> { it.points }
                        .thenByDescending { it.totalCorrectAnswers }
                        .thenBy { if (it.totalDurationMs > 0L) it.totalDurationMs else Long.MAX_VALUE }
                )

                val championId = sorted.firstOrNull()?.odId
                val batch = db.batch()
                sorted.forEach { st ->
                    val updated = st.copy(isChampion = st.odId == championId)
                    batch.set(participantsCol(weekKey, grade).document(st.odId), updated)
                }
                batch.commit().addOnCompleteListener { onComplete() }
            }
        }
    }

    // ---------------- تكريم البطل يوم الجمعة ----------------

    fun shouldShowFridayChampionCelebration(
        ctx: Context,
        standing: LeagueStanding,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!LeagueTime.isFridayChampionDay(nowMillis) || !standing.isChampion) return false
        val prefs = ctx.getSharedPreferences(PREFS_LEAGUE, Context.MODE_PRIVATE)
        val alreadyShownWeek = prefs.getString(KEY_CELEBRATED_WEEK, "") ?: ""
        return alreadyShownWeek != standing.weekKey
    }

    fun markFridayChampionCelebrated(ctx: Context, weekKey: String) {
        ctx.getSharedPreferences(PREFS_LEAGUE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CELEBRATED_WEEK, weekKey)
            .apply()
    }

    private data class Quad(val a: Int, val b: Int, val c: Int, val d: Int)

    private object CalendarBaseHelper {
        private const val START_HOUR = 8
        private const val END_HOUR = 22

        fun clampToAllowedWindow(candidateMillis: Long): Long {
            val cal = Calendar.getInstance(Locale("ar", "EG")).apply {
                timeInMillis = candidateMillis
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val minute = cal.get(Calendar.MINUTE)

            when {
                hour < START_HOUR -> {
                    cal.set(Calendar.HOUR_OF_DAY, START_HOUR)
                    cal.set(Calendar.MINUTE, 0)
                }
                hour > END_HOUR || (hour == END_HOUR && minute > 0) -> {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    cal.set(Calendar.HOUR_OF_DAY, START_HOUR)
                    cal.set(Calendar.MINUTE, 0)
                }
            }
            return cal.timeInMillis
        }

        fun nextSundayMorningMillis(weekKey: String): Long {
            val cal = Calendar.getInstance(Locale("ar", "EG")).apply {
                firstDayOfWeek = Calendar.SUNDAY
                set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                set(Calendar.HOUR_OF_DAY, START_HOUR)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val base = cal.timeInMillis
            val now = System.currentTimeMillis()
            return if (base >= now) base else clampToAllowedWindow(now)
        }
    }
}
