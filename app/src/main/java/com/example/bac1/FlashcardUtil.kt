package com.example.bac1

import android.content.Context
import java.util.UUID

object FlashcardUtil {

    const val MODE_EN_TO_AR = "en_to_ar"     // كلمة إنجليزي + نطق -> اختيارات عربي
    const val MODE_AUDIO_TO_EN = "audio_to_en" // نطق فقط -> اختيارات إنجليزي

    class CardItem(
        val id: String,
        val mode: String,          // MODE_EN_TO_AR أو MODE_AUDIO_TO_EN
        val wordEn: String,        // الكلمة أو الجملة الإنجليزية (تُستخدم للنطق وفي نمط en_to_ar)
        val options: List<String>, // الاختيارات (بالعربي أو بالإنجليزي حسب النمط)
        val correctIndex: Int,     // رقم الاختيار الصحيح
        val note: String = "",     // ملاحظة أو مثال اختياري
        val groups: List<String> = emptyList()
    )

    class Deck(
        val id: String,
        val teacherCode: String,
        val title: String,
        val cards: List<CardItem>,
        val groups: List<String> = emptyList()
    )

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    fun parseCards(raw: Any?): List<CardItem> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val id = (m["id"] as? String)?.trim().orEmpty().ifEmpty { newId() }
            val mode = (m["mode"] as? String)?.trim().orEmpty().ifEmpty { MODE_EN_TO_AR }
            val wordEn = (m["wordEn"] as? String)?.trim().orEmpty()
            val opts = (m["options"] as? List<*>)?.mapNotNull { (it as? String)?.trim() }
                ?.filter { it.isNotEmpty() } ?: return@mapNotNull null
            val correct = (m["correctIndex"] as? Number)?.toInt() ?: return@mapNotNull null
            if (wordEn.isEmpty() || opts.size < 2 || correct !in opts.indices) return@mapNotNull null
            val note = (m["note"] as? String)?.trim().orEmpty()
            val groups = (m["groups"] as? List<*>)?.mapNotNull { (it as? String)?.trim() }
                ?.filter { it.isNotEmpty() } ?: emptyList()
            CardItem(id, mode, wordEn, opts, correct, note, groups)
        }
    }

    fun cardToMap(c: CardItem): HashMap<String, Any> {
        val map = hashMapOf<String, Any>(
            "id" to c.id,
            "mode" to c.mode,
            "wordEn" to c.wordEn,
            "options" to c.options,
            "correctIndex" to c.correctIndex,
            "groups" to c.groups
        )
        if (c.note.isNotEmpty()) map["note"] = c.note
        return map
    }

    /**
     * يكمّل الاختيارات تلقائياً من باقي الكروت لو المدرس كتب إجابة صحيحة واحدة وعايز مشتتات جاهزة
     */
    fun suggestDistractors(
        allCards: List<CardItem>,
        mode: String,
        correctAnswer: String,
        currentWordEn: String,
        neededCount: Int = 3
    ): List<String> {
        val pool = allCards
            .filter { it.mode == mode && it.wordEn.lowercase() != currentWordEn.trim().lowercase() }
            .mapNotNull { it.options.getOrNull(it.correctIndex) }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase() != correctAnswer.trim().lowercase() }
            .distinct()
            .shuffled()
        return pool.take(neededCount)
    }

    /**
     * فلترة الحزم أو الكروت حسب مجموعات الطالب (الفارغ = متاح للكل)
     */
    fun visibleForGroups(itemGroups: List<String>, myGroups: Set<String>): Boolean {
        if (itemGroups.isEmpty()) return true
        return itemGroups.any { it in myGroups }
    }

    // حفظ واسترجاع الكلمات التي أخطأ فيها الطالب للمراجعة لاحقاً
    private const val PREFS_MISTAKES = "flashcard_mistakes_prefs"

    fun addMistake(ctx: Context, teacherCode: String, wordEn: String, mode: String, answer: String) {
        val cleanWord = wordEn.trim()
        if (cleanWord.isEmpty()) return
        val prefs = ctx.getSharedPreferences(PREFS_MISTAKES, Context.MODE_PRIVATE)
        val key = "m_${teacherCode.ifEmpty { "default" }}"
        val current = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        val encoded = "$mode||$cleanWord||${answer.trim()}"
        current.add(encoded)
        prefs.edit().putStringSet(key, current).apply()
    }

    fun getMistakes(ctx: Context, teacherCode: String): List<CardItem> {
        val prefs = ctx.getSharedPreferences(PREFS_MISTAKES, Context.MODE_PRIVATE)
        val key = "m_${teacherCode.ifEmpty { "default" }}"
        val rawSet = prefs.getStringSet(key, emptySet()) ?: emptySet()
        return rawSet.mapNotNull { entry ->
            val parts = entry.split("||")
            if (parts.size < 2) return@mapNotNull null
            val mode = parts[0].ifEmpty { MODE_EN_TO_AR }
            val wordEn = parts[1].trim()
            val ans = parts.getOrElse(2) { "" }.trim()
            if (wordEn.isEmpty()) return@mapNotNull null
            val opts = if (ans.isNotEmpty()) listOf(ans, "مراجعة لاحقة") else listOf(wordEn, "كلمة للمراجعة")
            CardItem(
                id = "mistake_${wordEn.hashCode()}",
                mode = mode,
                wordEn = wordEn,
                options = opts,
                correctIndex = 0,
                note = "كلمة راجعت فيها خطأ سابق",
                groups = emptyList()
            )
        }
    }

    fun clearMistake(ctx: Context, teacherCode: String, wordEn: String) {
        val prefs = ctx.getSharedPreferences(PREFS_MISTAKES, Context.MODE_PRIVATE)
        val key = "m_${teacherCode.ifEmpty { "default" }}"
        val current = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        val targetWord = wordEn.trim()
        current.removeAll { it.split("||").getOrElse(1) { "" }.trim() == targetWord }
        prefs.edit().putStringSet(key, current).apply()
    }
}
