package com.example.bac1

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object WeeklyCertificateHelper {

    private val cairoTz: TimeZone = TimeZone.getTimeZone("Africa/Cairo")
    private const val RELEASE_HOUR_FRIDAY = 12 // تبدأ الظهور يوم الجمعة من الساعة 12 ظهراً

    data class RankEntry(
        val studentId: String,
        val studentName: String,
        val points: Int,
        val rank: Int
    )

    fun currentWeekKey(date: Date = Date()): String {
        val cal = Calendar.getInstance(cairoTz).apply {
            time = date
            firstDayOfWeek = Calendar.SATURDAY
            minimalDaysInFirstWeek = 1
        }
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun currentWeekRangeLabel(date: Date = Date()): String {
        val cal = Calendar.getInstance(cairoTz).apply {
            time = date
            firstDayOfWeek = Calendar.SATURDAY
        }
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val daysSinceSaturday = (dayOfWeek - Calendar.SATURDAY + 7) % 7

        val satCal = (cal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -daysSinceSaturday)
        }
        val friCal = (satCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 6)
        }

        val fmt = SimpleDateFormat("d MMM", Locale("ar"))
        fmt.timeZone = cairoTz
        return "من السبت ${fmt.format(satCal.time)} إلى الجمعة ${fmt.format(friCal.time)}"
    }

    fun isCertificateWindowOpen(date: Date = Date()): Boolean {
        val cal = Calendar.getInstance(cairoTz).apply { time = date }
        val isFriday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return isFriday && hour >= RELEASE_HOUR_FRIDAY
    }

    fun hasShownThisWeek(ctx: Context, weekKey: String = currentWeekKey()): Boolean {
        val prefs = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("shown_weekly_cert_$weekKey", false)
    }

    fun markShownThisWeek(ctx: Context, weekKey: String = currentWeekKey()) {
        val prefs = ctx.getSharedPreferences("bac1_prefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("shown_weekly_cert_$weekKey", true).apply()
    }

    fun checkAndShowIfEligible(activity: Activity, studentKey: String, isPrep3: Boolean) {
        if (studentKey.isEmpty()) return
        val now = Date()
        if (!isCertificateWindowOpen(now)) return

        val weekKey = currentWeekKey(now)
        if (hasShownThisWeek(activity, weekKey)) return

        val colName = if (isPrep3) "leaderboard_prep3" else "leaderboard"
        fetchTopTen(colName, weekKey) { topTen ->
            if (activity.isFinishing || activity.isDestroyed) return@fetchTopTen
            val me = topTen.firstOrNull { it.studentId == studentKey } ?: return@fetchTopTen
            if (me.rank !in 1..10) return@fetchTopTen

            markShownThisWeek(activity, weekKey)
            val gradeName = if (isPrep3) "الصف الثالث الإعدادي" else "الصف الأول الثانوي"
            val rangeLabel = currentWeekRangeLabel(now)
            val bitmap = renderCertificateBitmap(
                studentName = me.studentName,
                rank = me.rank,
                points = me.points,
                gradeLabel = gradeName,
                weekRange = rangeLabel
            )
            showCertificateDialog(activity, bitmap, weekKey)
        }
    }

    private fun fetchTopTen(
        collection: String,
        weekKey: String,
        onDone: (List<RankEntry>) -> Unit
    ) {
        val db = FirebaseFirestore.getInstance()
        db.collection(collection)
            .whereEqualTo("week", weekKey)
            .orderBy("points", Query.Direction.DESCENDING)
            .limit(40)
            .get()
            .addOnSuccessListener { snap ->
                val sorted = snap.documents.mapNotNull { doc ->
                    val name = doc.getString("studentName")?.trim().orEmpty()
                    if (name.isEmpty()) return@mapNotNull null
                    val id = doc.getString("studentId")?.trim().orEmpty()
                    val pts = doc.getLong("points")?.toInt() ?: 0
                    val reachedAt = doc.getLong("reachedAt") ?: Long.MAX_VALUE
                    Triple(id, name, pts) to reachedAt
                }.sortedWith(
                    compareByDescending<Pair<Triple<String, String, Int>, Long>> { it.first.third }
                        .thenBy { it.second }
                ).take(10).mapIndexed { index, item ->
                    RankEntry(
                        studentId = item.first.first,
                        studentName = item.first.second,
                        points = item.first.third,
                        rank = index + 1
                    )
                }
                onDone(sorted)
            }
            .addOnFailureListener {
                onDone(emptyList())
            }
    }

    /**
     * تصميم شهادة تقدير أسبوعية رايقة بدقة 1200x840
     */
    fun renderCertificateBitmap(
        studentName: String,
        rank: Int,
        points: Int,
        gradeLabel: String,
        weekRange: String
    ): Bitmap {
        val w = 1200
        val h = 840
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // 1. خلفية متدرجة فخمة (كحلي ملكي ← بنفسجي عميق)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    Color.parseColor("#0B1026"),
                    Color.parseColor("#1A1446"),
                    Color.parseColor("#2D1B69")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // 2. توهج ضوئي ناعم في المنتصف خلف اسم الطالب
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f, 415f, 420f,
                intArrayOf(
                    Color.parseColor("#44F59E0B"),
                    Color.parseColor("#18A855F7"),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)

        // 3. إطار ذهبي خارجي وداخلي منقط
        val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    Color.parseColor("#FDE68A"),
                    Color.parseColor("#D97706"),
                    Color.parseColor("#FEF08A")
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(28f, 28f, w - 28f, h - 28f), 42f, 42f, outerBorder)

        val innerDashedBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.parseColor("#70FDE68A")
            pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        }
        canvas.drawRoundRect(RectF(48f, 48f, w - 48f, h - 48f), 32f, 32f, innerDashedBorder)

        // زخرفة أركان ذهبية
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FBBF24")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(76f, 76f, 8f, cornerPaint)
        canvas.drawCircle(w - 76f, 76f, 8f, cornerPaint)
        canvas.drawCircle(76f, h - 76f, 8f, cornerPaint)
        canvas.drawCircle(w - 76f, h - 76f, 8f, cornerPaint)

        // 4. شارة المنصة والمرحلة بالأعلى
        val topPillRect = RectF(w / 2f - 290f, 82f, w / 2f + 290f, 134f)
        val topPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#24FFFFFF")
        }
        canvas.drawRoundRect(topPillRect, 26f, 26f, topPillPaint)

        val topPillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("1Bac  •  $gradeLabel", w / 2f, 117f, topPillTextPaint)

        // 5. العنوان الرئيسي للشهادة
        val mainTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("شهادة تقدير وتفوق أسبوعي", w / 2f, 212f, mainTitlePaint)

        // خط فاصل ذهبي متدرج
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 3f
            shader = LinearGradient(
                260f, 245f, w - 260f, 245f,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#FBBF24"), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawLine(260f, 245f, w - 260f, 245f, dividerPaint)

        // 6. عبارة التقدير واسم الطالب
        val subIntroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DDD6FE")
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("تُمنح هذه الشهادة بكل فخر للطالب المتفوق", w / 2f, 305f, subIntroPaint)

        val cleanName = studentName.trim().ifEmpty { "بطل 1Bac" }
        val studentNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FEF08A")
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(cleanName, w / 2f, 395f, studentNamePaint)

        // 7. كبسولة المركز والنقاط
        val badgeColor = when (rank) {
            1 -> Color.parseColor("#D97706")
            2 -> Color.parseColor("#475569")
            3 -> Color.parseColor("#9A3412")
            else -> Color.parseColor("#4338CA")
        }
        val rankBadgeText = when (rank) {
            1 -> "👑 المركز الأول • بطل الأسبوع"
            2 -> "🥈 المركز الثاني • تفوق أسبوعي"
            3 -> "🥉 المركز الثالث • تفوق أسبوعي"
            else -> "🌟 المركز #$rank • من العشرة الأوائل"
        }

        val rankPill = RectF(w / 2f - 370f, 442f, w / 2f + 370f, 516f)
        val rankPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = badgeColor
        }
        canvas.drawRoundRect(rankPill, 37f, 37f, rankPillPaint)

        val rankPillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#FEF08A")
        }
        canvas.drawRoundRect(rankPill, 37f, 37f, rankPillBorder)

        val rankTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 33f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("$rankBadgeText   |   $points نقطة", w / 2f, 490f, rankTextPaint)

        // 8. فترة الأسبوع والتذييل
        val weekPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0E7FF")
            textSize = 27f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("المسابقة الأسبوعية ($weekRange)", w / 2f, 595f, weekPaint)

        val mottoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C4B5FD")
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("استمر في التحدي اليومي، فكل سؤال خطوة نحو القمة", w / 2f, 642f, mottoPaint)

        val signPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("✦  منصة 1Bac التعليمية  ✦", w / 2f, 735f, signPaint)

        return bmp
    }

    private fun showCertificateDialog(activity: Activity, bitmap: Bitmap, weekKey: String) {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24, 20, 24, 16)
        }

        val iv = ImageView(activity).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        box.addView(iv)

        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 20 }
        }

        val btnSave = Button(activity).apply {
            text = "💾 حفظ الصورة"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 8
            }
            setOnClickListener {
                val savedUri = saveBitmapToGallery(activity, bitmap, "1Bac_Weekly_Cert_$weekKey")
                if (savedUri != null) {
                    Toast.makeText(activity, "تم حفظ الشهادة في المعرض ✅", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(activity, "تعذّر حفظ الصورة", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnShare = Button(activity).apply {
            text = "📤 مشاركة"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 8
            }
            setOnClickListener {
                shareBitmap(activity, bitmap, "1Bac_Weekly_Cert_$weekKey")
            }
        }

        actionsRow.addView(btnSave)
        actionsRow.addView(btnShare)
        box.addView(actionsRow)

        AlertDialog.Builder(activity)
            .setTitle("🎉 شهادة تقديرك الأسبوعية")
            .setView(box)
            .setPositiveButton("إغلاق", null)
            .show()
    }

    fun saveBitmapToGallery(ctx: Context, bitmap: Bitmap, fileName: String): Uri? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/1Bac")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "1Bac"
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, "$fileName.png")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                Uri.fromFile(file)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun shareBitmap(ctx: Context, bitmap: Bitmap, fileName: String) {
        try {
            val cacheDir = File(ctx.cacheDir, "certificates").apply { mkdirs() }
            val file = File(cacheDir, "$fileName.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "شهادة تقديري في المسابقة الأسبوعية على تطبيق 1Bac 🌟")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, "مشاركة شهادة التقدير"))
        } catch (_: Exception) {
            Toast.makeText(ctx, "تعذّر مشاركة الصورة", Toast.LENGTH_SHORT).show()
        }
    }
}
