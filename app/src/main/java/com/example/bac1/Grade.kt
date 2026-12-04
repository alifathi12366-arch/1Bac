package com.example.bac1

import android.content.Context

object Grade {

    /**
     * يحدد هل الطالب الحالي في الصف الثالث الإعدادي أم لا بناءً على student_grade المحفوظ
     */
    fun isPrep3(ctx: Context): Boolean {
        val g = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
            .getString("student_grade", "") ?: ""
        return isPrep3String(g)
    }

    fun isPrep3String(grade: String): Boolean {
        val clean = grade.replace("ـ", "").trim()
        if (clean.isEmpty()) return false
        return clean.contains("الثالث الإعدادي") ||
            clean.contains("الثالث الاعدادي") ||
            clean.contains("تالتة إعدادي") ||
            clean.contains("تالته اعدادي") ||
            clean.contains("ثالثة إعدادي") ||
            clean.contains("ثالثه اعدادي") ||
            clean.contains("3 إعدادي") ||
            clean.contains("3 اعدادي")
    }

    /**
     * يختار أسماء المجموعات أو الفصول المناسبة حسب السنة الدراسية
     */
    fun groupsForCurrentGrade(ctx: Context): List<String> {
        return if (isPrep3(ctx)) {
            listOf("مجموعة 1 - 3 إعدادي", "مجموعة 2 - 3 إعدادي", "مجموعة 3 - 3 إعدادي")
        } else {
            listOf("مجموعة 1 - 1 ثانوي", "مجموعة 2 - 1 ثانوي", "مجموعة 3 - 1 ثانوي")
        }
    }

    /**
     * اسم مجموعة المسابقة الشهرية في Firestore لفصل تالتة إعدادي عن أولى ثانوي
     */
    fun leaderboardCollection(ctx: Context): String {
        return if (isPrep3(ctx)) "leaderboard_prep3" else "leaderboard"
    }

    fun dailyChallengesCollection(ctx: Context): String {
        return if (isPrep3(ctx)) "dailyChallenges_prep3" else "dailyChallenges"
    }
}
