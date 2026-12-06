package com.example.bac1

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class StudyToolsActivity : AppCompatActivity() {

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_study_tools)

        findViewById<View?>(R.id.cardEnglish)?.setOnClickListener {
            startActivity(Intent(this, EnglishWordsActivity::class.java))
        }
        findViewById<View?>(R.id.cardTasks)?.setOnClickListener {
            startActivity(Intent(this, TasksActivity::class.java))
        }
        findViewById<View?>(R.id.cardFocus)?.setOnClickListener {
            startActivity(Intent(this, FocusTimerActivity::class.java))
        }
        findViewById<View?>(R.id.cardLibrary)?.setOnClickListener {
            startActivity(Intent(this, LibraryActivity::class.java))
        }
        findViewById<View?>(R.id.cardBank)?.setOnClickListener {
            startActivity(Intent(this, StudentQuestionBankActivity::class.java))
        }

        addAiTeacherCard()
    }

    private fun addAiTeacherCard() {
        val bankCard = findViewById<View?>(R.id.cardBank)
        val bankRow = bankCard?.parent as? ViewGroup
        val verticalParent = bankRow?.parent as? ViewGroup ?: run {
            val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            when (root) {
                is ScrollView -> root.getChildAt(0) as? ViewGroup
                is ViewGroup -> root
                else -> null
            }
        }
        val targetGroup = verticalParent ?: return

        val aiTag = "ai_teacher_card"
        if (targetGroup.findViewWithTag<View?>(aiTag) != null) return

        val card = LinearLayout(this).apply {
            tag = aiTag
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            elevation = dp(3).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#1565C0"),
                    Color.parseColor("#00796B")
                )
            ).apply {
                cornerRadius = dp(18).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(12)
            }
            setOnClickListener {
                startActivity(Intent(this@StudyToolsActivity, AiTeacherActivity::class.java))
            }
        }

        card.addView(
            TextView(this).apply {
                text = "🤖 مدرس الذكاء الاصطناعي"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            }
        )

        card.addView(
            TextView(this).apply {
                text = "اسأل عن أي درس أو مسألة أو فكرة واحصل على شرح فوري وحفظ للملاحظات"
                textSize = 13f
                setTextColor(Color.parseColor("#E0F2F1"))
                setPadding(0, dp(4), 0, 0)
            }
        )

        val insertIndex = if (bankRow != null) {
            (targetGroup.indexOfChild(bankRow) + 1).coerceAtMost(targetGroup.childCount)
        } else {
            targetGroup.childCount
        }
        targetGroup.addView(card, insertIndex)
    }
}
