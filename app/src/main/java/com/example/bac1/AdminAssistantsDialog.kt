package com.example.bac1

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

object AdminAssistantsDialog {

    private fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density).toInt()

    fun showManageAssistantsDialog(ctx: Context) {
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 18), dp(ctx, 14), dp(ctx, 18), dp(ctx, 14))
        }
        scroll.addView(box)

        box.addView(
            TextView(ctx).apply {
                text = "إضافة أو تعديل مساعد"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1A237E"))
            }
        )

        val etName = EditText(ctx).apply {
            hint = "اسم المساعد"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        box.addView(etName)

        val etCode = EditText(ctx).apply {
            hint = "كود المساعد (مثال: AHMED1)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        box.addView(etCode)

        box.addView(
            TextView(ctx).apply {
                text = "الصلاحيات المسموحة له في صفحة الأدمن:"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(ctx, 10), 0, dp(ctx, 4))
            }
        )

        val permCheckBoxes = AdminAssistantManager.ALL_PERMISSIONS.map { (permKey, permLabel) ->
            CheckBox(ctx).apply {
                text = permLabel
                tag = permKey
                isChecked = true
            }
        }
        permCheckBoxes.forEach { box.addView(it) }

        val btnSave = Button(ctx).apply {
            text = "➕ حفظ المساعد وصلاحياته"
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1565C0"))
        }
        box.addView(btnSave)

        box.addView(
            TextView(ctx).apply {
                text = "المساعدون الحاليون (إخراجك أنت فقط):"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, dp(ctx, 16), 0, dp(ctx, 6))
            }
        )

        val listBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        box.addView(listBox)

        fun refreshList() {
            listBox.removeAllViews()
            listBox.addView(
                TextView(ctx).apply {
                    text = "جارٍ تحميل القائمة..."
                    textSize = 13f
                }
            )
            AdminAssistantManager.listAssistants { assistants: List<AdminAssistantManager.AssistantAccount> ->
                listBox.removeAllViews()
                if (assistants.isEmpty()) {
                    listBox.addView(
                        TextView(ctx).apply {
                            text = "لا يوجد مساعدون مضافون حالياً."
                            textSize = 13f
                        }
                    )
                    return@listAssistants
                }

                assistants.forEach { acc: AdminAssistantManager.AssistantAccount ->
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundColor(Color.parseColor("#F3F4F6"))
                        setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            topMargin = dp(ctx, 6)
                        }
                    }

                    val permsNames = AdminAssistantManager.ALL_PERMISSIONS
                        .filter { pair -> pair.first in acc.permissions }
                        .joinToString(" · ") { pair -> pair.second }
                        .ifEmpty { "بدون صلاحيات" }

                    row.addView(
                        TextView(ctx).apply {
                            text = "${acc.name} · كود: ${acc.code}"
                            textSize = 14f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(Color.parseColor("#111827"))
                        }
                    )
                    row.addView(
                        TextView(ctx).apply {
                            text = "الصلاحيات: $permsNames"
                            textSize = 12f
                            setTextColor(Color.parseColor("#4B5563"))
                            setPadding(0, dp(ctx, 2), 0, dp(ctx, 6))
                        }
                    )

                    val actions = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                    }

                    actions.addView(
                        Button(ctx).apply {
                            text = "تعديل الصلاحيات"
                            textSize = 12f
                            isAllCaps = false
                            layoutParams = LinearLayout.LayoutParams(
                                0,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                1f
                            ).apply {
                                marginEnd = dp(ctx, 6)
                            }
                            setOnClickListener {
                                etName.setText(acc.name)
                                etCode.setText(acc.code)
                                permCheckBoxes.forEach { cb: CheckBox ->
                                    cb.isChecked = (cb.tag as? String) in acc.permissions
                                }
                                Toast.makeText(
                                    ctx,
                                    "تم تحميل بيانات ${acc.name} للتعديل",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )

                    actions.addView(
                        Button(ctx).apply {
                            text = "🚫 إخراج"
                            textSize = 12f
                            isAllCaps = false
                            setTextColor(Color.WHITE)
                            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#C62828"))
                            setOnClickListener {
                                AlertDialog.Builder(ctx)
                                    .setTitle("تأكيد الإخراج")
                                    .setMessage("هل تريد إخراج \"${acc.name}\" (كود ${acc.code}) من صفحة الأدمن؟")
                                    .setPositiveButton("إخراج") { _, _ ->
                                        AdminAssistantManager.removeAssistant(acc.code) { ok: Boolean, msg: String ->
                                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                            if (ok) refreshList()
                                        }
                                    }
                                    .setNegativeButton("إلغاء", null)
                                    .show()
                            }
                        }
                    )

                    row.addView(actions)
                    listBox.addView(row)
                }
            }
        }

        btnSave.setOnClickListener {
            val selectedPerms = permCheckBoxes
                .filter { cb: CheckBox -> cb.isChecked }
                .mapNotNull { cb: CheckBox -> cb.tag as? String }
                .toSet()

            AdminAssistantManager.addOrUpdateAssistant(
                name = etName.text.toString(),
                code = etCode.text.toString(),
                permissions = selectedPerms
            ) { ok: Boolean, msg: String ->
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                if (ok) {
                    etName.text.clear()
                    etCode.text.clear()
                    refreshList()
                }
            }
        }

        refreshList()

        AlertDialog.Builder(ctx)
            .setTitle("👥 إدارة مساعدي الأدمن")
            .setView(scroll)
            .setNegativeButton("إغلاق", null)
            .show()
    }
}
