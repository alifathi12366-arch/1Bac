package com.example.bac1

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.chrisbanes.photoview.PhotoView
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONObject

class ReviewViewActivity : AppCompatActivity() {

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false, g: Int = Gravity.START): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        t.gravity = g
        t.setPadding(dp(8), dp(6), dp(8), dp(6))
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(0xFF263238.toInt())
        setContentView(scroll)

        val id = intent.getStringExtra("reviewId") ?: ""
        FirebaseFirestore.getInstance().collection("teacherReviews").document(id).get()
            .addOnSuccessListener { d ->
                if (!d.exists()) {
                    finish()
                    return@addOnSuccessListener
                }
                val title = d.getString("title") ?: ""
                val body = d.getString("body") ?: ""
                val teacher = d.getString("teacherName") ?: ""
                val phone = if (d.getBoolean("showPhone") == true) d.getString("phone") ?: "" else ""
                val map = if (d.getString("kind") == "mindmap") d.getString("mindMap") ?: "" else ""
                val textView = { build(scroll, title, body, teacher, phone) }
                if (map.isEmpty() || !showMindMap(title, map, textView)) textView()
            }
    }

    // ---------- الخريطة الذهنية مرسومة ----------
    private fun showMindMap(title: String, json: String, fallback: () -> Unit): Boolean {
        val branches = ArrayList<MindMapRenderer.Branch>()
        var mapTitle = title
        try {
            val o = JSONObject(json)
            mapTitle = o.optString("title").ifEmpty { title }
            val arr = o.getJSONArray("branches")
            for (i in 0 until arr.length()) {
                val b = arr.getJSONObject(i)
                val n = b.optString("name").trim()
                if (n.isEmpty()) continue
                val kids = ArrayList<String>()
                val ca = b.optJSONArray("children")
                if (ca != null) {
                    for (k in 0 until ca.length()) {
                        val t = ca.optString(k).trim()
                        if (t.isNotEmpty()) kids.add(t)
                    }
                }
                branches.add(MindMapRenderer.Branch(n, kids))
            }
        } catch (e: Exception) {
            return false
        }
        if (branches.isEmpty()) return false

        Thread {
            val bmp = try {
                MindMapRenderer.render(mapTitle, branches)
            } catch (e: Throwable) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bmp == null) fallback() else buildMap(bmp, mapTitle)
            }
        }.start()
        return true
    }

    private fun buildMap(bmp: Bitmap, title: String) {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF263238.toInt())
        root.setPadding(dp(10), dp(30), dp(10), dp(12))

        root.addView(tv("🧠 $title", 20f, Color.WHITE, true, Gravity.CENTER))

        val pv = PhotoView(this)
        pv.setImageBitmap(bmp)
        pv.setBackgroundColor(Color.WHITE)
        val plp = LinearLayout.LayoutParams(-1, 0, 1f)
        plp.topMargin = dp(8)
        root.addView(pv, plp)

        root.addView(tv("🔍 كبّر الخريطة بإصبعين وحرّكها بإصبع", 12f, 0xFFB0BEC5.toInt(), false, Gravity.CENTER))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        fun btn(label: String, onClick: () -> Unit) {
            val b = Button(this)
            b.isAllCaps = false
            b.text = label
            b.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            b.setOnClickListener { onClick() }
            row.addView(b)
        }
        btn("💾 حفظ كصورة") { saveBitmap(bmp, false) }
        btn("📤 مشاركة") { saveBitmap(bmp, true) }
        btn("رجوع") { finish() }
        root.addView(row)
        setContentView(root)
    }

    // ---------- المراجعة النصية (زي ما كانت) ----------
    private fun build(scroll: ScrollView, title: String, body: String, teacher: String, phone: String) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xFFFFFDE7.toInt(), 0xFFFFF3E0.toInt())
        )
        bg.setStroke(dp(5), 0xFF00796B.toInt())
        bg.cornerRadius = dp(16).toFloat()
        card.background = bg
        card.setPadding(dp(16), dp(20), dp(16), dp(12))

        card.addView(tv("📘", 44f, Color.BLACK, false, Gravity.CENTER))
        card.addView(tv(title, 26f, 0xFF00695C.toInt(), true, Gravity.CENTER))

        val line = View(this)
        line.setBackgroundColor(0xFF00796B.toInt())
        card.addView(line, LinearLayout.LayoutParams(-1, dp(2)).also { it.setMargins(dp(20), dp(6), dp(20), dp(10)) })

        body.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, s ->
            card.addView(tv("${i + 1}. $s", 17f, 0xFF212121.toInt()))
        }

        card.addView(tv("الأستاذ / $teacher", 18f, 0xFF004D40.toInt(), true, Gravity.CENTER)
            .also { it.setPadding(dp(8), dp(18), dp(8), dp(2)) })
        if (phone.isNotEmpty()) card.addView(tv("📞 $phone", 15f, 0xFF424242.toInt(), false, Gravity.CENTER))
        card.addView(tv("تعليمنا", 10f, 0xFF888888.toInt(), false, Gravity.END))

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(30), dp(16), dp(24))
        box.addView(card, LinearLayout.LayoutParams(-1, -2))

        val save = Button(this)
        save.text = "💾 حفظ كصورة"
        save.setOnClickListener { saveView(card, false) }
        box.addView(save, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(16) })

        val share = Button(this)
        share.text = "📤 مشاركة (واتساب وغيره)"
        share.setOnClickListener { saveView(card, true) }
        box.addView(share, LinearLayout.LayoutParams(-1, -2))

        val back = Button(this)
        back.text = "رجوع"
        back.setOnClickListener { finish() }
        box.addView(back, LinearLayout.LayoutParams(-1, -2))
        scroll.removeAllViews()
        scroll.addView(box)
    }

    private fun saveView(v: View, share: Boolean) {
        val bmp = Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        saveBitmap(bmp, share)
    }

    private fun saveBitmap(bmp: Bitmap, share: Boolean) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Taalimna_review_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Taalimna")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("no uri")
            contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (share) {
                val i = Intent(Intent.ACTION_SEND)
                i.type = "image/png"
                i.putExtra(Intent.EXTRA_STREAM, uri)
                i.putExtra(Intent.EXTRA_TEXT, "مراجعة من تطبيق تعليمنا 📘")
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(i, "مشاركة المراجعة"))
            } else {
                Toast.makeText(this, "تم الحفظ في معرض الصور ✅", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "تعذّر الحفظ", Toast.LENGTH_SHORT).show()
        }
    }
}
