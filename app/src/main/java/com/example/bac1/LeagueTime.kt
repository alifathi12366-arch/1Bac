package com.example.bac1

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object LeagueTime {

    const val MATCH_DURATION_MS: Long = 15L * 60L * 1000L // 15 دقيقة للمباراة
    const val LATE_GRACE_MS: Long = 15L * 60L * 1000L    // مهلة تأخير 15 دقيقة

    private val egLocale: Locale = Locale("ar", "EG")

    private fun weekStartCalendar(nowMillis: Long, weekOffset: Int = 0): Calendar {
        return Calendar.getInstance(egLocale).apply {
            timeInMillis = nowMillis
            firstDayOfWeek = Calendar.SUNDAY
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            add(Calendar.WEEK_OF_YEAR, weekOffset)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun currentWeekKey(nowMillis: Long = System.currentTimeMillis()): String {
        val start = weekStartCalendar(nowMillis, 0)
        val fmt = SimpleDateFormat("yyyy-'W'ww", Locale.US)
        return fmt.format(Date(start.timeInMillis))
    }

    fun nextWeekKey(nowMillis: Long = System.currentTimeMillis()): String {
        val nextStart = weekStartCalendar(nowMillis, 1)
        val fmt = SimpleDateFormat("yyyy-'W'ww", Locale.US)
        return fmt.format(Date(nextStart.timeInMillis))
    }

    /**
     * التسجيل في دوري الأسبوع الحالي متاح حتى نهاية يوم السبت (23:59:59.999).
     * من بداية يوم الأحد فما بعد يُعتبر تسجيل للأسبوع القادم.
     */
    fun isRegistrationOpenForCurrentWeek(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(egLocale).apply {
            timeInMillis = nowMillis
            firstDayOfWeek = Calendar.SUNDAY
        }
        val saturdayEnd = Calendar.getInstance(egLocale).apply {
            timeInMillis = nowMillis
            firstDayOfWeek = Calendar.SUNDAY
            set(Calendar.DAY_OF_WEEK, Calendar.SATURDAY)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis <= saturdayEnd.timeInMillis && cal.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY
    }

    fun isFridayChampionDay(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(egLocale).apply { timeInMillis = nowMillis }
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
    }

    fun formatMatchTime(millis: Long): String {
        if (millis <= 0L) return "يُحدد قريباً (8:00 ص - 10:00 م)"
        val fmt = SimpleDateFormat("EEEE d MMM • h:mm a", egLocale)
        return fmt.format(Date(millis))
    }
}
