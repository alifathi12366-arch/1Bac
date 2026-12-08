package com.example.bac1

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class TeacherGuideActivity : AppCompatActivity() {

    companion object {
        private const val PREFS_NAME = "bac1_prefs"
        private const val KEY_TEACHER_GUIDE_SEEN = "teacher_guide_seen_v1"
        private const val EXTRA_AUTO_ONBOARDING = "extra_auto_onboarding"

        fun shouldShowOnceAfterRegister(ctx: Context): Boolean {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return !prefs.getBoolean(KEY_TEACHER_GUIDE_SEEN, false)
        }

        fun markGuideSeen(ctx: Context) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_TEACHER_GUIDE_SEEN, true)
                .apply()
        }

        fun openAutoIfFirstTime(activity: Activity) {
            if (shouldShowOnceAfterRegister(activity)) {
                val i = Intent(activity, TeacherGuideActivity::class.java)
                i.putExtra(EXTRA_AUTO_ONBOARDING, true)
                activity.startActivity(i)
            }
        }

        fun openManual(ctx: Context) {
            val i = Intent(ctx, TeacherGuideActivity::class.java)
            i.putExtra(EXTRA_AUTO_ONBOARDING, false)
            if (ctx !is Activity) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
        }
    }

    private var isAutoOnboarding: Boolean = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isAutoOnboarding = intent.getBooleanExtra(EXTRA_AUTO_ONBOARDING, false)

        if (isAutoOnboarding) {
            markGuideSeen(this)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        // شريط علوي فيه زر "تخطي" في الأعلى
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val badgeTv = TextView(this).apply {
            text = if (isAutoOnboarding) "📘 دليل البداية للمدرس" else "📘 تعليمات التطبيق"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val skipBtn = Button(this).apply {
            text = "تخطي ⏭️"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener {
                markGuideSeen(this@TeacherGuideActivity)
                finish()
            }
        }

        topBar.addView(badgeTv)
        topBar.addView(skipBtn)
        root.addView(topBar)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(24))
        }

        content.addView(buildWelcomeCard())
        content.addView(buildSectionTitle("📌 شرح أقسام التطبيق ومميزاته"))

        val features = listOf(
            "1. المنصات" to "أنشئ منصتك التعليمية الخاصة، واحصل على كود خاص بها، وشاركه مع طلابك حتى يتمكنوا من الانضمام إلى منصتك.",
            "2. الامتحانات" to "أنشئ امتحانات لطلابك، وحدد موعد ظهور الامتحان والوقت المخصص لحله.\n• يتم تصحيح أسئلة الاختيار من متعدد تلقائيًا.\n• يمكنك تصحيح الأسئلة المقالية بنفسك.\n• يتم منع التقاط لقطات الشاشة أثناء الامتحان.\n• لا يُسمح للطالب بأكثر من محاولة واحدة لحل الامتحان.",
            "3. نتائج الامتحانات" to "تابع نتائج امتحاناتك، وتعرّف على درجات كل طالب من طلابك.",
            "4. رسائل لطلابي" to "أرسل رسائل وتنبيهات لطلابك لتصل إليهم مباشرة داخل التطبيق.",
            "5. رسائلي" to "راجع جميع الرسائل التي أرسلتها لطلابك، ويمكنك حذف أي رسالة تريدها.",
            "6. التحديات" to "أنشئ تحديات تعليمية لطلابك، واصنع منافسة بينهم بطريقة تفاعلية وممتعة.",
            "7. تحدياتي ونتائجها" to "تابع التحديات التي أنشأتها، وتعرّف على نتائج الطلاب ومستوى أدائهم فيها.",
            "8. الألعاب" to "أنشئ 6 ألعاب تفاعلية لطلابك، واجعل عملية التعلم أكثر متعة وتشويقًا.",
            "9. تكريم الطلاب" to "قدّم شهادات تقدير لطلابك المتميزين باسمك، وشجعهم على مواصلة التفوق والنجاح.",
            "10. أكثر الأسئلة غلطًا" to "تعرّف على الأسئلة التي يخطئ فيها معظم طلابك، حتى تتمكن من معرفة النقاط التي تحتاج إلى مزيد من الشرح والمراجعة.",
            "11. بنك الأسئلة" to "أضف أسئلتك المميزة واحتفظ بها في مكان واحد، لتتمكن من الرجوع إليها والاستفادة منها.",
            "12. مراجعاتي" to "أنشئ مراجعات تعليمية مميزة لطلابك، تظهر باسمك ورقم هاتفك.",
            "13. أسئلة الطلاب" to "تعرّف على استفسارات وأسئلة طلابك، ورد عليهم مباشرة من خلال التطبيق.",
            "14. طلابي وطلبات الانضمام" to "اطّلع على قائمة طلابك وأرقام هواتفهم وأرقام أولياء أمورهم.\n• تابع طلبات الانضمام إلى منصتك.\n• يمكنك قبول طلبات الانضمام أو رفضها.",
            "15. تقرير ولي الأمر" to "أنشئ تقريرًا لولي أمر الطالب في ثوانٍ، بضغطة زر واحدة.",
            "16. الكورسات والفيديوهات" to "ارفع كورساتك وفيديوهات الشرح لطلابك، وتابع من شاهدها، وأنشئ امتحانًا على كل درس.",
            "17. الواجبات" to "أنشئ واجبًا لكل درس، وتابع الطلاب الذين قاموا بحل الواجب.",
            "18. السبورة الذكية" to "افتح فيديو الشرح واستخدم السبورة الذكية للكتابة والتوضيح أثناء الشرح.",
            "19. مساعد تعليمنا الذكي 🤖" to "استخدم مساعد تعليمنا الذكي لتسهيل مهامك التعليمية وتوفير وقتك في إعداد الدروس والمراجعات والامتحانات.\n\n" +
                "يوفر لك المساعد مجموعة من الأدوات الذكية:\n\n" +
                "1. توليد الأسئلة\n" +
                "حوّل نص الدرس أو صور الدرس إلى مجموعة من الأسئلة التعليمية لمساعدة طلابك على التدريب والمراجعة.\n\n" +
                "2. تلخيص الدرس\n" +
                "احصل على ملخص منظم لأهم المعلومات والأفكار في الدرس، سواء من خلال إدخال النص أو رفع صور الدرس.\n\n" +
                "3. إنشاء خريطة ذهنية\n" +
                "حوّل محتوى الدرس إلى خريطة ذهنية منظمة تساعد على ترتيب الأفكار وربط المعلومات ببعضها، من النص أو الصور.\n\n" +
                "4. تحضير الدرس والشرح\n" +
                "استعن بالذكاء الاصطناعي في إعداد وتحضير دروسك، وتجهيز شرح منظم للمحتوى التعليمي.\n\n" +
                "5. المحادثة مع الذكاء الاصطناعي\n" +
                "استخدم الشات الحر للتحدث مع الذكاء الاصطناعي وطرح الأسئلة وطلب المساعدة في مختلف المهام التعليمية.\n\n" +
                "💡 مساعد تعليمنا الذكي.. وقت أقل في التحضير، ووقت أكبر للإبداع والتميز في الشرح.\n\n" +
                "ملحوظة: يُفضل مراجعة المحتوى الناتج عن الذكاء الاصطناعي قبل استخدامه مع الطلاب لضمان دقته ومناسبته للدرس."
        )

        features.forEach { (title, desc) ->
            content.addView(buildFeatureCard(title, desc))
        }

        content.addView(buildClosingCard())

        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
    }

    private fun buildWelcomeCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor("#334155"))
        }
        setPadding(dp(14), dp(14), dp(14), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) }

        addView(TextView(this@TeacherGuideActivity).apply {
            text = "📚 مرحبًا بك في تعليمنا"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FBBF24"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        })

        addView(TextView(this@TeacherGuideActivity).apply {
            text = "أهلًا وسهلًا بك أستاذنا الكريم ❤️\n\n" +
                "يسعدنا انضمامك إلى تطبيق تعليمنا، المنصة التي تجمعك بطلابك وتساعدك على إدارة العملية التعليمية بسهولة، وتقديم تجربة تعليمية مميزة لطلابك.\n\n" +
                "جهزنا لك هذا الدليل للتعرف على أقسام التطبيق وطريقة الاستفادة من كل ميزة."
            textSize = 14f
            setTextColor(Color.parseColor("#E2E8F0"))
            setLineSpacing(dp(4).toFloat(), 1.15f)
        })
    }

    private fun buildSectionTitle(title: String): TextView = TextView(this).apply {
        text = title
        textSize = 17f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#34D399"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4); bottomMargin = dp(10) }
    }

    private fun buildFeatureCard(title: String, description: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.parseColor("#293548"))
        }
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) }

        addView(TextView(this@TeacherGuideActivity).apply {
            text = title
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        })

        addView(TextView(this@TeacherGuideActivity).apply {
            text = description
            textSize = 13.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setLineSpacing(dp(3).toFloat(), 1.15f)
        })
    }

    private fun buildClosingCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#172554"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor("#1D4ED8"))
        }
        setPadding(dp(14), dp(14), dp(14), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) }

        addView(TextView(this@TeacherGuideActivity).apply {
            text = "نتمنى لك تجربة تعليمية ناجحة ومميزة مع تعليمنا ❤️\n\n" +
                "هدفنا أن نساعدك على تنظيم عملك، ومتابعة طلابك، وتقديم أفضل تجربة تعليمية لهم.\n\n" +
                "تعليمنا – تطبيق الطالب والمعلم معًا نحو تعليم أفضل."
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#EFF6FF"))
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1.15f)
        })
    }
}
