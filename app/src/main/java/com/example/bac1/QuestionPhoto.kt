package com.example.bac1

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayOutputStream

// لازم يتعمل كـ property في الـ Activity (مش جوه onCreate)
class QuestionPhoto(
    private val act: AppCompatActivity,
    // الأسئلة، عدد الصور اللي فشلت، آخر رسالة خطأ
    private val onDone: (List<HomeworkUtil.Draft>, Int, String?) -> Unit
) {
    companion object {
        private const val MAX_IMAGES = 5
        private const val MAX_SIDE = 1800

        private const val PROMPT =
            "الصورة فيها ورقة أسئلة اختيار من متعدد. استخرج كل سؤال بالظبط زي ما هو مكتوب، " +
            "من غير ما تغيّر الصياغة أو تضيف أسئلة من عندك، وحافظ على اللغة الأصلية. " +
            "شيل رقم السؤال وحروف الاختيارات (أ ب ج د) من النص. " +
            "ارجع JSON فقط على شكل مصفوفة، كل عنصر: " +
            "{\"text\": \"نص السؤال\", \"options\": [\"الاختيار 1\", \"الاختيار 2\", ...], \"correct_index\": رقم}. " +
            "correct_index يبدأ من 0، وحطه -1 لو الإجابة الصحيحة مش معلّمة بوضوح على الورقة. " +
            "ما تحلش الأسئلة وما تخمّنش الإجابة. لو مفيش أسئلة في الصورة ارجع []."
    }

    private var status: TextView? = null

    private val launcher = act.registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (!uris.isNullOrEmpty()) process(uris.take(MAX_IMAGES))
    }

    fun start() {
        launcher.launch("image/*")
    }

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

    private fun progressDialog(): AlertDialog {
        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(dp(24), dp(24), dp(24), dp(20))
        box.addView(ProgressBar(act))
        val t = TextView(act)
        t.textSize = 15f
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(12), 0, 0)
        t.text = "بقرا الأسئلة من الصورة..."
        box.addView(t)
        status = t
        return AlertDialog.Builder(act).setView(box).setCancelable(false).create()
    }

    private fun process(uris: List<Uri>) {
        val dialog = progressDialog()
        dialog.show()
        Thread {
            val all = ArrayList<HomeworkUtil.Draft>()
            var failed = 0
            var lastError: String? = null

            for ((i, uri) in uris.withIndex()) {
                act.runOnUiThread {
                    status?.text = "بقرا الصورة ${i + 1} من ${uris.size}..."
                }
                val b64 = encode(uri)
                if (b64 == null) {
                    failed++
                    lastError = "تعذّر فتح الصورة"
                    continue
                }
                val r = GeminiClient.askImage(PROMPT, b64, "image/jpeg", true)
                if (r.text == null) {
                    failed++
                    lastError = r.error
                    continue
                }
                val list = HomeworkUtil.parseAi(r.text)
                if (list.isEmpty()) {
                    failed++
                    lastError = "ما لقيتش أسئلة اختيار من متعدد في الصورة"
                } else {
                    all.addAll(list)
                }
            }

            act.runOnUiThread {
                if (dialog.isShowing) dialog.dismiss()
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                onDone(all, failed, lastError)
            }
        }.start()
    }

    private fun encode(uri: Uri): String? {
        return try {
            val cr = act.contentResolver
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null

            val big = maxOf(bmp.width, bmp.height)
            val scaled = if (big > MAX_SIDE) {
                val r = MAX_SIDE.toFloat() / big
                Bitmap.createScaledBitmap(bmp, (bmp.width * r).toInt(), (bmp.height * r).toInt(), true)
            } else bmp

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}
