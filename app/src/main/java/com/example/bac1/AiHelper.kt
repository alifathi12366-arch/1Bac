package com.example.bac1

import android.content.Context
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AiHelper {

    const val DAILY_LIMIT = 20

    private const val EXTRACT_PROMPT =
        "اكتب كل النص الموجود في الصورة (درس من كتاب أو ملخص) زي ما هو من غير تعديل أو شرح. " +
        "لو فيه جداول أو معادلات اكتبها بشكل نصي مفهوم. لو مفيش نص اكتب كلمة: فارغ"

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    fun quotaLeft(ctx: Context): Int {
        val p = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        if (p.getString("ai_day", "") != today()) return DAILY_LIMIT
        return (DAILY_LIMIT - p.getInt("ai_count", 0)).coerceAtLeast(0)
    }

    fun useQuota(ctx: Context) {
        val p = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        val same = p.getString("ai_day", "") == today()
        p.edit()
            .putString("ai_day", today())
            .putInt("ai_count", (if (same) p.getInt("ai_count", 0) else 0) + 1)
            .apply()
    }

    class Lesson(val text: String, val failedImages: Int, val error: String?)

    // بيجمّع النص المكتوب + النص المقروء من الصور. لازم يتندهي من Thread
    fun lessonText(ctx: Context, typed: String, uris: List<Uri>, progress: (String) -> Unit): Lesson {
        val sb = StringBuilder(typed)
        var failed = 0
        var err: String? = null
        for ((i, u) in uris.withIndex()) {
            progress("⏳ بقرا الصورة ${i + 1} من ${uris.size}...")
            val b64 = ImageUtil.toBase64Jpeg(ctx, u)
            if (b64 == null) {
                failed++
                continue
            }
            val r = GeminiClient.askImage(EXTRACT_PROMPT, b64, "image/jpeg", false)
            if (r.text == null) {
                failed++
                err = r.error
                continue
            }
            sb.append("\n\n").append(r.text)
        }
        return Lesson(sb.toString().trim().take(14000), failed, err)
    }
}
