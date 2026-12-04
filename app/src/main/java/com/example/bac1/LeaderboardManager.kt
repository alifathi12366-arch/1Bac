package com.example.bac1

import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object LeaderboardManager {

    private val cairoTz: TimeZone = TimeZone.getTimeZone("Africa/Cairo")

    fun getCurrentWeekKey(date: Date = Date()): String {
        val cal = Calendar.getInstance(cairoTz).apply {
            time = date
            firstDayOfWeek = Calendar.SATURDAY
            minimalDaysInFirstWeek = 1
        }
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun daysLeftUntilFriday(date: Date = Date()): Int {
        val cal = Calendar.getInstance(cairoTz).apply { time = date }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        return (Calendar.FRIDAY - dayOfWeek + 7) % 7
    }

    private fun collectionName(isPrep3: Boolean): String =
        if (isPrep3) "leaderboard_prep3" else "leaderboard"

    fun submitScore(
        studentId: String,
        studentName: String,
        points: Int,
        isPrep3: Boolean = false
    ) {
        val db = FirebaseFirestore.getInstance()
        val weekKey = getCurrentWeekKey()
        val docId = "$weekKey-$studentId"
        val docRef = db.collection(collectionName(isPrep3)).document(docId)

        docRef.get().addOnSuccessListener { snapshot ->
            val oldPoints = snapshot.getLong("points")?.toInt() ?: -1
            val oldTimestamp = snapshot.getLong("reachedAt")

            val reachedAt = if (points != oldPoints || oldTimestamp == null) {
                System.currentTimeMillis()
            } else {
                oldTimestamp
            }

            val data = hashMapOf(
                "studentId" to studentId,
                "studentName" to studentName,
                "points" to points,
                "week" to weekKey,
                "reachedAt" to reachedAt
            )

            docRef.set(data)
        }.addOnFailureListener {
            val data = hashMapOf(
                "studentId" to studentId,
                "studentName" to studentName,
                "points" to points,
                "week" to weekKey,
                "reachedAt" to System.currentTimeMillis()
            )
            docRef.set(data)
        }
    }

    fun getTopStudents(
        isPrep3: Boolean = false,
        onResult: (List<Pair<String, Int>>) -> Unit
    ) {
        val db = FirebaseFirestore.getInstance()
        val weekKey = getCurrentWeekKey()

        db.collection(collectionName(isPrep3))
            .whereEqualTo("week", weekKey)
            .orderBy("points", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .addOnSuccessListener { result ->
                val list = result.documents.mapNotNull { doc ->
                    val rawName = doc.getString("studentName") ?: return@mapNotNull null
                    val id = doc.getString("studentId") ?: ""
                    val name = "$rawName #$id"
                    val points = doc.getLong("points")?.toInt() ?: 0
                    val reachedAt = doc.getLong("reachedAt") ?: Long.MAX_VALUE
                    Triple(name, points, reachedAt)
                }
                val sorted = list.sortedWith(
                    compareByDescending<Triple<String, Int, Long>> { it.second }
                        .thenBy { it.third }
                ).take(10).map { Pair(it.first, it.second) }
                onResult(sorted)
            }
            .addOnFailureListener {
                onResult(emptyList())
            }
    }

    fun getHomeSummary(
        myKey: String,
        isPrep3: Boolean = false,
        onResult: (top: List<String>, myRank: Int, myPoints: Int) -> Unit
    ) {
        FirebaseFirestore.getInstance().collection(collectionName(isPrep3))
            .whereEqualTo("week", getCurrentWeekKey())
            .orderBy("points", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(100)
            .get()
            .addOnSuccessListener { result ->
                val rows = result.documents.mapNotNull { doc ->
                    val name = doc.getString("studentName") ?: return@mapNotNull null
                    val id = doc.getString("studentId") ?: ""
                    val pts = doc.getLong("points")?.toInt() ?: 0
                    val at = doc.getLong("reachedAt") ?: Long.MAX_VALUE
                    listOf(name, id, pts, at)
                }.sortedWith(
                    compareByDescending<List<Any>> { it[2] as Int }
                        .thenBy { it[3] as Long }
                )
                val top = rows.take(3).map { "${it[0]} #${it[1]} · ${it[2]} نقطة" }
                val idx = rows.indexOfFirst { it[1] == myKey }
                val pts = if (idx >= 0) rows[idx][2] as Int else 0
                onResult(top, if (idx >= 0) idx + 1 else -1, pts)
            }
            .addOnFailureListener { onResult(emptyList(), -1, 0) }
    }
}
