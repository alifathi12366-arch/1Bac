package com.example.bac1

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject

object AiTeacherManager {

    enum class Mode(val label: String, val instruction: String) {
        EXPLAIN(
            "شرح مبسط",
            "اشرح بأسلوب بسيط وواضح ومنظم بنقاط قصيرة مع مثال عملي سهل."
        ),
        SOLVE(
            "حل سؤال / خطوات",
            "حل السؤال أو المسألة خطوة بخطوة مع توضيح السبب والقاعدة المستخدمة في كل خطوة."
        ),
        QUIZ_ME(
            "اشرح واختبرني",
            "اشرح الفكرة باختصار ثم أضف سؤالين قصيرين في النهاية ليختبر الطالب فهمه (واكتب الإجابات مخفية أو أسفل السطر بوضوح)."
        )
    }

    data class SavedNote(
        val id: Long,
        val subject: String,
        val question: String,
        val answer: String
    )

    private const val NOTES_PREFS = "bac1_ai_notes"
    private const val KEY_NOTES = "notes_json"

    fun subjectsForStage(ctx: Context): List<String> {
        val base = if (Grade.isPrep3(ctx)) {
            listOf(
                "اللغة العربية",
                "اللغة الإنجليزية",
                "الرياضيات",
                "العلوم",
                "الدراسات الاجتماعية"
            )
        } else {
            ChallengeManager.FIRST_SEC_SUBJECTS.filter { it != "عشوائي" }
        }
        return base + "عام / أي سؤال"
    }

    fun ask(
        ctx: Context,
        subject: String,
        mode: Mode,
        question: String,
        onResult: (answer: String?, error: String?) -> Unit
    ) {
        val cleanQ = question.trim()
        if (cleanQ.isEmpty()) {
            onResult(null, "اكتب سؤالك الأول علشان أساعدك")
            return
        }

        val stageName = if (Grade.isPrep3(ctx)) "الثالث الإعدادي" else "الأول الثانوي"
        val systemPrompt = """
            أنت "مدرس AI" داخل تطبيق تعليمنا للطلاب في مصر.
            مرحلة الطالب: $stageName.
            المجال أو المادة: $subject.
            أسلوب العمل المطلوب (${mode.label}): ${mode.instruction}
            قواعد مهمة:
            - رد بالعربية الواضحة والودودة والمباشرة، ولو السؤال باللغة الإنجليزية أو عن مادة إنجليزية وضح المصطلحات الإنجليزية بجانب الشرح العربي.
            - أجب عن أي سؤال يسأله الطالب بجدية وفائدة سواء كان درساً، مسألة، فكرة، ترجمة، أو نصيحة مذاكرة.
            - تجنب الحشو الطويل واجعل التنسيق مريحاً للقراءة على شاشة الموبايل.
        """.trimIndent()

        Thread {
            try {
                val res = GeminiClient.ask(
                    system = systemPrompt,
                    user = cleanQ,
                    json = false
                )
                val finalAnswer = res.text?.trim().orEmpty()
                if (finalAnswer.isNotEmpty()) {
                    Handler(Looper.getMainLooper()).post {
                        onResult(finalAnswer, null)
                    }
                } else {
                    val errMsg = res.error?.takeIf { it.isNotBlank() }
                        ?: "لم يصل رد واضح من المدرس، جرّب صياغة السؤال بشكل أوضح."
                    Handler(Looper.getMainLooper()).post {
                        onResult(null, errMsg)
                    }
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post {
                    onResult(null, e.message ?: "حدث خطأ غير متوقع أثناء الاتصال")
                }
            }
        }.start()
    }

    fun saveNote(ctx: Context, subject: String, question: String, answer: String) {
        val notes = getNotes(ctx).toMutableList()
        notes.add(
            0,
            SavedNote(
                id = System.currentTimeMillis(),
                subject = subject,
                question = question.trim(),
                answer = answer.trim()
            )
        )
        val trimmed = notes.take(30)
        val arr = JSONArray()
        trimmed.forEach { n ->
            arr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("subject", n.subject)
                    .put("question", n.question)
                    .put("answer", n.answer)
            )
        }
        ctx.getSharedPreferences(NOTES_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NOTES, arr.toString())
            .apply()
    }

    fun getNotes(ctx: Context): List<SavedNote> {
        val raw = ctx.getSharedPreferences(NOTES_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_NOTES, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                SavedNote(
                    id = obj.optLong("id", 0L),
                    subject = obj.optString("subject", "عام"),
                    question = obj.optString("question", ""),
                    answer = obj.optString("answer", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun deleteNote(ctx: Context, id: Long) {
        val remaining = getNotes(ctx).filterNot { it.id == id }
        val arr = JSONArray()
        remaining.forEach { n ->
            arr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("subject", n.subject)
                    .put("question", n.question)
                    .put("answer", n.answer)
            )
        }
        ctx.getSharedPreferences(NOTES_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NOTES, arr.toString())
            .apply()
    }
}
