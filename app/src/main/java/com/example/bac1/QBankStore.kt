package com.example.bac1

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object QBankStore {
    private const val PREFS = "bac1_qbank"
    private const val ITEMS_KEY = "qbank_items_v1"
    private const val DAILY_CACHE_PREFIX = "daily_qs_"

    data class BankEntry(
        val id: String,
        val date: String,
        val subject: String,
        val text: String,
        val options: List<String>,
        val correctIndex: Int,
        val explanation: String,
        val correct: Boolean,
        val chosen: String
    )

    data class CachedDailyQuestion(
        val subject: String,
        val text: String,
        val options: List<String>,
        val correctIndex: Int,
        val explanation: String
    )

    fun key(text: String): String = text.trim().hashCode().toString()

    // حفظ نسخة من أسئلة يوم معين (بدون إظهار الإجابات للطالب قبل الحل) عشان لو عدى اليوم تتحفظ تلقائي
    fun cacheDailyQuestions(
        ctx: Context,
        date: String,
        questions: List<CachedDailyQuestion>
    ) {
        if (date.isBlank() || questions.isEmpty()) return
        val arr = JSONArray()
        questions.forEach { q ->
            if (q.text.isNotBlank()) {
                arr.put(
                    JSONObject().apply {
                        put("subject", q.subject.trim().ifEmpty { "عام" })
                        put("text", q.text.trim())
                        put("options", JSONArray(q.options))
                        put("correctIndex", q.correctIndex)
                        put("explanation", q.explanation)
                    }
                )
            }
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("$DAILY_CACHE_PREFIX$date", arr.toString())
            .apply()
    }

    // أرشفة أي يوم سابق عن تاريخ اليوم الحالي تلقائياً في بنك الأسئلة لو لم يكن محفوظاً
    fun archivePreviousDays(ctx: Context, todayDate: String) {
        if (todayDate.isBlank()) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val allEntries = p.all

        val cachedDates = allEntries.keys
            .filter { it.startsWith(DAILY_CACHE_PREFIX) }
            .map { it.removePrefix(DAILY_CACHE_PREFIX) }
            .filter { it.isNotBlank() && it != todayDate }

        if (cachedDates.isEmpty()) return

        val itemsArr = loadJsonArray(p.getString(ITEMS_KEY, "[]"))
        val existingIds = mutableSetOf<String>()
        for (i in 0 until itemsArr.length()) {
            val cur = itemsArr.optJSONObject(i) ?: continue
            val id = cur.optString("id")
            if (id.isNotBlank()) existingIds.add(id)
        }

        var modified = false
        for (day in cachedDates) {
            val rawDayQs = p.getString("$DAILY_CACHE_PREFIX$day", "[]") ?: "[]"
            val dayArr = loadJsonArray(rawDayQs)
            val dayResults = load(ctx, day)

            for (i in 0 until dayArr.length()) {
                val qObj = dayArr.optJSONObject(i) ?: continue
                val text = qObj.optString("text").trim()
                if (text.isEmpty()) continue

                val itemId = "${day}_${key(text)}"
                if (itemId in existingIds) continue

                val optsJson = qObj.optJSONArray("options") ?: JSONArray()
                val opts = (0 until optsJson.length()).mapNotNull { idx ->
                    optsJson.optString(idx).trim().takeIf { it.isNotEmpty() }
                }
                val qKey = key(text)
                val resPair = dayResults[qKey]

                itemsArr.put(
                    JSONObject().apply {
                        put("id", itemId)
                        put("date", day)
                        put("subject", qObj.optString("subject").trim().ifEmpty { "عام" })
                        put("text", text)
                        put("options", JSONArray(opts))
                        put("correctIndex", qObj.optInt("correctIndex", 0))
                        put("explanation", qObj.optString("explanation"))
                        put("correct", resPair?.first ?: false)
                        put("chosen", resPair?.second ?: "")
                    }
                )
                existingIds.add(itemId)
                modified = true
            }

            // مسح كاش اليوم القديم بعد أرشفته لتوفير المساحة
            p.edit().remove("$DAILY_CACHE_PREFIX$day").apply()
        }

        if (modified) {
            p.edit().putString(ITEMS_KEY, itemsArr.toString()).apply()
        }
    }

    // الدالة القديمة: تحفظ النتيجة لليوم وتحدّث السجل التفصيلي أيضاً لو السؤال موجود
    fun save(ctx: Context, date: String, text: String, correct: Boolean, chosen: String) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = try {
            JSONObject(p.getString("r_$date", "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        val k = key(text)
        obj.put(k, JSONObject().put("c", correct).put("a", chosen))
        p.edit().putString("r_$date", obj.toString()).apply()

        updateExistingResult(ctx, date, k, correct, chosen)
    }

    // حفظ السؤال كاملاً مع المادة والاختيارات والإجابة الصحيحة من تحدي اليوم
    fun saveFullQuestion(
        ctx: Context,
        date: String,
        subject: String,
        text: String,
        options: List<String>,
        correctIndex: Int,
        explanation: String,
        correct: Boolean,
        chosen: String
    ) {
        val cleanSubject = subject.trim().ifEmpty { "عام" }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return

        save(ctx, date, cleanText, correct, chosen)

        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = loadJsonArray(p.getString(ITEMS_KEY, "[]"))
        val itemId = "${date}_${key(cleanText)}"

        val entryObj = JSONObject().apply {
            put("id", itemId)
            put("date", date)
            put("subject", cleanSubject)
            put("text", cleanText)
            put("options", JSONArray(options))
            put("correctIndex", correctIndex)
            put("explanation", explanation)
            put("correct", correct)
            put("chosen", chosen)
        }

        val updated = JSONArray()
        var replaced = false
        for (i in 0 until arr.length()) {
            val cur = arr.optJSONObject(i) ?: continue
            if (cur.optString("id") == itemId) {
                updated.put(entryObj)
                replaced = true
            } else {
                updated.put(cur)
            }
        }
        if (!replaced) updated.put(entryObj)

        p.edit().putString(ITEMS_KEY, updated.toString()).apply()
    }

    private fun updateExistingResult(
        ctx: Context,
        date: String,
        questionKey: String,
        correct: Boolean,
        chosen: String
    ) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = loadJsonArray(p.getString(ITEMS_KEY, "[]"))
        val itemId = "${date}_$questionKey"
        var changed = false

        for (i in 0 until arr.length()) {
            val cur = arr.optJSONObject(i) ?: continue
            if (cur.optString("id") == itemId) {
                cur.put("correct", correct)
                cur.put("chosen", chosen)
                changed = true
            }
        }
        if (changed) {
            p.edit().putString(ITEMS_KEY, arr.toString()).apply()
        }
    }

    fun getAllEntries(ctx: Context): List<BankEntry> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = loadJsonArray(p.getString(ITEMS_KEY, "[]"))
        val list = mutableListOf<BankEntry>()

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text").trim()
            if (text.isEmpty()) continue
            val optsJson = o.optJSONArray("options") ?: JSONArray()
            val opts = (0 until optsJson.length()).mapNotNull { idx ->
                optsJson.optString(idx).trim().takeIf { it.isNotEmpty() }
            }
            list.add(
                BankEntry(
                    id = o.optString("id"),
                    date = o.optString("date"),
                    subject = o.optString("subject").trim().ifEmpty { "عام" },
                    text = text,
                    options = opts,
                    correctIndex = o.optInt("correctIndex", 0),
                    explanation = o.optString("explanation"),
                    correct = o.optBoolean("correct", false),
                    chosen = o.optString("chosen")
                )
            )
        }
        return list
    }

    // تقسيم أسئلة بنك الأسئلة تلقائياً حسب كل مادة لوحدها
    fun groupedBySubject(ctx: Context): Map<String, List<BankEntry>> {
        return getAllEntries(ctx)
            .groupBy { it.subject.trim().ifEmpty { "عام" } }
            .toSortedMap()
    }

    fun load(ctx: Context, date: String): Map<String, Pair<Boolean, String>> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val out = mutableMapOf<String, Pair<Boolean, String>>()
        try {
            val obj = JSONObject(p.getString("r_$date", "{}") ?: "{}")
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val o = obj.getJSONObject(k)
                out[k] = Pair(o.optBoolean("c", false), o.optString("a", ""))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return out
    }

    private fun loadJsonArray(raw: String?): JSONArray {
        if (raw.isNullOrBlank()) return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }
}
