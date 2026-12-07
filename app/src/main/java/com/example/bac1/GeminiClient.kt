package com.example.bac1

import android.util.Base64
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

// الذكاء الاصطناعي عن طريق Firebase AI Logic: مفيش مفتاح جوه التطبيق
object GeminiClient {

    class Result(val text: String?, val error: String?)

    // لو true بتظهر تفاصيل الخطأ بين قوسين (للتشخيص). غيّرها لـ false بعد ما نحل المشكلة
    private const val SHOW_DEBUG = true

    // بيجرّب بالترتيب. الموديل اللي ما بيتلقاش أو حصته خلصت بيتخطى فورًا
    private val candidates = listOf(
        "gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.6-flash", "gemini-2.5-flash-lite"
    )

    @Volatile private var lastGood: String? = null
    @Volatile var lastDebug: String = ""

    private const val TOTAL_MS = 80_000L
    private const val CALL_MS = 45_000L
    private val waits = longArrayOf(2_000L, 4_000L, 8_000L)

    // لازم تتندهي من Thread (مش من الـ UI)
    fun ask(system: String?, user: String, json: Boolean = false): Result =
        generate(system, json) { text(user) }

    fun askImage(prompt: String, base64: String, mime: String, json: Boolean = true): Result {
        val bytes = try {
            Base64.decode(base64, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            return Result(null, "الصورة تالفة")
        }
        return generate(null, json) {
            inlineData(bytes, mime)
            text(prompt)
        }
    }

    private fun fail(human: String, debug: String): Result {
        lastDebug = debug
        return Result(null, if (SHOW_DEBUG) "$human\n(${debug.take(150)})" else human)
    }

    private fun generate(system: String?, json: Boolean, fill: Content.Builder.() -> Unit): Result {
        val prompt = content { this.fill() }
        val started = System.currentTimeMillis()
        val order = (listOfNotNull(lastGood) + candidates).distinct()

        var lastKind = ""
        var lastMsg = ""
        var busySeen = false
        var quotaSeen = false

        outer@ for (name in order) {
            var attempt = 0
            while (attempt <= waits.size) {
                if (System.currentTimeMillis() - started > TOTAL_MS) break@outer
                try {
                    val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                        modelName = name,
                        generationConfig = if (json) generationConfig {
                            responseMimeType = "application/json"
                        } else null,
                        systemInstruction = if (system != null) content { text(system) } else null
                    )
                    val resp = runBlocking { withTimeout(CALL_MS) { model.generateContent(prompt) } }
                    val text = try { resp.text?.trim() ?: "" } catch (e: Exception) { "" }
                    if (text.isNotEmpty()) {
                        lastGood = name
                        lastDebug = ""
                        return Result(text, null)
                    }
                    lastKind = "EmptyResponse"
                    lastMsg = name
                    continue@outer
                } catch (e: TimeoutCancellationException) {
                    lastKind = "Timeout"
                    lastMsg = name
                    busySeen = true
                } catch (e: Exception) {
                    val kind = e.javaClass.simpleName
                    val msg = e.message ?: ""
                    lastKind = kind
                    lastMsg = "$name: ${msg.take(160)}"
                    val low = (kind + " " + msg).lowercase()
                    when {
                        low.contains("app check") || low.contains("appcheck") ->
                            return fail(
                                "Firebase App Check بيرفض الطلب، حوّله لـ Unenforced من الكونسول",
                                "$kind: ${msg.take(160)}"
                            )
                        kind == "ServiceDisabledException" || kind == "InvalidAPIKeyException" ||
                            low.contains("permission_denied") || low.contains("api key") ||
                            low.contains("has not been used") || low.contains("not enabled") ->
                            return fail(
                                "خدمة الذكاء الاصطناعي مش مفعّلة أو الإعدادات مش مسموحة (Firebase ← Build ← AI Logic)",
                                "$kind: ${msg.take(160)}"
                            )
                        low.contains("not found") || low.contains("404") || low.contains("not supported") ||
                            low.contains("no longer available") || low.contains("deprecated") ->
                            continue@outer
                        low.contains("quota") || low.contains("429") || low.contains("resource_exhausted") ||
                            kind == "QuotaExceededException" -> {
                            quotaSeen = true
                            continue@outer
                        }
                        e is java.io.IOException || kind.contains("Network", true) ||
                            low.contains("unable to resolve host") ->
                            return fail("تعذّر الاتصال، تأكد من الإنترنت وحاول تاني", "$kind: ${msg.take(120)}")
                        else -> busySeen = true
                    }
                }
                // ضغط مؤقت أو خطأ غير معروف: نستنى ونعيد على نفس الموديل
                if (attempt >= waits.size) continue@outer
                try {
                    Thread.sleep(waits[attempt])
                } catch (ie: InterruptedException) {
                    break@outer
                }
                attempt++
            }
        }

        val debug = "$lastKind: $lastMsg"
        val human = if (quotaSeen && !busySeen) {
            "الحد المجاني للذكاء الاصطناعي خلص دلوقتي، جرّب بعد دقيقة أو بكرة"
        } else {
            "الذكاء الاصطناعي مشغول دلوقتي، جرّب بعد دقيقة"
        }
        return fail(human, debug)
    }
}
