package com.example.bac1

import android.util.Base64
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.runBlocking

// الذكاء الاصطناعي عن طريق Firebase AI Logic: مفيش مفتاح جوه التطبيق
object GeminiClient {

    class Result(val text: String?, val error: String?)

    // ترتيب الموديلات من الأسرع والأخف للأعلى قدرة
    private val models = listOf("gemini-2.5-flash-lite", "gemini-3.6-flash", "gemini-flash-latest")

    // لازم تتندهي من Thread (مش من الـ UI)
    fun ask(system: String?, user: String, json: Boolean = false): Result =
        generate(system, json) { text(user) }

    fun askImage(prompt: String, base64: String, mime: String, json: Boolean = true): Result {
        val bytes = try {
            Base64.decode(base64, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            return Result(null, "تعذّر قراءة الصورة، جرّب صورة أوضح")
        }
        return generate(null, json) {
            inlineData(bytes, mime)
            text(prompt)
        }
    }

    private fun generate(system: String?, json: Boolean, fill: Content.Builder.() -> Unit): Result {
        val prompt = content { this.fill() }
        var lastError = "تعذّر إتمام الطلب الآن، يرجى المحاولة مرة أخرى"

        for (name in models) {
            var attempt = 0
            val maxAttempts = 3
            while (attempt < maxAttempts) {
                attempt++
                try {
                    val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                        modelName = name,
                        generationConfig = if (json) generationConfig {
                            responseMimeType = "application/json"
                        } else null,
                        systemInstruction = if (system != null) content { text(system) } else null
                    )
                    val resp = runBlocking { model.generateContent(prompt) }
                    val text = resp.text?.trim() ?: ""
                    if (text.isNotEmpty()) return Result(text, null)
                    lastError = "لم يرد نموذج الذكاء الاصطناعي بنص كافٍ، جرّب مرة أخرى"
                    break
                } catch (e: Exception) {
                    val kind = e.javaClass.simpleName
                    val msg = e.message ?: ""

                    if (kind == "ServiceDisabledException" || kind == "InvalidAPIKeyException") {
                        return Result(null, describe(kind, msg))
                    }

                    if (e is java.io.IOException || kind.contains("Network", true)) {
                        return Result(null, "تعذّر الاتصال بالإنترنت، تحقق من الشبكة وحاول مجدداً")
                    }

                    val transient = kind == "ServerException" ||
                        kind == "QuotaExceededException" ||
                        kind.contains("ResourceExhausted", true) ||
                        kind.contains("Unavailable", true) ||
                        msg.contains("503") ||
                        msg.contains("429") ||
                        msg.contains("overloaded", true) ||
                        msg.contains("unavailable", true) ||
                        msg.contains("quota", true) ||
                        msg.contains("rate", true)

                    lastError = describe(kind, msg)

                    if (transient && attempt < maxAttempts) {
                        val waitMs = if (attempt == 1) 1200L else 2500L
                        try {
                            Thread.sleep(waitMs)
                        } catch (_: InterruptedException) {
                        }
                        continue
                    }
                    // انتقل للموديل التالي في القائمة
                    break
                }
            }
        }
        return Result(null, lastError)
    }

    private fun describe(kind: String, msg: String): String {
        val short = msg.take(120)
        return when {
            kind == "ServiceDisabledException" ->
                "خدمة الذكاء الاصطناعي غير مفعّلة حالياً من لوحة التحكم"
            kind == "InvalidAPIKeyException" ->
                "مشكلة في إعدادات الاتصال بالخدمة: $short"
            kind == "QuotaExceededException" || msg.contains("quota", true) || msg.contains("429") ->
                "تم الوصول للحد اللحظي للطلبات، انتظر لحظات وأعد المحاولة"
            kind == "ServerException" || msg.contains("503") || msg.contains("overloaded", true) ->
                "الخوادم مشغولة لحظياً، يرجى إعادة المحاولة خلال ثوانٍ"
            else ->
                "تعذّر إكمال المعالجة الآن، جرّب مرة أخرى"
        }
    }
}
