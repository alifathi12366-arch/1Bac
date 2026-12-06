package com.example.bac1

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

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

    private const val PREFS_NAME = "bac1_prefs"
    private const val KEY_API = "gemini_api_key"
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

                val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefKey = prefs.getString(KEY_API, "")?.trim().orEmpty()
        val buildConfigKey = try {
            BuildConfig::class.java.getField("GEMINI_API_KEY").get(null)?.toString()?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
        val apiKey = if (prefKey.isNotEmpty()) prefKey else buildConfigKey

        if (apiKey.isEmpty()) {
            onResult(null, "مفتاح Gemini غير موجود في إعدادات التطبيق (gemini_api_key)")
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
                val payload = JSONObject().apply {
                    put(
                        "system_instruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemPrompt))
                        )
                    )
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", cleanQ))
                            )
                        )
                    )
                }.toString()

                val endpoint =
                    "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                    connectTimeout = 20000
                    readTimeout = 35000
                }

                OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(payload) }

                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = try {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    throw IllegalStateException("تعذّر الاتصال بالمدرس الآن (كود $code) ${errBody.take(120)}")
                }

                val rawResp = conn.inputStream.bufferedReader().use { it.readText() }
                val parts = JSONObject(rawResp)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")

                val sb = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                        if (t.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append("\n")
                            sb.append(t)
                        }
                    }
                }

                val finalAnswer = sb.toString().trim()
                if (finalAnswer.isEmpty()) {
                    throw IllegalStateException("لم يصل رد واضح من المدرس، جرّب صياغة السؤال بشكل أوضح.")
                }

                Handler(Looper.getMainLooper()).post {
                    onResult(finalAnswer, null)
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
