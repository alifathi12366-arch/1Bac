package com.example.bac1

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.TextViewCompat
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FirebaseFirestore
import java.net.URLEncoder
import java.util.Locale

class TeacherDashboardActivity : AppCompatActivity() {

    private lateinit var sheet: Bitmap
    private lateinit var grid: LinearLayout
    private lateinit var tvWelcome: TextView
    private lateinit var tvSubject: TextView
    private lateinit var tvJoinCode: TextView
    private lateinit var tvExpiry: TextView
    private lateinit var tvStudents: TextView
    private lateinit var tvAttendance: TextView
    private lateinit var tvRating: TextView
    private lateinit var tvRatingLabel: TextView

    private var expiredDialog: AlertDialog? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun spr(x: Int, y: Int, w: Int, h: Int): Bitmap = Bitmap.createBitmap(sheet, x, y, w, h)

    private fun open(target: Class<*>) {
        startActivity(Intent(this, target))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_teacher_home)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById<View>(R.id.teacherRoot)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        checkTeacherUpdate()
        secureTeacher()

        val opts = BitmapFactory.Options()
        opts.inScaled = false
        sheet = BitmapFactory.decodeResource(resources, R.drawable.home_sprites, opts)

        findViewById<ImageView>(R.id.ivLogo).setImageResource(R.drawable.taalimna_logo)

        tvWelcome = findViewById(R.id.tvWelcome)
        tvSubject = findViewById(R.id.tvSubject)
        tvJoinCode = findViewById(R.id.tvJoinCode)
        tvExpiry = findViewById(R.id.tvExpiry)
        tvStudents = findViewById(R.id.tvStatStudents)
        tvAttendance = findViewById(R.id.tvStatAttendance)
        tvRating = findViewById(R.id.tvStatRating)
        tvRatingLabel = findViewById(R.id.tvRatingLabel)

