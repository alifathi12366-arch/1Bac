package com.example.bac1

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class LeagueQuestion(
    val id: String = "",
    val text: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val subjectOrTag: String = ""
)

data class LeagueMatch(
    val id: String = "",
    val weekKey: String = "",
    val grade: String = "",
    val roundNumber: Int = 1,
    val player1Id: String = "",
    val player1Name: String = "",
    val player2Id: String = "",
    val player2Name: String = "",
    val isBye: Boolean = false,
    val scheduledStartMillis: Long = 0L,
    val deadlineMillis: Long = 0L,
    val player1Score: Int? = null,
    val player2Score: Int? = null,
    val player1DurationMs: Long? = null,
    val player2DurationMs: Long? = null,
    val player1Late: Boolean = false,
    val player2Late: Boolean = false,
    val status: String = "PENDING" // PENDING, IN_PROGRESS, FINISHED, TIEBREAKER_NEEDED
)

data class LeagueStanding(
    val odId: String = "",
    val studentName: String = "",
    val grade: String = "",
    val weekKey: String = "",
    val points: Int = 0,
    val wins: Int = 0,
    val draws: Int = 0,
    val losses: Int = 0,
    val totalCorrectAnswers: Int = 0,
    val totalDurationMs: Long = 0L,
    val tiebreakerScore: Int? = null,
    val tiebreakerDurationMs: Long? = null,
    val isChampion: Boolean = false
)

object LeagueTime {
    const val MATCH_DURATION_MS = 15 * 60 * 1000L       // 15 دقيقة للمباراة
    const val LATE_GRACE_MS = 15 * 60 * 1000L          // مهلة تأخير 15 دقيقة

    private val egLocale = Locale("ar", "EG")

    private fun weekCalendar(nowMillis: Long, weekOffset: Int = 0): Calendar {
        return Calendar.getInstance(egLocale).apply {
            timeInMillis = nowMillis
            firstDayOfWeek = Calendar.SUNDAY
            // لو اليوم هو السبت (نهاية الأسبوع المنتهي)، نعتبره نهاية الأسبوع الحالي الذي يبدأ الأحد السابق
            if (get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY) {
                add(Calendar.DAY_OF_YEAR, -6)
            }
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            add(Calendar.WEEK_OF_YEAR, weekOffset)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun currentWeekKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = weekCalendar(nowMillis, 0)
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return "$year-W${week.toString().padStart(2, '0')}"
    }

    fun nextWeekKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = weekCalendar(nowMillis, 1)
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return "$year-W${week.toString().padStart(2, '0')}"
    }

    /**
     * التسجيل في دوري الأسبوع الحالي متاح حتى نهاية يوم السبت (23:59:59).
     * من بداية يوم الأحد فما بعد يُعتبر تسجيل للأسبوع القادم.
     */
    fun isRegistrationOpenForCurrentWeek(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(egLocale).apply {
            timeInMillis = nowMillis
        }
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY
    }

    fun isFridayChampionDay(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(egLocale).apply {
            timeInMillis = nowMillis
        }
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
    }

    fun formatMatchTime(millis: Long): String {
        if (millis <= 0L) return "غير محدد"
        val fmt = SimpleDateFormat("EEE d MMM - hh:mm a", egLocale)
        return fmt.format(Date(millis))
    }
}
