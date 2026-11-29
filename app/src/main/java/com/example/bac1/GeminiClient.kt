package com.example.bac1

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiClient {

    class Result(val text: String?, val error: String?)

    // لو موديل اتقفل (404) أو زحمة، بنجرّب اللي بعده
    private val models = listOf("gemini-flash-latest", "gemini-3.6-flash", "gemini-2.5-flash-lite")

    // لازم تتندهي من Thread (مش من الـ UI)
    fun ask(system: String?, user: String, json: Boolean = false): Result {
        val parts = JSONArray().put(JSONObject().put("text", user))
        return send(system, parts, json)
    }

    fun askImage(prompt: String, base64: String, mime: String, json: Boolean = true): Result {
        val parts = JSONArray()
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", base64)))
            .put(JSONObject().put("text", prompt))
        return send(null, parts, json)
    }

    private fun call(model: String, key: String, body: JSONObject): Pair<Int, String> {
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val resp = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Pair(code, resp)
        } finally {
            conn.disconnect()
        }
    }

    private fun send(system: String?, parts: JSONArray, json: Boolean): Result {
        val key = BuildConfig.GEMINI_API_KEY
        if (key.isEmpty()) return Result(null, "المفتاح مش متضبط في النسخة دي")

        val body = JSONObject()
        if (system != null) {
            body.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
            )
        }
        body.put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))

        var lastError = "خطأ غير معروف"
        for (model in models) {
            var attempt = 0
            while (attempt < 2) {
                attempt++
                val code: Int
                val resp: String
                try {
                    val r = call(model, key, body)
                    code = r.first
                    resp = r.second
                } catch (e: java.io.IOException) {
                    return Result(null, "تعذّر الاتصال، تأكد من الإنترنت وحاول تاني")
                }

                if (code in 200..299) {
                    val text = extract(resp)
                    if (text.isNotEmpty()) return Result(text, null)
                    lastError = "الرد فاضي، جرّب تاني"
                    break
                }

                val msg = try {
                    JSONObject(resp).getJSONObject("error").optString("message", "")
                } catch (e: Exception) {
                    ""
                }
                lastError = describe(code, msg, model)
                if (code == 401 || code == 403 || (code == 400 && msg.contains("API key", true))) {
                    return Result(null, lastError)
                }
                // زحمة مؤقتة: نستنى ثانيتين ونعيد على نفس الموديل مرة
                if ((code == 500 || code == 503 || code == 504) && attempt < 2) {
                    try { Thread.sleep(2500) } catch (e: InterruptedException) { }
                    continue
                }
                break
            }
        }
        return Result(null, lastError)
    }

    private fun extract(resp: String): String {
        return try {
            val parts = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.optBoolean("thought", false)) continue
                sb.append(p.optString("text", ""))
            }
            sb.toString().trim()
        } catch (e: Exception) {
            ""
        }
    }

    private fun describe(code: Int, msg: String, model: String): String {
        val short = msg.take(140)
        return when (code) {
            400 -> if (msg.contains("API key", true)) "مفتاح الخدمة غير صالح ($code)" else "الطلب مرفوض ($code): $short"
            401, 403 -> "المفتاح معطّل أو مش مسموح ($code): $short"
            404 -> "الموديل $model مش متاح ($code)"
            429 -> "الحد المجاني خلص دلوقتي ($code)"
            503 -> "الخدمة مزدحمة دلوقتي ($code)، جرّب كمان شوية"
            else -> "خطأ من الخدمة ($code): $short"
        }
    }
}