        // خلفيات الكروت
        val wbg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#7A33E0"), Color.parseColor("#4F1AA0"))
        )
        wbg.cornerRadius = dp(22).toFloat()
        findViewById<View>(R.id.welcomeCard).background = wbg
        findViewById<View>(R.id.welcomeCard).elevation = dp(3).toFloat()

        val sbg = GradientDrawable()
        sbg.setColor(Color.WHITE)
        sbg.cornerRadius = dp(22).toFloat()
        sbg.setStroke(dp(1), Color.parseColor("#DDD7FA"))
        findViewById<View>(R.id.statsCard).background = sbg
        findViewById<View>(R.id.statsCard).elevation = dp(2).toFloat()

        val cbg = GradientDrawable()
        cbg.setColor(Color.parseColor("#33FFFFFF"))
        cbg.cornerRadius = dp(14).toFloat()
        tvJoinCode.background = cbg
        tvJoinCode.setOnClickListener { open(SetJoinCodeActivity::class.java) }

        val ebg = GradientDrawable()
        ebg.setColor(Color.parseColor("#FFE0B2"))
        ebg.cornerRadius = dp(14).toFloat()
        tvExpiry.background = ebg

        grid = findViewById(R.id.gridContainer)
        buildGrid()
        fixRows()
    }

    override fun onResume() {
        super.onResume()
        refreshInfo()
        checkSubscription()
    }

    // ---------- التحقق من الاشتراك على الكود الأصلي ----------
    private fun checkSubscription() {
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val code = TeacherPlatforms.rootCode(this)
        val name = prefs.getString("teacher_name", "") ?: ""
        if (code.isEmpty()) return

        // لو انتهى قبل كده يظهر فورًا من الكاش
        if (prefs.getBoolean("teacher_expired", false)) {
            showExpiredDialog(name, code)
        }

        // الإنفاذ الحقيقي في الـ Rules، وده للعرض بس
        verifyCodeExpiry(
            FirebaseFirestore.getInstance(), prefs, code, name,
            System.currentTimeMillis()
        )
    }

    private fun verifyCodeExpiry(
        db: FirebaseFirestore,
        prefs: android.content.SharedPreferences,
        code: String,
        name: String,
        now: Long
    ) {
        db.collection("teacherCodes").document(code).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    prefs.edit()
                        .putBoolean("teacher_expired", true)
                        .putBoolean("teacher_expiring_soon", false)
                        .apply()
                    updateExpiryBanner(expired = true, expiringSoon = false)
                    showExpiredDialog(name, code)
                    return@addOnSuccessListener
                }

                val expiresAt = doc.getLong("expiresAt") ?: 0L
                val isExpired = expiresAt > 0L && now > expiresAt
                val daysLeft = if (expiresAt > now) (expiresAt - now) / (1000L * 60 * 60 * 24) else -1L
                val isExpiringSoon = !isExpired && expiresAt > 0L && daysLeft in 0..5

                prefs.edit()
                    .putLong("teacher_expires_at", expiresAt)
                    .putBoolean("teacher_expired", isExpired)
                    .putBoolean("teacher_expiring_soon", isExpiringSoon)
                    .apply()

                updateExpiryBanner(isExpired, isExpiringSoon)

                if (isExpired) {
                    showExpiredDialog(name, code)
                } else {
                    expiredDialog?.dismiss()
                    expiredDialog = null
                }
            }
    }

    private fun updateExpiryBanner(expired: Boolean, expiringSoon: Boolean) {
        when {
            expired -> {
                tvExpiry.text = "⚠️ اشتراكك انتهى، جدد اشتراكك لتتمكن من نشر محتواك"
                tvExpiry.visibility = View.VISIBLE
            }
            expiringSoon -> {
                tvExpiry.text = "⚠️ اشتراكك هينتهي قريبًا، جدد عشان طلابك يفضلوا شايفين المحتوى"
                tvExpiry.visibility = View.VISIBLE
            }
            else -> tvExpiry.visibility = View.GONE
        }
    }

    private fun showExpiredDialog(teacherName: String, teacherCode: String) {
        if (isFinishing || isDestroyed) return
        if (expiredDialog?.isShowing == true) return

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(20))
            gravity = Gravity.CENTER_HORIZONTAL
            val bg = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(24).toFloat()
            }
            background = bg
        }

        val titleTv = TextView(this).apply {
            text = "⚠️ اشتراكك خلص"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#241B4E"))
            gravity = Gravity.CENTER
        }
        container.addView(titleTv)

        val msgTv = TextView(this).apply {
            text = "جدد اشتراكك لتتمكن من نشر محتواك لطلابك"
            textSize = 15f
            setTextColor(Color.parseColor("#3F3A5E"))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(16))
        }
        container.addView(msgTv)

        val btnWhatsapp = Button(this).apply {
            text = "💬 تواصل واتساب لتجديد الاشتراك"
            textSize = 15f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            val btnBg = GradientDrawable().apply {
                setColor(Color.parseColor("#25D366"))
                cornerRadius = dp(16).toFloat()
            }
            background = btnBg
            setOnClickListener {
                openWhatsAppRenewal(teacherName, teacherCode)
            }
        }
        val btnLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        container.addView(btnWhatsapp, btnLp)

        val safeNoteTv = TextView(this).apply {
            text = "🔒 محتواك وبيانات طلابك محفوظة بالكامل في التطبيق ومش هتضيع"
            textSize = 12.5f
            setTextColor(Color.parseColor("#5E5A7E"))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(14), dp(8), 0)
        }
        container.addView(safeNoteTv)

        val dialog = AlertDialog.Builder(this)
            .setView(container)
            .setCancelable(false)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        expiredDialog = dialog
    }

    private fun openWhatsAppRenewal(teacherName: String, teacherCode: String) {
        val phone = "201227537847"
        val displayName = if (teacherName.isNotEmpty()) teacherName else "معلم"
        val text = "السلام عليكم، أنا أستاذ $displayName وكودي ($teacherCode) على تطبيق 1Bac، وحابب أجدد اشتراكي."
        try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val uri = Uri.parse("https://wa.me/$phone?text=$encoded")
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, "تأكد من تثبيت تطبيق واتساب على جهازك", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- بيانات المدرس والإحصائيات ----------
    private fun refreshInfo() {
        val prefs = getSharedPreferences("bac1_prefs", MODE_PRIVATE)
        val name = prefs.getString("teacher_name", "") ?: ""
        val subject = prefs.getString("teacher_subject", "") ?: ""
        val code = prefs.getString("teacher_code", "") ?: ""
        val join = prefs.getString("teacher_join_code", "") ?: ""
        val expired = prefs.getBoolean("teacher_expired", false)
        val expiringSoon = prefs.getBoolean("teacher_expiring_soon", false)

        tvWelcome.text = "مرحباً أستاذ $name 👋"
        val platform = prefs.getString("platform_name", "") ?: ""
        tvSubject.text = if (platform.isNotEmpty()) "منصة: $platform"
        else if (subject.isNotEmpty()) "مادة: $subject"
        else "معاً نصنع فرقاً في تعليم أولى ثانوي"
        tvJoinCode.text = if (join.isNotEmpty()) "🔑 كود طلابك: $join  ✏️"
        else "🔑 لسه محددتش كود لطلابك، اضغط للتحديد"

        updateExpiryBanner(expired, expiringSoon)

        if (code.isNotEmpty()) loadStats(code)
        if (code.isNotEmpty()) JoinUtil.showPending(this, grid, code)
    }

    private fun fmt(n: Long): String = when {
        n >= 1_000_000L -> String.format(Locale.US, "%.1fM", n / 1_000_000.0).replace(".0M", "M")
        n >= 1000L -> String.format(Locale.US, "%.1fK", n / 1000.0).replace(".0K", "K")
        else -> n.toString()
    }

    private fun loadStats(code: String) {
        val db = FirebaseFirestore.getInstance()

        db.collection("users").whereEqualTo("joined_teacher_code", code)
            .count().get(AggregateSource.SERVER)
            .addOnSuccessListener { tvStudents.text = fmt(it.count) }
            .addOnFailureListener { tvStudents.text = "0" }

        var total = 0L
        var pending = 2
        for (col in listOf("attendance", "attendanceSessions")) {
            db.collection(col).whereEqualTo("teacherCode", code)
                .count().get(AggregateSource.SERVER)
                .addOnSuccessListener {
                    total += it.count
                    pending -= 1
                    if (pending == 0) tvAttendance.text = fmt(total)
                }
                .addOnFailureListener {
                    pending -= 1
                    if (pending == 0) tvAttendance.text = fmt(total)
                }
        }

        db.collection("teachers").document(code).get()
            .addOnSuccessListener { doc ->
                val rating = doc.getDouble("rating") ?: 0.0
                val count = (doc.getLong("ratingCount") ?: 0L).toInt()
                if (count > 0) {
                    tvRating.text = String.format(Locale.US, "%.1f", rating)
                    tvRatingLabel.text = "متوسط تقييمك ($count)"
                } else {
                    tvRating.text = "—"
                    tvRatingLabel.text = "لسه مفيش تقييمات"
                }
            }
    }

    // ---------- الكروت ----------
    private fun newRow(): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.isBaselineAligned = false
        grid.addView(r, LinearLayout.LayoutParams(-1, -2))
        return r
    }

    private fun buildGrid() {
        var row = newRow()
        addCard(
            row, "الامتحانات", "أضف امتحاناً جديداً",
            spr(427, 551, 152, 144), null, "#E3D8FE", "#D0BCFC", "#6A3CD6"
        ) { open(AddExamActivity::class.java) }
        addCard(
            row, "نتائج الامتحانات", "درجات طلابك وتصحيح المقالي",
            spr(0, 715, 136, 131), null, "#D3E8FF", "#BEDDFD", "#2F6BEA"
        ) { open(TeacherResultsActivity::class.java) }

        row = newRow()
        addCard(
            row, "رسائل لطلابي", "اكتب رسالة تظهر لطلابك ",
            null, "📢", "#CDF2E5", "#BDEBE3", "#1FAE7C"
        ) { open(TeacherPublishActivity::class.java) }
        addCard(
            row, "رسائلي", "المرسلة لطلابي ",
            spr(276, 551, 147, 145), null, "#E7E2FE", "#D6CEFB", "#4B3FD1"
        ) { open(TeacherMyContentActivity::class.java) }

        row = newRow()
        addCard(
            row, "التحديات", "أنشئ تحدي جديد لطلابك",
            spr(124, 551, 148, 157), null, "#FFD9EE", "#FDC4E6", "#E5365A"
        ) { open(AddTeacherChallengeActivity::class.java) }
        addCard(
            row, "تحدياتي ونتائجها", "تابع نتائج التحديات",
            spr(573, 325, 156, 165), null, "#FCE9C8", "#FDDA96", "#F08A24"
        ) { open(TeacherChallengesActivity::class.java) }

        row = newRow()
        addCard(
            row, "الألعاب", "دوري الأبطال وعجلة الحظ والمزيد",
            null, "🎮", "#D2F6DE", "#B9EFCD", "#2F7BD8"
        ) { open(GamesHubActivity::class.java) }
        addCard(
            row, "تكريم طلابي", "كافئ الطلاب المميزين",
            spr(0, 551, 120, 160), null, "#FFF1C9", "#FFE08A", "#B8860B"
        ) { open(HonorActivity::class.java) }

        row = newRow()
                addCard(
            row, "جدول وحضور المنصة", "مواعيد الحصص وسجل الحضور والغياب",
            spr(308, 715, 151, 125), null, "#E3D8FE", "#D0BCFC", "#6A3CD6"
        ) { open(PlatformScheduleActivity::class.java) }
        addCard(
            row, "أكتر الأسئلة غلطًا", "راجع الأخطاء الشائعة",
            null, "❌", "#FDE8DC", "#FDD5BD", "#E5413A"
        ) { open(ExamAnalysisActivity::class.java) }

        row = newRow()
        addCard(
            row, "بنك أسئلتي", "أضف أسئلتك الخاصة",
            null, "🏦", "#D2F6DE", "#B9EFCD", "#2F7BD8"
        ) { open(QuestionBankActivity::class.java) }
        addCard(
            row, "مراجعاتي", "تابع مراجعاتك المنشورة",
            null, "📘", "#D3E8FF", "#BEDDFD", "#2F6BEA"
        ) { open(ReviewListActivity::class.java) }

        row = newRow()
        addCard(
            row, "أسئلة الطلاب", "اقرأ أسئلتهم وردّ عليهم",
            spr(140, 715, 164, 128), null, "#FFD9EE", "#FDC4E6", "#E5365A"
        ) { open(TeacherQuestionsActivity::class.java) }
        addCard(
            row, "ملفي الشخصي", "نبذتك وواتساب",
            null, "👤", "#E7E2FE", "#D6CEFB", "#4B3FD1"
        ) { open(TeacherProfileActivity::class.java) }

        row = newRow()
        addCard(
            row, "طلابي وطلبات الانضمام", "اقبل أو ارفض الطلبات، وشوف بيانات كل طالب وولي أمره",
            null, "🧑‍🎓", "#E3D8FE", "#D0BCFC", "#6A3CD6"
        ) { open(StudentsManageActivity::class.java) }
        addCard(
            row, "تقرير ولي الأمر", "صورة بدرجات الطالب وحضوره تبعتها لولي أمره",
            null, "📊", "#FCE9C8", "#FDDA96", "#F08A24"
        ) { open(ParentReportActivity::class.java) }

        row = newRow()
        addCard(
            row, "الكورسات والفيديوهات", "فيديوهات يوتيوب وكل درس عليه امتحان",
            null, "🎬", "#4F46E5", "#312E81", "#6366F1",
            dark = true
        ) { open(CourseTeacherHomeActivity::class.java) }

        row = newRow()
        addCard(
            row, "الواجبات", "اكتب واجب و ارفعه لطلابك ، وتابع مين سلّم ومين لأ",
            null, "📚", "#0EA5E9", "#0369A1", "#0284C7",
            dark = true
        ) { open(HomeworkTeacherHomeActivity::class.java) }

        row = newRow()
        addCard(
            row, "المساعد الذكي", "أسئلة من نص الدرس أو صوره بالذكاء الاصطناعي",
            null, "🤖", "#14B8A6", "#0F766E", "#0D9488",
            dark = true
                ) { open(AiHubActivity::class.java) }

        row = newRow()
        addCard(
            row, "متابعة الدفع", "مين دفع ومين ميعاده قرب ومين اتأخر",
            null, "💰", "#FFF1C9", "#FFE08A", "#B8860B"
        ) { open(PaymentsActivity::class.java) }

        row = newRow()
        addCard(
            row, "السبورة الذكية", "اكتب وشرح درسك بكل سهولة",
            null, "🖊️", "#7A33E0", "#4F1AA0", "#5A2BC8",
            dark = true
        ) { open(WhiteboardActivity::class.java) }

        row = newRow()
        addCard(
            row, "ملفاتي", "كتبك ومذكراتك وملفاتك وابحث فيها بعنوان",
            null, "🗂️", "#E0F2FE", "#BAE6FD", "#0284C7"
        ) { open(TeacherLibraryActivity::class.java) }
                row = newRow()
        addCard(
            row, "متابعة الطلاب", "حضور ودرجات كل طالب وترتيب المنصة",
            null, "📊", "#D3E8FF", "#BEDDFD", "#2F6BEA"
        ) { open(GroupStatsActivity::class.java) }
                row = newRow()
        addCard(
            row, "حصة أونلاين", "زووم أو جوجل ميت لطلاب المنصة",
            null, "🎥", "#FDE2E4", "#FBC4CB", "#E5365A"
        ) { open(TeacherLiveActivity::class.java) }
    }
        // أي صف فيه كارت واحد بس: نضيف مساحة فاضية جنبه عشان يبقى بنفس حجم باقي الكروت
    private fun fixRows() {
        for (i in 0 until grid.childCount) {
            val r = grid.getChildAt(i) as? LinearLayout ?: continue
            if (r.orientation == LinearLayout.HORIZONTAL && r.childCount == 1) {
                val f = View(this)
                val lp = LinearLayout.LayoutParams(0, 1, 1f)
                lp.setMargins(dp(6), dp(6), dp(6), dp(6))
                f.layoutParams = lp
                r.addView(f)
            }
        }
    }

    private fun addCard(
        row: LinearLayout,
        title: String,
        sub: String,
        sticker: Bitmap?,
        emoji: String?,
        c1: String,
        c2: String,
        accent: String,
        dark: Boolean = false,
        size: Int = 64,
        onClick: () -> Unit
    ) {
        val card = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        lp.setMargins(dp(6), dp(6), dp(6), dp(6))
        card.layoutParams = lp
        card.minimumHeight = dp(120)

        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
        )
        bg.cornerRadius = dp(22).toFloat()
        bg.setStroke(dp(1), Color.parseColor(if (dark) "#55FFFFFF" else "#B3FFFFFF"))
        card.background = bg
        card.clipToOutline = true
        card.elevation = dp(3).toFloat()
        card.isClickable = true
        card.setOnClickListener { onClick() }

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPaddingRelative(dp(14), dp(16), dp(size + 14), dp(46))

        val titleTv = TextView(this)
        titleTv.text = title
        titleTv.setTypeface(null, Typeface.BOLD)
        titleTv.setTextColor(Color.parseColor(if (dark) "#FFFFFF" else "#241B4E"))
        titleTv.maxLines = 2
        titleTv.gravity = Gravity.START
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            titleTv, 11, 15, 1, TypedValue.COMPLEX_UNIT_SP
        )
        col.addView(titleTv, LinearLayout.LayoutParams(-1, -2))
        val subTv = TextView(this)
        subTv.text = sub
        subTv.setTextColor(Color.parseColor(if (dark) "#D8CCFF" else "#5E5A7E"))
        subTv.maxLines = 4
        subTv.gravity = Gravity.START
        subTv.setPadding(0, dp(4), 0, 0)
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            subTv, 9, 11, 1, TypedValue.COMPLEX_UNIT_SP
        )
        col.addView(subTv, LinearLayout.LayoutParams(-1, -2))
        card.addView(col, FrameLayout.LayoutParams(-1, -2))

        if (sticker != null) {
            val iv = ImageView(this)
            iv.setImageBitmap(sticker)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            val ilp = FrameLayout.LayoutParams(dp(size), dp(size), Gravity.END or Gravity.TOP)
            ilp.marginEnd = dp(8)
            ilp.topMargin = dp(12)
            card.addView(iv, ilp)
        } else if (emoji != null) {
            val e = TextView(this)
            e.text = emoji
            e.textSize = 38f
            e.gravity = Gravity.CENTER
            val elp = FrameLayout.LayoutParams(dp(size), dp(size), Gravity.END or Gravity.TOP)
            elp.marginEnd = dp(8)
            elp.topMargin = dp(12)
            card.addView(e, elp)
        }

        val arrow = TextView(this)
        arrow.text = "›"
        arrow.textDirection = View.TEXT_DIRECTION_LTR
        arrow.gravity = Gravity.CENTER
        arrow.textSize = 20f
        arrow.includeFontPadding = false
        arrow.setTypeface(null, Typeface.BOLD)
        arrow.setTextColor(Color.parseColor(accent))
        val abg = GradientDrawable()
        abg.shape = GradientDrawable.OVAL
        abg.setColor(Color.WHITE)
        arrow.background = abg
        val alp = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.END or Gravity.BOTTOM)
        alp.marginEnd = dp(10)
        alp.bottomMargin = dp(10)
        card.addView(arrow, alp)

        row.addView(card)
    }

    private fun showAiMenu() {
        AlertDialog.Builder(this)
            .setTitle("🤖 المساعد الذكي")
            .setItems(
                arrayOf(
                    "❓ أسئلة من نص الدرس أو صوره",
                    "📝 تلخيص الدرس (مراجعة)",
                    "🧠 خريطة ذهنية"
                )
            ) { _, which ->
                when (which) {
                    0 -> open(AiQuestionsActivity::class.java)
                    1 -> open(AiSummaryActivity::class.java)
                    2 -> open(AiMindMapActivity::class.java)
                }
            }
            .show()
    }

    // ربط حساب المدرس بالجهاز (للأمان)
    private fun secureTeacher() {
        val code = TeacherPlatforms.rootCode(this)
        if (code.isEmpty()) return
        AuthGate.ensure { ok ->
            if (!ok) {
                Toast.makeText(
                    this, "تعذّر تسجيل الدخول الآمن:\n" + AuthGate.lastError, Toast.LENGTH_LONG
                ).show()
                return@ensure
            }
            TeacherAuth.claim(FirebaseFirestore.getInstance(), code) { r ->
                if (r == "other") {
                    AlertDialog.Builder(this)
                        .setTitle("⚠️ حسابك مربوط بجهاز تاني")
                        .setMessage("الحساب ده اتربط بجهاز تاني، فمش هتقدر تشوف بيانات طلابك من هنا. كلّم الإدارة عشان تفك الربط.")
                        .setPositiveButton("حسنًا", null)
                        .show()
                }
            }
        }
    }

    // تحديث التطبيق الخاص بالمعلم فقط (منفصل عن version.json بتاع الطلاب)
    private fun checkTeacherUpdate() {
        val queue = com.android.volley.toolbox.Volley.newRequestQueue(this)
        val url = "https://raw.githubusercontent.com/alifathi12366-arch/1Bac/main/teacher_version.json"

        val request = com.android.volley.toolbox.StringRequest(
            com.android.volley.Request.Method.GET, url,
            { response ->
                try {
                    val json = org.json.JSONObject(response)
                    val latest = json.getInt("latestVersion")
                    val downloadUrl = json.getString("downloadUrl")
                    val current = packageManager.getPackageInfo(packageName, 0).let {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            it.longVersionCode.toInt()
                        } else {
                            @Suppress("DEPRECATION")
                            it.versionCode
                        }
                    }
                    if (latest > current && downloadUrl.startsWith("http")) {
                        android.app.AlertDialog.Builder(this)
                            .setTitle("تحديث جديد للمعلم")
                            .setMessage("فيه نسخة جديدة فيها مميزات جديدة للمعلمين، حمّلها دلوقتي")
                            .setPositiveButton("تحميل") { _, _ ->
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)))
                            }
                            .setNegativeButton("لاحقًا", null)
                            .show()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            },
            { error -> error.printStackTrace() }
        )
        queue.add(request)
    }
}
